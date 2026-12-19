package moe.boundless.feature.security.applock

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.feature.security.DeviceAuth
import moe.boundless.feature.security.SecurityTexts
import moe.boundless.feature.security.pin.PinEntry
import moe.boundless.feature.security.pin.PinGuard

/**
 * State holder of the App Lock page: the main switch, Use Face ID, Change PIN, Lock After, Hide in App Switcher and the Android
 * screenshot policy, and the PIN pad that chooses a PIN twice. Every switch writes at once. Turning the lock off needs no PIN: the
 * owner already got past the lock to be here.
 */
public class AppLockViewModel internal constructor(
    private val preferences: AppLockPreferences,
    private val guard: PinGuard,
    private val auth: DeviceAuth,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<AppLockUiState, AppLockEvent>() {
    private val mutableState = MutableStateFlow(AppLockUiState())
    override val state: StateFlow<AppLockUiState> = mutableState.asStateFlow()
    private var entry = PinEntry()

    init {
        viewModelScope.launch(dispatchers.default) {
            val name = auth.biometricName()
            val available = auth.canUseBiometric()
            preferences.settings.collect { settings -> mutableState.update { it.show(settings, name, available) } }
        }
    }

    override fun onEvent(event: AppLockEvent) {
        when (event) {
            is AppLockEvent.SetEnabled -> {
                setEnabled(event.enabled)
            }

            is AppLockEvent.SetUseBiometric -> {
                write { it.copy(useBiometric = event.enabled) }
            }

            AppLockEvent.StartChangePin -> {
                startPin(AppLockStage.ChangingPin)
            }

            is AppLockEvent.SetGrace -> {
                write { it.copy(graceMinutes = event.minutes) }
            }

            is AppLockEvent.SetHideInAppSwitcher -> {
                write { it.copy(hideInAppSwitcher = event.enabled) }
            }

            is AppLockEvent.SetScreenshotPolicy -> {
                write { it.copy(screenshotPolicy = event.policy) }
            }

            is AppLockEvent.Digit -> {
                digit(event.value)
            }

            AppLockEvent.Backspace -> {
                entry = entry.backspace()
                mutableState.update { it.copy(dots = entry.entered.length) }
            }

            AppLockEvent.CancelPin -> {
                entry = PinEntry()
                mutableState.update { it.copy(stage = AppLockStage.Settings, dots = 0, confirming = false, error = null) }
            }
        }
    }

    private fun setEnabled(enabled: Boolean) {
        if (enabled) {
            // Always a fresh PIN, even if a record exists: it could be a stale one the owner never set on this install.
            startPin(AppLockStage.CreatingPin)
            return
        }
        viewModelScope.launch(dispatchers.default) {
            preferences.update { it.copy(isEnabled = false, needsNewPin = false) }
            guard.clear()
        }
    }

    private fun startPin(stage: AppLockStage) {
        entry = PinEntry()
        mutableState.update { it.copy(stage = stage, dots = 0, confirming = false, error = null) }
    }

    private fun digit(value: Int) {
        val stage = mutableState.value.stage
        if (stage == AppLockStage.Settings) return
        when (val step = entry.push(value)) {
            is PinEntry.Step.Continue -> {
                entry = step.entry
                mutableState.update { it.copy(dots = entry.entered.length, confirming = entry.isConfirming, error = null) }
            }

            PinEntry.Step.Mismatch -> {
                entry = PinEntry()
                mutableState.update { it.copy(dots = 0, confirming = false, error = SecurityTexts.MISMATCH) }
            }

            is PinEntry.Step.Done -> {
                save(step.pin, creating = stage == AppLockStage.CreatingPin)
            }
        }
    }

    private fun save(
        pin: String,
        creating: Boolean,
    ) {
        viewModelScope.launch(dispatchers.default) {
            if (guard.set(pin) is Outcome.Failure) {
                entry = PinEntry()
                mutableState.update { it.copy(dots = 0, confirming = false, error = SecurityTexts.SAVE_FAILED) }
                return@launch
            }
            preferences.update { it.copy(isEnabled = it.isEnabled || creating, needsNewPin = false) }
            entry = PinEntry()
            mutableState.update { it.copy(stage = AppLockStage.Settings, dots = 0, confirming = false, error = null) }
        }
    }

    private fun write(change: (AppLockSettings) -> AppLockSettings) {
        viewModelScope.launch(dispatchers.default) { preferences.update(change) }
    }

    private fun AppLockUiState.show(
        settings: AppLockSettings,
        biometricName: String,
        biometricAvailable: Boolean,
    ): AppLockUiState =
        copy(
            isLoaded = true,
            isEnabled = settings.isEnabled,
            useBiometric = settings.useBiometric,
            biometricName = biometricName,
            biometricAvailable = biometricAvailable,
            graceMinutes = settings.graceMinutes,
            hideInAppSwitcher = settings.hideInAppSwitcher,
            screenshotPolicy = settings.screenshotPolicy,
        )
}
