package moe.boundless.desktop.webview.sniff

import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffGuards
import moe.boundless.core.webview.SniffedMedia
import kotlin.concurrent.Volatile

// The rules of the embed sniffer, the same as the Android app's (androidApp/.../webview/sniff/SniffRules.kt) and the Apple app's
// (SniffRules.swift): which navigations the hidden page may make, what each request it makes is, and why a run that found nothing
// ended. Nothing here touches a browser or the network, so the three apps judge a page alike and a test pins it.

/** The registrable domain of a host: the last two labels, three under a known two part suffix (`co.uk`). */
internal object RegistrableDomain {
    private val TWO_PART_SUFFIXES =
        setOf(
            "co.uk",
            "org.uk",
            "ac.uk",
            "gov.uk",
            "me.uk",
            "ltd.uk",
            "plc.uk",
            "net.uk",
            "sch.uk",
            "co.jp",
            "ne.jp",
            "or.jp",
            "ac.jp",
            "go.jp",
            "co.kr",
            "or.kr",
            "ne.kr",
            "go.kr",
            "com.au",
            "net.au",
            "org.au",
            "edu.au",
            "gov.au",
            "com.br",
            "net.br",
            "org.br",
            "gov.br",
            "com.cn",
            "net.cn",
            "org.cn",
            "gov.cn",
            "com.tw",
            "org.tw",
            "net.tw",
            "com.hk",
            "org.hk",
            "com.sg",
            "com.my",
            "com.ph",
            "com.vn",
            "com.pk",
            "com.bd",
            "com.np",
            "com.mx",
            "com.ar",
            "com.co",
            "com.pe",
            "com.ve",
            "com.tr",
            "com.ua",
            "com.eg",
            "com.sa",
            "com.ng",
            "co.in",
            "net.in",
            "org.in",
            "co.id",
            "co.th",
            "co.il",
            "co.nz",
            "co.za",
            "co.ke",
        )

    /** The registrable domain of [host], lower case. An address literal or a single label name is its own. */
    fun of(host: String): String {
        val name = host.trim().lowercase().removeSuffix(".")
        if (name.isEmpty() || isAddressLiteral(name)) return name
        val labels = name.split('.')
        if (labels.size <= 2) return name
        val keep = if (labels.takeLast(2).joinToString(".") in TWO_PART_SUFFIXES) 3 else 2
        return labels.takeLast(keep).joinToString(".")
    }

    /** Whether both hosts belong to the same registrable domain. A blank host is never the same as anything. */
    fun same(
        first: String,
        second: String,
    ): Boolean {
        val a = of(first)
        return a.isNotEmpty() && a == of(second)
    }

    private fun isAddressLiteral(name: String): Boolean =
        ':' in name || name.split('.').all { part -> part.isNotEmpty() && part.all { it in '0'..'9' } }
}

/**
 * Which top level navigations the hidden page may make. The first chain (the load and the redirects before the first page finishes)
 * may visit any host the source lists. After that only a host of the same registrable domain as the page that finished may be
 * visited, and still only a host the source lists. Anything that is not an http or https address is refused.
 */
internal class SniffNavigation(
    private val allowedHosts: Set<String>,
) {
    @Volatile
    private var settledHost: String? = null

    /** True until the first page has finished loading. */
    val firstChain: Boolean get() = settledHost == null

    /** Whether the main frame may go to [url]. */
    fun allows(url: String): Boolean {
        val address = parseWebUrl(url) ?: return false
        if (!SniffGuards.pageAllowed(address.host, allowedHosts)) return false
        val settled = settledHost ?: return true
        return RegistrableDomain.same(address.host, settled)
    }

    /** The first page finished loading at [url]: the chain is over, and its host is the one later pages must belong to. */
    fun settle(url: String) {
        if (settledHost != null) return
        settledHost = parseWebUrl(url)?.host ?: ""
    }
}

/** What to do with one request the page makes. */
internal sealed interface RequestVerdict {
    /** Let it load. */
    data object Pass : RequestVerdict

    /** Answer it with an empty 204: an ad or tracker host. */
    data object Block : RequestVerdict

    /** The page asked for this media file: the run ends with it. */
    data class Media(
        val media: SniffedMedia,
    ) : RequestVerdict
}

internal object SniffRequests {
    /**
     * The verdict for a request to [url] made by a page on [pageHost]. Ad and tracker hosts are blocked (the page's own host never).
     * A media request is one [SniffGuards.isMedia] and [SniffGuards.accept] hold for; [accept] is the request's `Accept` header,
     * read only as a hint of the content type when the address does not decide. A wildcard hint is not kept as the media's type.
     */
    fun verdict(
        url: String,
        accept: String?,
        pageHost: String,
    ): RequestVerdict {
        val address = parseWebUrl(url) ?: return RequestVerdict.Pass
        if (SniffGuards.isIgnoredHost(address.host) && address.host != pageHost.lowercase()) return RequestVerdict.Block
        val hint = hintOf(accept)
        if (!SniffGuards.isMedia(url, hint)) return RequestVerdict.Pass
        val media = SniffedMedia(url, hint?.takeUnless { '*' in it })
        return if (SniffGuards.accept(media, pageHost)) RequestVerdict.Media(media) else RequestVerdict.Pass
    }

    // The first type an Accept header lists: a media element or a player names the type it wants first.
    internal fun hintOf(accept: String?): String? =
        accept
            ?.substringBefore(',')
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
}

/** Why a run that found nothing ended. */
internal object SniffEnd {
    /**
     * The failure when the time is up. A security check on screen needs the viewer; a navigation the guards refused is why nothing
     * came; a page that loaded and asked for no media gave no stream; a page that never loaded timed out.
     */
    fun failure(
        checkOrigin: String?,
        refusedNavigations: Int,
        pageLoaded: Boolean,
    ): SniffFailure =
        when {
            checkOrigin != null -> SniffFailure.NeedsCheck(checkOrigin)
            refusedNavigations > 0 -> SniffFailure.Blocked
            pageLoaded -> SniffFailure.NoStream
            else -> SniffFailure.Timeout
        }
}
