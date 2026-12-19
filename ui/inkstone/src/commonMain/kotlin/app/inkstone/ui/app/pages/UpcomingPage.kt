package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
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
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.feature.library.tabs.UpcomingDay
import moe.boundless.feature.library.tabs.UpcomingDestination
import moe.boundless.feature.library.tabs.UpcomingEmpty
import moe.boundless.feature.library.tabs.UpcomingEvent
import moe.boundless.feature.library.tabs.UpcomingRow
import moe.boundless.feature.library.tabs.UpcomingViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * When saved titles should get their next chapter, worked out from the dates of the chapters they already have: late ones first,
 * then day by day, then the ones that went quiet.
 */
@Composable
internal fun UpcomingPage(nav: InkNavigator) {
    val vm = koinViewModel<UpcomingViewModel>()
    val state by vm.state.collectAsState()
    DisposableEffect(vm) {
        vm.onEvent(UpcomingEvent.ScreenStarted)
        onDispose { vm.onEvent(UpcomingEvent.ScreenStopped) }
    }
    NavEffect(state.navRequest, { vm.onEvent(UpcomingEvent.NavHandled(it)) }) { d ->
        when (d) {
            is UpcomingDestination.OpenSeries -> nav.push(InkPage.Series(d.series))

            // The engine's Upcoming options are not part of Inkstone's Settings.
            UpcomingDestination.OpenSettings -> Unit
        }
    }
    val open: (UpcomingRow) -> Unit = { vm.onEvent(UpcomingEvent.OpenTitle(it.series)) }
    val hide: (UpcomingRow) -> Unit = { vm.onEvent(UpcomingEvent.HideTitle(it.series, it.title)) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                InkPageHead(
                    kicker = if (state.shown == 1) "1 title expected" else "${state.shown} titles expected",
                    lead = "Coming",
                    seal = "next.",
                    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
                    note = "Guessed from when each title's chapters came out before.",
                )
            }
            state.undo?.let { undo ->
                item(key = "undo") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText("${undo.title} is hidden here.", style = InkText.small(), modifier = Modifier.weight(1f))
                        InkButton("Undo", { vm.onEvent(UpcomingEvent.UndoHide(undo.id)) }, kind = InkButtonKind.Ghost)
                    }
                }
            }
            if (state.isLoaded && state.empty != UpcomingEmpty.None) {
                item { EmptyUpcoming(state.empty) { nav.select(app.inkstone.ui.app.InkTab.Library) } }
            }
            if (state.late.isNotEmpty()) {
                item(key = "late") { Section("Late") }
                items(state.late, key = { "late-${it.series}" }) { row -> UpcomingItem(row, open, hide) }
            }
            state.days.forEach { day ->
                item(key = "day-${day.epochDay}") { Section(dayTitle(day)) }
                items(day.rows, key = { "day-${day.epochDay}-${it.series}" }) { row -> UpcomingItem(row, open, hide) }
            }
            if (state.stalled.isNotEmpty()) {
                item(key = "stalled") { Section("Gone quiet") }
                items(state.stalled, key = { "stalled-${it.series}" }) { row -> UpcomingItem(row, open, hide) }
            }
        }
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { vm.onEvent(UpcomingEvent.MessageShown(it)) }
    }
}

@Composable
private fun Section(title: String) {
    InkKicker(title, Modifier.padding(start = InkSpace.Gutter, top = 18.dp, bottom = 4.dp))
}

@Composable
private fun UpcomingItem(
    row: UpcomingRow,
    onOpen: (UpcomingRow) -> Unit,
    onHide: (UpcomingRow) -> Unit,
) {
    InkRow(
        title = row.title,
        subtitle = "${whenLine(row)} · ${row.sourceLabel}",
        onClick = { onOpen(row) },
        leading = { RowCover(row.coverUrl, row.series.sourceId, row.coverHeaders, blurred = false) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SurePill(row.confidence)
                Spacer(Modifier.width(4.dp))
                InkIconButton(InkIcons.Close, "Hide ${row.title} here", { onHide(row) }, tint = Ink.colors.muted)
            }
        },
    )
}

/** How sure the guess is, as a small pill: steady, likely or a guess. */
@Composable
private fun SurePill(confidence: ReleaseConfidence) {
    val c = Ink.colors
    val (word, tint) =
        when (confidence) {
            ReleaseConfidence.High -> "steady" to c.seal
            ReleaseConfidence.Medium -> "likely" to c.text
            ReleaseConfidence.Low -> "a guess" to c.muted
        }
    BasicText(
        word,
        style = InkText.kicker().copy(color = tint),
        modifier = Modifier.clip(InkShapes.Pill).background(c.wash).padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun EmptyUpcoming(
    empty: UpcomingEmpty,
    onLibrary: () -> Unit,
) {
    val (title, body) =
        when (empty) {
            UpcomingEmpty.NothingPredicted -> {
                "No guesses yet" to
                    "Save titles and let Inkstone check them for a while. Once a title has a few dated chapters, its next one shows here."
            }

            UpcomingEmpty.AllHidden -> {
                "Everything is hidden" to "Every title with a guess was hidden from this list."
            }

            UpcomingEmpty.NothingSoon -> {
                "Nothing soon" to "No saved title is expected in the next few weeks."
            }

            UpcomingEmpty.None -> {
                return
            }
        }
    Column(Modifier.padding(top = 32.dp)) {
        InkEmpty(title, body, action = if (empty == UpcomingEmpty.NothingPredicted) "Open the library" else null, onAction = onLibrary)
    }
}

private fun whenLine(row: UpcomingRow): String {
    val d = row.daysAway
    val day =
        when {
            row.onHiatus -> "On hiatus"
            d < -1 -> "${-d} days late"
            d == -1 -> "A day late"
            d == 0 -> "Today"
            d == 1 -> "Tomorrow"
            else -> "In $d days"
        }
    val spread = if (row.windowDays > 0 && !row.onHiatus) ", give or take ${row.windowDays} d" else ""
    val rhythm =
        if (row.intervalDays == 1) {
            "daily"
        } else if (row.intervalDays == 7) {
            "weekly"
        } else {
            "every ${row.intervalDays} days"
        }
    return "$day$spread · $rhythm"
}

private fun dayTitle(day: UpcomingDay): String =
    when (day.daysAway) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> "${WEEKDAYS[(day.weekday - 1).coerceIn(0, 6)]} · in ${day.daysAway} days"
    }

private val WEEKDAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
