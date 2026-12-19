package moe.boundless.kmp.security

import moe.boundless.feature.security.DeviceAuth
import moe.boundless.kmp.R
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/** The Android seam of the locks: the device's own authentication, over the platform biometric prompt. */
internal val androidSecurityModule: Module =
    module {
        single { AndroidDeviceAuth(androidContext(), androidContext().getString(R.string.lock_biometric_name)) }
        single<DeviceAuth> { get<AndroidDeviceAuth>() }
        single { ScreenshotGuard(get(), get(), get()) }
    }
