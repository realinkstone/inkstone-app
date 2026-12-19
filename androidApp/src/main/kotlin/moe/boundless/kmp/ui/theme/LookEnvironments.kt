package moe.boundless.kmp.ui.theme

import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform

/** The Android side of the look environment: what the OS signals mean to the resolver, kept pure so a test can pin them. */
internal object LookEnvironments {
    // PowerManager.THERMAL_STATUS_CRITICAL, which is API 29: written out so the constant needs no version check.
    private const val THERMAL_STATUS_CRITICAL = 4

    /**
     * The environment for Android. Real glass and Reduce Transparency do not exist here, so both are off. The device counts as
     * hot enough to hold effects down from the OS's critical thermal status, the Android match of Apple's critical state.
     */
    fun of(
        systemDark: Boolean,
        wallpaperSeed: Int?,
        lowPower: Boolean,
        thermalStatus: Int,
        highContrast: Boolean,
    ): LookEnvironment =
        LookEnvironment(
            platform = LookPlatform.Android,
            systemDark = systemDark,
            systemAccentSeed = wallpaperSeed,
            supportsLiquidGlass = false,
            lowPower = lowPower,
            thermalCritical = thermalStatus >= THERMAL_STATUS_CRITICAL,
            reduceTransparency = false,
            highContrast = highContrast,
        )
}
