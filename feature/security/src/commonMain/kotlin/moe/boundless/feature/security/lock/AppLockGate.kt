package moe.boundless.feature.security.lock

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.PinLockout
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.feature.security.DeviceAuth
import moe.boundless.feature.security.SecurityTexts
import moe.boundless.feature.security.pin.PinCheck
import moe.boundless.feature.security.pin.PinEntry
import moe.boundless.feature.security.pin.PinGuard
import kotlin.time.Clock
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * What enforces App Lock. It lives as long as the process. At launch it reads the stored settings and, with the lock on, covers the
 * app and asks for a biometric, falling back to the PIN pad that is already on screen. When the app returns from the background it
 * locks again once the Lock After window has passed. With Hide in App Switcher on it also shows a plain cover the moment the app
 * leaves the front, lock or no lock.
 *
 * Everything runs on the main dispatcher, so the state never races. The app root forwards the lifecycle as [LockEvent.LeftFront]
 * and [LockEvent.ReturnedToFront] and draws the overlay while [LockUiState.blocksApp] or [LockUiState.coverShown].
 */
public class AppLockGate internal constructor(
    private val preferences: AppLockPreferences,
    private val guard: PinGuard,
    private val auth: DeviceAuth,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val monotonic: TimeSource = TimeSource.Monotonic,
    private val onBackground: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)
    private val mutableState = MutableStateFlow(LockUiState())

    /** The overlay state now and after every change. */
    public val state: StateFlow<LockUiState> = mutableState.asStateFlow()

    private var started = false
    private var settings = AppLockSettings()
    private var biometricName = "Biometrics"
    private var biometricAvailable = false
    private var locked = false
    private var phase = LockPhase.Pin
    private var entry = PinEntry()
    private var message: String? = null
    private var keypadLocked = false
    private var authInFlight = false
    private var busy = false
    private var appActive = true
    private var backgroundedAt: Long? = null
    private var backgroundedMark: TimeMark? = null
    private var ticker: Job? = null
    private var expectedMark: TimeMark? = null
    private var absenceExpected = false

    /**
     * Marks that the app is about to leave the front for something it started itself (a document picker, a permission dialog, the
     * share sheet, a consent screen). With Lock After "Always" the return from that one absence does not lock, as long as it lasts
     * no more than [EXPECTED_ABSENCE_MILLIS]. Used once; a longer absence locks as usual.
     */
    public fun expectAbsence() {
        expectedMark = monotonic.markNow()
    }

    /** Reads the settings and locks the app if the lock is on. Returns at once; a second call does nothing. */
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            guarded("launch check") {
                try {
                    resolveLaunch()
                } catch (
                    @Suppress("TooGenericExceptionCaught") failure: Exception,
                ) {
                    // A launch check that fails must not leave the app on a blank gate: settle it as the settings last read say.
                    if (failure is CancellationException) throw failure
                    errorLog.record("App Lock launch check failed: ${failure.message}", LogLevel.Error)
                    if (settings.isEnabled) lock() else render(resolved = true)
                }
            }
            guarded("settings") { followSettings() }
        }
    }

    /** One event of the overlay or the lifecycle. Returns at once. */
    public fun onEvent(event: LockEvent) {
        when (event) {
            is LockEvent.Digit -> {
                scope.launch { guarded("digit") { digit(event.value) } }
            }

            LockEvent.Backspace -> {
                backspace()
            }

            LockEvent.RetryBiometric -> {
                scope.launch { guarded("biometric") { attemptBiometric() } }
            }

            LockEvent.ForgotPin -> {
                scope.launch { guarded("device passcode") { forgotPin() } }
            }

            LockEvent.AskReset -> {
                change { phase = LockPhase.ConfirmingReset }
            }

            LockEvent.CancelReset -> {
                change { phase = LockPhase.NoRecord }
            }

            LockEvent.ConfirmReset -> {
                scope.launch {
                    guarded("reset") {
                        // Clearing the lock with no PIN takes the device's own proof where the device has one to ask.
                        if (auth.canUseBiometric() && !authenticateForReset()) return@guarded
                        resetWithoutPin()
                        unlock()
                    }
                }
            }

            is LockEvent.LeftFront -> {
                leftFront(event.background)
            }

            LockEvent.ReturnedToFront -> {
                scope.launch { guarded("return") { returnedToFront() } }
            }
        }
    }

    private suspend fun resolveLaunch() {
        settings = preferences.settings.first()
        biometricName = auth.biometricName()
        biometricAvailable = auth.canUseBiometric()
        // A PIN with no saved settings is from an earlier install (the Keychain outlives an uninstall) and is not one the owner knows.
        if (!preferences.wasEverSaved()) guard.clear()
        if (settings.isEnabled) lock() else render(resolved = true)
    }

    private suspend fun followSettings() {
        preferences.settings.collect {
            settings = it
            render()
        }
    }

    private suspend fun lock() {
        locked = true
        entry = PinEntry()
        message = null
        phase = phaseForLock()
        biometricAvailable = auth.canUseBiometric()
        render(resolved = true)
        showLockoutIfRunning()
        attemptBiometric()
    }

    private suspend fun phaseForLock(): LockPhase =
        when {
            settings.needsNewPin -> LockPhase.NeedsNewPin
            guard.hasRecord() -> LockPhase.Pin
            else -> LockPhase.NoRecord
        }

    private fun unlock() {
        ticker?.cancel()
        locked = false
        entry = PinEntry()
        message = null
        keypadLocked = false
        render()
    }

    private suspend fun digit(value: Int) {
        if (!locked || busy || keypadLocked) return
        when (phase) {
            LockPhase.Pin -> typePin(value)
            LockPhase.ChoosingNewPin, LockPhase.ChoosingNewPinAgain -> chooseNewPin(value)
            LockPhase.NeedsNewPin, LockPhase.NoRecord, LockPhase.ConfirmingReset -> Unit
        }
    }

    private suspend fun typePin(value: Int) {
        if (entry.entered.length >= PinLockout.PIN_LENGTH) return
        entry = entry.copy(entered = entry.entered + value)
        message = null
        render()
        if (entry.entered.length < PinLockout.PIN_LENGTH) return
        busy = true
        try {
            val typed = entry.entered
            entry = PinEntry()
            when (val check = guard.check(typed)) {
                PinCheck.Matched -> {
                    unlock()
                }

                is PinCheck.Wrong -> {
                    wrong(check.lockedForMillis)
                }

                is PinCheck.LockedOut -> {
                    wrong(check.remainingMillis)
                }

                PinCheck.NoRecord -> {
                    phase = LockPhase.NoRecord
                    render()
                }
            }
        } finally {
            busy = false
        }
    }

    private fun wrong(lockedForMillis: Long?) {
        if (lockedForMillis == null) {
            message = SecurityTexts.WRONG_PIN
            render()
        } else {
            startLockoutTicker()
        }
    }

    private suspend fun chooseNewPin(value: Int) {
        when (val step = entry.push(value)) {
            is PinEntry.Step.Continue -> {
                entry = step.entry
                phase = if (entry.isConfirming) LockPhase.ChoosingNewPinAgain else LockPhase.ChoosingNewPin
                message = null
                render()
            }

            PinEntry.Step.Mismatch -> {
                entry = PinEntry()
                phase = LockPhase.ChoosingNewPin
                message = SecurityTexts.MISMATCH
                render()
            }

            is PinEntry.Step.Done -> {
                saveNewPin(step.pin)
            }
        }
    }

    private suspend fun saveNewPin(pin: String) {
        busy = true
        try {
            if (guard.set(pin) is Outcome.Failure) {
                entry = PinEntry()
                phase = LockPhase.ChoosingNewPin
                message = SecurityTexts.SAVE_FAILED
                render()
                return
            }
            preferences.update { it.copy(needsNewPin = false) }
            unlock()
        } finally {
            busy = false
        }
    }

    private fun backspace() {
        if (!locked) return
        entry = entry.backspace()
        render()
    }

    // A refused or cancelled prompt leaves the PIN pad, already on screen, as the way in. Nothing to report.
    private suspend fun attemptBiometric() {
        if (!locked || !settings.useBiometric || authInFlight) return
        authInFlight = true
        render()
        try {
            if (!auth.canUseBiometric()) return
            if (!auth.authenticate(SecurityTexts.UNLOCK_REASON, allowDeviceCredential = false)) return
            proved()
        } finally {
            authInFlight = false
            render()
        }
    }

    // The owner proved it is them with the device. A lock with no PIN to check would otherwise never open, so it turns off.
    private suspend fun proved() {
        if (settings.needsNewPin) {
            entry = PinEntry()
            phase = LockPhase.ChoosingNewPin
            message = null
            render()
            return
        }
        if (!guard.hasRecord()) resetWithoutPin()
        unlock()
    }

    private suspend fun forgotPin() {
        if (!locked || authInFlight) return
        authInFlight = true
        render()
        try {
            if (!auth.authenticate(SecurityTexts.UNLOCK_REASON, allowDeviceCredential = true)) return
            if (settings.needsNewPin) {
                entry = PinEntry()
                phase = LockPhase.ChoosingNewPin
                message = null
                render()
                return
            }
            resetWithoutPin()
            unlock()
        } finally {
            authInFlight = false
            render()
        }
    }

    private suspend fun authenticateForReset(): Boolean {
        if (!locked || authInFlight) return false
        authInFlight = true
        render()
        try {
            return auth.authenticate(SecurityTexts.UNLOCK_REASON, allowDeviceCredential = true)
        } finally {
            authInFlight = false
            render()
        }
    }

    // The way out of a lock with no PIN to check, and of a forgotten one: App Lock goes off and the PIN with it.
    private suspend fun resetWithoutPin() {
        guard.clear()
        preferences.update { it.copy(isEnabled = false, needsNewPin = false) }
    }

    private fun leftFront(background: Boolean) {
        appActive = false
        // The system's own sheet pauses the app too, so a pause counts as leaving only when no authentication is in flight.
        if (background || !authInFlight) {
            backgroundedAt = backgroundedAt ?: now()
            if (backgroundedMark == null) {
                absenceExpected = expectedMark?.let { it.elapsedNow().inWholeMilliseconds <= EXPECTED_ABSENCE_MILLIS } == true
            }
            backgroundedMark = backgroundedMark ?: monotonic.markNow()
        }
        if (background) onBackground()
        render()
    }

    private suspend fun returnedToFront() {
        appActive = true
        val left = backgroundedAt
        val mark = backgroundedMark
        backgroundedAt = null
        backgroundedMark = null
        val expected = absenceExpected
        absenceExpected = false
        expectedMark = null
        render()
        if (!settings.isEnabled || left == null || locked) return
        val wall = now() - left
        // A clock set back never extends the grace window, and a clock set forward or back cannot shorten the time truly away.
        val away = maxOf(wall, mark?.elapsedNow()?.inWholeMilliseconds ?: 0L)
        // An absence the app started itself skips the Always lock, never for longer than the cap.
        if (expected && settings.graceMinutes == AppLockSettings.GRACE_ALWAYS && away <= EXPECTED_ABSENCE_MILLIS) return
        val clockMovedBack = wall < 0 && settings.graceMinutes != AppLockSettings.GRACE_NEVER
        if (clockMovedBack || settings.relocksAfter(away)) lock()
    }

    private suspend fun showLockoutIfRunning() {
        if (guard.lockoutRemainingMillis() > 0) startLockoutTicker()
    }

    // Repaints the countdown once a second, so the notice counts down instead of sitting at the value of the moment it started.
    private fun startLockoutTicker() {
        ticker?.cancel()
        ticker =
            scope.launch {
                while (true) {
                    val remaining = guard.lockoutRemainingMillis()
                    if (remaining <= 0) {
                        keypadLocked = false
                        message = null
                        render()
                        return@launch
                    }
                    keypadLocked = true
                    message = SecurityTexts.lockedOut(remaining)
                    render()
                    delay(TICK_MILLIS)
                }
            }
    }

    private fun change(block: () -> Unit) {
        block()
        render()
    }

    private fun render(resolved: Boolean = mutableState.value.resolved) {
        mutableState.value =
            LockUiState(
                resolved = resolved,
                isLocked = locked,
                coverShown = !appActive && settings.hideInAppSwitcher,
                phase = phase,
                dots = entry.entered.length,
                message = message,
                keypadLocked = keypadLocked,
                useBiometric = settings.useBiometric,
                biometricAvailable = biometricAvailable,
                biometricName = biometricName,
                authInFlight = authInFlight,
            )
    }

    private fun now(): Long = clock.now().toEpochMilliseconds()

    private suspend fun guarded(
        what: String,
        block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            errorLog.record("App Lock $what failed: ${failure.message}", LogLevel.Error)
        }
    }

    private companion object {
        const val TICK_MILLIS = 1_000L
        const val EXPECTED_ABSENCE_MILLIS = 120_000L
    }
}
