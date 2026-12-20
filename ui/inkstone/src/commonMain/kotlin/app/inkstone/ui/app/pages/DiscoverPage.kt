package app.inkstone.ui.app.pages

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.CoverCard
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.InkTab
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkCard
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkHeadline
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkLoading
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkSearchField
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkPressScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowseHomeDestination
import moe.boundless.feature.browse.BrowseHomeEvent
import moe.boundless.feature.browse.BrowseHomeViewModel
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.SourceBrowseDestination
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.SourceBrowseViewModel
import moe.boundless.feature.browse.TagStatus
import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private fun LazyGridScope.full(content: @Composable () -> Unit) {
    item(span = { GridItemSpan(maxLineSpan) }) { content() }
}

/** A kind of source the switcher can narrow to. */
internal enum class Kind(
    val label: String,
) {
    All("All"),
    Comics("Comics"),
    Novels("Novels"),
    Video("Video"),
    ;

    fun fits(medium: SourceMedium): Boolean =
        when (this) {
            All -> true
            Comics -> medium == SourceMedium.Comics || medium == SourceMedium.Both
            Novels -> medium == SourceMedium.Novel || medium == SourceMedium.Both
            Video -> medium == SourceMedium.Video
        }

    companion object {
        /**
         * The kinds worth a chip for sources of these [media]: those some source has, and only when one of them leaves some source
         * out. Sources all of one kind (all video, all comics, or all comics and novels at once) get no chips at all.
         */
        fun shownFor(media: List<SourceMedium>): List<Kind> {
            val held = entries.filter { k -> k != All && media.any { k.fits(it) } }
            return if (held.any { k -> !media.all { k.fits(it) } }) listOf(All) + held else listOf(All)
        }
    }
}

/** How many titles of the lead feed the hero swipes through. */
private const val HERO_TITLES = 5

/**
 * Discover: the installed sources as a switcher, pinned first, and under it the chosen source's front page. A big hero of the titles
 * its lead feed puts first, then a row for every feed it declares (Popular, Latest and so on), each with See all into the full grid.
 * The rows come from the same engine state as the source page, so opening it after Discover asks nothing twice.
 */
