package moe.boundless.feature.history.grouping

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.data.testing.scaledBudget
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime

class HistoryBuildBudgetTest {
    private val rows = 3000

    private fun records(): List<HistoryRecord> =
        List(rows) { i ->
            rec(
                title = "Title $i",
                read = NOW - (i * 7).minutes,
                number = (i % 90).toDouble(),
                source = "s${i % 40}",
                manga = "m$i",
                chapter = "c$i",
                progress = (i % 10) / 10.0,
                novel = i % 9 == 0,
                rating =
                    when (i % 7) {
                        0 -> ContentRating.Unknown
                        1 -> ContentRating.Mature
                        2 -> ContentRating.Restricted
                        else -> null
                    },
                cover = "https://cdn.example.com/$i.jpg",
            )
        }

    private fun inputs(records: List<HistoryRecord>): HistoryInputs {
        val sources = List(40) { i -> testInstalled("s$i", ratingOverride = if (i % 10 == 0) SourceContentRating.Mature else null) }
        return historyInputs(
            records = records,
            saved = records.mapTo(HashSet()) { "${it.series.sourceId}:${it.series.mangaId}" },
            rules = ContentRules(ContentSettings(), signedIn = true),
            installed = sources,
        )
    }

    @Test
    fun `three thousand records with three thousand saved keys are grouped and mapped within fifteen milliseconds`() {
        val records = records()
        val inputs = inputs(records)
        repeat(5) { buildHistory(inputs) }

        var best: Duration = Duration.INFINITE
        repeat(5) {
            val took = measureTime { buildHistory(inputs) }
            if (took < best) best = took
        }

        assertTrue(best < scaledBudget(15.milliseconds), "took $best")
    }

    @Test
    fun `the budget fixture hides some titles and keeps the rest unique`() {
        val records = records()

        val listing = buildHistory(inputs(records))

        val shown = listing.sections.flatMap { it.rows }
        assertTrue(shown.size < rows)
        assertTrue(shown.isNotEmpty())
        assertEquals(shown.map { it.key }.distinct(), shown.map { it.key })
        assertEquals(shown.size, listing.titleCount)
    }

    @Test
    fun `every order stays inside the budget`() {
        val records = records()
        for (order in HistorySortOrder.entries) {
            val inputs = historyInputs(records, saved = emptySet(), sort = order)
            repeat(2) { buildHistory(inputs) }
            val took = measureTime { buildHistory(inputs) }
            assertTrue(took < scaledBudget(60.milliseconds), "$order took $took")
        }
    }
}
