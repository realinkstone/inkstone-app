package moe.boundless.data.servers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ServerAddressTest {
    private fun valid(text: String) = assertIs<ServerAddressResult.Valid>(ServerAddress.parse(text))

    @Test
    fun `a home address without a scheme gets http and a public one gets https`() {
        assertEquals("http://192.168.1.20:25600", valid("192.168.1.20:25600").baseUrl)
        assertEquals("http://nas.local:25600", valid("nas.local:25600").baseUrl)
        assertEquals("https://komga.example.com", valid("komga.example.com").baseUrl)
    }

    @Test
    fun `trailing slashes the query and the fragment are dropped but a proxy path stays`() {
        assertEquals("https://example.com/komga", valid("https://example.com/komga/?x=1#top").baseUrl)
    }

    @Test
    fun `plain http to a public host is flagged and to a home host is not`() {
        assertTrue(valid("http://example.com").plainRemote)
        assertFalse(valid("http://192.168.1.20").plainRemote)
        assertFalse(valid("https://example.com").plainRemote)
    }

    @Test
    fun `a login inside the address is refused`() {
        assertIs<ServerAddressResult.Invalid>(ServerAddress.parse("https://me:secret@example.com"))
    }

    @Test
    fun `an empty or broken address is invalid`() {
        assertIs<ServerAddressResult.Invalid>(ServerAddress.parse("  "))
        assertIs<ServerAddressResult.Invalid>(ServerAddress.parse("ftp://example.com"))
    }

    @Test
    fun `origins compare by scheme host and port`() {
        assertTrue(ServerAddress.sameOrigin("https://a.com/komga", "https://a.com:443/api/v1/x"))
        assertFalse(ServerAddress.sameOrigin("https://a.com", "http://a.com"))
        assertFalse(ServerAddress.sameOrigin("https://a.com", "https://b.com"))
        assertFalse(ServerAddress.sameOrigin("https://a.com", "https://a.com:8443"))
    }
}
