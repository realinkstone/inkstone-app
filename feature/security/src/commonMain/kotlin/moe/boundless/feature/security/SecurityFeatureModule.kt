package moe.boundless.feature.security

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.core.preferences.ParentalControlsPreferences
import moe.boundless.core.preferences.backup.DevicePin
import moe.boundless.core.security.PinVault
import moe.boundless.feature.security.applock.AppLockViewModel
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.lock.LockViewModel
import moe.boundless.feature.security.parental.ParentalControlsViewModel
import moe.boundless.feature.security.parental.ParentalSession
import moe.boundless.feature.security.parental.ReadingHoursViewModel
import moe.boundless.feature.security.pin.PinGuard
import moe.boundless.feature.security.safety.LaunchIncognito
import moe.boundless.feature.security.safety.SafetySurfaceOffers
import moe.boundless.feature.security.safety.SourceSafetyViewModel
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.time.Clock

private val APP_LOCK_VAULT = named("appLockVault")
private val APP_LOCK_GUARD = named("appLockGuard")
private val PARENTAL_VAULT = named("parentalVault")
private val PARENTAL_GUARD = named("parentalGuard")
private const val APP_LOCK_NAMESPACE = "app_lock"
private const val APP_LOCK_STORE_KEY = "app_lock_store_v1"
private const val PARENTAL_NAMESPACE = "parental_controls"
private const val PARENTAL_STORE_KEY = "parental_controls_store_v1"

/**
 * Binds the locks. It needs the `AppLockPreferences` and `ParentalControlsPreferences` of the preferences module, the `ContentAccess` of the content module, the `SecretStore` and `SecureRandomBytes` of the
 * security module, the `Clock`, the dispatchers and the `ErrorLog`, and a platform's [DeviceAuth] (a build without one has none, so
 * no biometric is offered). It also answers the backup's question whether this device has a PIN, which is what keeps a restored file
 * from locking the owner out. The root starts the [AppLockGate] once.
 */
public val securityFeatureModule: Module =
    module {
        single(APP_LOCK_VAULT) { PinVault(get(), get(), APP_LOCK_NAMESPACE) }
        single(PARENTAL_VAULT) { PinVault(get(), get(), PARENTAL_NAMESPACE) }
        single<DevicePin> {
            val appLock: PinVault = get(APP_LOCK_VAULT)
            val parental: PinVault = get(PARENTAL_VAULT)
            DevicePin { key ->
                when (key) {
                    APP_LOCK_STORE_KEY -> appLock.hasRecord()
                    PARENTAL_STORE_KEY -> parental.hasRecord()
                    else -> false
                }
            }
        }
        single(PARENTAL_GUARD) { PinGuard(get(PARENTAL_VAULT), get<ParentalControlsPreferences>(), get<Clock>()) }
        single { ParentalSession() }
        single(APP_LOCK_GUARD) { PinGuard(get(APP_LOCK_VAULT), get<AppLockPreferences>(), get<Clock>()) }
        single {
            AppLockGate(
                preferences = get(),
                guard = get(APP_LOCK_GUARD),
                auth = getOrNull<DeviceAuth>() ?: DeviceAuth.None,
                clock = get(),
                dispatchers = get<DispatcherProvider>(),
                errorLog = get<ErrorLog>(),
                onBackground = { get<ParentalSession>().lock() },
            )
        }
        factory { LockViewModel(get()) }
        factory { ParentalControlsViewModel(get(), get(PARENTAL_GUARD), get(), getOrNull<DeviceAuth>() ?: DeviceAuth.None, get()) }
        factory { ReadingHoursViewModel(get(), get()) }
        single { SafetySurfaceOffers() }
        factory { SourceSafetyViewModel(get(), get(), get(), get(), get(), get()) }
        single { LaunchIncognito(get(), get(), get(), get()) }
        factory { AppLockViewModel(get(), get(APP_LOCK_GUARD), getOrNull<DeviceAuth>() ?: DeviceAuth.None, get()) }
    }
