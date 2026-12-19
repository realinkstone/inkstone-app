package moe.boundless.data.sources.descramble

import moe.boundless.core.common.Outcome

/**
 * Undoes the two image obfuscation layers comix.to applies, for `App.descrambleImage`. A source's sandbox has no
 * image codec, so the app does it. Layer one is a byte level XOR keystream over the still compressed file (headers
 * `x-enc-seed`, `x-enc-len`, `x-enc-algo`). Layer two is a 5 by 5 tile shuffle (`x-scramble-grid`, `x-scramble-seed`,
 * `x-scramble-algo`, `x-scramble-hash`) that needs the picture decoded, redrawn and encoded again as JPEG at quality 90.
 *
 * This is the only place image bytes pass through Kotlin, and only for sources that opt in by calling it.
 */
internal interface ImageDescrambler {
    /**
     * [headers] are the image response's headers; names compare ignoring case. Returns [bytes] untouched when neither
     * layer's headers are present. A failure means layer two was asked for and the image could not be decoded, is
     * too small for a grid or could not be encoded again. A [recipe] (the text of a [DescrambleRecipe]) takes the place of the
     * headers: it is what a source worked out for this one page. A recipe that cannot be read is a failure, never a plain page.
     */
    suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String? = null,
    ): Outcome<ByteArray>
}
