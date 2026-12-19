package moe.boundless.feature.library.tabs.blocks

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ListFormulaTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day + 12 * 60 * 60 * 1000L

    private val titles =
        listOf(
            BlockTitle(
                "a",
                "Alpha",
                kind = "Manga",
                genres = listOf("Action", "Drama"),
                unread = 5,
                rating = 8.0,
                chapters = 40,
                addedAt = 3,
            ),
            BlockTitle("b", "beta", kind = "Novel", genres = listOf("Drama"), unread = 0, rating = 6.0, chapters = 10, addedAt = 1),
            BlockTitle("c", "Gamma", kind = "Manga", genres = listOf("Action"), unread = 2, favorite = true, chapters = 25, addedAt = 2),
        )
    private val reads =
        listOf(
            ReadEvent("a", now),
            ReadEvent("a", now - 1 * day),
            ReadEvent("b", now - 1 * day),
            ReadEvent("c", now - 10 * day),
        )
    private val context = BlockContext(reads, titles, TimeZone.UTC, now)
    private val names: (String) -> Value? = { if (it == "library") Value.Titles(titles) else null }

    private fun run(source: String): Value = evaluateFormula(source, context, names)

    @Test
    fun `count with a condition counts the titles that hold`() {
        assertEquals(Value.Num(2.0), run("count(library, unread > 0)"))
        assertEquals(Value.Num(3.0), run("count(library)"))
    }

    @Test
    fun `filter keeps titles by their own names`() {
        assertEquals("Alpha, Gamma", run("filter(library, kind == \"Manga\")").asText())
    }

    @Test
    fun `reads takes the last few days and today counts as one`() {
        assertEquals(1.0, run("count(reads(\"today\"))").asNumber())
        assertEquals(3.0, run("count(reads(2))").asNumber())
        assertEquals(4.0, run("count(reads())").asNumber())
    }

    @Test
    fun `countBy genre gives a series with the most first`() {
        val series = run("countBy(library, \"genre\")") as Value.Series
        assertEquals(listOf(Point("Action", 2.0), Point("Drama", 2.0)).map { it.value }, series.points.map { it.value })
        assertEquals(2, series.points.size)
    }

    @Test
    fun `countBy weekday of reads gives seven points`() {
        val series = run("countBy(reads(), \"weekday\")") as Value.Series
        assertEquals(7, series.points.size)
        assertEquals(4.0, series.points.sumOf { it.value })
    }

    @Test
    fun `sort and top and first`() {
        assertEquals("Alpha", run("first(sort(library, \"unread\", \"desc\"))").asText())
        assertEquals("Gamma", run("last(sort(library))").asText())
        assertEquals("Alpha, Gamma", run("top(sort(library, \"chapters\"), 2)").asText())
    }

    @Test
    fun `sumOf avgOf maxOf work per item`() {
        assertEquals(7.0, run("sumOf(library, unread)").asNumber())
        assertEquals(40.0, run("maxOf(library, chapters)").asNumber())
        assertEquals(10.0, run("minOf(library, chapters)").asNumber())
    }

    @Test
    fun `titlesOf gives each title once newest first`() {
        assertEquals("Alpha, beta", run("titlesOf(reads(2))").asText())
    }

    @Test
    fun `a bad key names the keys that work`() {
        val error = assertFailsWith<ScriptError> { run("countBy(library, \"nope\")") }
        assertEquals(Problem.TitleKeys, error.problem)
    }

    @Test
    fun `reads without a context says so`() {
        assertFailsWith<ScriptError> { evaluateFormula("reads()") { null } }
    }
}
