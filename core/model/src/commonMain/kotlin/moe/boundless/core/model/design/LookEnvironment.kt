package moe.boundless.core.model.design

/**
 * What the platform tells the look resolver. Each platform feeds one value and updates it when the OS changes. Every flag
 * defaults to off, which is an OS with nothing special on.
 */
public data class LookEnvironment(
    /** The platform being resolved for. */
    public val platform: LookPlatform,
    /** Whether the OS is in dark mode. Only the System display mode reads it. */
    public val systemDark: Boolean = false,
    /** The OS color for the Wallpaper accent as ARGB, or null when the platform has none. */
    public val systemAccentSeed: Int? = null,
    /** Whether the OS has real glass (iOS and macOS 26 and newer). Android is never asked. */
    public val supportsLiquidGlass: Boolean = false,
    /** Whether the OS is saving power (Low Power Mode, battery saver). */
    public val lowPower: Boolean = false,
    /** Whether the device is hot enough that the OS is about to shut features down. */
    public val thermalCritical: Boolean = false,
    /** Whether the user asked the OS for Reduce Transparency. */
    public val reduceTransparency: Boolean = false,
    /** Whether the user asked the OS for more contrast (Increase Contrast, high contrast text). */
    public val highContrast: Boolean = false,
)
