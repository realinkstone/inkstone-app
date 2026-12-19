package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.RotationLock
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The trigger rule of the window effect: what brings the bars back after a notification shade on an OEM skin. */
class WindowReapplyTest {
    private val immersive = WindowPlan(immersive = true, contentInCutout = false, keepAwake = false, orientation = RotationLock.Automatic)
    private val plain = immersive.copy(immersive = false)

    @Test
    fun `regaining focus applies an immersive plan again`() {
        assertTrue(WindowReapply.shouldApply(WindowTrigger.FocusGained, immersive))
    }

    @Test
    fun `resuming and the first frame apply an immersive plan again`() {
        assertTrue(WindowReapply.shouldApply(WindowTrigger.Resume, immersive))
        assertTrue(WindowReapply.shouldApply(WindowTrigger.FirstFrame, immersive))
    }

    @Test
    fun `losing focus never applies because the system owns the bars then`() {
        assertFalse(WindowReapply.shouldApply(WindowTrigger.FocusLost, immersive))
        assertFalse(WindowReapply.shouldApply(WindowTrigger.FocusLost, plain))
    }

    @Test
    fun `a plan that hides nothing has nothing to restore on focus or resume`() {
        assertFalse(WindowReapply.shouldApply(WindowTrigger.FocusGained, plain))
        assertFalse(WindowReapply.shouldApply(WindowTrigger.Resume, plain))
        assertFalse(WindowReapply.shouldApply(WindowTrigger.FirstFrame, plain))
    }

    @Test
    fun `a changed plan is always applied so the bars come back when full screen goes off`() {
        assertTrue(WindowReapply.shouldApply(WindowTrigger.PlanChanged, immersive))
        assertTrue(WindowReapply.shouldApply(WindowTrigger.PlanChanged, plain))
    }
}
