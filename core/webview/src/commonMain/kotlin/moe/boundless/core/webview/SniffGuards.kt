package moe.boundless.core.webview

import moe.boundless.core.model.WebUrl
import moe.boundless.core.model.hostMatchesPattern
import moe.boundless.core.model.parseWebUrl

/**
 * The pure rules the embed sniffer works by, on both platforms: which requests count as media, which hosts never do, what
 * headers a found file needs. Nothing here touches a web view or the network.
 */
public object SniffGuards {
    /** Ad, tracker and analytics domains. A host matches when it is one of these or a subdomain of one ([isIgnoredHost]). */
    public val ignoredHosts: Set<String> =
        linkedSetOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googletagmanager.com",
            "google-analytics.com",
            "googleadservices.com",
            "imasdk.googleapis.com",
            "adnxs.com",
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "exoclick.com",
            "juicyads.com",
            "adsterra.com",
            "onclickads.com",
            "hilltopads.com",
            "clickadu.com",
            "trafficjunky.com",
            "mc.yandex.ru",
            "an.yandex.ru",
            "facebook.net",
            "scorecardresearch.com",
            "taboola.com",
            "outbrain.com",
            "amazon-adsystem.com",
            "criteo.com",
            "pubmatic.com",
            "rubiconproject.com",
            "adform.net",
            "moatads.com",
        )

    /**
     * Player page hosts that are dead or only redirect to ads. An embed on one of these is skipped, never kept as a pending
     * stream. Subdomains count.
     */
    public val pageDenylist: Set<String> = linkedSetOf("short.icu")

    /** Whether [host] is an ignored ad or tracker host, or a subdomain of one. */
    public fun isIgnoredHost(host: String): Boolean = covered(host, ignoredHosts)

    /** Whether [host] is on [pageDenylist], or a subdomain of a host that is. */
    public fun isPageDenied(host: String): Boolean = covered(host, pageDenylist)

    /**
     * Whether a request is a media file or playlist: its path (query ignored) ends in `.m3u8`, `.mpd`, `.mp4`, `.m4v` or `.webm`,
     * or its [mimeType] is an HLS or DASH type or any video type. Never an image, script, style sheet, font, subtitle or a segment
     * (`.ts`, `.m4s`, `video/mp2t`). A media extension is trusted over a wrong content type, an asset extension over any.
     */
    public fun isMedia(
        url: String,
        mimeType: String?,
    ): Boolean {
        if (isAsset(url, mimeType)) return false
        if (extensionOf(url) in MEDIA_EXTENSIONS) return true
        val mime = baseMime(mimeType) ?: return false
        return mime in HLS_MIMES || mime in DASH_MIMES || mime.startsWith("video/")
    }

    /**
     * Whether a found file may be played: an http or https address (never `data:`, `blob:` or another scheme), not a known
     * asset or segment, and not on an ignored host. The page's own host ([pageHost]) is never ignored, because the source chose it.
     */
    public fun accept(
        media: SniffedMedia,
        pageHost: String,
    ): Boolean {
        val address = parseWebUrl(media.url) ?: return false
        if (isAsset(media.url, media.mimeType)) return false
        return address.host == hostOf(pageHost) || !isIgnoredHost(address.host)
    }

    /**
     * The headers a found file needs: `Referer` is the page address (without a fragment), `Origin` its origin, `User-Agent` the
     * agent the page ran under, and `Cookie` only when [media] carries one for its host. A page address that is not a web
     * address gives neither `Referer` nor `Origin`.
     *
     * When the file was asked for by a frame of another site than the page (a player in an iframe, [SniffedMedia.frameUrl]), the
     * frame is the asker, as it is for a browser: `Origin` is the frame's origin, and `Referer` is the frame's origin with a slash
     * (a browser trims a cross site Referer to that), or the frame's whole address, without a fragment, when the file is on the
     * frame's own site.
     */
    public fun headersFor(
        media: SniffedMedia,
        pageUrl: String,
        userAgent: String,
    ): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        val page = parseWebUrl(pageUrl)
        if (page != null) {
            val frame = askingFrame(media, page)
            if (frame != null) {
                val onFrameSite = parseWebUrl(media.url)?.origin == frame.origin
                headers["Referer"] = if (onFrameSite) media.frameUrl.orEmpty().substringBefore('#') else frame.origin + "/"
                headers["Origin"] = frame.origin
            } else {
                headers["Referer"] = pageUrl.substringBefore('#')
                headers["Origin"] = page.origin
            }
        }
        if (userAgent.isNotBlank()) headers["User-Agent"] = userAgent
        media.cookieHeader?.takeIf { it.isNotBlank() }?.let { headers["Cookie"] = it }
        return headers
    }

    // The frame that asked for [media], when it is a web address of another origin than the page; else null.
    private fun askingFrame(
        media: SniffedMedia,
        page: WebUrl,
    ): WebUrl? = media.frameUrl?.let(::parseWebUrl)?.takeIf { it.origin != page.origin }

    /**
     * The stream type of [media]: `hls`, `dash` or `mp4`, from the extension and then the content type. Null when neither says
     * (a `.webm`, an extension free address): the player then decides from the address and the content.
     */
    public fun typeOf(media: SniffedMedia): String? {
        when (extensionOf(media.url)) {
            "m3u8" -> return "hls"
            "mpd" -> return "dash"
            "mp4", "m4v" -> return "mp4"
        }
        val mime = baseMime(media.mimeType) ?: return null
        return when {
            mime in HLS_MIMES -> "hls"
            mime in DASH_MIMES -> "dash"
            mime == "video/mp4" -> "mp4"
            else -> null
        }
    }

    /**
     * Whether a page on [pageHost] may be opened, or navigated to, for a source whose manifest `hosts` are [allowedHosts]. The
     * rules are the host policy's: exact names, `*.` for subdomains only, case ignored, a port ignored, and an empty set means
     * every host is allowed. A blank host is never allowed.
     */
    public fun pageAllowed(
        pageHost: String,
        allowedHosts: Set<String>,
    ): Boolean {
        val host = hostOf(pageHost)
        if (host.isEmpty()) return false
        return allowedHosts.isEmpty() || allowedHosts.any { hostMatchesPattern(it, host) }
    }

    // True for what a page loads beside its video: images, scripts, style sheets, fonts, subtitles, documents and stream segments.
    // A media extension settles it, because some servers name a playlist text/plain.
    private fun isAsset(
        url: String,
        mimeType: String?,
    ): Boolean {
        val extension = extensionOf(url)
        if (extension in ASSET_EXTENSIONS) return true
        if (extension in MEDIA_EXTENSIONS) return false
        val mime = baseMime(mimeType) ?: return false
        return mime in SEGMENT_MIMES || ASSET_MIME_PREFIXES.any { mime.startsWith(it) } || ASSET_MIME_PARTS.any { it in mime }
    }

    private fun covered(
        host: String,
        domains: Set<String>,
    ): Boolean {
        val name = hostOf(host)
        return name.isNotEmpty() && domains.any { name == it || name.endsWith(".$it") }
    }

    // The lower case host of a bare host, a host with a port, or a whole address; empty when there is none.
    private fun hostOf(text: String): String {
        parseWebUrl(text)?.let { return it.host }
        val bare = text.trim().lowercase().removeSuffix(".")
        if (bare.startsWith("[")) return bare.substringBefore(']').removePrefix("[")
        return bare.substringBefore(':').takeIf { it.none { c -> c == '/' || c == '?' || c == '#' || c == '@' } }.orEmpty()
    }

    // The extension of the last path segment, lower case, query and fragment ignored; empty when there is none.
    private fun extensionOf(url: String): String {
        val afterScheme = if ("://" in url) url.substringAfter("://") else url
        val path = afterScheme.substringBefore('#').substringBefore('?')
        val tail = path.substringAfter('/', "").substringAfterLast('/').substringBefore(';')
        return if ('.' in tail) tail.substringAfterLast('.').lowercase() else ""
    }

    // The content type without its parameters (`; charset=utf-8`), lower case; null when there is none.
    private fun baseMime(mimeType: String?): String? =
        mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }

    private val MEDIA_EXTENSIONS = setOf("m3u8", "mpd", "mp4", "m4v", "webm")
    private val HLS_MIMES = setOf("application/vnd.apple.mpegurl", "application/x-mpegurl")
    private val DASH_MIMES = setOf("application/dash+xml")
    private val SEGMENT_MIMES = setOf("video/mp2t", "video/iso.segment", "video/vnd.dlna.mpeg-tts")
    private val ASSET_EXTENSIONS =
        setOf(
            "ts",
            "m4s",
            "jpg",
            "jpeg",
            "png",
            "gif",
            "webp",
            "svg",
            "ico",
            "avif",
            "bmp",
            "js",
            "mjs",
            "css",
            "woff",
            "woff2",
            "ttf",
            "otf",
            "eot",
            "vtt",
            "srt",
            "ass",
            "html",
            "htm",
            "json",
            "txt",
        )
    private val ASSET_MIME_PREFIXES = listOf("image/", "font/", "text/")
    private val ASSET_MIME_PARTS = listOf("javascript", "ecmascript", "json")
}
