package moe.boundless.feature.settings.servers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerFormTest {
    @Test
    fun `komga and kavita need a key or a name and a password`() {
        for (kind in listOf(ServerKindChoice.Komga, ServerKindChoice.Kavita)) {
            val base = ServerForm(kind = kind, address = "http://nas.local:5000")
            assertFalse(base.canTest)
            assertTrue(base.copy(secret = "key").canTest)
            assertFalse(base.copy(useApiKey = false, secret = "pw").canTest)
            assertTrue(base.copy(useApiKey = false, username = "ann", secret = "pw").canTest)
            assertFalse(base.copy(secret = "key", address = " ").canTest)
        }
    }

    @Test
    fun `a catalog may be open or have a name and a password together`() {
        val base = ServerForm(kind = ServerKindChoice.Opds, useApiKey = false, address = "http://nas.local/opds")
        assertTrue(base.canTest)
        assertTrue(base.copy(username = "ann", secret = "pw").canTest)
        assertFalse(base.copy(username = "ann").canTest)
        assertFalse(base.copy(secret = "pw").canTest)
        assertFalse(base.copy(testing = true).canTest)
    }

    @Test
    fun `only a tested form can be saved and a row hides the switch for a catalog`() {
        val form = ServerForm(address = "x", secret = "k")
        assertFalse(form.canSave)
        assertTrue(form.copy(outcome = ServerTestOutcome.Connected(2, false, "Calibre")).canSave)
        assertEquals(true, ServerRow("1", "a", "b", true, true).canSync)
    }
}
