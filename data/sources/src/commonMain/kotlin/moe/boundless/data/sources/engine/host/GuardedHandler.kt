package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.engine.HostChannelHandler
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply

/**
 * Base of every handler. A handler never throws, as [HostChannelHandler] promises: whatever a collaborator throws, but
 * cancellation, is recorded as a warning and answered with the channel's own failure shape, so a bug in one reply never
 * costs the script a promise that would otherwise settle.
 */
internal abstract class GuardedHandler : HostChannelHandler {
    final override suspend fun handle(
        payload: JsonObject,
        context: HostContext,
    ): HostReply =
        try {
            answer(payload, context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            context.services.errorLog.record(
                "Extension \"${context.sourceId}\" host channel $channel failed: ${failure.message ?: "unknown error"}",
                LogLevel.Warning,
            )
            failed()
        }

    /** The reply for [payload]. May throw: [handle] turns that into [failed]. */
    protected abstract suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply

    /** What the script gets when [answer] broke. A rejection unless the channel promises never to reject. */
    protected open fun failed(): HostReply = HostReply.Reject(HostErrorKind.Source, "The app could not complete the request.")
}