@Composable
internal fun DiscoverPage(nav: InkNavigator) {
    val vm = koinViewModel<BrowseHomeViewModel>()
    val state by vm.state.collectAsState()
    NavEffect(state.navRequest, { vm.onEvent(BrowseHomeEvent.NavHandled(it)) }) { d ->
        when (d) {
            is BrowseHomeDestination.OpenSource -> nav.push(InkPage.Source(d.sourceId))
        }
    }
    val pins = koinViewModel<SourcesHomeViewModel>()
    val kinds = remember(state.sources) { Kind.shownFor(state.sources.map { it.medium }) }
    var kindName by rememberSaveable { mutableStateOf(Kind.All.name) }
    val kind = kinds.firstOrNull { it.name == kindName } ?: Kind.All
    // The installed list is already pinned first.
    val shown = remember(state.sources, kind) { state.sources.filter { kind.fits(it.medium) } }
    val chosenId = (state.selected as? BrowsePill.Source)?.sourceId
    val selected = shown.firstOrNull { it.id == chosenId } ?: shown.firstOrNull()

    // The chosen source's own browse state. It is the same one its source page uses.
    val feedVm =
        selected?.let { s ->
            key(s.id) { koinViewModel<SourceBrowseViewModel>(key = s.id, parameters = { parametersOf(s.id) }) }
        }
    val feed = feedVm?.state?.collectAsState()?.value
    if (feedVm != null) {
        // See all opens a feed in full on the source page; coming back here shows the rows again.
        LaunchedEffect(feedVm) { if (feedVm.state.value.seeAll) feedVm.onEvent(SourceBrowseEvent.CloseSeeAll) }
        NavEffect(feed?.navRequest, { feedVm.onEvent(SourceBrowseEvent.NavHandled(it)) }) { d ->
            when (d) {
                is SourceBrowseDestination.OpenSeries -> nav.push(InkPage.Series(d.series))
            }
        }
    }
    val onFeed: (SourceBrowseEvent) -> Unit = { e -> feedVm?.onEvent(e) }

    CompositionLocalProvider(LocalBrowseSource provides selected?.id) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "head", contentType = "head") {
                DiscoverHead(kinds, kind, { kindName = it.name }) { nav.select(InkTab.Search) }
            }
            if (shown.isNotEmpty()) {
                item(key = "switcher", contentType = "switcher") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(shown, key = { it.id }, contentType = { "chip" }) { source ->
                            SourceChip(source, source.id == selected?.id) {
                                vm.onEvent(BrowseHomeEvent.SelectPill(BrowsePill.Source(source.id)))
                            }
                        }
                        item(key = "more", contentType = "more") {
                            InkButton("More", { nav.select(InkTab.Extensions) }, kind = InkButtonKind.Quiet, icon = InkIcons.Plus)
                        }
                    }
                }
            }
            when {
                !state.isLoaded -> {
                    item(key = "wait-hero") { HeroSkeleton() }
                    items(2, key = { "wait-row-$it" }) { RowSkeleton() }
                }

                state.sources.isEmpty() -> {
                    item(key = "empty") {
                        InkEmpty(
                            "No sources yet",
                            "Install a few from the Inkstone catalog and their titles show up here.",
                            action = "Get extensions",
                            onAction = { nav.select(InkTab.Extensions) },
                            modifier = Modifier.padding(top = 40.dp, start = InkSpace.Gutter, end = InkSpace.Gutter),
                        )
                    }
                }

                selected == null -> {
                    item(key = "none") {
                        BasicText(
                            "None of your sources are ${kind.label.lowercase()}.",
                            style = InkText.small(),
                            modifier = Modifier.padding(horizontal = InkSpace.Gutter, vertical = 16.dp),
                        )
                    }
                }

                else -> {}
            }
            if (selected != null) {
                item(key = "bar-" + selected.id, contentType = "bar") {
                    SourceBar(
                        selected,
                        onPin = { pins.onEvent(SourcesHomeEvent.TogglePinned(selected.id)) },
                        onOpen = { nav.push(InkPage.Source(selected.id)) },
                        modifier = Modifier.animateItem(),
                    )
                }
                frontPage(
                    selected,
                    feed,
                    onFeed,
                    onSeeAll = {
                        onFeed(SourceBrowseEvent.OpenSeeAll(it))
                        nav.push(InkPage.Source(selected.id))
                    },
                    onOpenSource = { nav.push(InkPage.Source(selected.id)) },
                )
            }
        }
    }
}

