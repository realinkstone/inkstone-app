package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals

class StreakMergeTest {
    private val today = 20_000

    private fun account(
        current: Int = 36,
        longest: Int = 60,
        last: Int? = today,
    ) = AccountStreak(current, longest, last)

    @Test
    fun `no account keeps the count made here`() {
        assertEquals(14, StreakMerge.current(local = 14, readToday = true, account = null, today = today))
        assertEquals(14, StreakMerge.longest(local = 14, account = null))
    }

    @Test
    fun `the account's longer run replaces the short one made here`() {
        assertEquals(36, StreakMerge.current(local = 14, readToday = true, account = account(), today = today))
    }

    @Test
    fun `a run the account counted through yesterday is alive and today's reading adds one`() {
        val yesterday = account(last = today - 1)

        assertEquals(37, StreakMerge.current(local = 1, readToday = true, account = yesterday, today = today))
        assertEquals(36, StreakMerge.current(local = 0, readToday = false, account = yesterday, today = today))
    }

    @Test
    fun `a run the account let end does not come back`() {
        val ended = account(last = today - 2)

        assertEquals(3, StreakMerge.current(local = 3, readToday = true, account = ended, today = today))
        assertEquals(0, StreakMerge.current(local = 0, readToday = false, account = ended, today = today))
    }

    @Test
    fun `a run longer here than the account counted stands`() {
        assertEquals(40, StreakMerge.current(local = 40, readToday = true, account = account(current = 36), today = today))
    }

    @Test
    fun `an account that never read has no day and leaves the count made here`() {
        assertEquals(5, StreakMerge.current(local = 5, readToday = true, account = account(current = 0, last = null), today = today))
    }

    @Test
    fun `the longest is whichever side saw more`() {
        assertEquals(60, StreakMerge.longest(local = 14, account = account(longest = 60)))
        assertEquals(70, StreakMerge.longest(local = 70, account = account(longest = 60)))
    }
}
