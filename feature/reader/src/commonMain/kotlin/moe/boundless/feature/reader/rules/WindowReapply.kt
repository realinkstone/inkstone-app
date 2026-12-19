package moe.boundless.feature.reader.rules

/** What made the window worth applying the plan to again. */
public enum class WindowTrigger {
    /** The plan itself changed (a setting, Rotate Screen, auto scroll starting). */
    PlanChanged,

    /** The first frame after the reader appeared; on some devices the first apply races the window attaching and is dropped. */
    FirstFrame,

    /** The window regained focus after a notification shade, a system dialog or another app. */
    FocusGained,

    /** The window lost focus. */
    FocusLost,

    /** The activity resumed. */
    Resume,
}

/**
 * When the window plan is applied again, for every platform that has the problem (Android). OEM skins, the owner's Honor phone among
 * them, drop sticky immersive mode on a transient focus loss and do not restore it, which leaves the status bar area a black gap;
 * Mihon reapplies from `onWindowFocusChanged`, and the Flutter reader from its own focus channel (`android_window_focus.dart`).
 */
public object WindowReapply {
    /**
     * Whether [plan] is applied again on [trigger]. A change of the plan always is. Regaining focus, resuming and the first frame are
     * where an immersive plan has been dropped or never stuck, so they apply it again; a plan that hides nothing has nothing to
     * restore. Losing focus never does: the system owns the bars while the shade or a dialog is up, and applying then would fight it.
     */
    public fun shouldApply(
        trigger: WindowTrigger,
        plan: WindowPlan,
    ): Boolean =
        when (trigger) {
            WindowTrigger.PlanChanged -> true
            WindowTrigger.FocusLost -> false
            WindowTrigger.FocusGained, WindowTrigger.Resume, WindowTrigger.FirstFrame -> plan.immersive
        }
}
