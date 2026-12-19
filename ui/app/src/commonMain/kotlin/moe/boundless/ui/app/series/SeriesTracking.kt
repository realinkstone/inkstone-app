package moe.boundless.ui.app.series

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.feature.tracking.screen.TrackCardEvent
import moe.boundless.feature.tracking.screen.TrackCardRow
import moe.boundless.feature.tracking.screen.TrackCardUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search
import moe.boundless.ui.app.resources.series_cancel
import moe.boundless.ui.app.resources.series_save
import moe.boundless.ui.app.resources.track_date_hint
import moe.boundless.ui.app.resources.track_finished
import moe.boundless.ui.app.resources.track_link
import moe.boundless.ui.app.resources.track_link_all
import moe.boundless.ui.app.resources.track_linking
import moe.boundless.ui.app.resources.track_no_results
import moe.boundless.ui.app.resources.track_none
import moe.boundless.ui.app.resources.track_not_on_list
import moe.boundless.ui.app.resources.track_open_page
import moe.boundless.ui.app.resources.track_open_settings
import moe.boundless.ui.app.resources.track_progress
import moe.boundless.ui.app.resources.track_reconnect
import moe.boundless.ui.app.resources.track_refreshing
import moe.boundless.ui.app.resources.track_remove
import moe.boundless.ui.app.resources.track_remove_body
import moe.boundless.ui.app.resources.track_remove_title
import moe.boundless.ui.app.resources.track_score
import moe.boundless.ui.app.resources.track_search_hint
import moe.boundless.ui.app.resources.track_search_title
import moe.boundless.ui.app.resources.track_signed_out
import moe.boundless.ui.app.resources.track_started
import moe.boundless.ui.app.resources.track_status
import moe.boundless.ui.app.resources.track_title
import moe.boundless.ui.app.resources.track_unlink
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * The tracking part of the Info page: each connected tracker on a line with where the title stands there, a tap to edit it, or Link
 * while it is not linked. Without an account or a tracker it says so and [onSetUp] opens the Tracking settings.
 */
