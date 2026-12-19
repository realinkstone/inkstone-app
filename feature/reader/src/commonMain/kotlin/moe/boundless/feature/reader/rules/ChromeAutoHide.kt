package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.HideSensitivity

/**
 * When the reader's controls hide themselves. Every kind of activity (a tap, an active scroll including fling momentum, a
 * scrubber drag) restarts the same countdown, so the chrome never disappears under a reader who is still moving. A sheet or a
 * dialog holds the countdown off, and a pointer resting at a window edge on a Mac keeps the chrome up. The holder arms one
 * delayed task for [hideAt]; with nothing visible or held there is no task, so an idle reader has no wake ups.
 */
internal class ChromeAutoHide(
    visible: Boolean = true,
) {
    /** Whether the controls are shown. */
    var visible: Boolean = visible
        private set

    private var holds = 0
    private var hoverInEdge = false
    private var lastActivity = 0L

    /** Shows the controls and restarts the countdown. */
    fun show(now: Long) {
        visible = true
        lastActivity = now
    }

    /** Hides the controls. */
    fun hide() {
        visible = false
    }

    /** A tap in the middle zone: toggles, and restarts the countdown when it shows. */
    fun toggle(now: Long) {
        visible = !visible
        lastActivity = now
    }

    /** The reader did something: restarts the countdown. */
    fun activity(now: Long) {
        lastActivity = now
    }

    /** A sheet or a dialog opened: the countdown waits for [release]. Nests. */
    fun hold() {
        holds++
    }

    /** The sheet closed. The countdown restarts at [now] once nothing holds it. */
    fun release(now: Long) {
        if (holds > 0) holds--
        lastActivity = now
    }

    /** A Mac pointer entered or left the band near a window edge. Leaving restarts the countdown. */
    fun hoverEdge(
        inEdge: Boolean,
        now: Long,
    ) {
        hoverInEdge = inEdge
        if (!inEdge) lastActivity = now
    }

    /** When the controls should hide on their own, in the caller's clock, or null when nothing is pending. */
    fun hideAt(sensitivity: HideSensitivity): Long? {
        if (!visible || holds > 0 || hoverInEdge) return null
        val delay = sensitivity.delayMillis ?: return null
        return lastActivity + delay
    }

    /** Hides the controls if [hideAt] has passed. Returns whether it did. */
    fun hideIfDue(
        sensitivity: HideSensitivity,
        now: Long,
    ): Boolean {
        val due = hideAt(sensitivity) ?: return false
        if (now < due) return false
        visible = false
        return true
    }
}
