package app.inkstone.ui.app.pages

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryViewModel
import moe.boundless.feature.history.RecencyBucket
import org.koin.compose.viewmodel.koinViewModel

/** What was read, newest first: tap a row to go on from that chapter. */
@Composable
internal fun HistoryPage(
    nav: InkNavigator,
    asTab: Boolean = false,
) {
    val vm = koinViewModel<HistoryViewModel>()
    val state by vm.state.collectAsState()
    DisposableEffect(vm) {
        vm.onEvent(HistoryEvent.ScreenStarted)
        onDispose { vm.onEvent(HistoryEvent.ScreenStopped) }
    }
    NavEffect(state.navRequest, { vm.onEvent(HistoryEvent.NavHandled(it)) }) { d ->
        when (d) {
            is HistoryDestination.OpenSeries -> nav.push(InkPage.Series(d.series))
            is HistoryDestination.OpenChapter -> nav.push(InkPage.Reader(d.chapter))
        }
    }
    val shimmer = rememberShimmer()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                if (asTab) {
                    Spacer(Modifier.height(20.dp))
                } else {
                    Row(Modifier.padding(start = 8.dp, top = 8.dp)) { InkIconButton(InkIcons.Back, "Back", { nav.back() }) }
                }
                InkPageHead(
                    kicker = if (state.titleCount == 1) "1 title" else "${state.titleCount} titles",
                    lead = "Where you",
                    seal = "left off.",
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            if (state.phase == HistoryPhase.Loading && state.sections.isEmpty()) {
                items(6, key = { "wait-$it" }) { ListRowSkeleton(shimmer) }
            }
            if (state.phase == HistoryPhase.Failed && state.sections.isEmpty()) {
                item {
                    InkEmpty(
                        "History did not open",
                        state.error
                            ?.message
                            .orEmpty()
                            .ifBlank { "Something went wrong while reading what you opened." },
                        Modifier.padding(top = 32.dp),
                        action = "Try again",
                        onAction = { vm.onEvent(HistoryEvent.Retry) },
                    )
                }
            }
            if (state.phase == HistoryPhase.Ready && state.sections.isEmpty()) {
                item { InkEmpty("Nothing read yet", "Chapters you open show up here.", Modifier.padding(top = 32.dp)) }
            }
            state.sections.forEach { section ->
                section.bucket?.let { bucket ->
                    item { InkKicker(bucketName(bucket), Modifier.padding(start = InkSpace.Gutter, top = 18.dp, bottom = 4.dp)) }
                }
                items(section.rows, key = { it.key }) { row ->
                    InkRow(
                        title = row.title,
                        subtitle = "${row.chapterLabel} · ${row.sourceLabel}",
                        onClick = { vm.onEvent(HistoryEvent.Resume(row.key)) },
                        leading = {
                            InkImage(
                                row.cover,
                                Modifier.size(44.dp, 64.dp).clip(InkShapes.Tile).border(1.dp, Ink.colors.hairline, InkShapes.Tile),
                                row.coverBlurred,
                            )
                        },
                        trailing = {
                            InkIconButton(
                                InkIcons.Close,
                                "Remove from history",
                                { vm.onEvent(HistoryEvent.RemoveTitle(row.key)) },
                                tint = Ink.colors.muted,
                            )
                        },
                    )
                }
            }
        }
        val undo = state.undo
        UndoNote(
            undo?.id,
            if (undo?.removedRows == 1) "Removed from history" else "${undo?.removedRows ?: 0} removed from history",
            { vm.onEvent(HistoryEvent.UndoRemoval(it)) },
            { vm.onEvent(HistoryEvent.UndoDismissed(it)) },
            Modifier.align(Alignment.BottomCenter),
        )
        // A note waits while the Undo is up, so the two never sit on each other.
        PageNote(state.message.takeIf { undo == null }, Modifier.align(Alignment.BottomCenter)) {
            vm.onEvent(HistoryEvent.MessageShown(it))
        }
        ChapterQuestion(
            state.chapterChoices,
            { vm.onEvent(HistoryEvent.ChooseChapter(it)) },
            { vm.onEvent(HistoryEvent.DismissChapterChoices) },
        )
    }
}

private fun bucketName(bucket: RecencyBucket): String =
    when (bucket) {
        RecencyBucket.Today -> "Today"
        RecencyBucket.Yesterday -> "Yesterday"
        RecencyBucket.ThisWeek -> "This week"
        RecencyBucket.LastWeek -> "Last week"
        RecencyBucket.ThisMonth -> "This month"
        RecencyBucket.LastMonth -> "Last month"
        is RecencyBucket.Month -> MONTHS[(bucket.month - 1).coerceIn(0, 11)] + if (bucket.showYear) " ${bucket.year}" else ""
    }

private val MONTHS =
    listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
