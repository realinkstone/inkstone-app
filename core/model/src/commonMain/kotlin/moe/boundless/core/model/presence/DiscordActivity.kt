package moe.boundless.core.model.presence

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.AccentPalettes

/** A button on a Rich Presence card. */
public data class DiscordButton(
    val label: String,
    val url: String,
)

/**
 * What Discord shows for the reader (the `activity` of SET_ACTIVITY): two lines, up to two images, how long the title has been open and
 * up to two buttons. A large image is a public https address, which Discord fetches itself.
 */
public data class DiscordActivity(
    val details: String,
    val state: String,
    val largeImage: String? = null,
    val largeText: String? = null,
    val smallImage: String? = null,
    val smallText: String? = null,
    /** When the title was opened, in seconds since the Unix epoch, or null for no timer. */
    val startedAtEpochSeconds: Long? = null,
    val buttons: List<DiscordButton> = emptyList(),
)

/** One of the app's tabs, for the presence shown whenever no reader is open. The words are this app's own. */
public enum class DiscordAppScreen(
    public val details: String,
    public val state: String,
) {
    Library("In the Library", ""),
    Browse("Browsing sources", ""),
    Search("Searching", ""),
    History("Viewing history", ""),
    Settings("In Settings", ""),
}

/** The cards the app shows, built from what is known and nothing else (the Flutter `DiscordPresenceController`). Pure. */
public object DiscordActivities {
    // Discord keeps its copy of a picture by address: raise this whenever the files change, or the old art stays on the card.
    private const val ICON_FILE: String = ".png?v=2"

    /** Public so the icon always resolves whether or not the art asset is uploaded to the Discord Developer Portal. */
    public const val APP_ICON_URL: String =
        "https://raw.githubusercontent.com/BoundlessReader/BoundlessReader/main/.github/assets/discord/icon-boundless$ICON_FILE"

    private const val ICON_BASE = "https://raw.githubusercontent.com/BoundlessReader/BoundlessReader/main/.github/assets/discord/icon-"

    /** The accents that have an icon file; any other id (Wallpaper, an unknown one) shows the default icon. */
    private val iconAccents = setOf("boundless", "nova", "mono", "reverse", "blossom", "ember", "mint", "royal", "ink", "bone")

    /** The public icon for [accentId], so the card follows the accent the reader picked. Each accent is its own file, since Discord caches by address. */
    public fun iconUrl(accentId: String?): String {
        val id = AccentPalettes.canonicalId(accentId)?.let { if (it == "monochrome") "mono" else it.lowercase() }
        return if (id != null && id in iconAccents) "$ICON_BASE$id$ICON_FILE" else APP_ICON_URL
    }

    /** The page where the app can be had. */
    public const val DOWNLOAD_URL: String = "https://boundless.moe/download"

    private const val APP_NAME = "Boundless"
    private const val MAX_TEXT = 128

    private val download = DiscordButton("Download Boundless", DOWNLOAD_URL)

    /** The card for the tab the reader is on while no reader is open. */
    public fun screen(
        screen: DiscordAppScreen,
        icon: String = APP_ICON_URL,
    ): DiscordActivity =
        DiscordActivity(
            details = screen.details,
            state = screen.state,
            largeImage = icon,
            largeText = APP_NAME,
            buttons = listOf(download),
        )

    /**
     * The card for a title being read. [cover] is a vetted public https address or null, which shows the app icon instead; with a cover
     * the icon becomes the small image. The first button opens the title in the app of whoever sees it, through the app's own
     * `boundless://series` link, which Discord hands to the system.
     */
    public fun reading(
        series: SeriesRef,
        title: String,
        chapterLabel: String,
        sourceName: String,
        cover: String?,
        startedAtEpochSeconds: Long?,
        page: Int? = null,
        pageCount: Int? = null,
        icon: String = APP_ICON_URL,
    ): DiscordActivity =
        DiscordActivity(
            details = limit("Reading $title"),
            state = limit(pageLine(chapterLabel, page, pageCount)),
            largeImage = cover ?: icon,
            largeText = limit(title),
            smallImage = if (cover != null) icon else null,
            smallText = limit("Boundless via $sourceName"),
            startedAtEpochSeconds = startedAtEpochSeconds,
            buttons = listOf(DiscordButton("Read on Boundless", seriesLink(series)), download),
        )

