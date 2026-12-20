package app.inkstone.ui.app.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.CoverCard
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.InkTab
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkChip
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkLoader
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkSearchField
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.search.SearchDestination
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchViewModel
import moe.boundless.feature.search.SourceSearchStatus

/** One search over every installed source: a rail of covers per source, recent searches while the field is empty. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchPage(nav: InkNavigator) {
    val vm =
        org.koin.compose.viewmodel
            .koinViewModel<SearchViewModel>()
    val state by vm.state.collectAsState()
    NavEffect(state.navRequest, { vm.onEvent(SearchEvent.NavHandled(it)) }) { d ->
        when (d) {
            is SearchDestination.OpenSeries -> nav.push(InkPage.Series(d.series))
            is SearchDestination.OpenSource -> nav.push(InkPage.Source(d.sourceId))
            SearchDestination.OpenSources -> nav.select(InkTab.Extensions)
        }
    }
    var text by remember { mutableStateOf(state.query) }
    LaunchedEffect(text) {
        vm.onEvent(SearchEvent.QueryChanged(text))
        if (text.isNotBlank() && text != state.searchedQuery) {
            delay(500)
            vm.onEvent(SearchEvent.Submit(text))
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                InkPageHead(
                    kicker = "Every source",
                    lead = "Find",
                    seal = "anything.",
                    modifier = Modifier.padding(top = 20.dp, bottom = 16.dp),
                )
                InkSearchField(
                    text,
                    { text = it },
                    "Title, author or tag",
                    Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter),
                    // Enter searches at once; otherwise a pause in typing does.
                    onSearch = { if (it.isNotBlank()) vm.onEvent(SearchEvent.Submit(it)) },
                )
                Spacer(Modifier.height(18.dp))
            }
            if (text.isBlank() && state.recent.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
                        InkKicker("Recent")
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.recent.forEach { q -> InkChip(q, onClick = { text = q }) }
                        }
                    }
                }
            }
            if (text.isBlank() && state.recent.isEmpty() && state.phase == SearchPhase.Idle) {
                item {
                    InkEmpty(
                        "Ask every source",
                        "Type a title, an author or a tag. Each of your sources is searched at once, and their answers line up here.",
                        Modifier.padding(top = 24.dp),
                    )
                }
            }
            if (state.phase == SearchPhase.Done && state.sections.all { it.results.isEmpty() }) {
                item {
                    when (state.emptyReason) {
                        SearchEmptyReason.NoSourcesInstalled -> {
                            InkEmpty(
                                "No sources yet",
                                "Search asks the sources you install. Add a repository, then install a few.",
                                Modifier.padding(top = 24.dp),
                                action = "Get extensions",
                                onAction = { vm.onEvent(SearchEvent.OpenSources) },
                            )
                        }

                        SearchEmptyReason.NoSourcesToSearch -> {
                            InkEmpty(
                                "Nothing to ask",
                                "Every source is switched off. Turn one on in Extensions to search it.",
                                Modifier.padding(top = 24.dp),
                                action = "Open Extensions",
                                onAction = { vm.onEvent(SearchEvent.OpenSources) },
                            )
                        }

                        else -> {
                            InkEmpty(
                                "Nothing found",
                                "No source has a title for \"${state.searchedQuery}\".",
                                Modifier.padding(top = 24.dp),
                            )
                        }
                    }
                }
            }
            if (state.phase == SearchPhase.Done && state.failures.isNotEmpty()) {
                item {
                    val names = state.failures.joinToString(", ") { it.sourceName }
                    BasicText(
                        "$names did not answer.",
                        Modifier.padding(start = InkSpace.Gutter, end = InkSpace.Gutter, bottom = 18.dp),
                        style = InkText.small(),
                    )
                }
            }
            val sections = state.sections.filter { it.results.isNotEmpty() || state.phase == SearchPhase.Searching }
            items(sections, key = { it.sourceId }) { section ->
                val waiting = section.results.isEmpty() && section.status == SourceSearchStatus.Searching
                if (section.results.isEmpty() && !waiting) return@items
                Column(Modifier.animateItem().padding(bottom = 22.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .inkClickable(role = Role.Button, scale = 1f) { vm.onEvent(SearchEvent.OpenSource(section.sourceId)) }
                            .padding(horizontal = InkSpace.Gutter, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SourceIcon(section.iconUrl?.let { ImageRef(it, section.sourceId) }, section.sourceName, 26)
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            section.sourceName,
                            style = InkText.heading(22),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (waiting) {
                            InkLoader()
                        } else {
                            InkKicker(if (section.resultCount == 1) "1 title" else "${section.resultCount} titles")
                            Spacer(Modifier.width(4.dp))
                            InkIcon(InkIcons.Forward, tint = Ink.colors.muted, size = 16.dp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (waiting) {
                        RowSkeleton(showTitle = false)
                        return@Column
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(section.results, key = { it.mangaId }) { card ->
                            CoverCard(
                                card.title,
                                card.cover,
                                { vm.onEvent(SearchEvent.OpenTitle(section.sourceId, card.mangaId)) },
                                Modifier.width(RowCoverWidth),
                                card.coverBlurred,
                                rating = card.rating,
                                status = card.status,
                                series = SeriesRef(sourceId = section.sourceId, mangaId = card.mangaId),
                            )
                        }
                    }
                }
            }
        }
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { vm.onEvent(SearchEvent.MessageShown(it)) }
    }
}
