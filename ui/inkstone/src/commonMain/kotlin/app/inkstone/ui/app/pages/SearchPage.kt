package app.inkstone.ui.app.pages

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.CoverCard
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.InkChip
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkSearchField
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import kotlinx.coroutines.delay
import moe.boundless.feature.search.SearchDestination
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchViewModel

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
            else -> Unit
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
        if (state.phase == SearchPhase.Done && state.sections.all { it.results.isEmpty() }) {
            item { InkEmpty("Nothing found", "No source has a title for \"${state.searchedQuery}\".", Modifier.padding(top = 32.dp)) }
        }
        items(state.sections.filter { it.results.isNotEmpty() || state.phase == SearchPhase.Searching }, key = { it.sourceId }) { section ->
            Column(Modifier.padding(bottom = 22.dp)) {
                Row(Modifier.padding(horizontal = InkSpace.Gutter), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(section.sourceName, style = InkText.heading(22), modifier = Modifier.weight(1f))
                    InkKicker(if (section.results.isEmpty()) "…" else "${section.resultCount}")
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = InkSpace.Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(section.results, key = { it.mangaId }) { card ->
                        CoverCard(
                            card.title,
                            card.cover,
                            { vm.onEvent(SearchEvent.OpenTitle(section.sourceId, card.mangaId)) },
                            Modifier.width(104.dp),
                            card.coverBlurred,
                            rating = card.rating,
                            status = card.status,
                        )
                    }
                }
            }
        }
    }
}
