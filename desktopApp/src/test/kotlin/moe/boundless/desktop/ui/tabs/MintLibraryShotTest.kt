package moe.boundless.desktop.ui.tabs

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ChapterChoice
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryDetails
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryHealth
import moe.boundless.feature.library.LibraryLook
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryPaging
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.feature.library.LibrarySourcePill
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.library.MissingSource
import moe.boundless.ui.app.library.LibraryTags
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shared Mint Library screen drawn from fixtures at phone size and on a wide window, into `build/ui-shots`, for a person to look at. */
@OptIn(ExperimentalTestApi::class)
class MintLibraryShotTest {
    private val phone = Size(402f, 760f)

    private fun ComposeUiTest.show(
        state: LibraryUiState,
        name: String,
        act: ComposeUiTest.() -> Unit = {},
    ) {
        setContent { LibraryUnderTest(state) }
        waitForIdle()
        act()
        waitForIdle()
        shot(name)
    }

    @Test
    fun `the grid`() = runSkikoComposeUiTest(phone) { show(MintLibraryFixtures.ready(), "mint-library-grid") }

    @Test
    fun `the grid with compact heads`() =
        runSkikoComposeUiTest(phone) {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), compact = true) }
            waitForIdle()
            assertEquals(0, onAllNodesWithTag(LibraryTags.HEADER).fetchSemanticsNodes().size)
            shot("mint-library-grid-compact-head")
        }

    @Test
    fun `the grid with every mark on a cover`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(MintLibraryFixtures.busyLook()), "mint-library-grid-busy")
        }

    @Test
    fun `the grid with rings`() =
        runSkikoComposeUiTest(phone) {
            val look = MintLibraryFixtures.busyLook(LibraryLook(progressStyle = CardProgressStyle.CircularBadge))
            show(MintLibraryFixtures.ready(look), "mint-library-grid-rings")
        }

    @Test
    fun `the compact grid`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(LibraryLook(displayMode = LibraryDisplayMode.CompactGrid)), "mint-library-compact")
        }

    @Test
    fun `the list`() =
        runSkikoComposeUiTest(phone) {
            show(
                MintLibraryFixtures.ready(
                    LibraryLook(displayMode = LibraryDisplayMode.List, progressReadout = LibraryProgressReadout.PercentRead),
                ),
                "mint-library-list",
            )
        }

    @Test
    fun `the detailed list`() =
        runSkikoComposeUiTest(phone) {
            val look = MintLibraryFixtures.busyLook(LibraryLook(displayMode = LibraryDisplayMode.DetailedList))
            show(MintLibraryFixtures.ready(look), "mint-library-detailed")
        }

    @Test
    fun `the covers rail`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(LibraryLook(continueRailStyle = ContinueRailStyle.Covers)), "mint-library-rail-covers")
        }

    @Test
    fun `the compact rail`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(LibraryLook(continueRailStyle = ContinueRailStyle.Compact)), "mint-library-rail-compact")
        }

    @Test
    fun `narrowed by a chip and a source`() =
        runSkikoComposeUiTest(phone) {
            val state =
                MintLibraryFixtures.ready().copy(
                    narrowing =
                        LibraryNarrowing(
                            progress = LibraryProgressFilter.Started,
                            sourceIds = setOf("src"),
                            statuses = setOf(MangaStatus.Ongoing),
                        ),
                    paging = LibraryPaging(hasMore = true),
                )
            show(state, "mint-library-narrowed")
        }

    @Test
    fun `selection mode`() =
        runSkikoComposeUiTest(phone) {
            val picked = LibrarySelection(active = true, keys = setOf("src:1", "src:3"))
            show(MintLibraryFixtures.ready(selection = picked), "mint-library-selection")
        }

    @Test
    fun `selection more`() =
        runSkikoComposeUiTest(phone) {
            val picked = LibrarySelection(active = true, keys = setOf("src:1"))
            show(MintLibraryFixtures.ready(selection = picked), "mint-library-selection-more") {
                onNodeWithTag(LibraryTags.SELECTION_MORE).performClick()
            }
        }

    @Test
    fun `remove asks first`() =
        runSkikoComposeUiTest(phone) {
            val picked = LibrarySelection(active = true, keys = setOf("src:1", "src:2", "src:3"))
            show(MintLibraryFixtures.ready(selection = picked), "mint-library-remove") {
                onNodeWithTag(LibraryTags.SELECTION_REMOVE).performClick()
            }
        }

    @Test
    fun `search is open`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(), "mint-library-search") {
                onNodeWithTag(LibraryTags.SEARCH_TOGGLE).performClick()
                waitForIdle()
                onNodeWithTag(LibraryTags.SEARCH).performTextInput("frie")
            }
        }

    @Test
    fun `sort and display sheet`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(), "mint-library-sort") { onNodeWithTag(LibraryTags.SORT_BUTTON).performClick() }
        }

    @Test
    fun `filters sheet`() =
        runSkikoComposeUiTest(phone) {
            val state =
                MintLibraryFixtures.ready().copy(
                    sourcePills = listOf(LibrarySourcePill("a", "Anime Kai", 71), LibrarySourcePill("b", "Anime Hub", 57)),
                    narrowing = LibraryNarrowing(sourceIds = setOf("a"), statuses = setOf(MangaStatus.Ongoing)),
                )
            show(state, "mint-library-filters") { onNodeWithTag(LibraryTags.FILTER_BUTTON).performClick() }
        }

    @Test
    fun `more sheet`() =
        runSkikoComposeUiTest(phone) {
            show(MintLibraryFixtures.ready(), "mint-library-more") { onNodeWithTag(LibraryTags.MORE_BUTTON).performClick() }
        }

    @Test
    fun `which chapter`() =
        runSkikoComposeUiTest(phone) {
            val choices =
                ChapterChoices(
                    seriesTitle = "The Tower Beyond",
                    savedLabel = "EP 7",
                    ambiguous = true,
                    choices = List(6) { ChapterChoice("c$it", "Chapter ${it + 5}") },
                    highlightChapterId = "c2",
                )
            show(MintLibraryFixtures.ready().copy(chapterChoices = choices), "mint-library-which-chapter")
        }

    @Test
    fun `edit details`() =
        runSkikoComposeUiTest(phone) {
            val details =
                TitleDetails("Re:Zero kara Hajimeru Isekai Seikatsu Ex", "Re:Zero Ex", ContentRating.Mature, listOf(ContentRating.Mature))
            show(MintLibraryFixtures.ready().copy(details = LibraryDetails(SeriesRef("src", "2"), details)), "mint-library-details")
        }

    @Test
    fun `nothing saved yet`() =
        runSkikoComposeUiTest(phone) {
            show(
                LibraryUiState(phase = LibraryPhase.Ready, emptyReason = LibraryEmptyReason.NoTitles),
                "mint-library-empty",
            )
        }

    @Test
    fun `nothing matches a search`() =
        runSkikoComposeUiTest(phone) {
            val state =
                LibraryUiState(
                    phase = LibraryPhase.Ready,
                    tabs = MintLibraryFixtures.tabs(),
                    emptyReason = LibraryEmptyReason.NoMatches,
                    narrowing = LibraryNarrowing(search = "frieren"),
                )
            show(state, "mint-library-no-matches")
        }

    @Test
    fun `loading`() = runSkikoComposeUiTest(phone) { show(LibraryUiState(), "mint-library-loading") }

    @Test
    fun `the first page failed`() =
        runSkikoComposeUiTest(phone) {
            show(
                LibraryUiState(
                    phase = LibraryPhase.Failed,
                    error = ScreenError("Could not reach the library database.", ErrorKind.Storage),
                ),
                "mint-library-failed",
            )
        }

    @Test
    fun `a later page failed`() =
        runSkikoComposeUiTest(phone) {
            val state =
                MintLibraryFixtures.ready().copy(
                    paging = LibraryPaging(hasMore = true, error = ScreenError("Network is down.", ErrorKind.Network)),
                )
            show(state, "mint-library-footer-failed") { onNodeWithTag(LibraryTags.GRID).performScrollToIndex(15) }
        }

    @Test
    fun `a bulk action runs with a missing source nudge and a notice`() =
        runSkikoComposeUiTest(phone) {
            val state =
                MintLibraryFixtures.ready().copy(
                    bulk = LibraryBulkProgress(LibraryBulkAction.MarkRead, 3, 8),
                    health = LibraryHealth(7, listOf(MissingSource("x", "Old Source", 7)), "k"),
                    message = UserMessage(1, "Marked 3 titles as read"),
                )
            show(state, "mint-library-bulk")
        }

    @Test
    fun `the grid on a wide window`() = runComposeUiTest { show(MintLibraryFixtures.ready(), "mint-library-wide") }

    @Test
    fun `the sort sheet on a wide window`() =
        runComposeUiTest {
            show(MintLibraryFixtures.ready(), "mint-library-wide-sort") { onNodeWithTag(LibraryTags.SORT_BUTTON).performClick() }
        }

    @Test
    fun `the list on a wide window`() =
        runComposeUiTest {
            show(MintLibraryFixtures.ready(LibraryLook(displayMode = LibraryDisplayMode.DetailedList)), "mint-library-wide-list")
        }
}
