package moe.boundless.feature.security.parental

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.PinLockout
import moe.boundless.core.preferences.ParentalControlsPreferences
import moe.boundless.feature.security.DeviceAuth
import moe.boundless.feature.security.SecurityTexts
import moe.boundless.feature.security.pin.PinCheck
import moe.boundless.feature.security.pin.PinEntry
import moe.boundless.feature.security.pin.PinGuard

/**
 * State holder of the Parental Controls page: a PIN guarded reading-hours window and genre keyword blocklist. Every stage lives on
 * this one holder, as in the Flutter screen: set up, locked, choosing a PIN, and the settings. The unlock lasts for the run of the
 * app ([ParentalSession]) and is never stored.
 *
 * Resetting from the locked page, for a forgotten PIN, asks the device for its own passcode first. The Flutter app resets with a
 * confirmation alone, which lets anyone holding the phone clear the controls; this does not.
 */
public class ParentalControlsViewModel internal constructor(
    private val preferences: ParentalControlsPreferences,
    private val guard: PinGuard,
    private val session: ParentalSession,
    private val auth: DeviceAuth,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<ParentalUiState, ParentalEvent>() {
    private val mutableState = MutableStateFlow(ParentalUiState())
    override val state: StateFlow<ParentalUiState> = mutableState.asStateFlow()

    private var entry = PinEntry()
    private var typed = ""
    private var busy = false
    private var ticker: Job? = null
    private var idle: Job? = null
    private var disableVerified = false

    init {
        viewModelScope.launch(dispatchers.default) {
            val stage =
                when {
                    session.unlocked.value -> ParentalStage.Unlocked
                    guard.hasRecord() -> ParentalStage.Locked
                    else -> ParentalStage.Setup
                }
            mutableState.update { it.copy(isLoaded = true, stage = stage) }
            if (stage == ParentalStage.Unlocked) touch()
            if (stage == ParentalStage.Locked && guard.lockoutRemainingMillis() > 0) startLockoutTicker()
            launch { session.unlocked.collect { open -> if (!open) relock() } }
            preferences.settings.collect { settings -> mutableState.update { it.show(settings) } }
        }
    }

    // The page is left: the next visit asks for the PIN again.
    override fun onCleared() {
        idle?.cancel()
        session.lock()
        super.onCleared()
    }

    override fun onEvent(event: ParentalEvent) {
        if (session.unlocked.value) touch()
        when (event) {
            ParentalEvent.StartSetup -> {
                startPin(ParentalStage.CreatingPin)
            }

            ParentalEvent.StartChangePin -> {
                askCurrentPin(ParentalVerify.ChangePin)
            }

            is ParentalEvent.Digit -> {
                viewModelScope.launch(dispatchers.default) { digit(event.value) }
            }

            ParentalEvent.Backspace -> {
                backspace()
            }

            ParentalEvent.CancelPin -> {
                cancelPin()
            }

            is ParentalEvent.SetReadingHours -> {
                write { it.copy(readingHoursEnabled = event.enabled) }
            }

            is ParentalEvent.SetStart -> {
                write { it.copy(startMinute = event.minute) }
            }

            is ParentalEvent.SetEnd -> {
                write { it.copy(endMinute = event.minute) }
            }

            is ParentalEvent.AddKeyword -> {
                write { it.withKeyword(event.text) }
            }

            is ParentalEvent.RemoveKeyword -> {
                write { it.withoutKeyword(event.keyword) }
            }

            ParentalEvent.AskDisable -> {
                askCurrentPin(ParentalVerify.Disable)
            }

            ParentalEvent.AskReset -> {
                mutableState.update { it.copy(pending = ParentalPending.Reset) }
            }

            ParentalEvent.DismissPending -> {
                disableVerified = false
                mutableState.update { it.copy(pending = null) }
            }

            ParentalEvent.ConfirmPending -> {
                viewModelScope.launch(dispatchers.default) { confirmPending() }
            }
        }
    }

    private fun startPin(stage: ParentalStage) {
        entry = PinEntry()
        mutableState.update { it.copy(stage = stage, dots = 0, confirming = false, error = null) }
    }

    // Even in an unlocked session, changing the PIN or turning the controls off asks for the current PIN first.
    private fun askCurrentPin(reason: ParentalVerify) {
        if (mutableState.value.stage != ParentalStage.Unlocked) return
        viewModelScope.launch(dispatchers.default) {
            if (!guard.hasRecord()) {
                if (reason == ParentalVerify.ChangePin) startPin(ParentalStage.ChangingPin)
                return@launch
            }
            typed = ""
            mutableState.update { it.copy(stage = ParentalStage.Locked, verifying = reason, dots = 0, error = null) }
            if (guard.lockoutRemainingMillis() > 0) startLockoutTicker()
        }
    }

    private fun cancelPin() {
        entry = PinEntry()
        if (mutableState.value.verifying != null) {
            typed = ""
            ticker?.cancel()
            mutableState.update {
                it.copy(stage = ParentalStage.Unlocked, verifying = null, dots = 0, error = null, keypadLocked = false)
            }
            return
        }
        val back = if (mutableState.value.stage == ParentalStage.ChangingPin) ParentalStage.Unlocked else ParentalStage.Setup
        mutableState.update { it.copy(stage = back, dots = 0, confirming = false, error = null) }
    }

    private fun backspace() {
        if (mutableState.value.stage == ParentalStage.Locked) {
            typed = typed.dropLast(1)
            mutableState.update { it.copy(dots = typed.length) }
        } else {
            entry = entry.backspace()
            mutableState.update { it.copy(dots = entry.entered.length) }
        }
    }

    private suspend fun digit(value: Int) {
        if (busy) return
        when (mutableState.value.stage) {
            ParentalStage.Locked -> typeLockedPin(value)
            ParentalStage.CreatingPin, ParentalStage.ChangingPin -> chooseNewPin(value)
            ParentalStage.Setup, ParentalStage.Unlocked -> Unit
        }
    }

    private suspend fun typeLockedPin(value: Int) {
        if (mutableState.value.keypadLocked || typed.length >= PinLockout.PIN_LENGTH || value !in 0..9) return
        typed += value
        mutableState.update { it.copy(dots = typed.length, error = null) }
        if (typed.length < PinLockout.PIN_LENGTH) return
        busy = true
        try {
            val pin = typed
            typed = ""
            when (val check = guard.check(pin)) {
                PinCheck.Matched -> {
                    val verified = mutableState.value.verifying
                    session.unlock()
                    touch()
                    ticker?.cancel()
                    mutableState.update {
                        it.copy(
                            stage = ParentalStage.Unlocked,
                            verifying = null,
                            dots = 0,
                            error = null,
                            keypadLocked = false,
                            pending = if (verified == ParentalVerify.Disable) ParentalPending.Disable else it.pending,
                        )
                    }
                    disableVerified = verified == ParentalVerify.Disable
                    if (verified == ParentalVerify.ChangePin) startPin(ParentalStage.ChangingPin)
                }

                is PinCheck.Wrong -> {
                    if (check.lockedForMillis == null) {
                        mutableState.update { it.copy(dots = 0, error = SecurityTexts.INCORRECT_PIN) }
                    } else {
                        startLockoutTicker()
                    }
                }

                is PinCheck.LockedOut -> {
                    startLockoutTicker()
                }

                PinCheck.NoRecord -> {
                    mutableState.update { it.copy(stage = ParentalStage.Setup, verifying = null, dots = 0, error = null) }
                }
            }
        } finally {
            busy = false
        }
    }

    private suspend fun chooseNewPin(value: Int) {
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
                saveNewPin(step.pin)
            }
        }
    }

    private suspend fun saveNewPin(pin: String) {
        busy = true
        try {
            val firstSetup = !guard.hasRecord()
            if (guard.set(pin) is Outcome.Failure) {
                entry = PinEntry()
                mutableState.update { it.copy(dots = 0, confirming = false, error = SecurityTexts.SAVE_FAILED) }
                return
            }
            // A first setup seeds the real starting blocklist: an empty one would look set up and block nothing.
            preferences.update { settings -> (if (firstSetup) settings.seededForSetup() else settings).copy(needsNewPin = false) }
            session.unlock()
            touch()
            entry = PinEntry()
            mutableState.update { it.copy(stage = ParentalStage.Unlocked, dots = 0, confirming = false, error = null) }
        } finally {
            busy = false
        }
    }

    private suspend fun confirmPending() {
        val pending = mutableState.value.pending ?: return
        val verified = disableVerified
        disableVerified = false
        mutableState.update { it.copy(pending = null) }
        if (pending == ParentalPending.Disable && !verified) return
        if (pending == ParentalPending.Reset && !auth.authenticate(SecurityTexts.RESET_REASON, allowDeviceCredential = true)) {
            mutableState.update { it.copy(error = SecurityTexts.RESET_REFUSED) }
            return
        }
        guard.clear()
        preferences.update { ParentalSettings() }
        session.lock()
        idle?.cancel()
        ticker?.cancel()
        typed = ""
        entry = PinEntry()
        mutableState.update { it.copy(stage = ParentalStage.Setup, dots = 0, confirming = false, error = null, keypadLocked = false) }
    }

    // Repaints the countdown once a second, so the notice counts down instead of sitting at the value of the moment it started.
    private fun startLockoutTicker() {
        ticker?.cancel()
        ticker =
            viewModelScope.launch(dispatchers.default) {
                while (true) {
                    val remaining = guard.lockoutRemainingMillis()
                    if (remaining <= 0) {
                        mutableState.update { it.copy(keypadLocked = false, error = null, dots = 0) }
                        return@launch
                    }
                    mutableState.update { it.copy(keypadLocked = true, error = SecurityTexts.lockedOut(remaining), dots = 0) }
                    delay(TICK_MILLIS)
                }
            }
    }

    // Two idle minutes in an unlocked page lock the session again.
    private fun touch() {
        idle?.cancel()
        idle =
            viewModelScope.launch(dispatchers.default) {
                delay(IDLE_MILLIS)
                session.lock()
            }
    }

    // The session was locked (idle, the app went to the background, the page was left): the PIN pad comes back, or the setup page.
    private suspend fun relock() {
        idle?.cancel()
        val stage = mutableState.value.stage
        if (stage == ParentalStage.Locked || stage == ParentalStage.Setup || stage == ParentalStage.CreatingPin) return
        disableVerified = false
        typed = ""
        entry = PinEntry()
        val next = if (guard.hasRecord()) ParentalStage.Locked else ParentalStage.Setup
        mutableState.update {
            it.copy(stage = next, verifying = null, pending = null, dots = 0, confirming = false, error = null, keypadLocked = false)
        }
        if (next == ParentalStage.Locked && guard.lockoutRemainingMillis() > 0) startLockoutTicker()
    }

    private fun write(change: (ParentalSettings) -> ParentalSettings) {
        if (!session.unlocked.value || mutableState.value.stage != ParentalStage.Unlocked) return
        viewModelScope.launch(dispatchers.default) { preferences.update(change) }
    }

    private fun ParentalUiState.show(settings: ParentalSettings): ParentalUiState =
        copy(
            readingHoursEnabled = settings.readingHoursEnabled,
            startMinute = settings.startMinute,
            endMinute = settings.endMinute,
            keywords = settings.blockedKeywords,
        )

    private companion object {
        const val TICK_MILLIS = 1_000L
        const val IDLE_MILLIS = 120_000L
    }
}
