package moe.boundless.data.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PkceTest {
    @Test
    fun `the S256 challenge matches the RFC 7636 example`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challengeS256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun `a verifier has the length asked and only unreserved characters`() {
        val verifier = Pkce.verifier(CountingRandom(), 96)
        assertEquals(96, verifier.length)
        assertTrue(verifier.all { it in Pkce.UNRESERVED })
        assertTrue(Pkce.state(CountingRandom()).length == 32)
    }

    @Test
    fun `percent encoding leaves unreserved characters and escapes the rest`() {
        assertEquals("a-b_c.d~e%20f%2F%C3%A9", encode("a-b_c.d~e f/é"))
        assertEquals("a=1&b=x%26y", formBody(linkedMapOf("a" to "1", "b" to "x&y")))
    }
}
