package moe.boundless.desktop.platform

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform

/** What the operating system says about how the app should look right now. Every answer is null when the OS has none. */
internal interface SystemTheme {
    /** True when apps should draw light (the Windows "Choose your default app mode"). */
    fun appsUseLightTheme(): Boolean?

    /** The system accent color as ARGB. */
    fun accentColor(): Int?

    /** True when the high contrast theme is on. */
    fun highContrast(): Boolean?

    /** True when window transparency effects are on. */
    fun transparencyEnabled(): Boolean?

    /** The Windows "Text size" setting as a percent (100 to 225), or null when it was never changed. */
    fun textScalePercent(): Int? = null
}

/** The look environment these answers make. Anything the OS does not say keeps its default, which is an OS with nothing special on. */
internal fun SystemTheme.toEnvironment(): LookEnvironment =
    LookEnvironment(
        platform = LookPlatform.Windows,
        // Windows defaults to the light mode when the value is absent; a development host with no answer shows the dark flagship look.
        systemDark = appsUseLightTheme()?.not() ?: true,
        systemAccentSeed = accentColor(),
        reduceTransparency = transparencyEnabled()?.not() ?: false,
        highContrast = highContrast() ?: false,
    )

/** A host that tells nothing: a development machine that is not Windows. */
internal object NoSystemTheme : SystemTheme {
    override fun appsUseLightTheme(): Boolean? = null

    override fun accentColor(): Int? = null

    override fun highContrast(): Boolean? = null

    override fun transparencyEnabled(): Boolean? = null
}

/** The current user's Windows personalization, read from the registry. Nothing is written and no administrator is needed. */
internal class WindowsSystemTheme : SystemTheme {
    override fun appsUseLightTheme(): Boolean? = int(PERSONALIZE, "AppsUseLightTheme")?.let { it != 0 }

    override fun accentColor(): Int? = int(DWM, "AccentColor")?.let(::argbOfAbgr)

    override fun highContrast(): Boolean? = string(HIGH_CONTRAST, "Flags")?.trim()?.toIntOrNull()?.let { it and HIGH_CONTRAST_ON != 0 }

    override fun transparencyEnabled(): Boolean? = int(PERSONALIZE, "EnableTransparency")?.let { it != 0 }

    override fun textScalePercent(): Int? = int(ACCESSIBILITY, "TextScaleFactor")

    private fun int(
        path: String,
        name: String,
    ): Int? =
        try {
            Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, path, name)
        } catch (e: RuntimeException) {
            // A value the user's Windows does not have is a Win32Exception, which is a runtime exception.
            null
        }

    private fun string(
        path: String,
        name: String,
    ): String? =
        try {
            Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, path, name)
        } catch (e: RuntimeException) {
            null
        }

    private companion object {
        const val PERSONALIZE = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
        const val ACCESSIBILITY = "Software\\Microsoft\\Accessibility"
        const val DWM = "Software\\Microsoft\\Windows\\DWM"
        const val HIGH_CONTRAST = "Control Panel\\Accessibility\\HighContrast"
        const val HIGH_CONTRAST_ON = 0x1
    }
}

/** Windows keeps the accent as `0xAABBGGRR`; the look wants `0xAARRGGBB` with a solid alpha. */
internal fun argbOfAbgr(abgr: Int): Int {
    val red = abgr and 0xFF
    val green = (abgr shr 8) and 0xFF
    val blue = (abgr shr 16) and 0xFF
    return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
}

/** The multiplier for the font scale from the OS text size [percent]: 1 when absent or invalid, else 100 to 225 percent as 1.0 to 2.25. */
internal fun osTextScaleOf(percent: Int?): Float =
    if (percent ==
        null
    ) {
        1f
    } else {
        percent.coerceIn(OS_TEXT_MIN_PERCENT, OS_TEXT_MAX_PERCENT) / 100f
    }

internal const val OS_TEXT_MIN_PERCENT: Int = 100
internal const val OS_TEXT_MAX_PERCENT: Int = 225

internal fun systemThemeOfHost(): SystemTheme = if (HostOs.current == HostOs.Windows) WindowsSystemTheme() else NoSystemTheme
