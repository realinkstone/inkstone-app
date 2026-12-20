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
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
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
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPerson
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesPhoto
import moe.boundless.feature.series.SeriesRelated
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.metadata.MetadataUiState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** A title page whose source sends a trailer, cast, photos and related titles. */
@OptIn(ExperimentalTestApi::class)
class SeriesExtrasTest {
    private val series = SeriesRef("arydrama", "rutba")

    private fun picture(name: String) = ImageRef("https://static.example/$name.jpg")

    private fun header(blurred: Boolean = false) =
        SeriesHeader(
            title = "Rutba",
            cover = picture("cover"),
            coverBlurred = blurred,
            author = null,
            synopsis = "A family drama about pride, money and the price of standing.",
            tags = listOf("Drama", "Family", "Romance"),
            status = MangaStatus.Ongoing,
            publisher = null,
            rating = null,
            communityRating = null,
            sourceName = "ARY Plus",
            medium = SourceMedium.Video,
            banner = picture("banner"),
            year = "2025",
            cast =
                listOf(
                    SeriesPerson("Ayeza Khan", picture("ayeza"), "Rutba", feed = "cast:ayeza"),
                    SeriesPerson("Ahsan Khan", picture("ahsan"), null, feed = null),
                    SeriesPerson("Saba Faisal", null, "Mother", feed = "cast:saba"),
                ),
            photos =
                listOf(
                    SeriesPhoto(picture("still-1"), poster = false),
                    SeriesPhoto(picture("still-2"), poster = false),
                    SeriesPhoto(picture("poster-1"), poster = true),
                ),
            related =
                listOf(
                    SeriesRelated("habs", "Habs", picture("habs"), "2022"),
                    SeriesRelated("fraud", "Fraud", picture("fraud"), null),
                ),
            trailer = "https://cdn.example/rutba/trailer.m3u8",
        )

    private fun state(blurred: Boolean = false) =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header = header(blurred),
            chapters = ChapterListState(total = 24, canSort = true),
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

        override fun openUrl(url: String) {
            opened += url
        }

        val opened = mutableListOf<String>()
    }

    private fun ComposeUiTest.page(
        nav: InkNavigator = InkNavigator(),
        shown: SeriesUiState = state(),
        dark: Boolean = true,
        height: Int = 768,
    ) {
        setContent {
            CompositionLocalProvider(LocalInkstoneHost provides Host) {
                InkTheme(dark = dark) {
                    Box(Modifier.size(390.dp, height.dp).background(Ink.colors.paper).testTag(PHONE)) {
                        SeriesBody(series, shown, { _: SeriesEvent -> }, nav, MetadataUiState(), {}, top = 0.dp)
                    }
                }
            }
        }
        onNodeWithText("About").performClick()
        waitForIdle()
        mainClock.advanceTimeBy(1_000)
    }

    // The page is one lazy list, the outermost scroller; the rows inside it scroll too, so take the first.
    private fun ComposeUiTest.show(text: String) {
        onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
        waitForIdle()
    }

    @Test
    fun `the extras each get their part of the about tab`() =
        runComposeUiTest {
            page()
            onNodeWithText("2025").assertIsDisplayed()
            show("Watch the trailer")
            onNodeWithText("Watch the trailer").assertIsDisplayed()
            show("Ayeza Khan")
            onNodeWithText("Ayeza Khan").assertIsDisplayed()
            onNodeWithText("Mother").assertIsDisplayed()
            show("PHOTOS")
            onNodeWithText("PHOTOS").assertIsDisplayed()
            show("Habs")
            onNodeWithText("MORE LIKE THIS").assertIsDisplayed()
            onNodeWithText("Habs").assertIsDisplayed()
        }

    @Test
    fun `a cast member the source gave a feed for opens their titles`() =
        runComposeUiTest {
            val nav = InkNavigator()
            page(nav)
            show("Ayeza Khan")
            onNodeWithText("Ayeza Khan").performClick()
            assertEquals(InkPage.Source("arydrama", person = "cast:ayeza" to "Ayeza Khan"), nav.top)
        }

    @Test
    fun `a cast member without a feed opens nothing`() =
        runComposeUiTest {
            val nav = InkNavigator()
            page(nav)
            show("Ahsan Khan")
            onNodeWithText("Ahsan Khan").performClick()
            assertEquals(null, nav.top)
        }

    @Test
    fun `a related title opens its page on the same source`() =
        runComposeUiTest {
            val nav = InkNavigator()
            page(nav)
            show("Habs")
            onNodeWithText("Habs").performClick()
            assertEquals(InkPage.Series(SeriesRef("arydrama", "habs")), nav.top)
        }

    @Test
    fun `where video does not play the trailer opens outside the app`() =
        runComposeUiTest {
            Host.opened.clear()
            page()
            show("Watch the trailer")
            onNodeWithText("Watch the trailer").performClick()
            waitForIdle()
            assertEquals(listOf("https://cdn.example/rutba/trailer.m3u8"), Host.opened)
        }

    /** Pictures for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            val tone = if (dark) "dark" else "light"
            runComposeUiTest {
                page(dark = dark)
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "extras-top-$tone.png"))
                show("Habs")
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, "extras-$tone.png"))
            }
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
