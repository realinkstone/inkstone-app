package moe.boundless.data.sources.embed

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.VideoSubtitle

private val ENTITY = Regex("&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z]{2,8});")
private const val HEX_RADIX = 16
private const val MAX_CODE_POINT = 0x10FFFF

private val NAMED_ENTITIES =
    mapOf("quot" to "\"", "amp" to "&", "lt" to "<", "gt" to ">", "apos" to "'", "nbsp" to " ", "sol" to "/")

/** [text] with its HTML character references replaced. A reference it does not know stays as written. */
internal fun decodeEntities(text: String): String {
    if ('&' !in text) return text
    return ENTITY.replace(text) { match ->
        val body = match.groupValues[1]
        when {
            body.startsWith("#x") || body.startsWith("#X") -> codePointText(body.drop(2).toIntOrNull(HEX_RADIX), match.value)
            body.startsWith("#") -> codePointText(body.drop(1).toIntOrNull(), match.value)
            else -> NAMED_ENTITIES[body] ?: match.value
        }
    }
}

private fun codePointText(
    code: Int?,
    original: String,
): String = if (code == null || code <= 0 || code > MAX_CODE_POINT || code in 0xD800..0xDFFF) original else codePointToString(code)

// Kotlin common has no code point constructor; a pair of UTF-16 units covers the planes above the first.
private fun codePointToString(code: Int): String =
    if (code < 0x10000) {
        code.toChar().toString()
    } else {
        val shifted = code - 0x10000
        charArrayOf((0xD800 + (shifted shr 10)).toChar(), (0xDC00 + (shifted and 0x3FF)).toChar()).concatToString()
    }

/** The JSON in [text], or null when it is not JSON. */
internal fun parseJson(text: String): JsonElement? =
    try {
        Json.parseToJsonElement(text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

/** The text of a field that holds one value, or null when missing, null, blank or not a single value. */
internal fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.takeIf { it.isNotBlank() }

/** `//host/path` made `https://host/path`, an address already complete left alone, and anything else null. */
internal fun webAddress(text: String?): String? {
    val trimmed = text?.trim()?.replace("&amp;", "&") ?: return null
    return when {
        trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        else -> null
    }
}

/** [link] as a web address, a path on the page's own host made absolute against [origin] (`https://host/`), else null. */
internal fun absoluteLink(
    link: String,
    origin: String,
): String? = webAddress(link) ?: link.trim().takeIf { it.startsWith("/") && !it.startsWith("//") }?.let { origin.trimEnd('/') + it }

private val TRACKS = Regex("""\btracks\s*:\s*\[([^\]]*)\]""")
private val TRACK = Regex("""\{[^{}]*\}""")
private val TRACK_FILE = Regex("""\bfile\s*:\s*["']([^"']+)["']""")
private val TRACK_LABEL = Regex("""\blabel\s*:\s*["']([^"']*)["']""")
private val TRACK_KIND = Regex("""\bkind\s*:\s*["']([^"']*)["']""")
private val TRACK_CODE = Regex("""_([a-z]{2,3})\.[a-z]+$""")

/**
 * The caption files of a JW Player setup (`tracks:[{file:"...vtt",label:"Thai",kind:"captions"}]`), thumbnails and the like left out.
 * The language is the code at the end of the file name (`_tha.vtt`) when there is one, else the label.
 */
internal fun jwSubtitles(
    text: String,
    origin: String,
): List<VideoSubtitle> =
    TRACKS
        .findAll(text)
        .flatMap { TRACK.findAll(it.groupValues[1]) }
        .mapNotNull { track ->
            val kind =
                TRACK_KIND
                    .find(track.value)
                    ?.groupValues
                    ?.get(1)
                    ?.lowercase()
            if (kind != "captions" && kind != "subtitles") return@mapNotNull null
            val url =
                TRACK_FILE
                    .find(track.value)
                    ?.groupValues
                    ?.get(1)
                    ?.let { absoluteLink(it, origin) } ?: return@mapNotNull null
            val label =
                TRACK_LABEL
                    .find(track.value)
                    ?.groupValues
                    ?.get(1)
                    ?.trim()
                    .orEmpty()
            val code = TRACK_CODE.find(url.substringBefore('?').lowercase())?.groupValues?.get(1)
            VideoSubtitle(url, label.ifEmpty { code ?: "Subtitles" }, code ?: label.lowercase(), subtitleFormat(url))
        }.distinctBy { it.url }
        .toList()
