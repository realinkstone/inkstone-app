package moe.boundless.core.webview

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScriptRequestAllowsTest {
    private fun request(hosts: List<String>?) = ScriptRequest(null, null, "", "", false, "ua", hosts)

    @Test
    fun `no host list allows any address`() {
        assertTrue(request(null).allows("https://evil.example/x"))
    }

    @Test
    fun `an address on the list is allowed and another is not`() {
        val r = request(listOf("good.example", "*.cdn.example"))
        assertTrue(r.allows("https://GOOD.example:8443/a?b#c"))
        assertTrue(r.allows("https://img.cdn.example/a"))
        assertFalse(r.allows("https://evil.example/a"))
        assertFalse(r.allows("https://cdn.example/a"))
    }

    @Test
    fun `credentials and backslashes cannot smuggle another host`() {
        val r = request(listOf("good.example"))
        assertFalse(r.allows("https://good.example@evil.example/"))
        assertFalse(r.allows("https://good.example\\@evil.example/"))
        assertFalse(r.allows("https://evil.example/good.example"))
    }

    @Test
    fun `a list refuses other schemes but not a blank page`() {
        val r = request(listOf("good.example"))
        assertFalse(r.allows("file:///etc/passwd"))
        assertFalse(r.allows("javascript:alert(1)"))
        assertTrue(r.allows("about:blank"))
    }

    @Test
    fun `an empty list allows nothing on the network`() {
        assertFalse(request(emptyList()).allows("https://good.example/"))
    }
}
