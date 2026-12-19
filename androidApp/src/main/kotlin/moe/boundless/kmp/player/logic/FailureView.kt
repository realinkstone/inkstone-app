package moe.boundless.kmp.player.logic

import moe.boundless.core.common.VideoFailure
import moe.boundless.core.common.VideoFailureKind

/** The security checks a failure card offers to finish: the source they belong to, the sites, and the button's words. */
internal data class VerifyOffer(
    val sourceId: String,
    val origins: List<String>,
    val label: String,
)

/** What a failure card shows: a plain sentence, and Verify when a security check is the cause. Retry and Close are always there. */
internal data class FailureView(
    val message: String,
    val verify: VerifyOffer? = null,
)

internal object FailureViews {
    /**
     * The card for [failure] of the source [sourceId]. A security check with sites to verify offers Verify; every other kind (a lost
     * connection, a refusal, the source's own error) is its plain sentence, for Retry alone. No failure at all is [noStream].
     */
    fun of(
        sourceId: String,
        failure: VideoFailure?,
        noStream: String,
        words: VerifyWords,
    ): FailureView {
        if (failure == null) return FailureView(noStream)
        val message = failure.message.ifBlank { noStream }
        if (failure.kind != VideoFailureKind.Challenge) return FailureView(message)
        val label = VerifyLabels.text(failure.challengeOrigins, words) ?: return FailureView(message)
        return FailureView(message, VerifyOffer(sourceId, failure.challengeOrigins, label))
    }
}
