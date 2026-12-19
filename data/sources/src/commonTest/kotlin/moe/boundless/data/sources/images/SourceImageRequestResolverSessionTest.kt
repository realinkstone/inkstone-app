package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The saved session of the image's own origin, with a policy that allows every host. Hosts a source may not reach are in the host tests. */
class SourceImageRequestResolverSessionTest {
    private val rig = ResolverRig()

    @Test
    fun `a solved origin reuses the user agent and cookies its clearance was issued to`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, cookies = "cf_clearance=abc", agent = "SolvedAgent/2.0"))

            val request = rig.resolve(coverRef(headers = mapOf("cookie" to "stale=1", "User-Agent" to "SourceAgent/1.0")))

            assertEquals("SolvedAgent/2.0", request.headers["User-Agent"])
            assertEquals("cf_clearance=abc", request.headers["Cookie"])
            assertEquals(1, request.headers.named("cookie").size)
            assertEquals(1, request.headers.named("user-agent").size)
        }

    @Test
    fun `a session cookie for origin A is not sent to origin B`() =
        runTest {
            rig.save(imageSession("https://a.example", cookies = "secret=a"))

            val request = rig.resolve(coverRef(url = "https://b.example/cover.jpg", headers = mapOf("Referer" to "https://a.example/")))

            assertNull(request.headers["Cookie"])
            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
            assertEquals(listOf("https://b.example"), rig.store.asked)
        }

    @Test
    fun `the session is looked up by the origin of the image and not the source`() =
        runTest {
            rig.resolve(coverRef(url = "https://cdn.example.com:8443/a.jpg"))
            rig.resolve(coverRef(url = "HTTPS://Cdn.Example.com:443/a.jpg"))
            rig.resolve(coverRef(url = "http://cdn.example.com:80/a.jpg?x=1#top"))

            assertEquals(
                listOf("https://cdn.example.com:8443", "https://cdn.example.com", "http://cdn.example.com"),
                rig.store.asked,
            )
        }

    @Test
    fun `a session on the same host and another port is not used`() =
        runTest {
            rig.save(imageSession("https://cdn.example.com:8443"))

            assertNull(rig.resolve(coverRef()).headers["Cookie"])
        }

    @Test
    fun `a session cookie replaces a declared one`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, cookies = "cf_clearance=abc"))

            val request = rig.resolve(coverRef(headers = mapOf("Cookie" to "declared=1", "COOKIE" to "also=2")))

            assertEquals(1, request.headers.named("cookie").size)
            assertEquals("cf_clearance=abc", request.headers["Cookie"])
        }

    @Test
    fun `a session user agent replaces a declared one`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, agent = "SolvedAgent/2.0"))

            val request = rig.resolve(coverRef(headers = mapOf("user-agent" to "SourceAgent/1.0")))

            assertEquals(1, request.headers.named("user-agent").size)
            assertEquals("SolvedAgent/2.0", request.headers["User-Agent"])
        }

    @Test
    fun `a blank session user agent falls back to the device agent`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, cookies = "cf_clearance=abc", agent = "   "))

            val request = rig.resolve(coverRef())

            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
            assertEquals("cf_clearance=abc", request.headers["Cookie"])
        }

    @Test
    fun `a blank session user agent keeps the one the source declared`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN, agent = ""))

            val request = rig.resolve(coverRef(headers = mapOf("User-Agent" to "SourceAgent/1.0")))

            assertEquals("SourceAgent/1.0", request.headers["User-Agent"])
        }

    @Test
    fun `a declared cookie is kept when the site has no session`() =
        runTest {
            val request = rig.resolve(coverRef(headers = mapOf("Cookie" to "mine=1")))

            assertEquals("mine=1", request.headers["Cookie"])
        }

    @Test
    fun `other headers pass through next to a session`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN))

            val request = rig.resolve(coverRef(headers = mapOf("Referer" to "https://site.example/", "Accept-Language" to "en")))

            assertEquals("https://site.example/", request.headers["Referer"])
            assertEquals("en", request.headers["Accept-Language"])
        }

    @Test
    fun `a check solved a moment ago applies to the next picture`() =
        runTest {
            assertNull(rig.resolve(coverRef()).headers["Cookie"])

            rig.save(imageSession(CDN_ORIGIN, cookies = "cf_clearance=fresh"))

            assertEquals("cf_clearance=fresh", rig.resolve(coverRef()).headers["Cookie"])
        }

    @Test
    fun `a forgotten session is no longer sent`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN))
            rig.store.invalidate(CDN_ORIGIN)

            assertNull(rig.resolve(coverRef()).headers["Cookie"])
        }

    @Test
    fun `a session past its expiry is not used`() =
        runTest {
            val expiring = ResolverRig(store = RecordingSessionStore(FakeChallengeSessionStore { 100L }))
            expiring.save(imageSession(CDN_ORIGIN).copy(expiresAtEpochMillis = 50L))

            val request = expiring.resolve(coverRef())

            assertNull(request.headers["Cookie"])
            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
        }

    @Test
    fun `a reference with no source asks for no session`() =
        runTest {
            rig.save(imageSession(CDN_ORIGIN))

            val request = rig.resolve(coverRef(sourceId = null))

            assertNull(request.headers["Cookie"])
            assertEquals(emptyList(), rig.store.asked)
        }

    @Test
    fun `a host the source may not reach asks for no session`() =
        runTest {
            val closed = ResolverRig(policyAllowing("allowed.example"))
            closed.save(imageSession(CDN_ORIGIN))

            val request = closed.resolve(coverRef())

            assertNull(request.headers["Cookie"])
            assertEquals(emptyList(), closed.store.asked)
        }
}
