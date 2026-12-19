package moe.boundless.feature.security

import moe.boundless.feature.security.pin.PinEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PinEntryTest {
    private fun type(
        start: PinEntry,
        digits: String,
    ): PinEntry.Step {
        var step: PinEntry.Step = PinEntry.Step.Continue(start)
        for (c in digits) {
            val entry = (step as PinEntry.Step.Continue).entry
            step = entry.push(c.digitToInt())
        }
        return step
    }

    @Test
    fun `four digits complete the first entry and start the confirmation`() {
        val step = type(PinEntry(), "1234")
        assertIs<PinEntry.Step.Continue>(step)
        assertTrue(step.entry.isConfirming)
        assertEquals("", step.entry.entered)
        assertEquals("1234", step.entry.first)
    }

    @Test
    fun `typing the same four digits again is done`() {
        val first = (type(PinEntry(), "4821") as PinEntry.Step.Continue).entry
        assertEquals(PinEntry.Step.Done("4821"), type(first, "4821"))
    }

    @Test
    fun `a different second entry is a mismatch`() {
        val first = (type(PinEntry(), "4821") as PinEntry.Step.Continue).entry
        assertEquals(PinEntry.Step.Mismatch, type(first, "4822"))
    }

    @Test
    fun `backspace removes the last digit and does nothing on an empty entry`() {
        val three = (type(PinEntry(), "123") as PinEntry.Step.Continue).entry
        assertEquals("12", three.backspace().entered)
        assertEquals(PinEntry(), PinEntry().backspace())
    }

    @Test
    fun `a digit that is not a digit is ignored`() {
        val step = PinEntry().push(12)
        assertEquals(PinEntry.Step.Continue(PinEntry()), step)
        assertFalse(PinEntry().isConfirming)
    }
}
