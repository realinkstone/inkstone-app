package moe.boundless.core.model.navigation

/** What one press of back does while the tabs are in front and nothing is pushed over them. */
public enum class RootBackAction {
    /** The sidebar is slid over the page: close it and nothing else. */
    CloseSidebar,

    /** A screen holds the press, such as the Library's selection: it takes it, and the shell does nothing. */
    YieldToScreen,

    /** Confirm Before Exiting is on and this is the first press: say "Press back again to exit" and wait for another. */
    AskToConfirm,

    /** Leave the app. */
    Exit,
}

/** What the root shell knows when back is pressed. */
public data class RootBackState(
    /** The summoned sidebar is open. */
    val sidebarOpen: Boolean = false,
    /** Another back handler of the front screen is active, such as the Library with titles selected. */
    val screenHoldsBack: Boolean = false,
    /**
     * Confirm Before Exiting is in force: the reader turned it on and the platform has a back button. False on Apple, which
     * has none, whatever the reader's switch says.
     */
    val confirmExit: Boolean = false,
)

/**
 * The root back guard of the Flutter shell (`RootShell._onBack`), as a rule a test can drive with a clock. It holds one thing,
 * the moment the exit question runs out. Back on a pushed screen is not here: that screen pops itself.
 *
 * The order is the Flutter one and is the same on every tab: the sidebar first, then a screen that holds the press, then the
 * question. On Android the Library's own handler is how a screen holds the press: it is on while titles are selected and the
 * sidebar is closed, so the first two rows of this order hold without the shell ever being told about the selection.
 *
 * With the question off, back leaves the app from any tab at once, as Android does by default; it does not walk back to
 * Library first.
 */
public class RootBackPolicy(
    private val windowMillis: Long = EXIT_WINDOW_MILLIS,
) {
    private var askedUntil: Long? = null

    /** What the press at [nowMillis] does. A press that asks starts the window; the next one inside it exits. */
    public fun onBack(
        state: RootBackState,
        nowMillis: Long,
    ): RootBackAction {
        if (state.sidebarOpen) return RootBackAction.CloseSidebar
        if (state.screenHoldsBack) return RootBackAction.YieldToScreen
        if (!state.confirmExit) return RootBackAction.Exit
        val until = askedUntil
        if (until != null && nowMillis < until) {
            askedUntil = null
            return RootBackAction.Exit
        }
        askedUntil = nowMillis + windowMillis
        return RootBackAction.AskToConfirm
    }

    /** Forgets a question that is waiting, for a shell that was recreated. */
    public fun reset() {
        askedUntil = null
    }

    /** The length of the exit window. */
    public companion object {
        /** How long a second press counts: two seconds. */
        public const val EXIT_WINDOW_MILLIS: Long = 2_000L
    }
}
