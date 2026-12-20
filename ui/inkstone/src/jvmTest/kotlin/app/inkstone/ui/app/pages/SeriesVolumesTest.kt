package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.series.ChapterFilters
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.VolumesState
import moe.boundless.feature.series.metadata.MetadataUiState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** The title page of a source that lists volumes and chapters in several languages. */
@OptIn(ExperimentalTestApi::class)
class SeriesVolumesTest {
    private val series = SeriesRef("mangafire", "ojwr4-cheat-mode-farming")
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()

    private fun chapter(
        n: Int,
        language: String,
    ) = ChapterRow(
        id = "$language-$n",
        title = "Chapter $n",
        numberText = "$n",
        timeEpochMillis = now - n * 3 * day,
        scanlator = null,
        volume = null,
        isRead = n == 1,
        lockedCountdown = null,
        isResume = n == 2 && language == "en",
        language = language,
    )

    private fun volume(n: Int) =
        ChapterRow(
            id = "v$n",
            title = "Volume $n",
            numberText = "$n",
            timeEpochMillis = null,
            scanlator = "${n + 5} chapters",
            volume = null,
            isRead = n == 1,
            lockedCountdown = null,
            isResume = false,
            progressFraction = if (n == 2) 0.4 else 0.0,
            thumbnail = if (n == 7) null else "https://static.example/v$n.jpg",
        )

    private val state =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header =
                SeriesHeader(
                    title = "Cheat Mode Farming in Another World",
                    cover = ImageRef("https://static.example/cover.jpg"),
                    coverBlurred = false,
                    author = "Someone",
                    synopsis = "A farmer gets a cheat.",
                    tags = listOf("Fantasy", "Isekai"),
                    status = MangaStatus.Ongoing,
                    publisher = null,
                    rating = null,
                    communityRating = null,
                    sourceName = "MangaFire",
                    medium = SourceMedium.Comics,
                ),
            chapters =
                ChapterListState(
                    rows = (1..6).flatMap { listOf(chapter(it, "en"), chapter(it, "fr")) } + chapter(1, "pt-br"),
                    total = 13,
                    languages = listOf("en", "fr", "pt-br"),
                    canSort = true,
                ),
            volumes = VolumesState(isShowing = false, rows = (1..7).map(::volume), total = 7),
            filters = ChapterFilters(sort = ChapterSort.OldestFirst),
        )

    /** Pictures as soft gradients, so a shot shows where each one sits. */
    private object Host : InkstoneHost {
        @Composable
        override fun Image(
            ref: ImageRef?,
            blurred: Boolean,
            modifier: Modifier,
        ) {
            val hue = (ref?.url?.hashCode() ?: 0).let { Color(0xFF000000 or (it.toLong() and 0x7F7F7F)) }
            Box(modifier.background(Brush.verticalGradient(listOf(hue, Color(0xFF2A1A14)))))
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
        sent: MutableList<SeriesEvent>,
        dark: Boolean = true,
        start: SeriesUiState = state,
    ): (SeriesUiState) -> Unit {
        var shown by mutableStateOf(start)
        setContent {
            CompositionLocalProvider(LocalInkstoneHost provides Host) {
                InkTheme(dark = dark) {
                    // The app shell paints the page; here the frame does.
                    Box(Modifier.size(390.dp, 1100.dp).background(Ink.colors.paper).testTag(PHONE)) {
                        SeriesBody(series, shown, { sent += it }, InkNavigator(), MetadataUiState(), {}, top = 0.dp)
                    }
                }
            }
        }
        return { shown = it }
    }

    @Test
    fun `the volumes tab asks for the volumes and a cover opens its volume`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(sent)
            onNodeWithText("Volumes").performClick()
            waitForIdle()
            assertTrue(SeriesEvent.SetShowVolumes(true) in sent, "the tab did not ask for the volumes: $sent")
            onNodeWithContentDescription("Volume 3").assertIsDisplayed().performClick()
            assertTrue(SeriesEvent.OpenVolume("v3") in sent, "the cover did not open its volume: $sent")
            onNodeWithText("Oldest first").performClick()
            assertTrue(SeriesEvent.SetSort(ChapterSort.NewestFirst) in sent)
        }

    @Test
    fun `a language chip picks that language and the rows name theirs`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(sent)
            onNodeWithText("French").performClick()
            assertTrue(SeriesEvent.SelectLanguage("fr") in sent, "$sent")
            // Mixed languages name each row's own.
            assertTrue(onAllNodesWithText("English", substring = true).fetchSemanticsNodes().size > 1)
        }

    @Test
    fun `a language with no chapters offers to show them all`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            page(
                sent,
                start =
                    state.copy(
                        chapters = state.chapters.copy(rows = emptyList()),
                        filters = state.filters.copy(language = "pt-br"),
                    ),
            )
            onNodeWithText("None in Portuguese (Brazil).").assertIsDisplayed()
            onNodeWithText("Show all").performClick()
            assertTrue(SeriesEvent.SelectLanguage(null) in sent, "$sent")
        }

    /** Pictures for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            val tone = if (dark) "dark" else "light"
            runComposeUiTest {
                page(mutableListOf(), dark)
                waitForIdle()
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "chapters-$tone.png"))
                onNodeWithText("Volumes").performClick()
                waitForIdle()
                mainClock.advanceTimeBy(1_000)
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "volumes-$tone.png"))
            }
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
