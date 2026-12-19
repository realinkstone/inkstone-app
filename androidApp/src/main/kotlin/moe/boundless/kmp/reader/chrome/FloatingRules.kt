package moe.boundless.kmp.reader.chrome

/** The look rules of the floating buttons that a test can pin (ported from `ReaderFloatingButtons`). */
internal object FloatingRules {
    /** A Material surface may fade as a whole: the buttons are half opacity while the controls are hidden. */
    fun alpha(chromeVisible: Boolean): Float = if (chromeVisible) 1f else HIDDEN_ALPHA

    /** The face of a disabled button: its ink at this share. */
    const val DISABLED_INK_ALPHA: Float = 0.3f

    /** The size of each round button, in dp. */
    const val BUTTON_SIZE_DP: Int = 46

    /** How far above the bottom inset the stack sits, clear of the dock, in dp. */
    const val BOTTOM_CLEARANCE_DP: Int = 140

    private const val HIDDEN_ALPHA = 0.5f
}

/** The status footer's rules (ported from `ReaderStatusFooter`). */
internal object FooterRules {
    /** The footer's ink is the page ink at this share. */
    const val INK_ALPHA: Float = 0.55f

    /** The largest text scale the footer follows: the line sits in a fixed gap and must not grow with a huge system size. */
    const val MAX_FONT_SCALE: Float = 1.3f

    /** The gap above the bottom edge, in dp. */
    const val BOTTOM_OFFSET_DP: Int = 8

    /** The font scale the footer uses when the system asks for [systemScale]. */
    fun fontScale(systemScale: Float): Float = minOf(systemScale, MAX_FONT_SCALE)
}
