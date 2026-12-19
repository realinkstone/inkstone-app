package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostReply

/**
 * `createRequestManager({rateLimit})`: fire and forget, so it never replies. The limit goes to the source's lane, which
 * keeps the stricter of the two and replaces its interval. Anything that is not a usable limit changes nothing: a limit
 * that is not a positive number is ignored, and a field of the wrong type voids the whole message, as the Flutter app's
 * cast did.
 */
internal class RateLimitHandler : GuardedHandler() {
    override val channel: String = HostChannels.RATE_LIMIT

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val given = LIMIT_FIELDS.map { payload[it] }
        if (given.any { it != null && it !is JsonNull && it.numberOrNull() == null }) return HostReply.None
        val (perSecond, perMinute) = given.map { limit -> limit.numberOrNull()?.takeIf { it.isFinite() && it > 0 } }
        if (perSecond != null || perMinute != null) {
            context.services.rateLanes
                .forSource(context.sourceId)
                .configure(perSecond, perMinute)
        }
        return HostReply.None
    }

    override fun failed(): HostReply = HostReply.None

    private companion object {
        val LIMIT_FIELDS = listOf("requestsPerSecond", "requestsPerMinute")
    }
}
