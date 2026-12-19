package moe.boundless.kmp.reader.platform

import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.feature.reader.rules.WindowReapply
import moe.boundless.feature.reader.rules.WindowTrigger

/**
 * The rules of `ReaderWindowEffect` without a window: each trigger goes to [WindowReapply.shouldApply] and the plan is applied only
 * when it says so. A changed plan applies everything; a focus gain, a resume or the first frame applies the bars and the cutout again,
 * because that is what an OEM skin drops (sticky immersive mode after the notification shade) and the other three do not need it.
 * [dispose] gives back what was changed and lets go of this reader's claim on the screen lock.
 */
internal class WindowApplier(
    private val surface: ReaderWindowSurface,
    private val owners: KeepAwakeOwners,
    private val token: String,
    private val sdk: Int,
) {
    /** Handles [trigger] with the plan in force. */
    fun onTrigger(
        trigger: WindowTrigger,
        plan: WindowPlan,
    ) {
        if (!WindowReapply.shouldApply(trigger, plan)) return
        val constants = WindowMapping.of(plan, sdk)
        surface.applyBars(constants.hideBars, constants.barsBehavior)
        surface.applyCutout(constants.cutoutMode)
        if (trigger == WindowTrigger.PlanChanged) {
            surface.applyOrientation(constants.orientation)
            val held = if (constants.keepScreenOn) owners.acquire(token) else owners.release(token)
            surface.applyKeepScreenOn(held)
        }
    }

    /** The reader left: the window goes back to what the app had and this reader no longer holds the screen. */
    fun dispose() {
        surface.restore()
        surface.applyKeepScreenOn(owners.release(token))
    }
}
