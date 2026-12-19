package moe.boundless.ui.app.settings.errorlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.LogLevel
import moe.boundless.core.diagnostics.ErrorEntry
import moe.boundless.feature.settings.errorlog.ErrorLogEvent
import moe.boundless.feature.settings.errorlog.ErrorLogUiState
import moe.boundless.feature.settings.errorlog.ReportPurpose
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.errorlog_cancel
import moe.boundless.ui.app.resources.errorlog_clear
import moe.boundless.ui.app.resources.errorlog_confirm_body
import moe.boundless.ui.app.resources.errorlog_confirm_title
import moe.boundless.ui.app.resources.errorlog_copy
import moe.boundless.ui.app.resources.errorlog_copy_message
import moe.boundless.ui.app.resources.errorlog_empty_body
import moe.boundless.ui.app.resources.errorlog_empty_title
import moe.boundless.ui.app.resources.errorlog_entry_many
import moe.boundless.ui.app.resources.errorlog_entry_one
import moe.boundless.ui.app.resources.errorlog_level_crash
import moe.boundless.ui.app.resources.errorlog_level_error
import moe.boundless.ui.app.resources.errorlog_level_info
import moe.boundless.ui.app.resources.errorlog_level_warning
import moe.boundless.ui.app.resources.errorlog_message_copied
import moe.boundless.ui.app.resources.errorlog_share
import moe.boundless.ui.app.resources.errorlog_source_note
import moe.boundless.ui.app.resources.errorlog_source_tag
import moe.boundless.ui.app.resources.errorlog_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Error Log page. */
public object ErrorLogTags {
    public const val SCREEN: String = "errorlog_screen"
    public const val SHARE: String = "errorlog_share"
    public const val COPY: String = "errorlog_copy"
    public const val CLEAR: String = "errorlog_clear"

    public fun entry(id: Long): String = "errorlog_entry_$id"
}

private const val COLLAPSED_LINES = 3

/**
 * The Error Log page in Mint: the problems the app recorded, newest first, with Share, Copy and Clear. [deliver] hands a built report
 * to the platform (the pasteboard or the share sheet); [stamp] writes the time of an entry in the reader's clock.
 */
@Composable
public fun ErrorLogScreen(
    state: ErrorLogUiState,
    onEvent: (ErrorLogEvent) -> Unit,
    onBack: (() -> Unit)?,
    deliver: (ReportPurpose, String) -> Unit,
    stamp: (Long) -> String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    deliverChecked: (suspend (ReportPurpose, String) -> Boolean)? = null,
    onCopyEntry: ((String) -> Boolean)? = null,
) {
    val request = state.report
    LaunchedEffect(request?.id) {
        if (request != null) {
            val delivered =
                deliverChecked?.let { runCatching { it(request.purpose, request.text) }.getOrDefault(false) }
                    ?: runCatching { deliver(request.purpose, request.text) }.isSuccess
            onEvent(ErrorLogEvent.ReportHandled(request.id, delivered))
        }
    }
    var copied by remember { mutableStateOf<Long?>(null) }
    Box(modifier.testTag(ErrorLogTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.errorlog_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            if (state.entries.isEmpty()) {
                MintSection(stringResource(Res.string.errorlog_empty_title))
                MintBody(stringResource(Res.string.errorlog_empty_body), color = MintColors.Dim)
                return@MintSettingsPage
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MintTextAction(
                    stringResource(Res.string.errorlog_share),
                    { onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Share)) },
                    Modifier.testTag(ErrorLogTags.SHARE),
                    tone = MintTone.Accent,
                )
                MintTextAction(
                    stringResource(Res.string.errorlog_copy),
                    { onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Clipboard)) },
                    Modifier.testTag(ErrorLogTags.COPY),
                    tone = MintTone.Accent,
                )
                MintTextAction(
                    stringResource(Res.string.errorlog_clear),
                    { onEvent(ErrorLogEvent.AskClear) },
                    Modifier.testTag(ErrorLogTags.CLEAR),
                    tone = MintTone.Error,
                )
            }
            val days = state.keptDays
            MintSection(
                if (state.entries.size == 1) {
                    stringResource(Res.string.errorlog_entry_one, days)
                } else {
                    stringResource(Res.string.errorlog_entry_many, state.entries.size, days)
                },
            )
            for (entry in state.entries) {
                EntryRow(
                    entry,
                    entry.id in state.expandedIds,
                    { onEvent(ErrorLogEvent.ToggleExpanded(entry.id)) },
                    stamp,
                    onCopyEntry?.let { copy -> { if (copy(entry.message)) copied = (copied ?: 0L) + 1 } },
                )
            }
        }
        if (state.confirmingClear) {
            MintDialog(
                stringResource(Res.string.errorlog_confirm_title),
                { onEvent(ErrorLogEvent.DismissClear) },
                message = stringResource(Res.string.errorlog_confirm_body),
                animate = animate,
            ) {
                MintTextAction(stringResource(Res.string.errorlog_cancel), { onEvent(ErrorLogEvent.DismissClear) }, tone = MintTone.Dim)
                MintTextAction(stringResource(Res.string.errorlog_clear), { onEvent(ErrorLogEvent.ConfirmClear) }, tone = MintTone.Error)
            }
        }
        val copiedText = stringResource(Res.string.errorlog_message_copied)
        MintToast(
            copied,
            copiedText.takeIf { copied != null },
            { copied = null },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
        )
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(ErrorLogEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

@Composable
private fun EntryRow(
    entry: ErrorEntry,
    expanded: Boolean,
    onToggle: () -> Unit,
    stamp: (Long) -> String,
    onCopy: (() -> Unit)?,
) {
    val fonts = LocalMintFonts.current
    val level =
        stringResource(
            when (entry.level) {
                LogLevel.Warning -> Res.string.errorlog_level_warning
                LogLevel.Crash -> Res.string.errorlog_level_crash
                LogLevel.Info -> Res.string.errorlog_level_info
                LogLevel.Error -> Res.string.errorlog_level_error
            },
        ).mintCaps()
    val header = if (entry.count > 1) "$level  ×${entry.count}" else level
    Column(
        Modifier
            .fillMaxWidth()
            .selectable(expanded, role = Role.Button, onClick = onToggle)
            .padding(vertical = 12.dp)
            .testTag(ErrorLogTags.entry(entry.id)),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(header, Modifier.weight(1f), if (entry.level == LogLevel.Warning) MintColors.Body else MintColors.Error)
            MonoLabel(stamp(entry.lastSeenEpochMillis), color = MintColors.Dim)
        }
        entry.source?.let {
            MonoLabel(stringResource(Res.string.errorlog_source_tag, it).mintCaps(), color = MintColors.Body)
            MintBody(stringResource(Res.string.errorlog_source_note), color = MintColors.Dim)
        }
        BasicText(
            entry.message,
            style = MintType.body(fonts).copy(color = MintColors.Bone, fontFamily = FontFamily.Monospace),
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        if (expanded && onCopy != null) {
            MintTextAction(stringResource(Res.string.errorlog_copy_message), onCopy, tone = MintTone.Accent)
        }
    }
}
