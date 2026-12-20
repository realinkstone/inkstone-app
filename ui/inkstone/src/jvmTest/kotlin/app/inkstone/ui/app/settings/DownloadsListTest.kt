package app.inkstone.ui.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkstoneHost
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkTheme
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.data.downloads.DownloadedTitle
import moe.boundless.feature.downloads.screen.DownloadsEvent
import moe.boundless.feature.downloads.screen.DownloadsPending
import moe.boundless.feature.downloads.screen.QueueRow
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** The lists on the Downloads page: chapters in progress and titles already saved. */
@OptIn(ExperimentalTestApi::class)
class DownloadsListTest {
    private val berserk = SeriesRef("mangafire", "berserk")

    private fun queued(
        key: String,
        status: DownloadStatus,
        progress: Float? = null,
        error: String? = null,
    ) = QueueRow(
        key = key,
        chapter = ChapterRef(berserk, key),
        title = "Berserk",
        chapterLabel = "Chapter $key",
        coverUrl = "https://static.example/berserk.jpg",
        status = status,
        progress = progress,
        downloadedPages = 0,
        pageCount = null,
        wait = null,
        error = error,
    )

    private val saved =
        DownloadedTitle(
            series = SeriesRef("mangafire", "vagabond"),
            title = "Vagabond",
            coverUrl = "https://static.example/vagabond.jpg",
            chapters = 12,
            bytes = 84L shl 20,
            lastAtEpochMillis = 0L,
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

    private class Taps {
        val log = mutableListOf<String>()
    }

    private fun ComposeUiTest.lists(
        taps: Taps = Taps(),
        dark: Boolean = true,
    ) {
        setContent {
            CompositionLocalProvider(LocalInkstoneHost provides Host) {
                InkTheme(dark = dark) {
                    Column(Modifier.size(390.dp, 520.dp).background(Ink.colors.paper).testTag(PHONE)) {
                        PendingCard(DownloadsPending.DeleteTitle(saved.series, "Vagabond", 12)) { taps.log += "pending $it" }
                        QueueLine(queued("41", DownloadStatus.Downloading, 0.42f), { taps.log += "open" }, { taps.log += "cancel 41" }, {})
                        QueueLine(queued("42", DownloadStatus.Queued), {}, { taps.log += "cancel 42" }, {})
                        QueueLine(queued("40", DownloadStatus.Failed, error = "HTTP 503"), {}, {}, { taps.log += "retry 40" })
                        DownloadedLine(saved, { taps.log += "open vagabond" }, { taps.log += "delete vagabond" })
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun `each chapter says where it stands`() =
        runComposeUiTest {
            lists()
            onNodeWithText("Chapter 41 · 42%").assertIsDisplayed()
            onNodeWithText("Chapter 42 · Waiting").assertIsDisplayed()
            onNodeWithText("Chapter 40 · Failed: HTTP 503").assertIsDisplayed()
            onNodeWithText("12 chapters · 84 MB").assertIsDisplayed()
        }

    @Test
    fun `the buttons cancel, retry, open and delete`() =
        runComposeUiTest {
            val taps = Taps()
            lists(taps)
            onNodeWithContentDescription("Cancel Chapter 42").performClick()
            onNodeWithContentDescription("Retry Chapter 40").performClick()
            onNodeWithText("Vagabond").performClick()
            onNodeWithContentDescription("Delete downloads of Vagabond").performClick()
            onNodeWithText("Yes").performClick()
            assertEquals(
                listOf("cancel 42", "retry 40", "open vagabond", "delete vagabond", "pending ${DownloadsEvent.ConfirmPending}"),
                taps.log,
            )
        }

    /** Pictures for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            runComposeUiTest {
                lists(dark = dark)
                val tone = if (dark) "dark" else "light"
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "downloads-page-$tone.png"))
            }
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