@Composable
internal fun TrackingSection(
    state: TrackCardUiState,
    title: String,
    onEvent: (TrackCardEvent) -> Unit,
    onSetUp: (() -> Unit)?,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(stringResource(Res.string.track_title), Modifier.weight(1f))
            if (state.refreshing) MonoLabel(stringResource(Res.string.track_refreshing))
            if (state.linkAllCandidates.size > 1) {
                MintTextAction(stringResource(Res.string.track_link_all), { onEvent(TrackCardEvent.LinkAll) }, Modifier.offset(x = 6.dp))
            }
        }
        when {
            !state.signedIn || state.rows.isEmpty() -> {
                val words = if (!state.signedIn) Res.string.track_signed_out else Res.string.track_none
                BasicText(stringResource(words), Modifier.padding(top = 8.dp), style = MintType.body(fonts))
                if (onSetUp !=
                    null
                ) {
                    MintTextAction(
                        stringResource(Res.string.track_open_settings),
                        onSetUp,
                        Modifier.padding(top = 4.dp).offset(x = (-6).dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            else -> {
                state.rows.forEach { row -> TrackerLine(row, title, onEvent, onSetUp) }
            }
        }
    }
    TrackingOverlays(state, title, onEvent)
}

@Composable
private fun TrackerLine(
    row: TrackCardRow,
    title: String,
    onEvent: (TrackCardEvent) -> Unit,
    onSetUp: (() -> Unit)?,
) {
    val fonts = LocalMintFonts.current
    val open: (() -> Unit)? =
        when {
            row.needsReauth -> onSetUp
            row.isLinked -> ({ onEvent(TrackCardEvent.OpenEditor(row.tracker)) })
            else -> ({ onEvent(TrackCardEvent.OpenSearch(row.tracker, title)) })
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText(row.tracker.displayName, Modifier.weight(1f), style = MintType.title(fonts), maxLines = 1)
        val entry = row.entry
        val summary =
            when {
                row.needsReauth -> stringResource(Res.string.track_reconnect)
                !row.isLinked -> stringResource(Res.string.track_link)
                entry == null || !entry.onList -> stringResource(Res.string.track_not_on_list)
                else -> trackSummary(row)
            }
        MonoLabel(summary, color = if (row.isLinked && !row.needsReauth) MintColors.Bone else MintColors.Dim)
    }
}

/** "Reading / 11 ch / 84/100": the status, how far, and the score, each left out when the tracker has none. */
@Composable
private fun trackSummary(row: TrackCardRow): String {
    val entry = row.entry ?: return ""
    return listOfNotNull(
        entry.status?.label,
        entry.progress?.takeIf { it > 0 && row.tracker.savesProgress }?.let { "$it ch" },
        row.scoreFormat.label(entry.score),
    ).joinToString(" / ")
}

@Composable
private fun TrackingOverlays(
    state: TrackCardUiState,
    title: String,
    onEvent: (TrackCardEvent) -> Unit,
) {
    state.search?.let { search ->
        var query by remember(search.tracker) { mutableStateOf(search.query.ifEmpty { title }) }
        MintSheet(
            { onEvent(TrackCardEvent.CloseSearch) },
            title = stringResource(Res.string.track_search_title, search.tracker.displayName),
            doneLabel = stringResource(Res.string.series_cancel),
        ) {
            MintTextField(
                query,
                { query = it },
                Modifier.fillMaxWidth(),
                placeholder = stringResource(Res.string.track_search_hint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onEvent(TrackCardEvent.Search(query)) }),
                trailing = { MintTextAction(stringResource(Res.string.search), { onEvent(TrackCardEvent.Search(query)) }) },
            )
            search.error?.let { MonoLabel(it, Modifier.padding(top = 10.dp), color = MintColors.Error, maxLines = 3) }
            if (search.loading) MonoLabel(stringResource(Res.string.track_refreshing), Modifier.padding(top = 10.dp))
            if (!search.loading && search.results.isEmpty() && search.error == null && search.query.isNotEmpty()) {
                MonoLabel(stringResource(Res.string.track_no_results), Modifier.padding(top = 10.dp))
            }
            search.results.forEach { result ->
                val note =
                    listOfNotNull(
                        result.format,
                        result.year?.toString(),
                        result.totalChapters?.let { "$it ch" },
                    ).joinToString(" / ").ifEmpty { null }
                MintOptionRow(
                    result.title,
                    false,
                    { if (search.linking == null) onEvent(TrackCardEvent.Pick(result)) },
                    note = note,
                    trailing = if (search.linking == result.remoteId) stringResource(Res.string.track_linking) else null,
                )
            }
        }
    }
    state.editing?.let { tracker ->
        val row = state.rows.firstOrNull { it.tracker == tracker }
        if (row != null) EntryEditor(row, onEvent)
    }
    state.pendingRemoval?.let { tracker ->
        MintDialog(
            stringResource(Res.string.track_remove_title, tracker.displayName),
            { onEvent(TrackCardEvent.DismissRemoval) },
            message = stringResource(Res.string.track_remove_body),
        ) {
            MintTextAction(stringResource(Res.string.series_cancel), { onEvent(TrackCardEvent.DismissRemoval) }, tone = MintTone.Dim)
            MintTextAction(stringResource(Res.string.track_remove), { onEvent(TrackCardEvent.ConfirmRemoval) }, tone = MintTone.Error)
        }
    }
}

/** Where the title stands at one tracker: status, progress, score and the dates it keeps. Save sends only what changed. */
@Composable
private fun EntryEditor(
    row: TrackCardRow,
    onEvent: (TrackCardEvent) -> Unit,
) {
    val tracker = row.tracker
    val entry = row.entry
    val format = row.scoreFormat
    var status by remember(entry) { mutableStateOf(entry?.status) }
    var progress by remember(entry) { mutableStateOf((entry?.progress ?: 0).toString()) }
    var score by remember(entry) { mutableStateOf(format.entryText(entry?.score)) }
    var started by remember(entry) { mutableStateOf(entry?.startedAt.orEmpty()) }
    var finished by remember(entry) { mutableStateOf(entry?.completedAt.orEmpty()) }
    val close = { onEvent(TrackCardEvent.CloseEditor) }
    MintSheet(close, title = tracker.displayName, doneLabel = stringResource(Res.string.series_cancel)) {
        Label(stringResource(Res.string.track_status))
        tracker.statuses.forEach { option: LocalTrackStatus ->
            MintOptionRow(option.label, status == option, { status = option })
        }
        if (tracker.savesProgress) {
            Label(stringResource(Res.string.track_progress))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MintTextAction("−", { progress = ((progress.toIntOrNull() ?: 0) - 1).coerceAtLeast(0).toString() })
                MintTextField(
                    progress,
                    { text -> progress = text.filter { it.isDigit() }.take(5) },
                    Modifier.width(96.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                MintTextAction("+", { progress = ((progress.toIntOrNull() ?: 0) + 1).toString() })
            }
        }
        Label(stringResource(Res.string.track_score) + " / " + format.entryScale)
        MintTextField(
            score,
            { score = it.take(5) },
            Modifier.width(120.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        if (tracker.savesStartDate) {
            Label(stringResource(Res.string.track_started))
            MintTextField(
                started,
                { started = it.take(10) },
                Modifier.width(160.dp),
                placeholder = stringResource(Res.string.track_date_hint),
            )
        }
        if (tracker.savesFinishDate) {
            Label(stringResource(Res.string.track_finished))
            MintTextField(
                finished,
                { finished = it.take(10) },
                Modifier.width(160.dp),
                placeholder = stringResource(Res.string.track_date_hint),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.mediaUrl?.let {
                MintTextAction(
                    stringResource(Res.string.track_open_page),
                    { onEvent(TrackCardEvent.OpenTrackerPage(tracker)) },
                )
            }
            MintTextAction(stringResource(Res.string.track_unlink), {
                onEvent(TrackCardEvent.Unlink(tracker))
                close()
            }, tone = MintTone.Dim)
            if (tracker.canRemove && entry?.onList == true) {
                MintTextAction(
                    stringResource(Res.string.track_remove),
                    { onEvent(TrackCardEvent.AskRemoval(tracker)) },
                    tone = MintTone.Dim,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            MintTextAction(stringResource(Res.string.series_save), {
                val typedScore = format.parse(score)
                val patch =
                    TrackEntryPatch(
                        status = status?.takeIf { it != entry?.status },
                        progress = progress.toIntOrNull()?.takeIf { tracker.savesProgress && it != (entry?.progress ?: 0) },
                        score = typedScore?.takeIf { it > 0 && it != entry?.score },
                        clearScore = typedScore == 0 && (entry?.score ?: 0) > 0,
                        startedAt = started.trim().takeIf { DATE.matches(it) && it != entry?.startedAt },
                        completedAt = finished.trim().takeIf { DATE.matches(it) && it != entry?.completedAt },
                    )
                if (!patch.isEmpty) onEvent(TrackCardEvent.Edit(tracker, patch))
                close()
            }, tone = MintTone.Accent)
        }
    }
}

@Composable
private fun Label(text: String) {
    MonoLabel(text, Modifier.padding(top = 18.dp, bottom = 4.dp))
}

private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")
