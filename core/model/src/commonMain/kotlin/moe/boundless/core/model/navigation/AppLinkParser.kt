package moe.boundless.core.model.navigation

import moe.boundless.core.model.SeriesRef

/**
 * Reads a link into an [AppLink]. Pure text work with no platform URL class, so both apps, the intent handler and the tests
 * agree on every shape (the Flutter `handleDeepLink`, test for test). It never throws: a link it does not accept is
 * [AppLink.Ignored].
 */
public object AppLinkParser {
    // inkstone:// is the app's own scheme; boundless:// is still read so links made for the older apps open too.
    private val SCHEMES: Set<String> = setOf("inkstone", "boundless")
    private const val WEB_SCHEME: String = "https"

    /** The website, whose association files list the web paths the apps may open. */
    private val WEB_HOSTS: Set<String> = setOf("boundless.moe", "www.boundless.moe")

    /**
     * The Flutter `TrackerId` names. The tracking slice owns the type and replaces this list, so a link naming any other tracker
     * is ignored, as the Flutter handler does.
     */
    private val TRACKERS: Set<String> = setOf("anilist", "mal", "kitsu", "shikimori", "bangumi", "mangaupdates", "mangabaka", "hardcover")

    private val TAB_LINKS: Map<String, AppTab> =
        mapOf("library" to AppTab.Library, "browse" to AppTab.Browse, "search" to AppTab.Search, "history" to AppTab.History)

    private val PAGE_LINKS: Map<String, LinkPage> = LinkPage.entries.associateBy { it.linkName }

    /** The meaning of [text], or [AppLink.Ignored] holding it as received. */
    public fun parse(text: String): AppLink {
        val raw = text.trim()
        val url = SplitUrl.of(raw) ?: return AppLink.Ignored(raw)
        val link =
            when {
                url.scheme in SCHEMES -> appLink(url)
                url.scheme == WEB_SCHEME && url.host in WEB_HOSTS -> webLink(url.segments)
                else -> null
            }
        return link ?: AppLink.Ignored(raw)
    }

    /** `boundless://HOST/PATH?QUERY`: the host names the action, as it does in the Flutter handler. */
    private fun appLink(url: SplitUrl): AppLink? {
        val host = url.host
        return when {
            host == "series" -> series(url.query["ext"], url.query["manga"])
            host == "manga" -> series(url.segments.getOrNull(0), url.segments.getOrNull(1))
            host == "addrepo" || host == "add-repo" -> url.query["url"]?.takeIf { it.isNotBlank() }?.let(AppLink::AddRepository)
            host == "search" && !url.query["q"].isNullOrBlank() -> AppLink.Search(url.query.getValue("q").trim())
            host in TAB_LINKS -> AppLink.OpenTab(TAB_LINKS.getValue(host))
            host in PAGE_LINKS -> AppLink.OpenPage(PAGE_LINKS.getValue(host))
            host == "continue" -> AppLink.ContinueReading
            host == "friends" -> AppLink.OpenFriends
            host == "profile" -> AppLink.Profile(username = null)
            host == "auth" -> trackerCallback(url)
            else -> null
        }
    }

    /** A blank id would open nothing real, so a link carrying one is not a link to a title. */
    private fun series(
        sourceId: String?,
        mangaId: String?,
    ): AppLink? {
        if (sourceId.isNullOrBlank() || mangaId.isNullOrBlank()) return null
        return AppLink.OpenSeries(SeriesRef(sourceId = sourceId, mangaId = mangaId))
    }

    private fun trackerCallback(url: SplitUrl): AppLink? {
        val tracker = url.segments.firstOrNull()?.takeIf { it in TRACKERS } ?: return null
        return AppLink.TrackerCallback(
            tracker = tracker,
            code = url.query["code"],
            error = url.query["error"],
            state = url.query["state"],
            issuer = url.query["iss"],
        )
    }