/** The chosen source's hero and rows, or what stands in for them while they load or when they cannot. */
private fun LazyListScope.frontPage(
    source: BrowseSourceItem,
    feed: SourceBrowseUiState?,
    onFeed: (SourceBrowseEvent) -> Unit,
    onSeeAll: (String) -> Unit,
    onOpenSource: () -> Unit,
) {
    val id = source.id
    val watch = source.medium == SourceMedium.Video
    val open: (TitleCard) -> Unit = { onFeed(SourceBrowseEvent.OpenTitle(it.mangaId)) }
    val reveal: (TitleCard) -> Unit = { onFeed(SourceBrowseEvent.RevealCover(it.mangaId)) }
    val saved: (TitleCard) -> Boolean = { card -> feed?.marks?.isInLibrary(id, card.mangaId, card.rating) == true }
    val availability = feed?.availability ?: BrowseAvailability.Loading
    if (availability != BrowseAvailability.Ready && availability != BrowseAvailability.Loading) {
        item(key = "closed-$id") {
            InkEmpty(
                if (availability == BrowseAvailability.Disabled) "Switched off" else "Not available",
                if (availability == BrowseAvailability.Disabled) {
                    "This source is turned off in Extensions."
                } else {
                    "This source cannot be browsed right now."
                },
                modifier = Modifier.padding(top = 24.dp, start = InkSpace.Gutter, end = InkSpace.Gutter),
            )
        }
        return
    }
    val sections = feed?.sections.orEmpty()
    if (feed == null || (sections.isEmpty() && feed.feeds.isNotEmpty() && feed.layout == BrowseLayout.Sectioned) ||
        (sections.isEmpty() && feed.items.isEmpty() && (feed.paging.isLoading || availability == BrowseAvailability.Loading))
    ) {
        // Nothing to show yet: the shape of what is coming.
        item(key = "wait-hero-$id") { HeroSkeleton(tall = watch) }
        items(3, key = { "wait-row-$id-$it" }) { RowSkeleton() }
        return
    }
    if (sections.isNotEmpty()) {
        val lead =
            sections.firstOrNull { it.module == RailModule.Spotlight && it.phase is SectionPhase.Ready }
                ?: sections.firstOrNull { it.phase is SectionPhase.Ready }
        val heroCards =
            (lead?.phase as? SectionPhase.Ready)
                ?.items
                ?.filterNot { it.coverBlurred }
                ?.take(HERO_TITLES)
                .orEmpty()
        when {
            heroCards.isNotEmpty() -> {
                item(key = "hero-$id", contentType = "hero") {
                    Box(Modifier.animateItem()) { DiscoverHero(heroCards, lead?.feed?.name, watch, open) }
                }
            }

            sections.any { it.phase is SectionPhase.Loading } -> {
                item(key = "wait-hero-$id") { HeroSkeleton(tall = watch) }
            }

            else -> {}
        }
        sections.forEach { section ->
            item(key = "row-$id-${section.feed.id}", contentType = "row") {
                Column(Modifier.animateItem().padding(bottom = 28.dp)) {
                    FeedRowHeader(section.feed.name) { onSeeAll(section.feed.id) }
                    Spacer(Modifier.height(10.dp))
                    when (val phase = section.phase) {
                        is SectionPhase.Ready -> {
                            CoverRow(phase.items, watch, saved, open, reveal)
                        }

                        SectionPhase.Loading -> {
                            RowSkeleton(showTitle = false)
                        }

                        SectionPhase.Empty -> {
                            RowNote("Nothing listed here yet.")
                        }

                        is SectionPhase.Failed -> {
                            val retry = { onFeed(SourceBrowseEvent.RetrySection(section.feed.id)) }
                            val origin = phase.error.checkOrigin()
                            val pass = rememberPassCheck(origin, retry)
                            if (origin != null && pass != null) {
                                RowNote(checkWords(origin), action = PASS_CHECK, onRetry = pass)
                            } else {
                                RowNote("This feed did not answer.", onRetry = retry)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    // A source with no feeds (or the Top Bar layout): one row of its default listing.
    val items = feed.items
    if (items.isEmpty()) {
        item(key = "nothing-$id") {
            if (feed.error != null) {
                val origin = feed.error.checkOrigin()
                val pass = rememberPassCheck(origin) { onFeed(SourceBrowseEvent.Refresh) }
                InkEmpty(
                    if (origin != null) "A security check" else "The source did not answer",
                    if (origin != null) checkWords(origin) else "Check the connection, or try again in a moment.",
                    action = if (pass != null) PASS_CHECK else "Try again",
                    onAction = pass ?: { onFeed(SourceBrowseEvent.Refresh) },
                    modifier = Modifier.padding(top = 24.dp, start = InkSpace.Gutter, end = InkSpace.Gutter),
                )
            } else {
                RowNote("Nothing listed here yet.")
            }
        }
        return
    }
    val heroCards = items.filterNot { it.coverBlurred }.take(HERO_TITLES)
    if (heroCards.isNotEmpty()) {
        item(key = "hero-$id", contentType = "hero") {
            Box(Modifier.animateItem()) { DiscoverHero(heroCards, null, watch, open) }
        }
    }
    item(key = "row-$id-all", contentType = "row") {
        Column(Modifier.animateItem()) {
            val name = feed.feeds.firstOrNull { it.id == feed.selectedFeedId }?.name ?: "Latest"
            FeedRowHeader(name, onOpenSource)
            Spacer(Modifier.height(10.dp))
            CoverRow(items, watch, saved, open, reveal)
        }
    }
}

/** The page's title, a door to search across every source, and the kinds when there is more than one. */
@Composable
private fun DiscoverHead(
    kinds: List<Kind>,
    kind: Kind,
    onKind: (Kind) -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.padding(top = 20.dp, bottom = 16.dp)) {
        Row(Modifier.padding(horizontal = InkSpace.Gutter), verticalAlignment = Alignment.CenterVertically) {
            InkHeadline("Browse", modifier = Modifier.weight(1f), size = 34)
            // A door, not a field: search lives on its own tab, across every source at once.
            InkIconButton(InkIcons.Search, "Search every source", onSearch)
        }
        if (kinds.size > 1) {
            Spacer(Modifier.height(16.dp))
            InkPillTabs(kinds.map { it.label }, kinds.indexOf(kind).coerceAtLeast(0), { onKind(kinds[it]) })
        }
    }
}

/** The chosen source: its icon and name, a pin, and the way into its full page with search and genres. */
@Composable
private fun SourceBar(
    source: BrowseSourceItem,
    onPin: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Ink.colors
    Row(
        modifier.fillMaxWidth().padding(start = InkSpace.Gutter, end = 8.dp, top = 18.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(source.name, style = InkText.heading(26), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                listOfNotNull(mediumWord(source.medium), source.language?.uppercase()).joinToString(" · "),
                style = InkText.small(),
                maxLines = 1,
            )
        }
        InkIconButton(
            InkIcons.Bookmark,
            if (source.pinned) "Unpin ${source.name}" else "Pin ${source.name}",
            onPin,
            tint = if (source.pinned) c.seal else c.muted,
        )
        InkButton("Open", onOpen, kind = InkButtonKind.Quiet, icon = InkIcons.Forward)
    }
}

/**
 * One source. Its feeds as rails or as tabs over a grid, a search inside it, and its genres: tap once to keep a genre, again
 * to leave it out, a third time to drop it. What narrows the list always shows as chips above it, each one a tap to undo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourcePage(
    sourceId: String,
    nav: InkNavigator,
    genre: String? = null,
    person: Pair<String, String>? = null,
) {
    // A person's titles get their own model, so the source page under them in the stack keeps its own feed and scroll.
    val key = if (person != null) "$sourceId|person|${person.first}" else sourceId
    val vm = koinViewModel<SourceBrowseViewModel>(key = key, parameters = { parametersOf(sourceId) })
    val state by vm.state.collectAsState()
    NavEffect(state.navRequest, { vm.onEvent(SourceBrowseEvent.NavHandled(it)) }) { d ->
        when (d) {
            is SourceBrowseDestination.OpenSeries -> nav.push(InkPage.Series(d.series))
        }
    }
    var query by remember(sourceId) { mutableStateOf(state.query) }
    LaunchedEffect(query) {
        if (query != state.query) {
            delay(450)
            vm.onEvent(SourceBrowseEvent.Search(query))
        }
    }
    // A genre tapped on a title page: the source's own filter for it when it lists one, else a search for the word.
    var genreApplied by rememberSaveable(sourceId, genre) { mutableStateOf(genre == null) }
    LaunchedEffect(sourceId, genre) {
        if (genreApplied || genre == null) return@LaunchedEffect
        if (vm.state.value.tags.status == TagStatus.NotLoaded) vm.onEvent(SourceBrowseEvent.LoadTags)
        val tags = vm.state.first { it.tags.status != TagStatus.NotLoaded && it.tags.status != TagStatus.Loading }.tags
        val match = tags.available.firstOrNull { it.label.equals(genre, ignoreCase = true) || it.id.equals(genre, ignoreCase = true) }
        vm.onEvent(SourceBrowseEvent.ClearTags)
        if (match != null) {
            query = ""
            vm.onEvent(SourceBrowseEvent.Search(""))
            vm.onEvent(SourceBrowseEvent.ToggleTag(match.id))
        } else {
            query = genre
        }
        genreApplied = true
    }
    // A cast member tapped on a title page: their titles, once the source is ready to be asked.
    LaunchedEffect(key) {
        if (person == null) return@LaunchedEffect
        vm.state.first { it.availability == BrowseAvailability.Ready }
        vm.onEvent(SourceBrowseEvent.OpenPersonFeed(person.first, person.second))
    }
    var filtersOpen by rememberSaveable(sourceId) { mutableStateOf(false) }
    LaunchedEffect(filtersOpen) { if (filtersOpen && state.tags.status == TagStatus.NotLoaded) vm.onEvent(SourceBrowseEvent.LoadTags) }
    val open: (TitleCard) -> Unit = { vm.onEvent(SourceBrowseEvent.OpenTitle(it.mangaId)) }
    val tap: (TitleCard) -> Unit = { if (it.coverBlurred) vm.onEvent(SourceBrowseEvent.RevealCover(it.mangaId)) else open(it) }
    val saved: (TitleCard) -> Boolean = { state.marks.isInLibrary(sourceId, it.mangaId, it.rating) }
    val video = state.source?.medium == SourceMedium.Video
    val grid = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            (
                grid.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            ) >= grid.layoutInfo.totalItemsCount - 9
        }
    }
    LaunchedEffect(nearEnd, state.items.size) {
        if (nearEnd && !state.showsSections && !state.paging.endReached && !state.paging.isLoading && !state.paging.autoFillStopped) {
            vm.onEvent(SourceBrowseEvent.LoadMore)
        }
    }
    val c = Ink.colors

    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = InkSpace.Gutter, end = InkSpace.Gutter, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        full { SourceHeader(state, query, { query = it }, filtersOpen, { filtersOpen = !filtersOpen }, vm::onEvent, nav) }
        if (filtersOpen) full { GenrePanel(state, vm::onEvent) }
        if (state.tags.isActive || state.sortId != null) {
            full {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.sortOptions.firstOrNull { it.id == state.sortId }?.let { sort ->
                        Pill(sort.label, on = true) { vm.onEvent(SourceBrowseEvent.SelectSort(null)) }
                    }
                    val byId = state.tags.available.associateBy { it.id }
                    state.tags.selectedIds.forEach { id ->
                        Pill(byId[id]?.label ?: id, on = true) { vm.onEvent(SourceBrowseEvent.ToggleTag(id)) }
                    }
                    state.tags.excludedIds.forEach { id ->
                        Pill(byId[id]?.label ?: id, out = true) { vm.onEvent(SourceBrowseEvent.ExcludeTag(id)) }
                    }
                    if (state.tags.isActive) Pill("Clear") { vm.onEvent(SourceBrowseEvent.ClearTags) }
                }
            }
        }
        if (state.showsSections) {
            state.sections.forEach { section ->
                full {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(section.feed.name, style = InkText.heading(24), modifier = Modifier.weight(1f))
                            InkButton(
                                "See all",
                                { vm.onEvent(SourceBrowseEvent.OpenSeeAll(section.feed.id)) },
                                kind = InkButtonKind.Quiet,
                                icon = InkIcons.Forward,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        when (val phase = section.phase) {
                            is SectionPhase.Ready -> {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(phase.items, key = { it.mangaId }) { card ->
                                        TitleCover(card, video, saved(card), Modifier.width(RowCoverWidth)) { tap(card) }
                                    }
                                }
                            }

                            is SectionPhase.Failed -> {
                                val retry = { vm.onEvent(SourceBrowseEvent.RetrySection(section.feed.id)) }
                                val origin = phase.error.checkOrigin()
                                val pass = rememberPassCheck(origin, retry)
                                // The grid keeps the gutter already.
                                if (origin != null && pass != null) {
                                    RowNote(checkWords(origin), action = PASS_CHECK, onRetry = pass, gutter = 0.dp)
                                } else {
                                    RowNote("This feed did not answer.", onRetry = retry, gutter = 0.dp)
                                }
                            }

                            SectionPhase.Empty -> {
                                RowNote("Nothing listed here yet.", gutter = 0.dp)
                            }

                            SectionPhase.Loading -> {
                                val phase = rememberShimmer()
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) { repeat(5) { CoverSkeleton(phase, Modifier.width(RowCoverWidth)) } }
                            }
                        }
                    }
                }
            }
        } else {
            if (state.paging.isReplacing || (state.items.isEmpty() && state.paging.isLoading)) {
                items(12, key = { "ph-$it" }) { Placeholder() }
            } else {
                items(state.items, key = { it.mangaId }) { card ->
                    TitleCover(card, video, saved(card)) { tap(card) }
                }
            }
            if (state.paging.isLoading && state.items.isNotEmpty() && !state.paging.isReplacing) {
                full {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { InkLoading("Loading more") }
                }
            }
            if (state.paging.autoFillStopped) {
                full { InkButton("Load more", { vm.onEvent(SourceBrowseEvent.ContinueLoading) }, kind = InkButtonKind.Ghost) }
            }
            if (state.items.isEmpty() && !state.paging.isLoading) {
                full {
                    when {
                        state.error != null -> {
                            val origin = state.error.checkOrigin()
                            val pass = rememberPassCheck(origin) { vm.onEvent(SourceBrowseEvent.Refresh) }
                            InkEmpty(
                                if (origin != null) "A security check" else "The source did not answer",
                                if (origin != null) checkWords(origin) else "Check the connection, or try again in a moment.",
                                action = if (pass != null) PASS_CHECK else "Try again",
                                onAction = pass ?: { vm.onEvent(SourceBrowseEvent.Refresh) },
                            )
                        }

                        state.emptyReason == EmptyReason.AllHidden -> {
                            InkEmpty(
                                "Hidden by your choices",
                                "Everything here is rated above what you chose to see.",
                                action = "Change in Extensions",
                                onAction = { nav.select(InkTab.Extensions) },
                            )
                        }

                        state.emptyReason == EmptyReason.NoResults -> {
                            InkEmpty(
                                "Nothing found",
                                if (state.query.isNotEmpty()) {
                                    "No title here matches \"${state.query}\"."
                                } else {
                                    "Try another feed or fewer genres."
                                },
                            )
                        }

                        else -> {}
                    }
                }
            }
            if (state.paging.endReached && state.items.isNotEmpty()) {
                full {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        BasicText("THE END OF THE LIST", style = InkText.kicker().copy(color = c.muted))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceHeader(
    state: SourceBrowseUiState,
    query: String,
    onQuery: (String) -> Unit,
    filtersOpen: Boolean,
    toggleFilters: () -> Unit,
    onEvent: (SourceBrowseEvent) -> Unit,
    nav: InkNavigator,
) {
    val source = state.source
    Column {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            InkIconButton(
                InkIcons.Back,
                "Back",
                { if (state.seeAll) onEvent(SourceBrowseEvent.CloseSeeAll) else nav.back() },
                // Where every other page's back button sits; the grid's gutter would push it in.
                Modifier.offset(x = (-12).dp),
            )
            Spacer(Modifier.weight(1f))
            InkIconButton(InkIcons.Refresh, "Refresh", { onEvent(SourceBrowseEvent.Refresh) })
            InkIconButton(InkIcons.Settings, "Extension settings", { state.source?.let { nav.push(InkPage.SourceSettings(it.id)) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (source != null) {
                SourceIcon(source.icon, source.name, 44)
                Spacer(Modifier.width(14.dp))
            }
            Column {
                BasicText(
                    state.personName ?: source?.name ?: "",
                    style = InkText.display(34),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.personName != null) {
                    BasicText((source?.name ?: "").uppercase(), style = InkText.kicker())
                } else if (state.seeAll) {
                    val feed = state.feeds.firstOrNull { it.id == state.selectedFeedId }
                    BasicText((feed?.name ?: "All").uppercase(), style = InkText.kicker())
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InkSearchField(
                query,
                onQuery,
                "Search ${source?.name ?: "this source"}",
                Modifier.weight(1f),
                onSearch = { onEvent(SourceBrowseEvent.Search(it)) },
            )
            if (state.tags.showsFilterButton || state.sortOptions.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                val count = state.tags.selectedIds.size + state.tags.excludedIds.size + (if (state.sortId != null) 1 else 0)
                FilterButton(filtersOpen || count > 0, count, state.sortOptions.isNotEmpty(), toggleFilters)
            }
        }
        if (state.showsFeedRow) {
            Spacer(Modifier.height(14.dp))
            val selected = state.feeds.indexOfFirst { it.id == state.selectedFeedId }.coerceAtLeast(0)
            InkPillTabs(
                state.feeds.map { it.name },
                selected,
                { onEvent(SourceBrowseEvent.SelectFeed(state.feeds[it].id)) },
                contentPadding = PaddingValues(),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun FilterButton(
    on: Boolean,
    count: Int,
    sorts: Boolean,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val press = remember { MutableInteractionSource() }
    Row(
        Modifier
            .inkPressScale(press, 0.95f)
            .height(48.dp)
            .clip(InkShapes.Pill)
            .background(if (on) c.wash else c.tile)
            .border(1.dp, if (on) c.seal else c.hairline, InkShapes.Pill)
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(InkIcons.Filter, tint = if (on) c.seal else c.ink, size = 20.dp)
        Spacer(Modifier.width(8.dp))
        val word = if (sorts) "Filters" else "Genres"
        BasicText(if (count > 0) "$word · $count" else word, style = InkText.action().copy(color = if (on) c.seal else c.ink))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenrePanel(
    state: SourceBrowseUiState,
    onEvent: (SourceBrowseEvent) -> Unit,
) {
    val c = Ink.colors
    InkCard(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
        Column {
            // The source's own orders, when it offers any: one at a time, the first pill its own order.
            if (state.sortOptions.isNotEmpty()) {
                BasicText("Sort", style = InkText.heading(22))
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Default", on = state.sortId == null) { onEvent(SourceBrowseEvent.SelectSort(null)) }
                    state.sortOptions.forEach { sort ->
                        Pill(sort.label, on = sort.id == state.sortId) { onEvent(SourceBrowseEvent.SelectSort(sort.id)) }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText("Genres", style = InkText.heading(22))
                    BasicText("Tap to include, again to exclude, again to clear.", style = InkText.small())
                }
                if (state.tags.isActive) InkButton("Clear", { onEvent(SourceBrowseEvent.ClearTags) }, kind = InkButtonKind.Quiet)
            }
            Spacer(Modifier.height(12.dp))
            when (state.tags.status) {
                TagStatus.Ready -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.tags.available.forEach { tag ->
                            Pill(
                                tag.label,
                                on = tag.id in state.tags.selectedIds,
                                out = tag.id in state.tags.excludedIds,
                            ) { onEvent(SourceBrowseEvent.CycleTag(tag.id)) }
                        }
                    }
                }

                TagStatus.Unavailable -> {
                    BasicText("This source lists no genres.", style = InkText.small())
                }

                TagStatus.Failed -> {
                    InkButton("Try again", { onEvent(SourceBrowseEvent.LoadTags) }, kind = InkButtonKind.Ghost)
                }

                else -> {
                    InkLoading("Reading the genres")
                }
            }
        }
    }
}

/** A small pill: [on] kept (seal), [out] left out (struck through), else plain. */
@Composable
private fun Pill(
    label: String,
    on: Boolean = false,
    out: Boolean = false,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val press = remember { MutableInteractionSource() }
    BasicText(
        if (out) "− $label" else label,
        Modifier
            .inkPressScale(press, 0.93f)
            .clip(InkShapes.Pill)
            .background(if (on) c.seal else c.tile)
            .border(
                1.dp,
                if (on) {
                    c.seal
                } else if (out) {
                    c.danger
                } else {
                    c.hairline
                },
                InkShapes.Pill,
            ).clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        style =
            InkText.small().copy(
                color =
                    if (on) {
                        c.onSeal
                    } else if (out) {
                        c.danger
                    } else {
                        c.text
                    },
                textDecoration = if (out) TextDecoration.LineThrough else null,
            ),
    )
}

@Composable
private fun Placeholder(modifier: Modifier = Modifier) {
    CoverSkeleton(rememberShimmer(), modifier)
}
