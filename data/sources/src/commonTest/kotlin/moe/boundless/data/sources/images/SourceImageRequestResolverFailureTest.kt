package moe.boundless.data.sources.images

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.webview.WebViewHost
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The resolver never fails: whatever goes wrong inside, the picture still gets the headers its reference declared. */
class SourceImageRequestResolverFailureTest {
    private val declared = mapOf("Authorization" to "Bearer secret", "Cookie" to "declared=1", "Referer" to "https://site.example/")
    private val ref = coverRef(headers = declared, scrambled = true)

    private class ThrowingStore(
        private val failure: Throwable,
    ) : ChallengeSessionStore by FakeChallengeSessionStore() {
        override suspend fun sessionFor(origin: String): ChallengeSession? = throw failure
    }

    @Test
    fun `a throwing store gives the plain request`() =
        runTest {
            val rig = ResolverRig(store = RecordingSessionStore(ThrowingStore(IllegalStateException("secrets are sealed"))))

            val request = rig.resolve(ref)

            assertEquals(PlainImageRequestResolver.resolve(ref), request)
            assertEquals(declared, request.headers)
        }

    @Test
    fun `a throwing device agent gives the plain request`() =
        runTest {
            val rig = ResolverRig()
            rig.registry.host =
                object : WebViewHost by FakeWebViewHost() {
                    override val userAgent: String get() = error("no web view")
                }

            assertEquals(PlainImageRequestResolver.resolve(ref), rig.resolve(ref))
        }

    @Test
    fun `a throwing policy gives the declared headers without credentials`() =
        runTest {
            val rig = ResolverRig(FakeHostPolicy { _, _ -> error("policy is down") })

            val request = rig.resolve(ref)

            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Cookie"])
            assertEquals("https://site.example/", request.headers["Referer"])
            assertTrue(request.descramble)
            assertEquals(PlainImageRequestResolver.resolve(ref).cacheKey, request.cacheKey)
        }

    @Test
    fun `a throwing store is asked again for the next picture`() =
        runTest {
            val rig = ResolverRig(store = RecordingSessionStore(ThrowingStore(IllegalStateException("secrets are sealed"))))

            rig.resolve(ref)
            rig.resolve(ref)

            assertEquals(listOf(CDN_ORIGIN, CDN_ORIGIN), rig.store.asked)
        }

    @Test
    fun `cancellation from the store is rethrown`() =
        runTest {
            val rig = ResolverRig(store = RecordingSessionStore(ThrowingStore(CancellationException("stop"))))

            assertFailsWith<CancellationException> { rig.resolve(ref) }
        }

    @Test
    fun `cancellation from the policy is rethrown`() =
        runTest {
            val rig = ResolverRig(FakeHostPolicy { _, _ -> throw CancellationException("stop") })

            assertFailsWith<CancellationException> { rig.resolve(ref) }
        }
}
