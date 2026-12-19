package moe.boundless.kmp.reader.platform

/**
 * What the reader changes on its window, so the effect's rules run against a recorder in a test and against the activity's
 * window on a device. Every call is idempotent. [restore] puts back what the others changed.
 */
internal interface ReaderWindowSurface {
    /** Hides the system bars with [behavior], or shows them. The bar colours are made transparent either way. */
    fun applyBars(
        hide: Boolean,
        behavior: Int,
    )

    /** Draws into the cutout with [mode], or back to the mode the app had for null. */
    fun applyCutout(mode: Int?)

    /** Holds the screen awake or lets it sleep. */
    fun applyKeepScreenOn(on: Boolean)

    /** Asks for an orientation, a `requestedOrientation` value. */
    fun applyOrientation(orientation: Int)

    /** Puts back the bars, the colours, the cutout mode and the orientation the window had when the surface was made. */
    fun restore()
}
