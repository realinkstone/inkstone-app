package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.feature.security.parental.ParentalEvent
import moe.boundless.feature.security.parental.ParentalPending
import moe.boundless.feature.security.parental.ParentalStage
import moe.boundless.feature.security.parental.ParentalUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.parental_blocked_genres
import moe.boundless.ui.app.resources.parental_cancel
import moe.boundless.ui.app.resources.parental_change_pin
import moe.boundless.ui.app.resources.parental_change_title
import moe.boundless.ui.app.resources.parental_confirm_disable
import moe.boundless.ui.app.resources.parental_confirm_reset
import moe.boundless.ui.app.resources.parental_create_title
import moe.boundless.ui.app.resources.parental_delete
import moe.boundless.ui.app.resources.parental_disable
import moe.boundless.ui.app.resources.parental_disable_note
import moe.boundless.ui.app.resources.parental_disable_title
import moe.boundless.ui.app.resources.parental_ends
import moe.boundless.ui.app.resources.parental_enter_pin
import moe.boundless.ui.app.resources.parental_hours
import moe.boundless.ui.app.resources.parental_hours_note
import moe.boundless.ui.app.resources.parental_keyword_add
import moe.boundless.ui.app.resources.parental_keyword_hint
import moe.boundless.ui.app.resources.parental_keyword_note
import moe.boundless.ui.app.resources.parental_pin_confirm
import moe.boundless.ui.app.resources.parental_pin_hint
import moe.boundless.ui.app.resources.parental_remove
import moe.boundless.ui.app.resources.parental_reset
import moe.boundless.ui.app.resources.parental_reset_body
import moe.boundless.ui.app.resources.parental_reset_title
import moe.boundless.ui.app.resources.parental_setup_action
import moe.boundless.ui.app.resources.parental_setup_note
import moe.boundless.ui.app.resources.parental_starts
import moe.boundless.ui.app.resources.parental_title
import moe.boundless.ui.app.settings.MintPinDots
import moe.boundless.ui.app.settings.MintPinKeypad
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.app.settings.MintTimeRow
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * The Parental controls page in Mint: a PIN guarded reading-hours window and genre keyword blocklist. Every stage lives on this one
 * page: set up, locked, choosing a PIN, and the settings.
 */
@Composable
public fun ParentalScreen(
    state: ParentalUiState,
    onEvent: (ParentalEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    Box(modifier.fillMaxSize()) {
        MintSettingsPage(stringResource(Res.string.parental_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            when (state.stage) {
                ParentalStage.Setup -> Setup(onEvent)
                ParentalStage.Locked -> Locked(state, onEvent)
                ParentalStage.CreatingPin, ParentalStage.ChangingPin -> Choosing(state, onEvent)
                ParentalStage.Unlocked -> Unlocked(state, onEvent)
            }
        }
    }
    val pending = state.pending
    if (pending != null) {
        val reset = pending == ParentalPending.Reset
        MintDialog(
            stringResource(if (reset) Res.string.parental_reset_title else Res.string.parental_disable_title),
            { onEvent(ParentalEvent.DismissPending) },
            message = stringResource(if (reset) Res.string.parental_reset_body else Res.string.parental_disable_note),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.parental_cancel), { onEvent(ParentalEvent.DismissPending) })
            MintTextAction(
                stringResource(if (reset) Res.string.parental_confirm_reset else Res.string.parental_confirm_disable),
                { onEvent(ParentalEvent.ConfirmPending) },
                Modifier.testTag("parental_confirm"),
                tone = MintTone.Error,
            )
        }
    }
}

@Composable
private fun Setup(onEvent: (ParentalEvent) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("parental_setup")) {
        MintBody(stringResource(Res.string.parental_setup_note), Modifier.padding(top = 8.dp))
        MintButton(
            stringResource(Res.string.parental_setup_action),
            { onEvent(ParentalEvent.StartSetup) },
            Modifier.padding(top = 28.dp).testTag("parental_setup_action"),
        )
    }
}