    /** "Chapter 12 · Page 5 of 20" when the page is known, else just the chapter. */
    public fun pageLine(
        chapterLabel: String,
        page: Int?,
        pageCount: Int?,
    ): String =
        if (page != null && pageCount != null && pageCount > 0 &&
            page in 1..pageCount
        ) {
            "$chapterLabel · Page $page of $pageCount"
        } else {
            chapterLabel
        }

    /** `boundless://series?ext=SOURCE&manga=ID`, the link the app opens a series from. */
    public fun seriesLink(series: SeriesRef): String = "boundless://series?ext=${encode(series.sourceId)}&manga=${encode(series.mangaId)}"

    // Discord refuses a line longer than 128 characters, so a long title is cut with an ellipsis rather than the whole card dropped.
    private fun limit(text: String): String = if (text.length <= MAX_TEXT) text else text.take(MAX_TEXT - 1) + "…"

    private const val HEX = "0123456789ABCDEF"
    private const val UNRESERVED = "-_.~"

    private fun encode(value: String): String =
        buildString {
            for (byte in value.encodeToByteArray()) {
                val code = byte.toInt() and 0xFF
                val char = code.toChar()
                if (code < 0x80 && (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in UNRESERVED)) {
                    append(char)
                } else {
                    append('%').append(HEX[code shr 4]).append(HEX[code and 0xF])
                }
            }
        }
}

/** Which cover addresses are fit for Discord's media proxy, which fetches them with no headers and no cookies. */
public object DiscordCovers {
    private const val MAX_URL_LENGTH = 256
    private const val HTTPS = "https://"
    private val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    /** The image types Discord shows. */
    public val okTypes: Set<String> = setOf("image/png", "image/jpeg", "image/jpg", "image/webp", "image/gif")

    /**
     * [raw] as an https address Discord can fetch, or null: a missing, relative, over long, local or private address is not one. A
     * protocol relative or plain http address is upgraded to https.
     */
    public fun normalize(raw: String?): String? {
        var value = raw?.trim() ?: return null
        if (value.isEmpty()) return null
        if (value.startsWith("//")) value = "https:$value"
        if (value.startsWith("http://")) value = HTTPS + value.substring("http://".length)
        if (!value.startsWith(HTTPS)) return null
        if (value.length > MAX_URL_LENGTH) return null
        val host = hostOf(value) ?: return null
        if (isPrivateHost(host)) return null
        return value
    }

    // The host between "https://" and the next slash, query or fragment, without a port or user info.
    private fun hostOf(url: String): String? {
        var rest = url.substring(HTTPS.length)
        rest = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        rest = rest.substringAfterLast('@')
        val host =
            if (rest.startsWith("[")) {
                rest.substringAfter('[').substringBefore(']')
            } else {
                rest.substringBefore(':')
            }
        return host.takeIf { it.isNotEmpty() }
    }

    private fun isPrivateHost(host: String): Boolean {
        val lower = host.lowercase()
        if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal")) return true
        if (lower.contains(':')) return isPrivateIpv6(lower)
        val match = ipv4.matchEntire(lower) ?: return !lower.contains('.')
        val parts = match.groupValues.drop(1).map { it.toInt() }
        if (parts.any { it > 255 }) return true
        val (a, b) = parts
        return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168) || a >= 224
    }

    private fun isPrivateIpv6(host: String): Boolean =
        host == "::1" || host == "::" || host.startsWith("fe8") || host.startsWith("fe9") || host.startsWith("fea") ||
            host.startsWith("feb") ||
            host.startsWith("fc") || host.startsWith("fd") || host.startsWith("ff")
}
