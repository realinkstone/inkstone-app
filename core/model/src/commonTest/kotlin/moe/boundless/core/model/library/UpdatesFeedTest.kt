package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdatesFeedTest {
    @Test
    fun `the limit is one of the five choices and a stray value reads as the default`() {
        assertEquals(listOf(50, 100, 200, 500, 1000), UpdatesFeedSettings.LIMITS)
        assertEquals(500, UpdatesFeedSettings.limitOf(500))
        assertEquals(200, UpdatesFeedSettings.limitOf(75))
        assertEquals(200, UpdatesFeedSettings.limitOf(null))
        assertEquals(200, UpdatesFeedSettings().limit)
        assertTrue(UpdatesFeedSettings().groupByDate)
    }

    @Test
    fun `a clear hides what came before it and nothing when it never happened`() {
        assertTrue(UpdatesFeedClear.lists(latestChapterAt = 5, clearedAt = 0))
        assertTrue(UpdatesFeedClear.lists(latestChapterAt = 11, clearedAt = 10))
        assertFalse(UpdatesFeedClear.lists(latestChapterAt = 10, clearedAt = 10))
        assertFalse(UpdatesFeedClear.lists(latestChapterAt = 3, clearedAt = 10))
    }
}