@Composable
private fun Locked(
    state: ParentalUiState,
    onEvent: (ParentalEvent) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("parental_locked"), horizontalAlignment = Alignment.CenterHorizontally) {
        MonoLabel(stringResource(Res.string.parental_enter_pin), Modifier.padding(top = 12.dp), MintColors.Bone)
        MintPinDots(state.dots, Modifier.padding(top = 16.dp))
        MintBody(state.error ?: "", Modifier.padding(top = 10.dp).testTag("parental_error"), color = MintColors.ErrorInk)
        MintPinKeypad(
            !state.keypadLocked,
            { onEvent(ParentalEvent.Digit(it)) },
            { onEvent(ParentalEvent.Backspace) },
            stringResource(Res.string.parental_delete),
            Modifier.padding(top = 8.dp),
        )
        if (state.verifying != null) {
            MintTextAction(
                stringResource(Res.string.parental_cancel),
                { onEvent(ParentalEvent.CancelPin) },
                Modifier.padding(top = 12.dp).testTag("parental_cancel"),
                tone = MintTone.Dim,
            )
        } else {
            MintTextAction(
                stringResource(Res.string.parental_reset),
                { onEvent(ParentalEvent.AskReset) },
                Modifier.padding(top = 12.dp).testTag("parental_reset"),
                tone = MintTone.Accent,
            )
        }
    }
}

@Composable
private fun Choosing(
    state: ParentalUiState,
    onEvent: (ParentalEvent) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("parental_pin_choice"), horizontalAlignment = Alignment.CenterHorizontally) {
        MonoLabel(
            stringResource(
                if (state.stage ==
                    ParentalStage.ChangingPin
                ) {
                    Res.string.parental_change_title
                } else {
                    Res.string.parental_create_title
                },
            ),
            Modifier.padding(top = 12.dp),
            MintColors.Bone,
        )
        MintBody(
            stringResource(if (state.confirming) Res.string.parental_pin_confirm else Res.string.parental_pin_hint),
            Modifier.padding(top = 8.dp),
            color = MintColors.Dim,
        )
        MintPinDots(state.dots, Modifier.padding(top = 16.dp))
        MintBody(state.error ?: "", Modifier.padding(top = 10.dp).testTag("parental_error"), color = MintColors.ErrorInk)
        MintPinKeypad(
            true,
            { onEvent(ParentalEvent.Digit(it)) },
            { onEvent(ParentalEvent.Backspace) },
            stringResource(Res.string.parental_delete),
            Modifier.padding(top = 8.dp),
        )
        MintTextAction(
            stringResource(Res.string.parental_cancel),
            { onEvent(ParentalEvent.CancelPin) },
            Modifier.padding(top = 12.dp).testTag("parental_cancel"),
            tone = MintTone.Dim,
        )
    }
}

@Composable
private fun Unlocked(
    state: ParentalUiState,
    onEvent: (ParentalEvent) -> Unit,
) {
    MintToggleRow(
        stringResource(Res.string.parental_hours),
        state.readingHoursEnabled,
        { onEvent(ParentalEvent.SetReadingHours(it)) },
        Modifier.testTag("parental_hours"),
    )
    if (state.readingHoursEnabled) {
        MintTimeRow(
            stringResource(Res.string.parental_starts),
            state.startMinute,
            { onEvent(ParentalEvent.SetStart(it)) },
            tag = "parental_start",
        )
        MintTimeRow(stringResource(Res.string.parental_ends), state.endMinute, { onEvent(ParentalEvent.SetEnd(it)) }, tag = "parental_end")
    }
    MintBody(stringResource(Res.string.parental_hours_note), color = MintColors.Dim)

    MintSection(stringResource(Res.string.parental_blocked_genres))
    var keyword by remember { mutableStateOf("") }
    MintTextField(
        keyword,
        { keyword = it },
        placeholder = stringResource(Res.string.parental_keyword_hint),
        fieldModifier = Modifier.testTag("parental_keyword_field"),
    )
    MintTextAction(
        stringResource(Res.string.parental_keyword_add),
        {
            onEvent(ParentalEvent.AddKeyword(keyword))
            keyword = ""
        },
        Modifier.testTag("parental_keyword_add"),
        tone = MintTone.Accent,
        enabled = keyword.isNotBlank(),
    )
    MintBody(stringResource(Res.string.parental_keyword_note), color = MintColors.Dim)
    for (word in state.keywords) {
        MintLineRow(word.replaceFirstChar { it.uppercase() }) {
            MintTextAction(
                stringResource(Res.string.parental_remove),
                { onEvent(ParentalEvent.RemoveKeyword(word)) },
                Modifier.testTag("parental_remove_$word"),
                tone = MintTone.Error,
            )
        }
    }
    MintSection(stringResource(Res.string.parental_change_pin))
    MintActionRow(
        stringResource(Res.string.parental_change_pin),
        { onEvent(ParentalEvent.StartChangePin) },
        Modifier.testTag("parental_change_pin"),
    )
    MintTextAction(
        stringResource(Res.string.parental_disable),
        { onEvent(ParentalEvent.AskDisable) },
        Modifier.testTag("parental_disable"),
        tone = MintTone.Error,
    )
    MintBody(stringResource(Res.string.parental_disable_note), color = MintColors.Dim)
}
