package moe.boundless.kmp.perf

import android.os.StrictMode

/** Hands a [StrictModePlan] to the framework. The decisions are in the plan; this is only the translation. */
internal object StrictModeSetup {
    /** Installs the thread and VM policies the [plan] asks for. A plan with nothing on leaves StrictMode untouched. */
    fun install(plan: StrictModePlan) {
        if (plan.isOff) return
        StrictMode.setThreadPolicy(threadPolicy(plan))
        StrictMode.setVmPolicy(vmPolicy(plan))
    }

    private fun threadPolicy(plan: StrictModePlan): StrictMode.ThreadPolicy {
        val builder = StrictMode.ThreadPolicy.Builder()
        if (plan.threadDetectAll) builder.detectAll()
        if (plan.threadPenaltyLog) builder.penaltyLog()
        return builder.build()
    }

    private fun vmPolicy(plan: StrictModePlan): StrictMode.VmPolicy {
        val builder = StrictMode.VmPolicy.Builder()
        if (plan.vmDetectLeakedClosableObjects) builder.detectLeakedClosableObjects()
        if (plan.vmDetectLeakedSqlLiteObjects) builder.detectLeakedSqlLiteObjects()
        if (plan.vmDetectActivityLeaks) builder.detectActivityLeaks()
        if (plan.vmPenaltyLog) builder.penaltyLog()
        return builder.build()
    }
}
