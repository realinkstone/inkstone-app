package moe.boundless.kmp.reader.platform

import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.feature.reader.rules.WindowTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowApplierTest {
    private val surface = RecordingWindowSurface()
    private val owners = KeepAwakeOwners()
    private val applier = WindowApplier(surface, owners, "reader:1", sdk = 36)
    private val immersive = WindowPlan(immersive = true, contentInCutout = true, keepAwake = true, orientation = RotationLock.Landscape)
    private val bars = WindowPlan(immersive = false, contentInCutout = false, keepAwake = false, orientation = RotationLock.Automatic)

    private val applied = listOf("bars hide=true behavior=2", "cutout 3")

    @Test
    fun `a changed plan applies the bars the cutout the orientation and the screen lock`() {
        applier.onTrigger(WindowTrigger.PlanChanged, immersive)

        assertEquals(applied + listOf("orientation 11", "keepOn true"), surface.calls)
        assertTrue(owners.held)
    }

    @Test
    fun `a changed plan that hides nothing still applies`() {
        applier.onTrigger(WindowTrigger.PlanChanged, bars)

        assertEquals(listOf("bars hide=false behavior=2", "cutout null", "orientation 13", "keepOn false"), surface.calls)
    }

    @Test
    fun `focus gained applies the bars and the cutout again for an immersive plan and nothing else`() {
        applier.onTrigger(WindowTrigger.FocusGained, immersive)

        assertEquals(applied, surface.calls)
    }

    @Test
    fun `resume applies the bars and the cutout again for an immersive plan`() {
        applier.onTrigger(WindowTrigger.Resume, immersive)

        assertEquals(applied, surface.calls)
    }

    @Test
    fun `the first frame applies the bars and the cutout again for an immersive plan`() {
        applier.onTrigger(WindowTrigger.FirstFrame, immersive)

        assertEquals(applied, surface.calls)
    }

    @Test
    fun `focus lost never applies because the system owns the bars while a shade is up`() {
        applier.onTrigger(WindowTrigger.FocusLost, immersive)

        assertTrue(surface.calls.isEmpty())
    }

    @Test
    fun `a plan that hides nothing has nothing to restore on focus resume or the first frame`() {
        for (trigger in listOf(WindowTrigger.FocusGained, WindowTrigger.Resume, WindowTrigger.FirstFrame)) {
            applier.onTrigger(trigger, bars)
        }

        assertTrue(surface.calls.isEmpty())
    }

    @Test
    fun `a reapply does not touch the orientation or the screen lock`() {
        applier.onTrigger(WindowTrigger.PlanChanged, immersive)
        surface.calls.clear()

        applier.onTrigger(WindowTrigger.FocusGained, immersive)

        assertEquals(applied, surface.calls)
        assertTrue(owners.held)
    }

    @Test
    fun `turning keep awake off lets the screen sleep`() {
        applier.onTrigger(WindowTrigger.PlanChanged, immersive)
        applier.onTrigger(WindowTrigger.PlanChanged, immersive.copy(keepAwake = false))

        assertEquals("keepOn false", surface.calls.last())
        assertFalse(owners.held)
    }

    @Test
    fun `another owner keeps the screen on after this reader lets go`() {
        owners.acquire("migration")
        applier.onTrigger(WindowTrigger.PlanChanged, immersive)
        applier.onTrigger(WindowTrigger.PlanChanged, immersive.copy(keepAwake = false))

        assertEquals("keepOn true", surface.calls.last())
        assertTrue(owners.held)
    }

    @Test
    fun `dispose restores the window and gives up the screen lock`() {
        applier.onTrigger(WindowTrigger.PlanChanged, immersive)
        surface.calls.clear()

        applier.dispose()

        assertEquals(listOf("restore", "keepOn false"), surface.calls)
        assertFalse(owners.held)
    }

    @Test
    fun `the focus listener maps to the two focus triggers`() {
        assertEquals(WindowTrigger.FocusGained, focusTrigger(true))
        assertEquals(WindowTrigger.FocusLost, focusTrigger(false))
    }
}
