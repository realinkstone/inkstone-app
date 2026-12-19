package moe.boundless.data.sources.webview

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChallengeSessionTest {
    private fun session(expiresAt: Long?) =
        ChallengeSession(
            origin = "https://a.example",
            cookieHeader = "cf_clearance=x",
            userAgent = "Agent/1.0",
            mode = ChallengeMode.CookieBridge,
            solvedAtEpochMillis = 1_000,
            expiresAtEpochMillis = expiresAt,
        )

    @Test
    fun `a session is live until its clearance expires`() {
        assertFalse(session(expiresAt = 5_000).isExpired(nowEpochMillis = 5_000))
        assertTrue(session(expiresAt = 5_000).isExpired(nowEpochMillis = 5_001))
    }

    @Test
    fun `a session with no expiry is expired the moment after it was solved`() {
        assertFalse(session(expiresAt = null).isExpired(nowEpochMillis = 1_000))
        assertTrue(session(expiresAt = null).isExpired(nowEpochMillis = 1_001))
    }
}
