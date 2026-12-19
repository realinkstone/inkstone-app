package moe.boundless.core.network

import io.ktor.utils.io.charsets.Charsets
import io.ktor.utils.io.charsets.decode
import io.ktor.utils.io.charsets.forName
import io.ktor.utils.io.charsets.isSupported
import kotlinx.io.Buffer
import kotlin.text.CharacterCodingException

private val binaryPrefixes = listOf("image/", "audio/", "video/", "font/")
private const val OCTET_STREAM = "application/octet-stream"
private val textTypes = setOf("application/json", "application/javascript", "application/xml")

/**
 * Reads a response body as text, in one rule so a source always gets the same string for the same bytes:
 *
 * 1. An image, audio, video or font type (`image/png`, `font/woff2` and so on) and `application/octet-stream` are always
 *    ISO-8859-1, whatever else the header says. That keeps every byte as one character, which `App.descrambleImage`
 *    depends on, and bytes that happen to be valid UTF-8 are no reason to read them differently.
 * 2. Else a `charset` in [contentType] decides, when this platform knows it.
 * 3. Else any `text` type, `application/json`, `application/javascript`, `application/xml` and anything ending `+json`
 *    or `+xml` are UTF-8.
 * 4. Else, for a missing or unknown type only, UTF-8 when the bytes are valid UTF-8 and ISO-8859-1 when they are not.
 *
 * Malformed UTF-8 in rules 2 and 3 becomes replacement characters. This never throws.
 */
public fun decodeResponseText(
    contentType: String?,
    body: ByteArray,
): String {
    val mime =
        contentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()
    if (isBinary(mime)) return decodeLatin1(body)
    declaredCharset(contentType)?.let { name -> decodeWith(name, body)?.let { return it } }
    if (isTextual(mime)) return body.decodeToString()
    return try {
        body.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        decodeLatin1(body)
    }
}

private fun isBinary(mime: String): Boolean = mime == OCTET_STREAM || binaryPrefixes.any { mime.startsWith(it) }

private fun isTextual(mime: String): Boolean =
    mime.startsWith("text/") || mime in textTypes || mime.endsWith("+json") || mime.endsWith("+xml")

private fun decodeLatin1(body: ByteArray): String = CharArray(body.size) { (body[it].toInt() and 0xFF).toChar() }.concatToString()

/** The `charset` parameter of a Content-Type, unquoted, or null when there is none. */
private fun declaredCharset(contentType: String?): String? =
    contentType
        ?.split(';')
        ?.drop(1)
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("charset=", ignoreCase = true) }
        ?.substringAfter('=')
        ?.trim()
        ?.removeSurrounding("\"")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

/** Decodes with a named charset, or returns null when this platform does not know it, so the next rule applies. */
private fun decodeWith(
    name: String,
    body: ByteArray,
): String? {
    if (name.equals("utf-8", ignoreCase = true) || name.equals("utf8", ignoreCase = true)) return body.decodeToString()
    return try {
        if (Charsets.isSupported(name)) Charsets.forName(name).newDecoder().decode(Buffer().also { it.write(body) }) else null
    } catch (_: IllegalArgumentException) {
        null
    }
}
