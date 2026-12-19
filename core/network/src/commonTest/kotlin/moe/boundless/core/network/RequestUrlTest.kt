package moe.boundless.core.network

import kotlin.test.Test
import kotlin.test.assertEquals

class RequestUrlTest {
    @Test
    fun `a plain address is left as it is`() {
        assertEquals("https://example.com/a/b?q=1&r=2", encodeRequestUrl("https://example.com/a/b?q=1&r=2"))
    }

    @Test
    fun `a space in the query is encoded`() {
        assertEquals("https://example.com/s?q=one%20piece", encodeRequestUrl("https://example.com/s?q=one piece"))
    }

    @Test
    fun `a space in the path is encoded`() {
        assertEquals("https://example.com/a%20b", encodeRequestUrl("https://example.com/a b"))
    }

    @Test
    fun `brackets and bars are encoded`() {
        assertEquals("https://example.com/s?x%5B%5D=1%7C2", encodeRequestUrl("https://example.com/s?x[]=1|2"))
    }

    @Test
    fun `a non ASCII character becomes its UTF-8 bytes`() {
        assertEquals("https://example.com/%C3%A9?q=%E2%9C%93", encodeRequestUrl("https://example.com/é?q=✓"))
    }

    @Test
    fun `an escape that is already there is kept`() {
        assertEquals("https://example.com/s?a=%2B&b=%20&c=%e2%9c%93", encodeRequestUrl("https://example.com/s?a=%2B&b=%20&c=%e2%9c%93"))
    }

    @Test
    fun `a plus stays a plus`() {
        assertEquals("https://example.com/s?token=ab+cd/ef==", encodeRequestUrl("https://example.com/s?token=ab+cd/ef=="))
    }

    @Test
    fun `a percent sign that starts no escape is encoded`() {
        assertEquals("https://example.com/100%25", encodeRequestUrl("https://example.com/100%"))
        assertEquals("https://example.com/a%25zz", encodeRequestUrl("https://example.com/a%zz"))
    }

    @Test
    fun `the fragment is dropped`() {
        assertEquals("https://example.com/a?b=1", encodeRequestUrl("https://example.com/a?b=1#top"))
    }

    @Test
    fun `an address with no path is left alone`() {
        assertEquals("https://example.com", encodeRequestUrl("https://example.com"))
        assertEquals("https://example.com:8080?x=a%20b", encodeRequestUrl("https://example.com:8080?x=a b"))
    }

    @Test
    fun `the authority is never touched`() {
        assertEquals("https://user:pa%ss@example.com/p", encodeRequestUrl("https://user:pa%ss@example.com/p"))
    }
}
