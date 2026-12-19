package moe.boundless.core.images

import moe.boundless.core.common.Outcome

/**
 * The one place a picture's bytes enter Kotlin (ADR 0010 and 0011): a source that obfuscates its pages marks them
 * [ImageRef.scrambled], the platform loader fetches the body itself, and hands it here to be put back in order before it
 * decodes. Never called for a picture that is not marked, so the plain path keeps ADR 0008's rule that image bytes stay out
 * of Kotlin.
 *
 * Runs off the main thread and may take a while for a large page, so a loader calls it from its own background work and
 * never from a view.
 */
public interface ImageDescrambleGateway {
    /**
     * [bytes] are the response body and [headers] the response's headers, whose names compare ignoring case. The same bytes
     * come back when no layer of the scrambling is asked for. A [recipe] is what the source worked out for this one page (see
     * [ImageRef.recipe]); with it the headers are not read. A failure means the picture could not be put back together.
     */
    public suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String? = null,
    ): Outcome<ByteArray>
}
