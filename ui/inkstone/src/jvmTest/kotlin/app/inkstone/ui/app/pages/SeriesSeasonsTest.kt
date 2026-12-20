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
import androidx.compose.ui.test.onAllNodesWithText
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
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.SeasonTab
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.metadata.MetadataUiState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** The season chips over a video title's episode list. */
@OptIn(ExperimentalTestApi::class)
class SeriesSeasonsTest {
    private val series = SeriesRef("mangafire", "berserk")

    private fun row(
        n: Int,
        season: String,
        resume: Boolean = false,
    ) = ChapterRow(
        id = "$season-$n",
        title = "Episode $n of $season",
        numberText = "$n",
        timeEpochMillis = null,
        scanlator = null,
        volume = null,
        isRead = false,
        lockedCountdown = null,
        isResume = resume,
        season = season,
    )

    private fun state(resumeInSecond: Boolean = false) =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header =
                SeriesHeader(
                    title = "Frieren",
                    cover = ImageRef("https://static.example/frieren.jpg"),
                    coverBlurred = false,
                    author = null,
                    synopsis = null,
                    tags = emptyList(),
                    status = MangaStatus.Ongoing,
                    publisher = null,
                    rating = null,
                    communityRating = null,
                    sourceName = "Anikoto",
                    medium = SourceMedium.Video,
                ),
            chapters =
                ChapterListState(
                    rows = listOf(row(1, "s1"), row(2, "s1"), row(1, "s2", resume = resumeInSecond), row(2, "s2"), row(1, "specials")),
                    total = 5,
                    canSort = true,
                    seasons =
                        listOf(
                            SeasonTab("s1", "Season 1", 2, 0),
                            SeasonTab("s2", "Season 2", 2, 0),
                            SeasonTab("specials", "Specials", 1, 0),
                        ),
                ),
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
    fun `the first season shows until another is picked`() =
        runComposeUiTest {
            page(state())
            onNodeWithText("Season 1 · 2").assertIsDisplayed()
            onNodeWithText("Episode 1 of s1").assertIsDisplayed()
            assertEquals(0, onAllNodesWithText("Episode 1 of s2").fetchSemanticsNodes().size)
            onNodeWithText("Season 2 · 2").performClick()
            waitForIdle()
            onNodeWithText("Episode 1 of s2").assertIsDisplayed()
            assertEquals(0, onAllNodesWithText("Episode 1 of s1").fetchSemanticsNodes().size)
        }

    @Test
    fun `it opens on the season being watched`() =
        runComposeUiTest {
            page(state(resumeInSecond = true))
            onNodeWithText("Episode 2 of s2").assertIsDisplayed()
            assertEquals(0, onAllNodesWithText("Episode 1 of s1").fetchSemanticsNodes().size)
        }

    /** Pictures for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            runComposeUiTest {
                page(state(), dark = dark)
                val tone = if (dark) "dark" else "light"
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "seasons-$tone.png"))
            }
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
