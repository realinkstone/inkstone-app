package moe.boundless.feature.settings.appearance

import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.LookEnvironment

/**
 * The environment the look resolves against: the OS color when the platform has said it, else the one cached from the last
 * run, so the first frame of a Wallpaper accent needs no platform call.
 */
internal fun effectiveEnvironment(
    environment: LookEnvironment,
    settings: AppearanceSettings,
): LookEnvironment {
    val cached = settings.systemAccentSeed
    return if (environment.systemAccentSeed == null && cached != null) environment.copy(systemAccentSeed = cached) else environment
}

/** Whether the Wallpaper swatch is offered: Android and Mac, and only with a system color to take. */
internal fun wallpaperOffered(
    environment: LookEnvironment,
    settings: AppearanceSettings,
): Boolean = environment.platform.offersWallpaperAccent && effectiveEnvironment(environment, settings).systemAccentSeed != null

/** Whether Liquid Glass can show here: Android always (painted), Apple only on an OS with real glass. */
internal fun liquidGlassSupported(environment: LookEnvironment): Boolean = !environment.platform.isApple || environment.supportsLiquidGlass
