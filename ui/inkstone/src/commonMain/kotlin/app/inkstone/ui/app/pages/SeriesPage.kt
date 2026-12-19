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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkRule
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import app.inkstone.ui.ink.inkPressScale
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.SeriesViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun SeriesPage(
    series: SeriesRef,
    nav: InkNavigator,
) {
    val vm = koinViewModel<SeriesViewModel>(key = series.toString(), parameters = { parametersOf(series) })
    val state by vm.state.collectAsState()
    NavEffect(state.navRequest, { vm.onEvent(SeriesEvent.NavHandled(it)) }) { d ->
        when (d) {
            is SeriesDestination.OpenChapter -> nav.push(InkPage.Reader(d.chapter))
        }
    }
    SeriesBody(state, vm::onEvent, nav)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesBody(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    nav: InkNavigator,
) {
    val c = Ink.colors
    val header = state.header
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Row(Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp)) {
                InkIconButton(InkIcons.Back, "Back", { nav.back() })
                Spacer(Modifier.weight(1f))
                InkIconButton(InkIcons.Refresh, "Refresh", { onEvent(SeriesEvent.Refresh) })
            }
        }
        if (header == null) {
            item {
                when (state.phase) {
                    SeriesPhase.Failed -> {
                        val origin = state.error.checkOrigin()
                        val pass = rememberPassCheck(origin) { onEvent(SeriesEvent.Retry) }
                        InkEmpty(
                            if (origin != null) "A security check" else "Could not open it",
                            if (origin != null) checkWords(origin) else "The source did not answer.",
                            action = if (pass != null) PASS_CHECK else "Try again",
                            onAction = pass ?: { onEvent(SeriesEvent.Retry) },
                        )
                    }

                    else -> {
                        BasicText("Opening…", style = InkText.small(), modifier = Modifier.padding(InkSpace.Gutter))
                    }
                }
            }
            return@LazyColumn
        }
        item {
            Row(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 8.dp)) {
                Box(
                    Modifier
                        .width(124.dp)
                        .aspectRatio(2f / 3f)
                        .clip(InkShapes.Cover)
                        .border(1.dp, c.hairline, InkShapes.Cover)
                        .clickable(enabled = header.coverBlurred) { onEvent(SeriesEvent.RevealCover) },
                ) { InkImage(header.cover, Modifier.fillMaxSize(), header.coverBlurred) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    InkKicker(listOf(header.sourceName, mediumWord(header.medium)).joinToString(" · "))
                    Spacer(Modifier.height(8.dp))
                    BasicText(header.title, style = InkText.display(30), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    header.author?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(6.dp))
                        BasicText(it, style = InkText.small())
                    }
                }
            }
        }
        // A video title with a single episode is a film: it gets one Watch button and no episode list.
        val movie = state.header?.medium == SourceMedium.Video && !state.chapters.isLoading && state.chapters.total == 1
        item {
            Row(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val resume = state.resume
                val video = state.header?.medium == SourceMedium.Video
                InkButton(
                    text =
                        when {
                            resume == null -> if (video) "Watch" else "Read"
                            movie -> if (resume.isContinue) "Continue watching" else "Watch"
                            resume.isContinue -> "Continue · ${resume.chapterTitle}"
                            else -> "Start · ${resume.chapterTitle}"
                        },
                    onClick = { onEvent(SeriesEvent.Resume) },
                    icon = if (video) InkIcons.Play else InkIcons.Read,
                    enabled = resume != null,
                    modifier = Modifier.weight(1f),
                )
                InkButton(
                    text = if (state.library.inLibrary) "In library" else "Add",
                    onClick = { onEvent(SeriesEvent.ToggleLibrary) },
                    kind = InkButtonKind.Ghost,
                    icon = if (state.library.inLibrary) InkIcons.Check else InkIcons.Plus,
                    enabled = !state.library.isBusy,
                )
            }
        }
        header.synopsis?.takeIf { it.isNotBlank() }?.let { synopsis ->
            item {
                BasicText(
                    synopsis,
                    Modifier.padding(horizontal = InkSpace.Gutter).clickable { onEvent(SeriesEvent.ToggleSynopsis) },
                    style = InkText.body(),
                    maxLines = if (state.synopsisExpanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (header.tags.isNotEmpty()) {
            item {
                FlowRow(
                    Modifier.padding(horizontal = InkSpace.Gutter, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    header.tags.take(14).forEach { tag ->
                        BasicText(
                            tag,
                            Modifier
                                .clip(
                                    InkShapes.Pill,
                                ).background(c.tile)
                                .border(1.dp, c.hairline, InkShapes.Pill)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            style = InkText.small().copy(color = c.text),
                        )
                    }
                }
            }
        }
        if (movie) return@LazyColumn
        item {
            Column(Modifier.padding(top = 18.dp)) {
                Row(Modifier.padding(horizontal = InkSpace.Gutter), verticalAlignment = Alignment.Bottom) {
                    val episodes = state.header?.medium == SourceMedium.Video
                    BasicText(if (episodes) "Episodes" else "Chapters", style = InkText.heading(26), modifier = Modifier.weight(1f))
                    InkKicker("${state.chapters.total}")
                }
                Spacer(Modifier.height(8.dp))
                InkRule()
            }
        }
        if (state.chapters.isLoading && state.chapters.rows.isEmpty()) {
            item {
                BasicText(
                    if (state.header?.medium ==
                        SourceMedium.Video
                    ) {
                        "Reading the episode list…"
                    } else {
                        "Reading the chapter list…"
                    },
                    style = InkText.small(),
                    modifier = Modifier.padding(InkSpace.Gutter),
                )
            }
        }
        val video = state.header?.medium == SourceMedium.Video
        items(state.chapters.rows, key = { it.id }) { row -> Chapter(row, video, onEvent) }
    }
}

@Composable
private fun Chapter(
    row: ChapterRow,
    video: Boolean,
    onEvent: (SeriesEvent) -> Unit,
) {
    val c = Ink.colors
    Column(Modifier.fillMaxWidth().inkClickable(role = Role.Button, scale = 1f) { onEvent(SeriesEvent.OpenChapter(row.id)) }) {
        Row(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (row.isResume) c.seal else c.paper))
            Spacer(Modifier.width(10.dp))
            BasicText(
                row.numberText,
                Modifier.width(56.dp),
                style = InkText.kicker().copy(color = if (row.isRead) c.muted else c.text),
                maxLines = 1,
            )
            Column(Modifier.weight(1f)) {
                BasicText(
                    row.title,
                    style = InkText.title().copy(color = if (row.isRead) c.muted else c.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = listOfNotNull(row.scanlator, row.lockedCountdown).joinToString(" · ")
                if (sub.isNotEmpty()) BasicText(sub, style = InkText.small(), maxLines = 1)
            }
            InkIconButton(
                if (row.isRead) InkIcons.Check else InkIcons.Read,
                when {
                    video && row.isRead -> "Mark unwatched"
                    video -> "Mark watched"
                    row.isRead -> "Mark unread"
                    else -> "Mark read"
                },
                { onEvent(SeriesEvent.SetChapterRead(row.id, !row.isRead)) },
                tint = if (row.isRead) c.seal else c.muted,
            )
        }
        InkRule(Modifier.padding(start = InkSpace.Gutter))
    }
}
