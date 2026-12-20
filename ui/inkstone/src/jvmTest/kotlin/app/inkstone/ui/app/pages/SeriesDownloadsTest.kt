package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkstoneHost
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkTheme
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.series.ChapterDownload
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.metadata.MetadataUiState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Saving chapters from the title page: the swipe, the marks on the rows, the choices over the list, and none of it on video. */
@OptIn(ExperimentalTestApi::class)
class SeriesDownloadsTest {
    private val series = SeriesRef("mangafire", "berserk")

    private fun row(
        n: Int,
        download: ChapterDownload? = null,
    ) = ChapterRow(
        id = "c$n",
        title = "Chapter $n",
        numberText = "$n",
        timeEpochMillis = null,
        scanlator = null,
        volume = null,
        isRead = false,
        lockedCountdown = null,
        isResume = false,
        download = download,
    )

    private fun state(medium: SourceMedium = SourceMedium.Comics) =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header =
                SeriesHeader(
                    title = "Berserk",
                    cover = ImageRef("https://static.example/berserk.jpg"),
                    coverBlurred = false,
                    author = null,
                    synopsis = null,
                    tags = emptyList(),
                    status = MangaStatus.Ongoing,
                    publisher = null,
                    rating = null,
                    communityRating = null,
                    sourceName = "MangaFire",
                    medium = medium,
                ),
            chapters =
                ChapterListState(
                    rows =
                        listOf(
                            row(5),
                            row(4, ChapterDownload(DownloadStatus.Downloading, 0.4f)),
                            row(3, ChapterDownload(DownloadStatus.Completed, 1f)),
                            row(2, ChapterDownload(DownloadStatus.Failed, null)),
                            row(1, ChapterDownload(DownloadStatus.Queued, null)),
                        ),
                    total = 5,
                    canSort = true,
                ),
            canDownload = true,
            downloadedCount = 1,
        )

    private object Host : InkstoneHost {
        @Composable
        override fun Image(
            ref: ImageRef?,
            blurred: Boolean,
            modifier: Modifier,
        ) {
            Box(modifier.background(Color(0xFF3A2A24)))
        }

        @Composable
        override fun BackHandler(
            enabled: Boolean,
            onBack: () -> Unit,
        ) {}

        @Composable
        override fun Reader(
            chapter: ChapterRef,
            onClose: () -> Unit,
            onSettings: (ReadingSettingsKind) -> Unit,
        ) {}

        override fun openUrl(url: String) {}
    }

    private fun ComposeUiTest.page(
        shown: SeriesUiState,
        sent: MutableList<SeriesEvent> = mutableListOf(),
        dark: Boolean = true,
    ) {
        setContent {
            CompositionLocalProvider(LocalInkstoneHost provides Host) {
                InkTheme(dark = dark) {
                    Box(Modifier.size(390.dp, 768.dp).background(Ink.colors.paper).testTag(PHONE)) {
                        SeriesBody(series, shown, { sent += it }, InkNavigator(), MetadataUiState(), {}, top = 0.dp)
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun `a swipe to the right downloads the chapter`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(state(), sent)
            onNodeWithText("Chapter 5").performTouchInput { swipeRight(startX = centerX - 100f, endX = right) }
            waitForIdle()
            assertTrue(SeriesEvent.DownloadChapters(listOf("c5")) in sent, "sent $sent")
        }

    @Test
    fun `a swipe on a downloaded chapter removes it`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(state(), sent)
            onNodeWithText("Chapter 3").performTouchInput { swipeRight(startX = centerX - 100f, endX = right) }
            waitForIdle()
            assertTrue(SeriesEvent.DeleteDownloads(listOf("c3")) in sent, "sent $sent")
        }

    @Test
    fun `a short swipe or one to the left downloads nothing`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(state(), sent)
            onNodeWithText("Chapter 5").performTouchInput { swipeRight(startX = centerX - 100f, endX = centerX - 40f) }
            onNodeWithText("Chapter 5").performTouchInput { swipeLeft() }
            waitForIdle()
            assertTrue(sent.none { it is SeriesEvent.DownloadChapters }, "sent $sent")
        }

    @Test
    fun `the rows show where each download stands and a failed one retries`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(state(), sent)
            onNodeWithContentDescription("Downloaded").assertIsDisplayed()
            assertEquals(2, onAllNodesWithContentDescription("Downloading").fetchSemanticsNodes().size)
            onNodeWithContentDescription("Download again").performClick()
            assertTrue(SeriesEvent.DownloadChapters(listOf("c2")) in sent)
        }

    @Test
    fun `the arrow over the list opens the choices`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(state(), sent)
            onNodeWithContentDescription("Download").performClick()
            waitForIdle()
            onNodeWithText("Remove 1").assertIsDisplayed()
            onNodeWithText("Unread").performClick()
            assertTrue(SeriesEvent.DownloadUnread in sent)
        }

    @Test
    fun `a video title has no book, no download arrow and no swipe`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(state(SourceMedium.Video), sent)
            assertEquals(0, onAllNodesWithContentDescription("Mark read").fetchSemanticsNodes().size)
            assertTrue(onAllNodesWithContentDescription("Mark watched").fetchSemanticsNodes().isNotEmpty())
            assertEquals(0, onAllNodesWithContentDescription("Download").fetchSemanticsNodes().size)
            assertEquals(0, onAllNodesWithContentDescription("Downloading").fetchSemanticsNodes().size)
            onNodeWithText("Chapter 5").performTouchInput { swipeRight(startX = centerX - 100f, endX = right) }
            waitForIdle()
            assertTrue(sent.none { it is SeriesEvent.DownloadChapters }, "sent $sent")
        }

    /** Pictures for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            runComposeUiTest {
                page(state(), dark = dark)
                onNodeWithContentDescription("Download").performClick()
                waitForIdle()
                val tone = if (dark) "dark" else "light"
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "downloads-$tone.png"))
            }
        }
        runComposeUiTest {
            page(state(SourceMedium.Video))
            ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "downloads-video.png"))
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
