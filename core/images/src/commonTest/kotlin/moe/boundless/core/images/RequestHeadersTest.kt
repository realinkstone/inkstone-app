package moe.boundless.core.images

import kotlin.test.Test
import kotlin.test.assertEquals

class RequestHeadersTest {
    private fun requestWith(headers: Map<String, String>) =
        ImageRequest(url = "https://cdn.example.com/a.jpg", headers = headers, descramble = false, cacheKey = "k")

    @Test
    fun `good headers pass and their values are trimmed`() {
        val kept = RequestHeaders.forNetwork(requestWith(mapOf("Referer" to "  https://example.com/  ", "X-Token" to "abc")))

        assertEquals(mapOf("Referer" to "https://example.com/", "X-Token" to "abc"), kept)
    }

    @Test
    fun `a name that is not an HTTP token is dropped and the others stay`() {
        val kept = RequestHeaders.forNetwork(requestWith(mapOf("Bad Name" to "x", "" to "y", "Good-Name" to "z")))

        assertEquals(mapOf("Good-Name" to "z"), kept)
    }

    @Test
    fun `a value with a control or non ASCII character is dropped`() {
        val kept = RequestHeaders.forNetwork(requestWith(mapOf("A" to "line\nbreak", "B" to "café", "C" to "tab\tok")))

        assertEquals(mapOf("C" to "tab\tok"), kept)
    }

    @Test
    fun `Accept Encoding is dropped whatever its case so the client keeps decompressing`() {
        val kept =
            RequestHeaders.forNetwork(
                requestWith(mapOf("accept-encoding" to "gzip", "Accept-Encoding" to "br", "Accept" to "image/*")),
            )

        assertEquals(mapOf("Accept" to "image/*"), kept)
    }

    @Test
    fun `repeated response headers join with a comma and a space`() {
        assertEquals(
            mapOf("Set-Cookie" to "a=1, b=2", "X-Seed" to "7"),
            RequestHeaders.ofResponse(mapOf("Set-Cookie" to listOf("a=1", "b=2"), "X-Seed" to listOf("7"))),
        )
    }
}
