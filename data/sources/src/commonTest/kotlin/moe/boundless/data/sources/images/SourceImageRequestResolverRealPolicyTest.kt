package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.policy.PolicyRig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The same questions against the real [moe.boundless.data.sources.engine.policy.InstalledSourceHostPolicy] over a fake
 * installed repository, so the rules about `allowAllHosts` and an empty `hosts` list are the real ones.
 */
class SourceImageRequestResolverRealPolicyTest {
    private val policy = PolicyRig()
    private val rig = ResolverRig(policy.policy)
    private val otherOrigin = "https://cdn.other.example"
    private val declared = mapOf("Cookie" to "declared=1", "Authorization" to "Bearer secret", "Referer" to "https://site.example/")

    private suspend fun resolveOther() = rig.resolve(coverRef(url = "$otherOrigin/a.jpg", headers = declared))

    @Test
    fun `a session for a host the source may not reach is not attached`() =
        runTest {
            policy.install(hosts = listOf("allowed.example"))
            rig.save(imageSession(otherOrigin, cookies = "cf_clearance=abc", agent = "SolvedAgent/2.0"))

            val request = resolveOther()

            assertNull(request.headers["Cookie"])
            assertNull(request.headers["Authorization"])
            assertEquals("https://site.example/", request.headers["Referer"])
            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
            assertEquals(emptyList(), rig.store.asked)
        }

    @Test
    fun `allowAllHosts attaches it`() =
        runTest {
            policy.install(hosts = listOf("allowed.example"), allowAllHosts = true)
            rig.save(imageSession(otherOrigin, cookies = "cf_clearance=abc", agent = "SolvedAgent/2.0"))

            val request = resolveOther()

            assertEquals("cf_clearance=abc", request.headers["Cookie"])
            assertEquals("SolvedAgent/2.0", request.headers["User-Agent"])
            assertEquals("Bearer secret", request.headers["Authorization"])
        }

    @Test
    fun `a ref without a source gets no session`() =
        runTest {
            policy.install(hosts = listOf("allowed.example"), allowAllHosts = true)
            rig.save(imageSession(otherOrigin, cookies = "cf_clearance=abc", agent = "SolvedAgent/2.0"))

            val request = rig.resolve(coverRef(url = "$otherOrigin/a.jpg", sourceId = null, headers = declared))

            assertNull(request.headers["Cookie"])
            assertNull(request.headers["Authorization"])
            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
            assertEquals(emptyList(), rig.store.asked)
        }

    @Test
    fun `a source with an empty hosts list attaches the session`() =
        runTest {
            policy.install(hosts = emptyList())
            rig.save(imageSession(otherOrigin, cookies = "cf_clearance=abc"))

            val request = resolveOther()

            assertEquals("cf_clearance=abc", request.headers["Cookie"])
            assertEquals("Bearer secret", request.headers["Authorization"])
        }

    @Test
    fun `a host on the allowlist attaches the session`() =
        runTest {
            policy.install(hosts = listOf("*.other.example"))
            rig.save(imageSession(otherOrigin, cookies = "cf_clearance=abc"))

            assertEquals("cf_clearance=abc", resolveOther().headers["Cookie"])
        }

    @Test
    fun `a source that is not installed gets no session`() =
        runTest {
            rig.save(imageSession(otherOrigin))

            val request = resolveOther()

            assertNull(request.headers["Cookie"])
            assertNull(request.headers["Authorization"])
            assertEquals(emptyList(), rig.store.asked)
        }

    @Test
    fun `a failing read of the installed source keeps no credential`() =
        runTest {
            policy.install(hosts = emptyList())
            policy.repository.failure = IllegalStateException("database is locked")
            rig.save(imageSession(otherOrigin))

            val request = resolveOther()

            assertNull(request.headers["Cookie"])
            assertNull(request.headers["Authorization"])
            assertEquals("https://site.example/", request.headers["Referer"])
        }
}
