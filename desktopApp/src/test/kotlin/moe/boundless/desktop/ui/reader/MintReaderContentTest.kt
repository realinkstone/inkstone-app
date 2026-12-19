package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.desktop.reader.WindowsReaderDevice
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertTrue

/** The real desktop reader with the Mint controls over it: a strip, a paged chapter and a novel, and a tool that sends its event. */
@OptIn(ExperimentalTestApi::class)
class MintReaderContentTest {
    @Test
    fun `the mint controls over the desktop reader`() =
        runComposeUiTest {
            val world = ComicWorld(pages = 0)
            val events = mutableListOf<ReaderEvent>()
            var state: ReaderUiState by mutableStateOf(ChromeFixtures.comic(progress = ReaderProgress(fraction = 0.4)))
            var full by mutableStateOf(false)
            setContent {
                Themed {
                    CompositionLocalProvider(LocalKoin provides world.koin, LocalDesktopPaths provides world.paths) {
                        ReaderContent(state, WindowsReaderDevice, fullscreen = full, onFullscreen = { full = !full }, onEvent = {
                            events +=
                                it
                        })
                    }
                }
            }
            waitForIdle()
            shot("mint-reader-desktop-strip")
            onNodeWithText("AUTO", ignoreCase = true).performTouchInput { longClick() }
            waitForIdle()
            shot("mint-reader-desktop-speed")
            onNodeWithText("FAST", ignoreCase = true).performClick()
            assertTrue(events.any { it is ReaderEvent.SetAutoPlaySpeed })
            onNodeWithText("CHAPTERS", ignoreCase = true).performClick()
            assertTrue(ReaderEvent.OpenChapterSheet in events)
            onNodeWithText("FULL SCREEN", ignoreCase = true).performClick()
            waitForIdle()
            assertTrue(full)
            state =
                ChromeFixtures.comic(
                    mode = ComicReadingMode.PagedRtl,
                    progress = ReaderProgress(fraction = 0.25, page = 4, pageCount = 20, cellCount = 20),
                )
            waitForIdle()
            shot("mint-reader-desktop-paged-rtl")
            state =
                ChromeFixtures.novel(
                    mode = NovelReadingMode.Scroll,
                    paragraphs = List(12) { "The lamp turned once more over the black water, and Mara counted the seconds again." },
                    progress = ReaderProgress(fraction = 0.62),
                )
            waitForIdle()
            shot("mint-reader-desktop-novel")
        }
}
