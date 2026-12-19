package moe.boundless.feature.security

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.core.security.PinVault
import moe.boundless.core.security.SecureRandomBytes
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.pin.PinGuard

internal class OneDispatcher(
    dispatcher: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

internal class FakeAppLockPreferences(
    initial: AppLockSettings = AppLockSettings(),
    saved: Boolean = true,
) : AppLockPreferences {
    private val current = MutableStateFlow(initial)
    private var everSaved = saved
    private var lockout = LockoutState()

    override val settings: Flow<AppLockSettings> = current

    override suspend fun wasEverSaved(): Boolean = everSaved

    override suspend fun update(change: (AppLockSettings) -> AppLockSettings) {
        everSaved = true
        current.value = change(current.value)
    }

    override suspend fun lockout(): LockoutState = lockout

    override suspend fun setLockout(state: LockoutState) {
        lockout = state
    }

    val now: AppLockSettings get() = current.value
}

internal class FakeDeviceAuth(
    var available: Boolean = true,
    var biometricOk: Boolean = true,
    var credentialOk: Boolean = true,
) : DeviceAuth {
    val prompts = mutableListOf<Boolean>()
    var onPrompt: suspend () -> Unit = {}

    override suspend fun biometricName(): String = "Face ID"

    override suspend fun canUseBiometric(): Boolean = available

    override suspend fun authenticate(
        reason: String,
        allowDeviceCredential: Boolean,
    ): Boolean {
        prompts += allowDeviceCredential
        onPrompt()
        return if (allowDeviceCredential) credentialOk else biometricOk
    }
}

internal class CountingRandom : SecureRandomBytes {
    private var next = 0

    override fun bytes(count: Int): ByteArray = ByteArray(count) { (next++ % 251).toByte() }
}

/** The pieces of a gate over fakes, with a PIN already set when [pin] is given. */
internal class LockRig(
    dispatcher: CoroutineDispatcher,
    initial: AppLockSettings = AppLockSettings(),
    saved: Boolean = true,
    val auth: FakeDeviceAuth = FakeDeviceAuth(),
) {
    val clock = FakeClock()
    val secrets = FakeSecretStore()
    val preferences = FakeAppLockPreferences(initial, saved)
    val vault = PinVault(secrets, CountingRandom(), "app_lock")
    val guard = PinGuard(vault, preferences, clock, clock.monotonic)
    val gate = AppLockGate(preferences, guard, auth, clock, OneDispatcher(dispatcher), NoErrorLog, clock.monotonic)

    suspend fun settings(): AppLockSettings = preferences.settings.first()
}
