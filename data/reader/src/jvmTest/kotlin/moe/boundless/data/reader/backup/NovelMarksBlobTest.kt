package moe.boundless.data.reader.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import kotlin.test.Test
import kotlin.test.assertEquals

/** The `novel_marks_store_v1` blob against the Dart `NovelMark.fromJson` and `NovelMarksStore.toPersistedJson`. */
class NovelMarksBlobTest {
    private fun blob(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private val full =
        """{"id":"a","chapterId":"c1","kind":"note","quote":"q","prefix":"p","occurrence":1,"paragraph":2,"progress":0.5,
        |"color":"pink","style":"wavyUnderline","note":"n","createdAt":10,"updatedAt":20}
        """.trimMargin()

    @Test
    fun `a Dart mark is read field by field`() {
        val parsed = NovelMarksBlob.parse(blob("""{"titles":{"ext|book":[$full]}}"""))

        val mark = parsed.records.single().mark
        assertEquals(SeriesRef("ext", "book"), parsed.records.single().series)
        assertEquals("a", mark.id)
        assertEquals("c1", mark.chapterId)
        assertEquals(MarkKind.Note, mark.kind)
        assertEquals("q", mark.quote)
        assertEquals("p", mark.prefix)
        assertEquals(1, mark.occurrence)
        assertEquals(2, mark.paragraph)
        assertEquals(0.5, mark.progress)
        assertEquals(MarkColor.Pink, mark.color)
        assertEquals(MarkStyle.WavyUnderline, mark.style)
        assertEquals("n", mark.note)
        assertEquals(10, mark.createdAtEpochMillis)
        assertEquals(20, mark.updatedAtEpochMillis)
        assertEquals(0, parsed.unreadable)
    }

    @Test
    fun `the removed map is ignored`() {
        val parsed = NovelMarksBlob.parse(blob("""{"titles":{},"removed":{"a":99,"b":"x"}}"""))

        assertEquals(emptyList(), parsed.records)
        assertEquals(0, parsed.unreadable)
    }

    @Test
    fun `a manga id may hold a bar and the first bar splits`() {
        val parsed = NovelMarksBlob.parse(blob("""{"titles":{"ext|a|b|c":[$full]}}"""))

        assertEquals(SeriesRef("ext", "a|b|c"), parsed.records.single().series)
    }

    @Test
    fun `an unknown name or a wrong type takes the default`() {
        val parsed =
            NovelMarksBlob.parse(
                blob(
                    """{"titles":{"ext|book":[{"id":"a","chapterId":"c","kind":"sticker","color":"teal","style":"neon","quote":5,
                    |"occurrence":"two","paragraph":-3,"progress":"half","createdAt":"never","updatedAt":12.9,"note":null}]}}
                    """.trimMargin(),
                ),
            )

        val mark = parsed.records.single().mark
        assertEquals(MarkKind.Highlight, mark.kind)
        assertEquals(MarkColor.Yellow, mark.color)
        assertEquals(MarkStyle.Highlighter, mark.style)
        assertEquals("", mark.quote)
        assertEquals(0, mark.occurrence)
        assertEquals(0, mark.paragraph)
        assertEquals(0.0, mark.progress)
        assertEquals(0, mark.createdAtEpochMillis)
        assertEquals(12, mark.updatedAtEpochMillis)
        assertEquals("", mark.note)
    }

    @Test
    fun `progress is held between zero and one`() {
        val parsed =
            NovelMarksBlob.parse(
                blob("""{"titles":{"ext|book":[{"id":"a","chapterId":"c","progress":4},{"id":"b","chapterId":"c","progress":-1}]}}"""),
            )

        assertEquals(listOf(1.0, 0.0), parsed.records.map { it.mark.progress })
    }

    @Test
    fun `an entry that is not a usable mark counts as unreadable`() {
        val parsed =
            NovelMarksBlob.parse(
                blob(
                    """{"titles":{"ext|book":[{"id":"","chapterId":"c"},{"id":"x"},"text",7,{"id":"ok","chapterId":""}],
                    |"nobar":[$full],"ext|":[$full],"|book":[$full],"ext|list":"nope"}}
                    """.trimMargin(),
                ),
            )

        assertEquals(listOf("ok"), parsed.records.map { it.mark.id })
        assertEquals(4 + 1 + 1 + 1 + 1, parsed.unreadable)
    }

    @Test
    fun `a blob without titles has no marks`() {
        assertEquals(emptyList(), NovelMarksBlob.parse(blob("{}")).records)
        assertEquals(emptyList(), NovelMarksBlob.parse(blob("""{"titles":[1]}""")).records)
    }

    @Test
    fun `an old mark without the optional keys loads with the defaults`() {
        val parsed = NovelMarksBlob.parse(blob("""{"titles":{"ext|m":[{"id":"a","chapterId":"c1","quote":"q"}]}}"""))

        val mark = parsed.records.single().mark
        assertEquals(MarkKind.Highlight, mark.kind)
        assertEquals(MarkColor.Yellow, mark.color)
        assertEquals(MarkStyle.Highlighter, mark.style)
        assertEquals("", mark.note)
        assertEquals(0, mark.updatedAtEpochMillis)
    }

    @Test
    fun `unknown keys bad entries and duplicate ids are ignored`() {
        val parsed =
            NovelMarksBlob.parse(
                blob(
                    """{"future":1,"titles":{"ext|m":[{"id":"a","chapterId":"c1","quote":"q","extra":true},{"chapterId":"c1"},"junk",
                    |{"id":"a","chapterId":"c1","quote":"duplicate"},{"id":"b","chapterId":"c1","color":"teal","kind":"new"}],
                    |"bad":"not a list"},"removed":{"x":"bad","y":4}}
                    """.trimMargin(),
                ),
            )

        assertEquals(listOf("a", "b"), parsed.records.map { it.mark.id })
        assertEquals(
            "q",
            parsed.records
                .first()
                .mark.quote,
        )
        assertEquals(
            MarkColor.Yellow,
            parsed.records
                .last()
                .mark.color,
        )
        assertEquals(4, parsed.unreadable)
    }

    @Test
    fun `the same id under two titles keeps the first`() {
        val parsed = NovelMarksBlob.parse(blob("""{"titles":{"ext|a":[$full],"ext|b":[$full]}}"""))

        assertEquals(listOf(SeriesRef("ext", "a")), parsed.records.map { it.series })
        assertEquals(1, parsed.unreadable)
    }

    @Test
    fun `a corrupt top level shape loads as empty`() {
        val parsed = NovelMarksBlob.parse(blob("""{"titles":3,"removed":"no"}"""))

        assertEquals(emptyList(), parsed.records)
        assertEquals(0, parsed.unreadable)
    }

    @Test
    fun `marks are written under their title in the order given with the Dart field names`() {
        val written =
            NovelMarksBlob.toBlob(
                sequenceOf(
                    record("a", SeriesRef("ext", "z")),
                    record("b", SeriesRef("ext", "a")),
                    record("c", SeriesRef("ext", "z")),
                ),
            )

        val titles = written.getValue("titles").jsonObject
        assertEquals(listOf("ext|z", "ext|a"), titles.keys.toList())
        assertEquals(
            listOf("a", "c"),
            (titles.getValue("ext|z") as JsonArray).map {
                it.jsonObject
                    .getValue("id")
                    .toString()
                    .trim('"')
            },
        )
        assertEquals(
            listOf(
                "id",
                "chapterId",
                "kind",
                "quote",
                "prefix",
                "occurrence",
                "paragraph",
                "progress",
                "color",
                "style",
                "note",
                "createdAt",
                "updatedAt",
            ),
            (titles.getValue("ext|a") as JsonArray)
                .single()
                .jsonObject.keys
                .toList(),
        )
        assertEquals(setOf("titles"), written.keys)
    }

    @Test
    fun `no marks write an empty titles map`() {
        assertEquals(blob("""{"titles":{}}"""), NovelMarksBlob.toBlob(emptySequence()))
    }

    @Test
    fun `parsing what was written gives the marks back`() {
        val marks =
            listOf(
                record("a", SeriesRef("ext", "x|y"), note = "hello", updatedAt = 9),
                record("b", SeriesRef("ext2", "z"), updatedAt = 0),
            )

        assertEquals(marks, NovelMarksBlob.parse(NovelMarksBlob.toBlob(marks.asSequence())).records)
    }
}
