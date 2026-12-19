package moe.boundless.ui.app.library

import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.ContinueCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ContinueLinesTest {
    private val card =
        ContinueCard(
            key = "src:1",
            series = SeriesRef("src", "1"),
            title = "Show",
            cover = null,
            coverBlurred = false,
            progressPermille = 300,
        )

    @Test
    fun `the bar shows the title's progress`() {
        assertEquals(300, ContinueLines.barPermille(card))
        assertNull(ContinueLines.barPermille(card.copy(progressPermille = null)))
    }
}
