package moe.boundless.desktop.ui.wide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.seriespage.MintSeriesShotTest
import moe.boundless.desktop.ui.shot
import moe.boundless.desktop.ui.tabs.FakeCovers
import moe.boundless.desktop.ui.tabs.MintUpdatesFixtures
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.FeedChip
import moe.boundless.feature.browse.FeedSection
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.HistorySourcePill
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.RecencyBucket
import moe.boundless.ui.app.browse.SourceBrowseActions
import moe.boundless.ui.app.browse.SourceBrowseScreen
import moe.boundless.ui.app.history.HistoryScreen
import moe.boundless.ui.app.more.MoreLink
import moe.boundless.ui.app.more.MoreScreen
import moe.boundless.ui.app.series.SeriesHostActions
import moe.boundless.ui.app.series.SeriesScreen
import moe.boundless.ui.app.stats.LocalCoverImage
import moe.boundless.ui.app.updates.UpdatesScreen
import kotlin.test.Test

/** Pages of the desktop app in a wide window (the window minus the 220dp sidebar), into `build/ui-shots/wide-*`. */
@OptIn(ExperimentalTestApi::class)
class WidePagesShotTest {
    private val widths = listOf(1280, 1440, 1920)

    private fun page(
        name: String,
        height: Int = 900,
        content: @Composable () -> Unit,
    ) {
        for (width in widths) {
            runSkikoComposeUiTest(Size((width - 220).toFloat(), height.toFloat())) {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        MintHost {
                            FakeCovers {
                                CompositionLocalProvider(
                                    LocalCoverImage provides { ref, m ->
                                        val tone = Color(0xFF2C4C8F).copy(alpha = 1f)
                                        Box(m.background(Brush.verticalGradient(listOf(Color(0xFF9DB8E8), tone, Color(0xFF101A3A)))))
                                    },
                                ) { Box(Modifier.size((width - 220).dp, height.dp)) { content() } }
                            }
                        }
                    }
                }
                waitForIdle()
                shot("wide-$name-$width")
            }
        }
    }

    private fun row(
        n: Int,
        title: String,
        chapter: String,
        permille: Int,
        others: Int = 0,
    ) = HistoryRow(
        key = "k$n",
        series = SeriesRef("src", "m$n"),
        title = title,
        sourceLabel = "Asura Scans",
        cover = ImageRef(url = "x$n"),
        chapterId = "c$n",
        chapterLabel = chapter,
        timestampEpochMillis = 0L,
        progressPermille = permille,
        isNovel = false,
        inLibrary = n % 3 != 0,
        otherChapterCount = others,
    )

    @Test
    fun `history`() {
        val titles =
            listOf(
                "The Tower Beyond",
                "Solo Max Level Newbie",
                "Return of the Mount Hua Sect",
                "Omniscient Reader",
                "The Mermaid's Tale",
                "Kaiju No. 8",
                "Blue Period",
                "Frieren",
            )
        val state =
            HistoryUiState(
                phase = HistoryPhase.Ready,
                titleCount = 42,
                sections =
                    listOf(
                        HistorySection(
                            RecencyBucket.Today,
                            (0 until 5).map {
                                row(
                                    it,
                                    titles[it],
                                    "Chapter ${100 + it}",
                                    100 + it * 150,
                                    others =
                                        it % 3,
                                )
                            },
                        ),
                        HistorySection(
                            RecencyBucket.Yesterday,
                            (5 until 8).map { row(it, titles[it], "Chapter ${20 + it}", 300 + it * 50) },
                        ),
                    ),
                facetCounts = HistoryFacetCounts(inLibrary = 30, notInLibrary = 12, downloaded = 4, comics = 38, novels = 4),
                sourcePills = listOf(HistorySourcePill("a", "Asura Scans", 20), HistorySourcePill("b", "MangaDex", 22)),
            )
        page("history") { HistoryScreen(state, {}, null, contentPadding = PaddingValues(top = 8.dp), animate = false) }
    }

    @Test
    fun `updates`() {
        page("updates") { UpdatesScreen(MintUpdatesFixtures.feed(), {}, null, contentPadding = PaddingValues(top = 8.dp), animate = false) }
    }

    @Test
    fun `more`() {
        val all = MoreLink.entries.toSet() - MoreLink.Moderation
        page("more", height = 1000) {
            MoreScreen(all, {
            }, "4.0.1 (191)", onSearch = {
            }, notes = mapOf(MoreLink.CheckForUpdates to "4.0.2"), contentPadding = PaddingValues(top = 8.dp), animate = false)
        }
    }

    @Test
    fun `series`() {
        val fixtures = MintSeriesShotTest()
        page("series") {
            SeriesScreen(
                fixtures.state,
                {
                },
                {},
                SeriesHostActions(
                    onOpenComments = {},
                ),
                { "2D AGO" },
                extras = fixtures.extras,
                contentPadding = PaddingValues(top = 8.dp),
            )
        }
    }

    @Test
    fun `browse`() {
        fun card(n: Int) =
            TitleCard(
                "m$n",
                "Title number $n",
                ImageRef("c$n"),
                false,
                12 + n,
                MangaStatus.Ongoing,
                ContentRating.Unknown,
                score = 8.1,
                genres = listOf("Action", "Fantasy"),
                blurb = "A hero returns to a world that forgot him.",
            )

        fun feed(
            id: String,
            module: RailModule,
        ) = FeedSection(FeedChip(id, "Feed $id", false), SectionPhase.Ready((1..24).map(::card)), module)
        val source = BrowseSourceItem("src", "Asura Scans", "en", SourceMedium.Comics, SourceContentRating.Safe, null, false, false)
        val state =
            SourceBrowseUiState(
                availability = BrowseAvailability.Ready,
                source = source,
                feeds = listOf(FeedChip("a", "Popular", false), FeedChip("b", "Latest", false)),
                layout = BrowseLayout.Sectioned,
                sections =
                    listOf(
                        feed("a", RailModule.Spotlight),
                        feed("b", RailModule.Ledger),
                        feed("c", RailModule.Plates),
                        feed("d", RailModule.Sheet),
                    ),
            )
        page("browse", height = 1100) {
            SourceBrowseScreen(state, {}, {}, SourceBrowseActions(), contentPadding = PaddingValues(top = 8.dp), animate = false)
        }
    }
}
