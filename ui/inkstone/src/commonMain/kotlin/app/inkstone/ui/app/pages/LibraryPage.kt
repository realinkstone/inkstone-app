package app.inkstone.ui.app.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.CoverCard
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.InkTab
import app.inkstone.ui.app.LocalWide
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkSpace
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.library.LibraryViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun LibraryPage(nav: InkNavigator) {
    val vm = koinViewModel<LibraryViewModel>()
    val state by vm.state.collectAsState()
    DisposableEffect(vm) {
        vm.onEvent(LibraryEvent.ScreenStarted)
        onDispose { vm.onEvent(LibraryEvent.ScreenStopped) }
    }
    NavEffect(state.navRequest, { vm.onEvent(LibraryEvent.NavHandled(it)) }) { d ->
        when (d) {
            is LibraryDestination.OpenSeries -> nav.push(InkPage.Series(d.series))
            is LibraryDestination.OpenChapter -> nav.push(InkPage.Reader(d.chapter))
            else -> Unit
        }
    }
    Box(Modifier.fillMaxSize()) {
        LibraryBody(state, vm::onEvent, nav)
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { vm.onEvent(LibraryEvent.MessageShown(it)) }
        ChapterQuestion(
            state.chapterChoices,
            { vm.onEvent(LibraryEvent.ChooseChapter(it)) },
            { vm.onEvent(LibraryEvent.DismissChapterChoices) },
        )
    }
}

@Composable
private fun LibraryBody(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    nav: InkNavigator,
) {
    val grid = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last =
                grid.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            last >= grid.layoutInfo.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearEnd, state.cards.size) { if (nearEnd && state.paging.hasMore) onEvent(LibraryEvent.LoadMore) }

    LazyVerticalGrid(
        // Three across on a phone, more as the window widens.
        columns = GridCells.Adaptive(104.dp),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = InkSpace.Gutter, end = InkSpace.Gutter, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            val count = state.totalTitles
            InkPageHead(
                kicker = if (count == 1) "1 title" else "$count titles",
                lead = "Your",
                seal = "library.",
                modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                // The grid already keeps the gutter.
                gutter = 0.dp,
            ) {
                // On a phone these are not on the tab bar, so the Library opens them. The sidebar has them on a wide screen.
                if (!LocalWide.current) {
                    InkIconButton(InkIcons.Updates, "Updates", { nav.select(InkTab.Updates) })
                    InkIconButton(InkIcons.Upcoming, "Upcoming", { nav.select(InkTab.Upcoming) })
                    InkIconButton(InkIcons.History, "History", { nav.push(InkPage.History) })
                }
                InkIconButton(InkIcons.Refresh, "Check for new chapters", { onEvent(LibraryEvent.CheckForUpdates) })
            }
        }
        if (state.continueReading.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                androidx.compose.foundation.layout.Column {
                    InkKicker("Continue")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.continueReading, key = { it.key }) { card ->
                            CoverCard(
                                title = card.title,
                                cover = card.cover,
                                blurred = card.coverBlurred,
                                onClick = { onEvent(LibraryEvent.Resume(card.key)) },
                                series = card.series,
                                modifier = Modifier.width(104.dp),
                                badge = card.newChapters.takeIf { it > 0 }?.toString(),
                                progress = card.progressPermille?.let { it / 1000f },
                            )
                        }
                    }
                }
            }
        }
        if (state.continueReading.isNotEmpty() && state.tabs.size <= 1 && state.cards.isNotEmpty()) {
            // With Continue above it, the shelf needs a name of its own.
            item(span = { GridItemSpan(maxLineSpan) }) { InkKicker("On the shelf", Modifier.padding(top = 8.dp)) }
        }
        if (state.tabs.size > 1) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val names = state.tabs.map { it.name ?: "All" }
                val selected = state.tabs.indexOfFirst { it.id == state.selectedTabId }.coerceAtLeast(0)
                InkPillTabs(names, selected, { onEvent(LibraryEvent.SelectTab(state.tabs[it].id)) }, contentPadding = PaddingValues())
            }
        }
        if (state.phase == LibraryPhase.Loading && state.cards.isEmpty()) {
            // The shape of the shelf while it is read.
            items(9, key = { "wait-$it" }) { CoverSkeleton(rememberShimmer()) }
        }
        if (state.phase != LibraryPhase.Loading && state.cards.isEmpty() && state.error == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (state.totalTitles == 0) {
                    InkEmpty(
                        title = "An empty shelf",
                        body = "Find something in Discover, then add it here to keep your place.",
                        action = "Discover",
                        onAction = { nav.select(InkTab.Discover) },
                        modifier = Modifier.padding(top = 48.dp),
                    )
                } else {
                    InkEmpty("Nothing here", "No title on this shelf matches.", Modifier.padding(top = 48.dp))
                }
            }
        }
        items(state.cards, key = { it.key }) { card ->
            CoverCard(
                title = card.title,
                cover = card.cover,
                blurred = card.coverBlurred,
                onClick = { onEvent(LibraryEvent.OpenTitle(card.key)) },
                series = card.series,
                caption = card.sourceLabel,
                badge = card.newChapters.takeIf { it > 0 }?.toString(),
                progress = card.progressPermille?.let { it / 1000f },
                rating = card.rating,
                status = card.status,
            )
        }
        if (state.error != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (state.cards.isEmpty()) {
                    InkEmpty(
                        title = "The shelf did not open",
                        body =
                            state.error
                                ?.message
                                .orEmpty()
                                .ifBlank { "Something went wrong while reading your library." },
                        action = "Try again",
                        onAction = { onEvent(LibraryEvent.Retry) },
                        modifier = Modifier.padding(top = 48.dp),
                    )
                } else {
                    InkButton("Try again", { onEvent(LibraryEvent.Retry) }, kind = InkButtonKind.Ghost, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
