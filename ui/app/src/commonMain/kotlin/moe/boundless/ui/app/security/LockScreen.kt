package moe.boundless.ui.app.security

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.security.PinLockout
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.lock_cancel
import moe.boundless.ui.app.resources.lock_choose_again
import moe.boundless.ui.app.resources.lock_choose_new
import moe.boundless.ui.app.resources.lock_delete
import moe.boundless.ui.app.resources.lock_eyebrow
import moe.boundless.ui.app.resources.lock_forgot
import moe.boundless.ui.app.resources.lock_needs_new
import moe.boundless.ui.app.resources.lock_no_record_note
import moe.boundless.ui.app.resources.lock_pin_dots
import moe.boundless.ui.app.resources.lock_reset
import moe.boundless.ui.app.resources.lock_set_new_pin
import moe.boundless.ui.app.resources.lock_title
import moe.boundless.ui.app.resources.lock_use_biometric
import moe.boundless.ui.app.settings.MintPinDots
import moe.boundless.ui.app.settings.MintPinKeypad
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLaunchMark
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.stringResource

/** Test tags of the lock screen. */
public object LockTags {
    public const val SCREEN: String = "lock_screen"
    public const val COVER: String = "lock_cover"
    public const val MESSAGE: String = "lock_message"
    public const val BIOMETRIC: String = "lock_biometric"
    public const val FORGOT: String = "lock_forgot"
    public const val SET_NEW_PIN: String = "lock_set_new_pin"
    public const val RESET: String = "lock_reset"
    public const val CANCEL_RESET: String = "lock_cancel_reset"
    public const val CONFIRM_RESET: String = "lock_confirm_reset"
    public const val DOTS: String = "pin_dots"
}

private const val COLUMN_MAX_DP = 480

/**
 * What App Lock asks for, drawn over the app: while [LockUiState.blocksApp] the lock screen (a plain page until the settings are read,
 * so a locked app never shows its content for a frame) and, when Hide in App Switcher is on and the app is not in front, the plain
 * cover. It takes every touch, so nothing reaches the app below. The state and the events are the App Lock gate's.
 */
@Composable
public fun MintLockLayer(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    Box(modifier.fillMaxSize()) {
        if (state.blocksApp) {
            if (state.resolved) {
                LockScreen(state, onEvent, contentPadding, animate)
            } else {
                Box(Modifier.fillMaxSize().background(MintColors.Page).pointerInput(Unit) {})
            }
        }
        if (state.coverShown) SwitcherCover()
    }
}

/** The plain screen over the app in the app switcher, when Hide in App Switcher is on. */
@Composable
private fun SwitcherCover() {
    Box(
        Modifier
            .fillMaxSize()
            .background(MintColors.Page)
            .pointerInput(Unit) {}
            .testTag(LockTags.COVER),
        contentAlignment = Alignment.Center,
    ) {
        MintLaunchMark(Modifier.size(52.dp, 44.dp))
    }
}

