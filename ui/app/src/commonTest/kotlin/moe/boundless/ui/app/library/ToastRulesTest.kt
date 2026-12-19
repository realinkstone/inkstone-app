package moe.boundless.ui.app.library

import moe.boundless.core.common.UserMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ToastRulesTest {
    @Test
    fun `a notice stays for the short time`() {
        assertEquals(ToastRules.NOTICE_MS, ToastRules.durationOf(UserMessage(1, "Saved")))
    }

    @Test
    fun `an error stays longer`() {
        assertEquals(ToastRules.ERROR_MS, ToastRules.durationOf(UserMessage(1, "Failed", isError = true)))
        assertTrue(ToastRules.ERROR_MS > ToastRules.NOTICE_MS)
    }
}
