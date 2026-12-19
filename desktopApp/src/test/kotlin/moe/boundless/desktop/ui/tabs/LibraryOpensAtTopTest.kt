package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.feature.library.LibraryHealth
import moe.boundless.feature.library.MissingSource
import moe.boundless.ui.app.library.LibraryScreen
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The selected tab and chip used to ask to be brought into view, and the request climbed to the page's own list: a notice above
 * the titles pushed the chips toward the foot of the screen and the page scrolled itself on opening, cutting the headline off.
 */
@OptIn(ExperimentalTestApi::class)
class LibraryOpensAtTopTest {
    private val phone = Size(402f, 760f)

    @Test
    fun `a page with a notice above the titles opens at the top`() =
        runSkikoComposeUiTest(phone) {
            mainClock.autoAdvance = false
            val s = MintLibraryFixtures.ready().copy(health = LibraryHealth(7, listOf(MissingSource("x", "Old Source", 7)), "k"))
            var gs: LazyGridState? = null
            setContent {
                MintTheme {
                    FakeCovers {
                        val g = rememberLazyGridState()
                        gs = g
                        LibraryScreen(state = s, onEvent = {}, onOpenBrowse = {}, onOpenLocalFiles = {}, gridState = g, animate = false)
                    }
                }
            }
            repeat(30) { mainClock.advanceTimeByFrame() }
            assertEquals(0, gs?.firstVisibleItemIndex)
            assertEquals(0, gs?.firstVisibleItemScrollOffset)
        }
}
