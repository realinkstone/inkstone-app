package moe.boundless.core.model.community

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef

/** The one line a share carries, from a fixed set. The apps own the words; [storedName] is the key the server stores. */
public enum class ShareLine(
    public val storedName: String,
) {
    MustRead("must_read"),
    Binge("binge"),
    Peak("peak"),
    Tissues("tissues"),
    Twists("twists"),
    Cozy("cozy"),
    Hype("hype"),
    SlowBurn("slow_burn"),
    Art("art"),
    Ours("ours"),
    ;

    public companion object {
        /** An unknown or missing key reads as [MustRead]. */
        public fun parse(key: String?): ShareLine = entries.firstOrNull { it.storedName == key } ?: MustRead
    }
}

/** Which side of the shares the reader looks at. */
public enum class ShareBox(
    public val key: String,
) {
    In("in"),
    Out("out"),
}

/** Who may send the reader shares. */
public enum class SharesFrom(
    public val key: String,
) {
    Friends("friends"),
    Nobody("nobody"),
    ;

    public companion object {
        public fun of(key: String?): SharesFrom = entries.firstOrNull { it.key == key } ?: Friends
    }
}

/** A title one friend sent another, with the line. Times are epoch milliseconds. */
public data class TitleShare(
    val id: String,
    val from: Person,
    val to: Person,
    val series: SeriesRef,
    val sourceName: String,
    val title: String,
    val cover: String?,
    val synopsis: String,
    val novel: Boolean,
    val rating: ContentRating?,
    val chapterCount: Int?,
    val line: ShareLine,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val openedAtMillis: Long?,
) {
    val isOpened: Boolean get() = openedAtMillis != null

    /** Whole days left, rounded up and never below 0. */
    public fun daysLeft(nowMillis: Long): Int {
        val left = expiresAtMillis - nowMillis
        if (left <= 0) return 0
        return ((left + MILLIS_PER_DAY - 1) / MILLIS_PER_DAY).toInt()
    }

    public fun isExpired(nowMillis: Long): Boolean = expiresAtMillis <= nowMillis
}

public data class SharePage(
    val items: List<TitleShare>,
    val total: Int,
    val more: Boolean,
    val unopened: Int,
)

/** The title a reader is about to share, as the source gave it. Send [trimmed] so the text fits the server's lengths. */
public data class ShareDraft(
    val series: SeriesRef,
    val sourceName: String,
    val title: String,
    val cover: String?,
    val synopsis: String,
    val novel: Boolean,
    val rating: ContentRating?,
    val chapterCount: Int?,
) {
    /** A restricted title cannot be shared. */
    val restricted: Boolean get() = rating == ContentRating.Restricted

    /** Cut to the server's lengths; a cover that is not https is dropped. */
    public fun trimmed(): ShareDraft =
        copy(
            sourceName = sourceName.trim().cut(SOURCE_MAX),
            title = title.trim().cut(TITLE_MAX),
            cover = cover?.trim()?.takeIf(::validCover),
            synopsis = cutSynopsis(stripLinks(synopsis)),
        )
}

public enum class ShareSkipReason(
    public val key: String,
) {
    NotFriend("not_friend"),
    Blocked("blocked"),
    NotAccepting("not_accepting"),
    Full("full"),
    Other("other"),
    ;

    public companion object {
        public fun of(key: String?): ShareSkipReason = entries.firstOrNull { it.key == key } ?: Other
    }
}

public data class ShareSkip(
    val username: String,
    val reason: ShareSkipReason,
)

public data class ShareSendResult(
    val sent: List<String>,
    val skipped: List<ShareSkip>,
)

/** The most friends one send may name. */
public const val SHARE_MAX_FRIENDS: Int = 5

private const val MILLIS_PER_DAY = 86_400_000L
private const val TITLE_MAX = 200
private const val SYNOPSIS_MAX = 600
private const val SOURCE_MAX = 60
private const val COVER_MAX = 600
private const val ELLIPSIS = "…"

private fun cutSynopsis(text: String): String {
    if (text.length <= SYNOPSIS_MAX) return text
    val room = text.cut(SYNOPSIS_MAX - ELLIPSIS.length)
    val atWord = if (text[room.length].isWhitespace()) room.length else room.indexOfLast { it.isWhitespace() }
    val head = if (atWord > 0) room.substring(0, atWord) else room
    return head.trimEnd() + ELLIPSIS
}

/** At most [max] UTF-16 units, never ending between the two halves of a surrogate pair. */
private fun String.cut(max: Int): String {
    if (length <= max) return this
    val end = if (max > 0 && this[max - 1].isHighSurrogate() && this[max].isLowSurrogate()) max - 1 else max
    return substring(0, end)
}

private val LINK = Regex("""(?i)\b(?:https?://|ftp://|www\.)\S+""")

// A host with a path: any 2 to 24 letter ending is a link once a slash follows it.
private val PATHED = Regex("""(?i)\b[a-z0-9][a-z0-9-]*(?:\.[a-z0-9][a-z0-9-]*)*\.[a-z]{2,24}/\S*""")

// A bare host: only a common ending counts, and only written all lower or all upper case, so "end.To" in prose survives.
private val DOMAIN =
    Regex(
        """(?i)\b[a-z0-9][a-z0-9-]*(?:\.[a-z0-9][a-z0-9-]*)*\.(com|net|org|io|me|co|moe|app|dev|info|xyz|site|online|to|gg|ly|cc|tv|ru|jp|kr|cn|uk|de|fr)\b""",
    )
private val EMAIL = Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""")
private val SPACES = Regex("""[ \t]{2,}""")

/**
 * [text] without web links, bare domains and e-mail addresses, which the server's word filter refuses, tidied and trimmed.
 * A source's synopsis often ends in a link; the rest of it stays.
 */
public fun stripLinks(text: String): String =
    text
        .replace(EMAIL, " ")
        .replace(LINK, " ")
        .replace(PATHED, " ")
        .replace(DOMAIN) { if (it.groupValues[1].let { tld -> tld == tld.lowercase() || tld == tld.uppercase() }) " " else it.value }
        .replace(SPACES, " ")
        .lines()
        .joinToString("\n") { it.trim() }
        .trim()

private val HOST = Regex("""(?i)[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+""")

/** An https cover with a normal host name: no port, no credentials, no spaces, at most 600 characters. */
private fun validCover(url: String): Boolean {
    if (url.length > COVER_MAX || !url.startsWith("https://", ignoreCase = true) || url.any { it.isWhitespace() }) return false
    val authority =
        url
            .substring("https://".length)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
    if ('@' in authority || ':' in authority) return false
    return HOST.matches(authority)
}
