package moe.boundless.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RedirectsTest {
    private val base = "https://example.com/a/b/page.html?x=1"

    @Test
    fun `an absolute location is kept as written`() {
        assertEquals("https://other.example/p?q=a+b", resolveLocation(base, "https://other.example/p?q=a+b"))
    }

    @Test
    fun `a location off http and https is refused`() {
        assertNull(resolveLocation(base, "ftp://example.com/file"))
        assertNull(resolveLocation(base, "javascript:alert(1)"))
        assertNull(resolveLocation(base, "mailto:someone@example.com"))
    }

    @Test
    fun `a protocol relative location takes the scheme of the page`() {
        assertEquals("https://cdn.example/x", resolveLocation(base, "//cdn.example/x"))
    }

    @Test
    fun `a rooted location keeps the site`() {
        assertEquals("https://example.com/login?next=a+b", resolveLocation(base, "/login?next=a+b"))
    }

    @Test
    fun `a relative location starts at the folder of the page`() {
        assertEquals("https://example.com/a/b/next.html", resolveLocation(base, "next.html"))
    }

    @Test
    fun `dot segments are applied`() {
        assertEquals("https://example.com/a/c.html", resolveLocation(base, "../c.html"))
        assertEquals("https://example.com/c.html", resolveLocation(base, "../../../c.html"))
        assertEquals("https://example.com/a/b/", resolveLocation(base, "./"))
        assertEquals("https://example.com/x/y", resolveLocation(base, "/x/./z/../y"))
    }

    @Test
    fun `a query only location keeps the path`() {
        assertEquals("https://example.com/a/b/page.html?y=2", resolveLocation(base, "?y=2"))
    }

    @Test
    fun `a GET follows every redirect status with the same method`() {
        for (status in listOf(301, 302, 303, 307, 308)) {
            val step = nextRedirect("GET", status, "/next", base)
            assertEquals("GET", step?.method)
            assertEquals("https://example.com/next", step?.url)
            assertFalse(step!!.dropBody)
        }
    }

    @Test
    fun `a HEAD follows a redirect as a HEAD`() {
        assertEquals("HEAD", nextRedirect("HEAD", 301, "/next", base)?.method)
    }

    @Test
    fun `a POST follows only a 303 and becomes a GET`() {
        val step = nextRedirect("POST", 303, "/next", base)
        assertEquals("GET", step?.method)
        assertTrue(step!!.dropBody)
        for (status in listOf(301, 302, 307, 308)) assertNull(nextRedirect("POST", status, "/next", base))
    }

    @Test
    fun `other methods are never redirected`() {
        for (method in listOf("PUT", "PATCH", "DELETE")) assertNull(nextRedirect(method, 302, "/next", base))
    }

    @Test
    fun `a reply that is not a redirect is the answer`() {
        assertNull(nextRedirect("GET", 200, "/next", base))
        assertNull(nextRedirect("GET", 304, "/next", base))
    }

    @Test
    fun `a redirect with no usable location is the answer`() {
        assertNull(nextRedirect("GET", 302, null, base))
        assertNull(nextRedirect("GET", 302, "   ", base))
        assertNull(nextRedirect("GET", 302, "ftp://example.com/x", base))
    }

    @Test
    fun `two addresses on one site are not another site`() {
        assertFalse(isOtherSite("https://example.com/a", "https://EXAMPLE.com/b?q=1"))
    }

    @Test
    fun `a different host scheme or port is another site`() {
        assertTrue(isOtherSite("https://example.com/a", "https://other.example/a"))
        assertTrue(isOtherSite("https://example.com/a", "http://example.com/a"))
        assertTrue(isOtherSite("https://example.com/a", "https://example.com:8443/a"))
    }
}
