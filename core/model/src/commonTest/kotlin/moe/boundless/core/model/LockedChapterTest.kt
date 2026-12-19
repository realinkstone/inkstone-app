package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class LockedChapterTest {
    @Test
    fun `a locked chapter name splits into a clean title and a lock label`() {
        val result = splitLockedChapterTitle("Chapter 145 (Locked, unlocks in 5h 3m)")

        assertEquals("Chapter 145", result.title)
        assertEquals("5h 3m", result.lockLabel)
    }

    @Test
    fun `an hours only label is kept`() {
        val result = splitLockedChapterTitle("Chapter 12 (Locked, unlocks in 5h)")

        assertEquals("Chapter 12", result.title)
        assertEquals("5h", result.lockLabel)
    }

    @Test
    fun `a minutes only label is kept`() {
        val result = splitLockedChapterTitle("Chapter 12 (Locked, unlocks in 3m)")

        assertEquals("Chapter 12", result.title)
        assertEquals("3m", result.lockLabel)
    }

    @Test
    fun `the moments label is kept`() {
        val result = splitLockedChapterTitle("Chapter 12 (Locked, unlocks in moments)")

        assertEquals("Chapter 12", result.title)
        assertEquals("moments", result.lockLabel)
    }

    @Test
    fun `a chapter that is not locked comes back unchanged with no label`() {
        val result = splitLockedChapterTitle("Chapter 145")

        assertEquals("Chapter 145", result.title)
        assertNull(result.lockLabel)
    }

    @Test
    fun `an unrelated parenthetical is not a lock suffix`() {
        val result = splitLockedChapterTitle("Chapter 12 (Extra)")

        assertEquals("Chapter 12 (Extra)", result.title)
        assertNull(result.lockLabel)
    }

    @Test
    fun `trailing spaces after the suffix are ignored`() {
        val result = splitLockedChapterTitle("Chapter 12 (Locked, unlocks in 5h)  ")

        assertEquals("Chapter 12", result.title)
        assertEquals("5h", result.lockLabel)
    }

    @Test
    fun `the countdown of hours and minutes adds up`() {
        assertEquals(5.hours + 3.minutes, parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in 5h 3m)"))
    }

    @Test
    fun `the countdown of hours alone and minutes alone`() {
        assertEquals(5.hours, parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in 5h)"))
        assertEquals(3.minutes, parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in 3m)"))
    }

    @Test
    fun `moments is a countdown of zero`() {
        assertEquals(Duration.ZERO, parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in moments)"))
    }

    @Test
    fun `a name with no suffix or countdown text in another shape has no countdown`() {
        assertNull(parseLockedChapterCountdown("Chapter 1"))
        assertNull(parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in soon)"))
        assertNull(parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in 2d)"))
        assertNull(parseLockedChapterCountdown("Chapter 1 (Locked, unlocks in 99999999999h)"))
    }

    @Test
    fun `the label and the countdown read the same suffix`() {
        val name = "Chapter 9 (Locked, unlocks in 1h 30m)"

        assertEquals("1h 30m", splitLockedChapterTitle(name).lockLabel)
        assertEquals(90.minutes, parseLockedChapterCountdown(name))
    }
}
