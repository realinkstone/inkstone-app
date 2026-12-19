package moe.boundless.ui.app.updates

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.updates_clear_badges
import moe.boundless.ui.app.resources.updates_clear_badges_note
import moe.boundless.ui.app.resources.updates_clear_cancel
import moe.boundless.ui.app.resources.updates_clear_feed
import moe.boundless.ui.app.resources.updates_clear_feed_note
import moe.boundless.ui.app.resources.updates_clear_message
import moe.boundless.ui.app.resources.updates_clear_title
import moe.boundless.ui.app.resources.updates_done
import moe.boundless.ui.app.resources.updates_options_clear
import moe.boundless.ui.app.resources.updates_options_clear_note
import moe.boundless.ui.app.resources.updates_options_group
import moe.boundless.ui.app.resources.updates_options_group_note
import moe.boundless.ui.app.resources.updates_options_limit
import moe.boundless.ui.app.resources.updates_options_title
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * The feed options: how many titles it keeps, whether each day has a heading, and a clear that asks first. A choice sends its event
 * at once and the list behind the sheet follows, so the reader sees what it does.
 */
@Composable
internal fun UpdatesOptionsSheet(
    state: UpdatesUiState,
    onEvent: (UpdatesEvent) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(UpdatesTags.OPTIONS),
        title = stringResource(Res.string.updates_options_title),
        animate = animate,
        headerActions = {
            MintTextAction(
                stringResource(Res.string.updates_done),
                onDismiss,
                Modifier.testTag(UpdatesTags.OPTIONS_DONE),
                tone = MintTone.Accent,
            )
        },
    ) {
        MonoLabel(stringResource(Res.string.updates_options_limit), Modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() })
        MintChoices(
            options = UpdatesRules.limits,
            selected = state.limit,
            label = { it.toString() },
            onSelect = { onEvent(UpdatesEvent.SetLimit(it)) },
            optionModifier = { Modifier.testTag(UpdatesTags.limit(it)) },
        )
        MintToggleRow(
            title = stringResource(Res.string.updates_options_group),
            checked = state.groupByDate,
            onChange = { onEvent(UpdatesEvent.SetGroupByDate(it)) },
            modifier = Modifier.padding(top = 10.dp).testTag(UpdatesTags.GROUP),
            note = stringResource(Res.string.updates_options_group_note),
        )
        MintActionRow(
            text = stringResource(Res.string.updates_options_clear),
            onClick = onClear,
            modifier = Modifier.testTag(UpdatesTags.CLEAR),
            note = stringResource(Res.string.updates_options_clear_note),
        )
    }
}

/** The question before the feed is emptied: the feed alone, or the feed and the new episode badges of the Library too. */
@Composable
internal fun ClearFeedDialog(
    onClear: (alsoBadges: Boolean) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintDialog(
        title = stringResource(Res.string.updates_clear_title),
        onDismiss = onDismiss,
        modifier = Modifier.testTag(UpdatesTags.CLEAR_DIALOG),
        message = stringResource(Res.string.updates_clear_message),
        animate = animate,
        content = {
            MintActionRow(
                text = stringResource(Res.string.updates_clear_feed),
                onClick = { onClear(false) },
                modifier = Modifier.testTag(UpdatesTags.CLEAR_FEED),
                note = stringResource(Res.string.updates_clear_feed_note),
            )
            MintActionRow(
                text = stringResource(Res.string.updates_clear_badges),
                onClick = { onClear(true) },
                modifier = Modifier.testTag(UpdatesTags.CLEAR_BADGES),
                note = stringResource(Res.string.updates_clear_badges_note),
            )
        },
    ) {
        MintTextAction(
            stringResource(Res.string.updates_clear_cancel),
            onDismiss,
            Modifier.testTag(UpdatesTags.CLEAR_CANCEL),
            tone = MintTone.Dim,
        )
    }
}
