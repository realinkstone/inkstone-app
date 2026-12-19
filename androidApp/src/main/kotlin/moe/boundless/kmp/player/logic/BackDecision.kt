package moe.boundless.kmp.player.logic

/** What a press of Back (or the chevron at the top) does in the player. */
internal enum class BackAction {
    /** An open panel closes first. */
    ClosePanel,

    /** The video goes to the small window and the player page stays on the back stack. */
    Minimize,

    /** The player page ends, and so does the playback. */
    Leave,
}

/** Which of the three a press of Back is. Pure, so a test pins it. */
internal object BackDecision {
    /**
     * A panel closes first. A video that plays on this device goes to the small window when the device has one and the viewer left
     * Minimize on Back on; every other press ends the page: paused, casting, failed, already in the small window.
     */
    fun of(
        panelOpen: Boolean,
        playing: Boolean,
        casting: Boolean,
        failed: Boolean,
        pipSupported: Boolean,
        minimizeOnBack: Boolean,
        inPip: Boolean,
    ): BackAction =
        when {
            panelOpen -> BackAction.ClosePanel
            inPip || casting || failed -> BackAction.Leave
            playing && pipSupported && minimizeOnBack -> BackAction.Minimize
            else -> BackAction.Leave
        }
}

/** What stopping the activity means while the player page is up. */
internal enum class PipStopOutcome {
    /** Not in the small window: an ordinary stop. */
    NotInPip,

    /** The screen went off with the small window up: the sound goes on and the window comes back with the screen. */
    ScreenOff,

    /** The viewer closed the small window and the activity goes on: stop the playback and leave the page. */
    Dismissed,

    /** The viewer closed the small window and the activity is finishing: the page goes with it. */
    DismissedFinishing,
}

/** Tells a closed small window from a screen that went off. Pure. */
internal object PipStop {
    fun of(
        inPip: Boolean,
        interactive: Boolean,
        finishing: Boolean,
    ): PipStopOutcome =
        when {
            !inPip -> PipStopOutcome.NotInPip
            !interactive -> PipStopOutcome.ScreenOff
            finishing -> PipStopOutcome.DismissedFinishing
            else -> PipStopOutcome.Dismissed
        }
}
