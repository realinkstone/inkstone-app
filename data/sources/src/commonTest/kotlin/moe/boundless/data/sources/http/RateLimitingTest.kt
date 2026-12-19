package moe.boundless.data.sources.http

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RateLimitingTest {
    @Test
    fun `a 429 is a throttle`() {
        assertTrue(isThrottle(429, emptyMap()))
    }

    @Test
    fun `a 503 is a throttle only when it says when to come back`() {
        assertTrue(isThrottle(503, mapOf("retry-after" to "5")))
        assertFalse(isThrottle(503, emptyMap()))
    }

    @Test
    fun `other statuses are not throttles`() {
        assertFalse(isThrottle(200, emptyMap()))
        assertFalse(isThrottle(403, mapOf("retry-after" to "5")))
        assertFalse(isThrottle(500, emptyMap()))
    }
}
