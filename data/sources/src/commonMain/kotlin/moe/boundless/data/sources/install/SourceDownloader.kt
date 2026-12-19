package moe.boundless.data.sources.install

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.isValidRepoUrl
import moe.boundless.data.sources.normalizeRepoUrl
import okio.ByteString.Companion.toByteString

private const val HTTP_OK = 200

/**
 * Fetches a source's JavaScript and checks it against the digest its repository published. Port of `downloadSourceCode`
 * in `repo_client.dart`. Hands back the code only when it is the bytes the repository declared.
 */
internal class SourceDownloader(
    private val transport: HttpTransport,
) {
    suspend fun download(
        repoUrl: String,
        listing: SourceListing,
    ): Outcome<String> {
        val base = normalizeRepoUrl(repoUrl)
        if (base.isEmpty()) return Outcome.Failure(AppError.InvalidInput("Enter a repo URL first."))
        if (!isValidRepoUrl(base)) return Outcome.Failure(AppError.InvalidInput("That doesn't look like a valid URL."))

        val request =
            TransportRequest(
                method = "GET",
                url = bundleUrl(base, listing),
                timeoutMillis = SourceLimits.repoRequest.inWholeMilliseconds,
                maxBodyBytes = SourceLimits.MAX_SOURCE_BUNDLE_BYTES,
            )
        val response =
            when (val result = transport.execute(request)) {
                is Outcome.Success -> result.value
                is Outcome.Failure -> return Outcome.Failure(AppError.Network(couldNotDownload(listing)))
            }
        if (response.status != HTTP_OK) {
            return Outcome.Failure(AppError.Http(response.status, "Download of \"${listing.name}\" returned HTTP ${response.status}."))
        }

        // The digest is over the raw bytes. A server often omits the charset, and hashing a re-encoded string would fail
        // any file with a non ASCII character that the publisher hashed correctly.
        val declared = listing.sha256
        if (declared != null) {
            val actual =
                response.body
                    .toByteString()
                    .sha256()
                    .hex()
            if (actual != declared.lowercase()) return Outcome.Failure(AppError.Parse(DIGEST_MISMATCH))
        }
        val code =
            try {
                response.body.decodeToString(throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                return Outcome.Failure(AppError.Parse("The download of \"${listing.name}\" is not valid text."))
            }
        return Outcome.Success(code)
    }

    private fun couldNotDownload(listing: SourceListing): String =
        "Could not download \"${listing.name}\". Check your connection and try again."

    private companion object {
        const val DIGEST_MISMATCH =
            "This source's code doesn't match what the repository published. This can mean a corrupted download or a " +
                "tampered bundle, so try again, and if it keeps happening, treat this source as untrustworthy."
    }
}

/**
 * `<repo>/<id>/index.js`, with `?v=<digest>` when the listing has one, so a fresh manifest is never paired with a stale
 * copy of the bundle that a cache between here and the repository still holds.
 */
internal fun bundleUrl(
    base: String,
    listing: SourceListing,
): String {
    val path = "$base/${listing.id}/index.js"
    return listing.sha256?.let { "$path?v=${encodeQueryComponent(it)}" } ?: path
}

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
private const val HEX_DIGITS = "0123456789ABCDEF"

/** The Dart `Uri.encodeQueryComponent`: UTF-8 bytes, a space as `+`, everything but the unreserved characters as `%XX`. */
internal fun encodeQueryComponent(text: String): String =
    buildString {
        for (byte in text.encodeToByteArray()) {
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            when {
                char == ' ' -> append('+')
                char in UNRESERVED -> append(char)
                else -> append('%').append(HEX_DIGITS[value shr 4]).append(HEX_DIGITS[value and 0xF])
            }
        }
    }
