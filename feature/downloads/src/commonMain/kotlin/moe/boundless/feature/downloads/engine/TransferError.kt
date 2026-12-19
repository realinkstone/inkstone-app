package moe.boundless.feature.downloads.engine

import kotlin.time.Duration

/** Why one transfer step failed, and how the queue should treat it. */
internal class TransferError(
    override val message: String,
    val kind: Kind,
    val statusCode: Int? = null,
    val retryAfter: Duration? = null,
) : Exception(message) {
    enum class Kind {
        /** A site's security check needs a person or is backing off. Not the chapter's failure: it stays queued. */
        Challenge,

        /** No response came, or the answer was a status worth another try. */
        Network,

        /** The server refused with a status that will not change, or the data was empty. */
        Http,

        /** An expected, recoverable failure of the chapter itself: not installed, no pages. */
        Chapter,

        /** The device could not keep a page: no free space, or the folder went away. Every chapter would fail the same way. */
        Storage,
    }

    val isChallenge: Boolean get() = kind == Kind.Challenge
}
