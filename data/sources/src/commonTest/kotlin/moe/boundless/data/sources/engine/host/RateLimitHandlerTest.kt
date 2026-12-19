package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.obj
import kotlin.test.Test
import kotlin.test.assertEquals

/** `createRequestManager({rateLimit})`: what reaches the source's lane, and that nothing malformed does. */
class RateLimitHandlerTest {
    private val handler = RateLimitHandler()

    private fun limit(vararg fields: Pair<String, JsonElement>): JsonObject = obj(*fields)

    private suspend fun HandlerHarness.configure(vararg fields: Pair<String, JsonElement>): HostReply =
        handle(handler, limit(*fields)).also {
            assertEquals(HostReply.None, it)
        }

    private fun HandlerHarness.configured() = lanes.forSource("ext").configured

    @Test
    fun `the handler listens on the rate limit channel`() {
        assertEquals(HostChannels.RATE_LIMIT, handler.channel)
    }

    @Test
    fun `both limits go to the lane of the source`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to number(2), "requestsPerMinute" to number(60))

            assertEquals(listOf<Pair<Double?, Double?>>(2.0 to 60.0), h.configured())
        }

    @Test
    fun `one limit alone goes to the lane with the other left out`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to number(4))
            h.configure("requestsPerMinute" to number(30))

            assertEquals(listOf<Pair<Double?, Double?>>(4.0 to null, null to 30.0), h.configured())
        }

    @Test
    fun `a fractional rate is kept`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to number(0.5))

            assertEquals(listOf<Pair<Double?, Double?>>(0.5 to null), h.configured())
        }

    @Test
    fun `a limit that is zero or negative is left out and the other still counts`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to number(0), "requestsPerMinute" to number(60))
            h.configure("requestsPerSecond" to number(-3), "requestsPerMinute" to number(10))

            assertEquals(listOf<Pair<Double?, Double?>>(null to 60.0, null to 10.0), h.configured())
        }

    @Test
    fun `no usable limit changes nothing`() =
        runTest {
            val h = HandlerHarness()

            h.configure()
            h.configure("requestsPerSecond" to number(0), "requestsPerMinute" to number(-1))
            h.configure("requestsPerSecond" to JsonNull, "requestsPerMinute" to JsonNull)
            h.configure("requestsPerSecond" to number(Double.POSITIVE_INFINITY))

            assertEquals(emptyList(), h.configured())
        }

    @Test
    fun `a limit of the wrong type changes nothing even beside a good one`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to text("5"), "requestsPerMinute" to number(60))
            h.configure("requestsPerSecond" to number(5), "requestsPerMinute" to JsonPrimitive(true))
            h.configure("requestsPerSecond" to JsonArray(listOf(number(5))))
            h.configure("requestsPerMinute" to obj("n" to number(5)))

            assertEquals(emptyList(), h.configured())
        }

    @Test
    fun `a null limit beside a good one is left out`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to JsonNull, "requestsPerMinute" to number(20))

            assertEquals(listOf<Pair<Double?, Double?>>(null to 20.0), h.configured())
        }

    @Test
    fun `each source configures only its own lane`() =
        runTest {
            val h = HandlerHarness()
            val other = HandlerHarness(lanes = h.lanes, sourceId = "other")

            other.configure("requestsPerSecond" to number(1))

            assertEquals(emptyList(), h.configured())
            assertEquals(listOf<Pair<Double?, Double?>>(1.0 to null), h.lanes.forSource("other").configured)
        }

    @Test
    fun `a second message configures the lane again`() =
        runTest {
            val h = HandlerHarness()

            h.configure("requestsPerSecond" to number(1))
            h.configure("requestsPerSecond" to number(5))

            assertEquals(listOf<Pair<Double?, Double?>>(1.0 to null, 5.0 to null), h.configured())
        }
}
