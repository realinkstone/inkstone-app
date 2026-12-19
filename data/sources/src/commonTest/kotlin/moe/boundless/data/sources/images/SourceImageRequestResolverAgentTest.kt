package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The `User-Agent` a source declared for an image host earlier (ADR 0011, rule 5): a picture that names none goes out with it,
 * where a title saved before the source declared one, and every History row, would otherwise get the device web view's agent,
 * which MangaDex's covers answer with a redirect to its security check.
 */
class SourceImageRequestResolverAgentTest {
    private val rig = ResolverRig(policyAllowing("cdn.example.com"))

    private fun remembered(
        agent: String = REMEMBERED,
        sourceId: String = IMAGE_SOURCE_ID,
        origin: String = CDN_ORIGIN,
    ) {
        rig.agents.agents[sourceId to origin] = agent
    }

    @Test
    fun `a picture with no headers goes out with the agent its source declared for that host before`() =
        runTest {
            remembered()

            val request = rig.resolve(coverRef(headers = null))

            assertEquals(REMEMBERED, request.headers["User-Agent"])
        }

    @Test
    fun `a picture that declares an agent keeps it over the remembered one`() =
        runTest {
            remembered()

            val request = rig.resolve(coverRef(headers = mapOf("User-Agent" to "Declared/1.0")))

            assertEquals("Declared/1.0", request.headers["User-Agent"])
        }

    @Test
    fun `a saved session of the host keeps its agent over the remembered one`() =
        runTest {
            remembered()
            rig.save(imageSession(CDN_ORIGIN, agent = "SolvedAgent/2.0"))

            val request = rig.resolve(coverRef(headers = null))

            assertEquals("SolvedAgent/2.0", request.headers["User-Agent"])
        }

    @Test
    fun `nothing is borrowed from another source or another host`() =
        runTest {
            remembered(sourceId = "other")
            remembered(origin = "https://other.example.com")

            val request = rig.resolve(coverRef(headers = null))

            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
        }

    @Test
    fun `a host the source may not reach gets neither the lookup nor the remembered agent`() =
        runTest {
            val closed = ResolverRig(policyAllowing("somewhere.else"))
            closed.agents.agents[IMAGE_SOURCE_ID to CDN_ORIGIN] = REMEMBERED

            val request = closed.resolve(coverRef(headers = null))

            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
            assertEquals(emptyList(), closed.agents.asked)
        }

    @Test
    fun `a reference with no source is never looked up`() =
        runTest {
            remembered()

            val request = rig.resolve(coverRef(sourceId = null, headers = null))

            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
            assertEquals(emptyList(), rig.agents.asked)
        }

    @Test
    fun `a picture that declares an agent teaches it for the host`() =
        runTest {
            rig.resolve(coverRef(headers = mapOf("User-Agent" to "Declared/1.0")))

            assertEquals("Declared/1.0", rig.agents.agents[IMAGE_SOURCE_ID to CDN_ORIGIN])
        }

    @Test
    fun `an agent declared for a host the source may not reach is not learned`() =
        runTest {
            val closed = ResolverRig(policyAllowing("somewhere.else"))

            closed.resolve(coverRef(headers = mapOf("User-Agent" to "Declared/1.0")))

            assertNull(closed.agents.agents[IMAGE_SOURCE_ID to CDN_ORIGIN])
        }

    @Test
    fun `only the agent is carried over and never a credential or another header`() =
        runTest {
            rig.resolve(
                coverRef(
                    headers =
                        mapOf(
                            "User-Agent" to "Declared/1.0",
                            "Authorization" to "Bearer t",
                            "Referer" to "https://site.example/",
                        ),
                ),
            )

            val request = rig.resolve(coverRef(url = "$CDN_ORIGIN/b.jpg", headers = null))

            assertEquals(mapOf("User-Agent" to "Declared/1.0"), request.headers)
        }

    private companion object {
        const val REMEMBERED = "Remembered/1.0"
    }
}