    /** `https://boundless.moe/u/NAME` and `/series/THREAD`, the two paths the website's association files list. */
    private fun webLink(segments: List<String>): AppLink? {
        val path = segments.dropLastWhile { it.isEmpty() }
        val name = path.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
        if (path.size != 2) return null
        return when (path[0]) {
            "u" -> AppLink.Profile(username = name)
            "series" -> AppLink.CommentThread(threadId = name)
            else -> null
        }
    }
}

/** A link split into the parts the parser reads, with the escapes undone. */
private class SplitUrl(
    val scheme: String,
    val host: String,
    val segments: List<String>,
    val query: Map<String, String>,
) {
    companion object {
        /** The parts of [raw], or null when it is not a `scheme://authority/path?query` link. */
        fun of(raw: String): SplitUrl? {
            val colon = raw.indexOf(':')
            if (colon <= 0) return null
            val scheme = raw.substring(0, colon).lowercase()
            if (!scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) return null
            val afterScheme = raw.substring(colon + 1)
            if (!afterScheme.startsWith("//")) return null
            val withoutFragment = afterScheme.substring(2).substringBefore('#')
            val queryStart = withoutFragment.indexOf('?')
            val beforeQuery = if (queryStart < 0) withoutFragment else withoutFragment.substring(0, queryStart)
            val queryText = if (queryStart < 0) "" else withoutFragment.substring(queryStart + 1)
            val slash = beforeQuery.indexOf('/')
            val authority = if (slash < 0) beforeQuery else beforeQuery.substring(0, slash)
            val path = if (slash < 0) "" else beforeQuery.substring(slash + 1)
            return SplitUrl(
                scheme = scheme,
                host = authority.substringAfterLast('@').substringBefore(':').lowercase(),
                segments = if (path.isEmpty()) emptyList() else path.split('/').map { percentDecode(it, plusIsSpace = false) },
                query = queryOf(queryText),
            )
        }

        /** The parameters of [text]; a name given twice keeps its last value, a name with no value is empty. */
        private fun queryOf(text: String): Map<String, String> {
            val query = LinkedHashMap<String, String>()
            for (pair in text.split('&')) {
                if (pair.isEmpty()) continue
                val equals = pair.indexOf('=')
                val name = if (equals < 0) pair else pair.substring(0, equals)
                val value = if (equals < 0) "" else pair.substring(equals + 1)
                query[percentDecode(name, plusIsSpace = true)] = percentDecode(value, plusIsSpace = true)
            }
            return query
        }
    }
}

/**
 * [text] with its `%XX` escapes read as UTF-8 bytes (and `+` as a space in a query). A `%` that is not followed by two hex digits
 * stays as it is.
 */
private fun percentDecode(
    text: String,
    plusIsSpace: Boolean,
): String {
    if (text.indexOf('%') < 0 && !(plusIsSpace && text.indexOf('+') >= 0)) return text
    val bytes = ArrayList<Byte>(text.length)
    var literalStart = 0
    var index = 0
    while (index < text.length) {
        val char = text[index]
        val escaped = if (char == '%' && index + 2 < text.length) hexPair(text[index + 1], text[index + 2]) else -1
        val space = plusIsSpace && char == '+'
        if (escaped < 0 && !space) {
            index += 1
            continue
        }
        text.substring(literalStart, index).encodeToByteArray().forEach(bytes::add)
        bytes.add(if (space) ' '.code.toByte() else escaped.toByte())
        index += if (space) 1 else 3
        literalStart = index
    }
    text.substring(literalStart).encodeToByteArray().forEach(bytes::add)
    return bytes.toByteArray().decodeToString()
}

/** The byte two hex digits make, or -1 when either is not a hex digit. */
private fun hexPair(
    high: Char,
    low: Char,
): Int {
    val h = hexValue(high)
    val l = hexValue(low)
    return if (h < 0 || l < 0) -1 else h * 16 + l
}

private fun hexValue(char: Char): Int =
    when (char) {
        in '0'..'9' -> char - '0'
        in 'a'..'f' -> char - 'a' + 10
        in 'A'..'F' -> char - 'A' + 10
        else -> -1
    }
