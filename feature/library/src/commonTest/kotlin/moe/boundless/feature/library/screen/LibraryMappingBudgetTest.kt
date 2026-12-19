package moe.boundless.feature.library.screen

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.forLibrary
import moe.boundless.data.testing.scaledBudget
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testLibraryRow
import moe.boundless.feature.library.LibraryCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class LibraryMappingBudgetTest {
    private fun rows(count: Int): List<LibraryRow> =
        List(count) { i ->
            testLibraryRow(
                mangaId = "m$i",
                sourceId = "s${i % 40}",
                title = "Title $i",
                known = 50,
                read = i % 51,
                pinned = i % 500 == 0,
                rating =
                    when (i % 7) {
                        0 -> ContentRating.Unknown
                        1 -> ContentRating.Mature
                        2 -> ContentRating.Restricted
                        else -> null
                    },
            )
        }

    private fun gate(): LibraryGate {
        val rules = ContentRules(ContentSettings(), signedIn = true).forLibrary(LibraryContentSettings())
        val sources =
            List(40) { i -> testInstalled("s$i", ratingOverride = if (i % 10 == 0) SourceContentRating.Mature else null) }
        return LibraryGate.of(rules, sources)
    }

    private fun map(
        rows: List<LibraryRow>,
        gate: LibraryGate,
    ): List<LibraryCard> {
        val out = ArrayList<LibraryCard>(rows.size)
        LibraryCards.appendTo(out, HashSet(rows.size * 2), rows, gate, revealed = emptySet())
        return out
    }

    @Test
    fun `ten thousand rows through the mapping and the visibility rule take under a hundred milliseconds`() {
        val rows = rows(10_000)
        val gate = gate()
        repeat(2) { map(rows, gate) }

        var best: Duration = Duration.INFINITE
        repeat(5) {
            val took = measureTime { map(rows, gate) }
            if (took < best) best = took
        }

        assertTrue(best < scaledBudget(100.milliseconds), "took $best")
    }

    @Test
    fun `the page rule and the mapping agree on which rows are visible`() {
        val rows = rows(2_000)
        val gate = gate()

        val cards = map(rows, gate)

        assertEquals(rows.count { gate.visibility.isVisible(it) }, cards.size)
        assertTrue(cards.size < rows.size)
        assertEquals(cards.map { it.key }.distinct(), cards.map { it.key })
    }
}
