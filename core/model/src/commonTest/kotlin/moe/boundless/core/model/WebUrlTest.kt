package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebUrlTest {
    private fun host(url: String): String? = parseWebUrl(url)?.host

    @Test
    fun `a plain address has its host and origin`() {
        val url = parseWebUrl("https://api.example.com/v1/search?q=a#top")

        assertEquals("api.example.com", url?.host)
        assertEquals("https://api.example.com", url?.origin)
    }

    @Test
    fun `the host is lower case whatever the address says`() {
        assertEquals("example.com", host("HTTPS://Example.COM/Path"))
    }

    @Test
    fun `text before an at sign is credentials and never the host`() {
        assertEquals("evil.com", host("https://allowed.com@evil.com/"))
        assertEquals("evil.com", host("https://user:pass@evil.com:8443/x"))
        assertEquals("evil.com", host("https://allowed.com@foo@evil.com/"))
    }

    @Test
    fun `an at sign after the path is not credentials`() {
        assertEquals("allowed.com", host("https://allowed.com/path@evil.com"))
        assertEquals("allowed.com", host("https://allowed.com?next=@evil.com"))
    }

    @Test
    fun `credentials are not part of the origin`() {
        assertEquals("https://evil.com", parseWebUrl("https://allowed.com@evil.com/")?.origin)
    }

    @Test
    fun `a port stays out of the host and in the origin when it is not the default`() {
        val url = parseWebUrl("http://localhost:8080/x")

        assertEquals("localhost", url?.host)
        assertEquals(8080, url?.port)
        assertEquals("http://localhost:8080", url?.origin)
    }

    @Test
    fun `the default port of a scheme is dropped`() {
        assertEquals("https://example.com", parseWebUrl("https://example.com:443/")?.origin)
        assertEquals("http://example.com", parseWebUrl("http://example.com:80/")?.origin)
        assertEquals("https://example.com:80", parseWebUrl("https://example.com:80/")?.origin)
    }

    @Test
    fun `an empty port is no port`() {
        assertEquals("https://example.com", parseWebUrl("https://example.com:/x")?.origin)
    }

    @Test
    fun `a bad port is refused`() {
        assertNull(parseWebUrl("https://example.com:99999/"))
        assertNull(parseWebUrl("https://example.com:80a/"))
        assertNull(parseWebUrl("https://example.com:-1/"))
    }

    @Test
    fun `an ipv6 address loses its brackets as a host and keeps them in the origin`() {
        val url = parseWebUrl("http://[::1]:3000/x")

        assertEquals("::1", url?.host)
        assertEquals(3000, url?.port)
        assertEquals("http://[::1]:3000", url?.origin)
    }

    @Test
    fun `an ipv6 address in capitals is lower case`() {
        assertEquals("2001:db8::ff", host("https://[2001:DB8::FF]/"))
    }

    @Test
    fun `malformed ipv6 is refused`() {
        assertNull(parseWebUrl("https://[::1/"))
        assertNull(parseWebUrl("https://[::1]x/"))
        assertNull(parseWebUrl("https://[zzzz::1]/"))
        assertNull(parseWebUrl("https://[example.com]/"))
        assertNull(parseWebUrl("https://::1/"))
    }

    @Test
    fun `one trailing dot is dropped so a rooted name matches`() {
        assertEquals("example.com", host("https://example.com./"))
        assertEquals("https://example.com", parseWebUrl("https://EXAMPLE.com.:443/")?.origin)
    }

    @Test
    fun `empty labels are refused`() {
        assertNull(parseWebUrl("https://example..com/"))
        assertNull(parseWebUrl("https://.example.com/"))
        assertNull(parseWebUrl("https://example.com../"))
        assertNull(parseWebUrl("https://./"))
    }

    @Test
    fun `an empty host is refused`() {
        assertNull(parseWebUrl("https:///path"))
        assertNull(parseWebUrl("https://:8080/"))
        assertNull(parseWebUrl("https://user@/"))
    }

    @Test
    fun `only http and https are accepted`() {
        assertNull(parseWebUrl("file:///etc/passwd"))
        assertNull(parseWebUrl("ftp://example.com/"))
        assertNull(parseWebUrl("javascript://example.com/%0aalert(1)"))
        assertNull(parseWebUrl("data:text/html,hi"))
        assertNull(parseWebUrl("about:blank"))
        assertNull(parseWebUrl("//example.com/"))
        assertNull(parseWebUrl("example.com"))
        assertNull(parseWebUrl(""))
    }

    @Test
    fun `whitespace control characters and backslashes up front or in the authority are refused`() {
        assertNull(parseWebUrl(" https://example.com/"))
        assertNull(parseWebUrl("https://example.com /"))
        assertNull(parseWebUrl("https://exam\nple.com/"))
        assertNull(parseWebUrl("https://exam\u0000ple.com/"))
        assertNull(parseWebUrl("https://evil.com\\@allowed.com/"))
        assertNull(parseWebUrl("https:\\\\example.com/"))
    }

    @Test
    fun `a space or backslash after the authority is left to the transport`() {
        assertEquals("x.com", host("https://x.com/search?q=one piece"))
        assertEquals("x.com", host("https://x.com/a b/c#frag ment"))
        assertEquals("x.com", host("https://x.com/a\\b"))
        assertEquals("x.com", host("https://x.com?next=a b"))
        assertEquals("https://x.com", parseWebUrl("https://x.com/search?q=one piece")?.origin)
    }

    @Test
    fun `a control character after the authority is left to the transport`() {
        assertEquals("x.com", host("https://x.com/a\nb"))
        assertEquals("x.com", host("https://x.com/?q=\t1"))
    }

    @Test
    fun `whitespace and backslashes inside the authority are still refused`() {
        assertNull(parseWebUrl("https://x.com\\/path"))
        assertNull(parseWebUrl("https://x.com\t/path"))
        assertNull(parseWebUrl("https://us er@x.com/path"))
        assertNull(parseWebUrl("https://x.com:80 80/path"))
        assertNull(parseWebUrl("https://allowed.com\\@evil.com/path"))
    }

    @Test
    fun `percent signs and non ascii characters in the host are refused`() {
        assertNull(parseWebUrl("https://%65vil.com/"))
        assertNull(parseWebUrl("https://examéple.com/"))
        assertNull(parseWebUrl("https://exa*mple.com/"))
    }

    @Test
    fun `a host from a parsed address decides the allowlist`() {
        val hosts = listOf("allowed.com", "*.cdn.example")

        fun allowed(url: String): Boolean = parseWebUrl(url)?.let { isHostAllowed(hosts, false, it.host) } ?: false

        assertTrue(allowed("https://allowed.com/x"))
        assertTrue(allowed("https://ALLOWED.com:8443/x"))
        assertTrue(allowed("https://allowed.com./x"))
        assertTrue(allowed("https://img.cdn.example/x"))
        assertFalse(allowed("https://allowed.com@evil.com/"))
        assertFalse(allowed("https://evil.com/?allowed.com"))
        assertFalse(allowed("https://allowed.com.evil.com/"))
        assertFalse(allowed("https://cdn.example/"))
        assertFalse(allowed("ftp://allowed.com/"))
    }
}