@Composable
private fun LockScreen(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
    contentPadding: PaddingValues,
    animate: Boolean,
) {
    val direction = LocalLayoutDirection.current
    val fonts = LocalMintFonts.current
    val entrances = rememberEntrances()
    Box(
        Modifier
            .fillMaxSize()
            .background(MintColors.Page)
            .pointerInput(Unit) {}
            .testTag(LockTags.SCREEN),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = COLUMN_MAX_DP.dp)
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ).verticalScroll(rememberScrollState())
                .padding(horizontal = MintMetrics.Gutter),
        ) {
            Spacer(Modifier.height(28.dp))
            MintLaunchMark(Modifier.size(52.dp, 44.dp).fadeUp(entrances, "mark", 0, animate))
            MonoLabel(stringResource(Res.string.lock_eyebrow), Modifier.padding(top = 22.dp).fadeUp(entrances, "eyebrow", 1, animate))
            FittedHeadline(
                stringResource(Res.string.lock_title),
                Modifier.fillMaxWidth().padding(top = 10.dp),
                largest = 96.sp,
                animate = animate,
            )
            Column(
                Modifier.fillMaxWidth().padding(top = 36.dp).fadeUp(entrances, "body", 2, animate),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val dotsLabel = stringResource(Res.string.lock_pin_dots, state.dots, PinLockout.PIN_LENGTH)
                MintPinDots(
                    state.dots,
                    Modifier.semantics { contentDescription = dotsLabel }.testTag(LockTags.DOTS),
                    PinLockout.PIN_LENGTH,
                )
                BasicText(
                    state.message.orEmpty(),
                    Modifier
                        .padding(vertical = 14.dp)
                        .heightIn(min = 40.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag(LockTags.MESSAGE),
                    style = MintType.body(fonts).copy(color = MintColors.ErrorInk, textAlign = TextAlign.Center),
                )
                Body(state, onEvent)
                if (state.useBiometric && state.biometricAvailable && state.phase != LockPhase.ChoosingNewPin &&
                    state.phase != LockPhase.ChoosingNewPinAgain
                ) {
                    MintTextAction(
                        stringResource(Res.string.lock_use_biometric, state.biometricName),
                        { onEvent(LockEvent.RetryBiometric) },
                        Modifier.padding(top = 16.dp).testTag(LockTags.BIOMETRIC),
                        tone = MintTone.Accent,
                    )
                }
                if (state.phase == LockPhase.Pin) {
                    MintTextAction(
                        stringResource(Res.string.lock_forgot),
                        { onEvent(LockEvent.ForgotPin) },
                        Modifier.padding(top = 8.dp).testTag(LockTags.FORGOT),
                        tone = MintTone.Dim,
                        enabled = !state.authInFlight,
                    )
                }
            }
            Spacer(Modifier.height(contentPadding.calculateBottomPadding() + 28.dp))
        }
    }
}

@Composable
private fun Body(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
) {
    val delete = stringResource(Res.string.lock_delete)
    when (state.phase) {
        LockPhase.Pin -> {
            MintPinKeypad(!state.keypadLocked, { onEvent(LockEvent.Digit(it)) }, { onEvent(LockEvent.Backspace) }, delete)
        }

        LockPhase.ChoosingNewPin, LockPhase.ChoosingNewPinAgain -> {
            Note(stringResource(if (state.phase == LockPhase.ChoosingNewPin) Res.string.lock_choose_new else Res.string.lock_choose_again))
            Spacer(Modifier.height(16.dp))
            MintPinKeypad(true, { onEvent(LockEvent.Digit(it)) }, { onEvent(LockEvent.Backspace) }, delete)
        }

        LockPhase.NeedsNewPin -> {
            Note(stringResource(Res.string.lock_needs_new))
            MintTextAction(
                stringResource(Res.string.lock_set_new_pin),
                { onEvent(LockEvent.ForgotPin) },
                Modifier.padding(top = 12.dp).testTag(LockTags.SET_NEW_PIN),
                tone = MintTone.Accent,
                enabled = !state.authInFlight,
            )
        }

        LockPhase.NoRecord -> {
            MintTextAction(
                stringResource(Res.string.lock_reset),
                { onEvent(LockEvent.AskReset) },
                Modifier.testTag(LockTags.RESET),
                tone = MintTone.Accent,
            )
        }

        LockPhase.ConfirmingReset -> {
            Note(stringResource(Res.string.lock_no_record_note))
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                MintTextAction(
                    stringResource(Res.string.lock_cancel),
                    { onEvent(LockEvent.CancelReset) },
                    Modifier.testTag(LockTags.CANCEL_RESET),
                    tone = MintTone.Dim,
                )
                MintTextAction(
                    stringResource(Res.string.lock_reset),
                    { onEvent(LockEvent.ConfirmReset) },
                    Modifier.testTag(LockTags.CONFIRM_RESET),
                    tone = MintTone.Error,
                )
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    BasicText(
        text,
        Modifier.fillMaxWidth(),
        style =
            MintType
                .body(
                    LocalMintFonts.current,
                ).copy(color = MintColors.Body, textAlign = TextAlign.Center, fontSize = 14.sp, lineHeight = 20.sp),
    )
}
