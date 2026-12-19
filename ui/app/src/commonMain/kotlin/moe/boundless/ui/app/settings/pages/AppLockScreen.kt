package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.feature.security.applock.AppLockEvent
import moe.boundless.feature.security.applock.AppLockStage
import moe.boundless.feature.security.applock.AppLockUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.applock_cancel
import moe.boundless.ui.app.resources.applock_change_pin
import moe.boundless.ui.app.resources.applock_change_title
import moe.boundless.ui.app.resources.applock_confirm_title
import moe.boundless.ui.app.resources.applock_create_title
import moe.boundless.ui.app.resources.applock_delete
import moe.boundless.ui.app.resources.applock_grace_always
import moe.boundless.ui.app.resources.applock_grace_minutes
import moe.boundless.ui.app.resources.applock_grace_never
import moe.boundless.ui.app.resources.applock_grace_note_always
import moe.boundless.ui.app.resources.applock_grace_note_many
import moe.boundless.ui.app.resources.applock_grace_note_never
import moe.boundless.ui.app.resources.applock_grace_note_one
import moe.boundless.ui.app.resources.applock_hide_switcher
import moe.boundless.ui.app.resources.applock_hide_switcher_note
import moe.boundless.ui.app.resources.applock_lock_after
import moe.boundless.ui.app.resources.applock_main_note
import moe.boundless.ui.app.resources.applock_screenshots
import moe.boundless.ui.app.resources.applock_screenshots_allow
import moe.boundless.ui.app.resources.applock_screenshots_always
import moe.boundless.ui.app.resources.applock_screenshots_note_allow
import moe.boundless.ui.app.resources.applock_screenshots_note_always
import moe.boundless.ui.app.resources.applock_screenshots_note_safety
import moe.boundless.ui.app.resources.applock_screenshots_safety
import moe.boundless.ui.app.resources.applock_title
import moe.boundless.ui.app.resources.applock_use_biometric
import moe.boundless.ui.app.settings.MintPinDots
import moe.boundless.ui.app.settings.MintPinKeypad
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** The App lock page in Mint: the lock, its PIN and what covers the app while it is away; the PIN pad takes the page while one is chosen. */
@Composable
public fun AppLockScreen(
    state: AppLockUiState,
    onEvent: (AppLockEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    offersScreenshots: Boolean = false,
    biometricMissingNote: String? = null,
    mainNote: String? = null,
) {
    Box(modifier.fillMaxSize().testTag("applock_list")) {
        MintSettingsPage(stringResource(Res.string.applock_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            if (state.stage ==
                AppLockStage.Settings
            ) {
                Settings(state, onEvent, offersScreenshots, biometricMissingNote, mainNote)
            } else {
                PinChoice(state, onEvent)
            }
        }
    }
}

@Composable
private fun Settings(
    state: AppLockUiState,
    onEvent: (AppLockEvent) -> Unit,
    offersScreenshots: Boolean,
    biometricMissingNote: String?,
    mainNote: String?,
) {
    MintToggleRow(
        stringResource(Res.string.applock_title),
        state.isEnabled,
        { onEvent(AppLockEvent.SetEnabled(it)) },
        Modifier.testTag("applock_enabled"),
    )
    MintBody(mainNote ?: stringResource(Res.string.applock_main_note, state.biometricName), color = MintColors.Dim)
    if (state.isEnabled) {
        MintSection(stringResource(Res.string.applock_change_pin))
        if (state.biometricAvailable) {
            MintToggleRow(
                stringResource(Res.string.applock_use_biometric, state.biometricName),
                state.useBiometric,
                { onEvent(AppLockEvent.SetUseBiometric(it)) },
                Modifier.testTag("applock_biometric"),
            )
        }
        if (!state.biometricAvailable && biometricMissingNote != null) MintBody(biometricMissingNote, color = MintColors.Dim)
        MintActionRow(
            stringResource(Res.string.applock_change_pin),
            { onEvent(AppLockEvent.StartChangePin) },
            Modifier.testTag("applock_change_pin"),
        )
        MintSection(stringResource(Res.string.applock_lock_after))
        val names =
            AppLockSettings.GRACE_CHOICES.associateWith {
                when (it) {
                    AppLockSettings.GRACE_NEVER -> stringResource(Res.string.applock_grace_never)
                    AppLockSettings.GRACE_ALWAYS -> stringResource(Res.string.applock_grace_always)
                    else -> stringResource(Res.string.applock_grace_minutes, it)
                }
            }
        MintChoices(
            AppLockSettings.GRACE_CHOICES,
            state.graceMinutes,
            { names.getValue(it) },
            { onEvent(AppLockEvent.SetGrace(it)) },
            Modifier.testTag("applock_grace"),
            optionModifier = { Modifier.testTag("applock_grace_$it") },
        )
        MintBody(
            stringResource(
                when (state.graceMinutes) {
                    AppLockSettings.GRACE_ALWAYS -> Res.string.applock_grace_note_always
                    AppLockSettings.GRACE_NEVER -> Res.string.applock_grace_note_never
                    1 -> Res.string.applock_grace_note_one
                    else -> Res.string.applock_grace_note_many
                },
                state.graceMinutes,
            ),
            Modifier.padding(top = 6.dp),
            color = MintColors.Dim,
        )
    }
    MintSection(stringResource(Res.string.applock_hide_switcher))
    MintToggleRow(
        stringResource(Res.string.applock_hide_switcher),
        state.hideInAppSwitcher,
        { onEvent(AppLockEvent.SetHideInAppSwitcher(it)) },
        Modifier.testTag("applock_hide_switcher"),
    )
    MintBody(stringResource(Res.string.applock_hide_switcher_note), color = MintColors.Dim)
    if (offersScreenshots) Screenshots(state, onEvent)
}

/** Where the system can block screen capture (Android). */
@Composable
private fun Screenshots(
    state: AppLockUiState,
    onEvent: (AppLockEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.applock_screenshots))
    val names =
        ScreenshotPolicy.entries.associateWith {
            stringResource(
                when (it) {
                    ScreenshotPolicy.Allow -> Res.string.applock_screenshots_allow
                    ScreenshotPolicy.BlockBySafety -> Res.string.applock_screenshots_safety
                    ScreenshotPolicy.BlockAlways -> Res.string.applock_screenshots_always
                },
            )
        }
    MintChoices(
        ScreenshotPolicy.entries,
        state.screenshotPolicy,
        { names.getValue(it) },
        { onEvent(AppLockEvent.SetScreenshotPolicy(it)) },
        Modifier.testTag("applock_screenshots"),
    )
    MintBody(
        stringResource(
            when (state.screenshotPolicy) {
                ScreenshotPolicy.Allow -> Res.string.applock_screenshots_note_allow
                ScreenshotPolicy.BlockBySafety -> Res.string.applock_screenshots_note_safety
                ScreenshotPolicy.BlockAlways -> Res.string.applock_screenshots_note_always
            },
        ),
        Modifier.padding(top = 6.dp),
        color = MintColors.Dim,
    )
}

@Composable
private fun PinChoice(
    state: AppLockUiState,
    onEvent: (AppLockEvent) -> Unit,
) {
    val title =
        when {
            state.confirming -> Res.string.applock_confirm_title
            state.stage == AppLockStage.ChangingPin -> Res.string.applock_change_title
            else -> Res.string.applock_create_title
        }
    Column(Modifier.fillMaxWidth().testTag("applock_pin_choice"), horizontalAlignment = Alignment.CenterHorizontally) {
        MonoLabel(stringResource(title), Modifier.padding(top = 12.dp), MintColors.Bone)
        MintPinDots(state.dots, Modifier.padding(top = 20.dp))
        MintBody(state.error ?: "", Modifier.padding(top = 14.dp).testTag("applock_error"), color = MintColors.ErrorInk)
        MintPinKeypad(
            true,
            { onEvent(AppLockEvent.Digit(it)) },
            { onEvent(AppLockEvent.Backspace) },
            stringResource(Res.string.applock_delete),
            Modifier.padding(top = 12.dp),
        )
        MintTextAction(
            stringResource(Res.string.applock_cancel),
            { onEvent(AppLockEvent.CancelPin) },
            Modifier.padding(top = 12.dp).testTag("applock_cancel"),
            tone = MintTone.Dim,
        )
    }
}
