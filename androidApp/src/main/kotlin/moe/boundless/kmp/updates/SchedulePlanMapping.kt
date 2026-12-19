package moe.boundless.kmp.updates

import moe.boundless.core.model.library.SchedulePlan

/** What WorkManager does when the unique work already exists. Only the one the design uses. */
internal enum class WorkPolicy {
    /** Replace the period and the constraints of the existing work and keep its timing (`ExistingPeriodicWorkPolicy.UPDATE`). */
    Update,
}

/** The periodic work to register, as plain values so the rule is tested without WorkManager. */
internal data class WorkSpec(
    val uniqueName: String,
    val repeatMinutes: Long,
    val requiresUnmetered: Boolean,
    val policy: WorkPolicy,
)

/** What the scheduler must do for a plan: register the work or take it away. */
internal sealed interface ScheduleAction {
    /** Register [spec], replacing the work of the same name. */
    data class Register(
        val spec: WorkSpec,
    ) : ScheduleAction

    /** Cancel the work called [uniqueName]. */
    data class Cancel(
        val uniqueName: String,
    ) : ScheduleAction
}

/** The mapping of the shared [SchedulePlan] to the action for WorkManager. */
internal object SchedulePlanMapping {
    /** The one unique name of the library check, so a new registration replaces the old one. */
    const val UNIQUE_NAME: String = "library-update"

    /** WorkManager does not run a periodic job more often than this and logs when asked for less. */
    const val MIN_REPEAT_MINUTES: Long = 15L

    /** The action for [plan]: a disabled plan cancels, an enabled one registers. */
    fun of(plan: SchedulePlan): ScheduleAction =
        if (plan.enabled) {
            ScheduleAction.Register(
                WorkSpec(
                    uniqueName = UNIQUE_NAME,
                    repeatMinutes = plan.repeatMinutes.coerceAtLeast(MIN_REPEAT_MINUTES),
                    requiresUnmetered = plan.requiresUnmetered,
                    policy = WorkPolicy.Update,
                ),
            )
        } else {
            ScheduleAction.Cancel(UNIQUE_NAME)
        }
}
