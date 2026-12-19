package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.feature.security.safety.SafetySurfaceOffers
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A transport that answers every request with [answer] and keeps the requests. */
private class AnsweringTransport(
    private val answer: Outcome<TransportResponse>,
) : HttpTransport {
    val requests = mutableListOf<TransportRequest>()

    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
        requests += request
        return answer
    }

    override fun recycleConnections() = Unit
}

class DiscordPlatformTest {
    private fun image(
        status: Int = 206,
        type: String = "image/jpeg",
    ) = Outcome.Success(TransportResponse(status, mapOf("content-type" to type), ByteArray(1)))

    @Test
    fun `a cover is vetted the way Discord's media proxy asks for it`() =
        runBlocking {
            val transport = AnsweringTransport(image())

            assertTrue(TransportCoverVetter(transport).vet("https://cdn.example/c.jpg"))

            val request = transport.requests.single()
            assertEquals("Discordbot/2.0", request.headers["User-Agent"])
            assertEquals("bytes=0-0", request.headers["Range"])
        }

    @Test
    fun `only a 200 or 206 answer with an image type vets a cover`() =
        runBlocking {
            assertTrue(
                TransportCoverVetter(
                    AnsweringTransport(image(status = 200, type = "image/webp; charset=binary")),
                ).vet("https://a.example/c"),
            )
            assertFalse(TransportCoverVetter(AnsweringTransport(image(status = 403))).vet("https://a.example/c"))
            assertFalse(TransportCoverVetter(AnsweringTransport(image(type = "text/html"))).vet("https://a.example/c"))
            assertFalse(TransportCoverVetter(AnsweringTransport(Outcome.Failure(AppError.Network("offline")))).vet("https://a.example/c"))
        }

    @Test
    fun `the source safety page lists the Discord level where the pipes are there and not where they are not`() =
        runBlocking {
            val windows = koinApplication { modules(discordPlatformModule(WindowsPipes)) }.koin
            val elsewhere = koinApplication { modules(discordPlatformModule(NoPipes)) }.koin

            assertEquals(listOf(SafetySurface.DiscordPresence), windows.get<SafetySurfaceOffers>().extra.first())
            assertTrue(
                elsewhere
                    .get<SafetySurfaceOffers>()
                    .extra
                    .first()
                    .isEmpty(),
            )
        }
}
