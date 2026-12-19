package moe.boundless.kmp.navigation

/** What the tab bar should do after a scroll. */
internal enum class BarMove {
    /** Slide the bar, and the Continue Reading button with it, off the bottom. */
    Hide,

    /** Bring them back. */
    Show,
}

/**
 * The rule that hides the tab bar while the reader scrolls (the Flutter `_onScroll`): a scroll down hides it, a scroll up or
 * reaching the top brings it back, and a tab switch or turning the switch off brings it back too. Pure, so the cases are tests; the
 * nested scroll connection that feeds it is in `BarScrollConnection`.
 *
 * A scroll is described by what the list under the connection did with it, in Compose's sign: [consumedY] is negative when the
 * content moved toward its end (the finger went up) and [leftoverY] is what the list could not take. The Flutter code reads the
 * extents of the list; a connection cannot, so the end of a list shows as a leftover in the direction of the scroll.
 */
internal class BarScrollTracker {
    private var hidden = false

    /** Whether the last move left the bar hidden. */
    val isHidden: Boolean get() = hidden

    /**
     * What one scroll does while hiding is [active] (the switch is on, a bar shows and Reduce Motion is off). Null when the bar stays
     * as it is. A scroll while [active] is false brings a hidden bar back.
     */
    fun onScroll(
        active: Boolean,
        consumedY: Float,
        leftoverY: Float,
    ): BarMove? {
        if (!active) return reset()
        val towardEnd = consumedY < 0f || (consumedY == 0f && leftoverY < 0f)
        val towardStart = consumedY > 0f || (consumedY == 0f && leftoverY > 0f)
        val move =
            when {
                // The list could not take it all on the way up: it is at the top.
                towardStart && leftoverY > 0f -> BarMove.Show

                // The list took all of it on the way down: there was more below.
                towardEnd && leftoverY == 0f -> BarMove.Hide

                towardStart -> BarMove.Show

                else -> null
            }
        return move?.takeIf { apply(it) }
    }

    /** Brings a hidden bar back, for a tab switch and for the switch going off. Null when the bar was showing. */
    fun reset(): BarMove? = BarMove.Show.takeIf { apply(it) }

    // True when the move changes anything.
    private fun apply(move: BarMove): Boolean {
        val hide = move == BarMove.Hide
        if (hide == hidden) return false
        hidden = hide
        return true
    }
}
