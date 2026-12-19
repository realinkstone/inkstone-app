package moe.boundless.kmp.updates

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationPermissionTest {
    @Test
    fun `below Android 13 never asks`() {
        for (sdk in listOf(26, 28, 30, 32)) {
            assertFalse(NotificationPermission.shouldAsk(sdk, enabled = false, askedBefore = false), "at API $sdk")
        }
    }

    @Test
    fun `notifications that are enabled never ask`() {
        for (sdk in listOf(33, 34, 36, 37)) {
            assertFalse(NotificationPermission.shouldAsk(sdk, enabled = true, askedBefore = false), "at API $sdk")
        }
    }

    @Test
    fun `Android 13 and later asks when it is off and was not asked`() {
        for (sdk in listOf(33, 34, 36, 37)) {
            assertTrue(NotificationPermission.shouldAsk(sdk, enabled = false, askedBefore = false), "at API $sdk")
        }
    }

    @Test
    fun `it asks once and not again after a refusal`() {
        assertTrue(NotificationPermission.shouldAsk(34, enabled = false, askedBefore = false))
        assertFalse(NotificationPermission.shouldAsk(34, enabled = false, askedBefore = true))
    }

    @Test
    fun `the first version that asks is Android 13`() {
        assertEquals(33, NotificationPermission.FIRST_SDK_WITH_PERMISSION)
        assertFalse(NotificationPermission.shouldAsk(32, enabled = false, askedBefore = false))
        assertTrue(NotificationPermission.shouldAsk(33, enabled = false, askedBefore = false))
    }
}
