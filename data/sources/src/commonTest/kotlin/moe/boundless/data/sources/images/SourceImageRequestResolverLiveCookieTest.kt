package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The cookies the web view holds for a picture's host (a site's own script sets one the picture host needs): read when the picture
 * is asked for, and only for a host the picture's source may reach.
 */
class SourceImageRequestResolverLiveCookieTest {
    private val rig = ResolverRig(policyAllowing("cdn.example.com"))

    @Test
    fun `the cookie the web view holds for the host goes out with the picture`() =
        runTest {
            rig.webView.liveCookie = "codearc_reader=abc123"

            val request = rig.resolve(coverRef())

            assertEquals("codearc_reader=abc123", request.headers["Cookie"])
            assertEquals(listOf(CDN_COVER), rig.webView.cookieAsks)
        }

    @Test
    fun `a cookie of the web view replaces the one of the same name in the saved session and keeps the others`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, cookies = "a=1; cf_clearance=old"))
            rig.webView.liveCookie = "cf_clearance=new; b=2"

            val request = rig.resolve(coverRef())

            assertEquals("a=1; cf_clearance=new; b=2", request.headers["Cookie"])
        }

    @Test
    fun `a web view that holds none leaves the request as it was`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, cookies = "cf_clearance=abc"))

            val request = rig.resolve(coverRef())

            assertEquals("cf_clearance=abc", request.headers["Cookie"])
            assertNull(ResolverRig(policyAllowing("cdn.example.com")).resolve(coverRef()).headers["Cookie"])
        }

    @Test
    fun `a host the source may not reach is never asked for and gets no cookie`() =
        runTest {
            val closed = ResolverRig(policyAllowing("somewhere.else"))
            closed.webView.liveCookie = "secret=1"

            val request = closed.resolve(coverRef())

            assertNull(request.headers["Cookie"])
            assertEquals(emptyList(), closed.webView.cookieAsks)
        }

    @Test
    fun `a reference with no source is never asked for`() =
        runTest {
            rig.webView.liveCookie = "secret=1"

            val request = rig.resolve(coverRef(sourceId = null))

            assertNull(request.headers["Cookie"])
            assertEquals(emptyList(), rig.webView.cookieAsks)
        }

    @Test
    fun `pictures of one folder share one read of the cookie store`() =
        runTest {
            rig.webView.liveCookie = "k=v"

            rig.resolve(coverRef("$CDN_ORIGIN/ch/1.webp"))
            rig.resolve(coverRef("$CDN_ORIGIN/ch/2.webp"))
            rig.resolve(coverRef("$CDN_ORIGIN/other/3.webp"))

            assertEquals(listOf("$CDN_ORIGIN/ch/1.webp", "$CDN_ORIGIN/other/3.webp"), rig.webView.cookieAsks)
        }

    @Test
    fun `two cookie headers merge in order with the later one winning`() {
        assertEquals("a=1; b=3; c=4", mergeCookies("a=1; b=2", "b=3; c=4"))
        assertEquals("x=1", mergeCookies(null, "x=1"))
        assertEquals("a=1", mergeCookies("a=1", " ; "))
    }
}
