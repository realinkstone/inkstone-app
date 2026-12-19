package moe.boundless.data.sources.runtime

import moe.boundless.core.model.VideoStream

/**
 * Carries a solved security check over to the stream itself. A Cloudflare clearance cookie is bound to the user agent it was
 * issued to, so the player's own network stack, with another agent and no cookie, is blocked again on a host the engine has
 * already cleared. [apply] returns [stream] with the saved session's `Cookie` and `User-Agent` in its headers when that is
 * safe and useful, and [stream] itself otherwise.
 */
internal fun interface StreamClearance {
    suspend fun apply(
        sourceId: String,
        stream: VideoStream,
    ): VideoStream

    companion object {
        /** Leaves every stream as the source gave it. */
        val None: StreamClearance = StreamClearance { _, stream -> stream }
    }
}
