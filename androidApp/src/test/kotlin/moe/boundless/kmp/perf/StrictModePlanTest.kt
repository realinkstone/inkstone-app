package moe.boundless.kmp.perf

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which StrictMode checks a debuggable and a release app get. */
class StrictModePlanTest {
    @Test
    fun `a debuggable app turns on every thread detection with the log penalty`() {
        val plan = StrictModePlan.forApp(debuggable = true)

        assertTrue(plan.threadDetectAll)
        assertTrue(plan.threadPenaltyLog)
    }

    @Test
    fun `a debuggable app turns on the three VM detections with the log penalty`() {
        val plan = StrictModePlan.forApp(debuggable = true)

        assertTrue(plan.vmDetectLeakedClosableObjects)
        assertTrue(plan.vmDetectLeakedSqlLiteObjects)
        assertTrue(plan.vmDetectActivityLeaks)
        assertTrue(plan.vmPenaltyLog)
    }

    @Test
    fun `a debuggable plan is not off`() {
        assertFalse(StrictModePlan.forApp(debuggable = true).isOff)
    }

    @Test
    fun `an app that is not debuggable turns nothing on`() {
        val plan = StrictModePlan.forApp(debuggable = false)

        assertFalse(plan.threadDetectAll)
        assertFalse(plan.threadPenaltyLog)
        assertFalse(plan.vmDetectLeakedClosableObjects)
        assertFalse(plan.vmDetectLeakedSqlLiteObjects)
        assertFalse(plan.vmDetectActivityLeaks)
        assertFalse(plan.vmPenaltyLog)
    }

    @Test
    fun `a plan with nothing on says so`() {
        assertTrue(StrictModePlan.forApp(debuggable = false).isOff)
    }
}
