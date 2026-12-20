package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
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
import moe.boundless.data.metadata.MetaPerson
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.metadata.CharacterGroup
import moe.boundless.feature.series.metadata.DetailRow
import moe.boundless.feature.series.metadata.InfoSections
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.ScoreTile
import moe.boundless.feature.series.metadata.TagChip
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** The About half of a title page, with and without what the public databases know. */
@OptIn(ExperimentalTestApi::class)
class SeriesAboutTest {
    private val series = SeriesRef("mangafire", "berserk")

    private val state =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header =
                SeriesHeader(
                    title = "Berserk",
                    cover = ImageRef("https://static.example/berserk.jpg"),
                    coverBlurred = false,
                    author = "Kentaro Miura",
                    synopsis =
                        "Guts, a former mercenary now known as the Black Swordsman, is out for revenge. After a tumultuous childhood, " +
                            "he finally finds someone he respects and believes he can trust, only to have everything fall apart when " +
                            "this person takes away everything important to Guts for the purpose of fulfilling his own desires. Now " +
                            "marked for death, Guts becomes condemned to a fate in which he is relentlessly pursued by demonic beings.",
                    tags = listOf("Action", "Adventure", "Drama", "Fantasy", "Horror", "Psychological", "Seinen", "Tragedy"),
                    status = MangaStatus.Ongoing,
                    publisher = "Hakusensha",
                    rating = null,
                    communityRating = 9.4,
                    sourceName = "MangaFire",
                    medium = SourceMedium.Comics,
                ),
            chapters = ChapterListState(total = 380, canSort = true),
        )

    private val found =
        MetadataUiState(
            sections =
                InfoSections(
                    scores =
                        listOf(
                            ScoreTile("AniList", "93", "/ 100", "120K votes"),
                            ScoreTile("MyAnimeList", "9.47", "/ 10", "350K votes"),
                            ScoreTile("MangaBaka", "9.2", "/ 10", null),
                        ),
                    ranks = listOf("#1 Highest Rated All Time", "Popularity rank #3"),
                    details =
                        listOf(
                            DetailRow("Format", "Manga"),
                            DetailRow("Started", "Aug 1989"),
                            DetailRow("Volumes", "42"),
                            DetailRow("Country", "Japan"),
                            DetailRow("Serialised in", "Young Animal"),
                        ),
                    altTitles = listOf("ベルセルク", "Berserk: The Prototype", "剑风传奇", "Берсерк", "Berserker"),
                    tags =
                        listOf(
                            "Dark Fantasy",
                            "Revenge",
                            "Demons",
                            "Gore",
                            "Swordplay",
                            "Medieval",
                            "Anti-Hero",
                            "Tragedy",
                            "Mercenaries",
                            "Survival",
                            "War",
                            "Betrayal",
                            "Body Horror",
                            "Male Protagonist",
                            "Ensemble Cast",
                            "Philosophy",
                            "Time Skip",
                        ).map { TagChip(it, spoiler = it == "Betrayal", genre = false) },
                    hasSpoilerTags = true,
                    credits = "Details from AniList and MyAnimeList",
                    pageUrl = "https://anilist.co/manga/30002",
                    provider = "AniList",
                    links = emptyList(),
                    characters =
                        listOf(
                            CharacterGroup(
                                "Characters",
                                listOf("Guts", "Griffith", "Casca", "Puck", "Schierke", "Serpico", "Farnese", "Isidro").map {
                                    MetaPerson(it, "Main", "https://static.example/$it.jpg")
                                },
                            ),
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
        about: MetadataUiState,
        dark: Boolean,
        height: Int = 768,
        width: Int = 390,
    ) {
        setContent {
            CompositionLocalProvider(LocalInkstoneHost provides Host) {
                InkTheme(dark = dark) {
                    Box(Modifier.size(width.dp, height.dp).background(Ink.colors.paper).testTag(PHONE)) {
                        SeriesBody(series, state, { _: SeriesEvent -> }, InkNavigator(), about, {}, top = 0.dp)
                    }
                }
            }
        }
        onNodeWithText("About").performClick()
        waitForIdle()
        mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun `the about tab opens on the synopsis`() =
        runComposeUiTest {
            page(found, dark = true)
            // The test window is 768 tall, so only the top of the half is on screen.
            onNodeWithText("Kentaro Miura").assertIsDisplayed()
            onNodeWithText("Read more").assertIsDisplayed()
        }

    /** Pictures for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            val tone = if (dark) "dark" else "light"
            for ((name, about) in listOf("about-found" to found, "about-source" to MetadataUiState())) {
                runComposeUiTest {
                    page(about, dark)
                    ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "$name-$tone.png"))
                }
            }
        }
        runComposeUiTest {
            page(found, dark = true, height = 768, width = 900)
            ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "about-wide-dark.png"))
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
