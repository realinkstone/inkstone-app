package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.model.WebUrl
import moe.boundless.core.model.parseWebUrl
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The page a security check was met at, kept for the Verify button of the failure that check caused. Verify opens a site's root, and
 * a site whose check guards only deeper pages (a watch page, not the home page) lets the root through at once: the button said the
 * check had cleared with nothing opened, and the next try met the same check. With the page noted, Verify opens that page.
 *
 * One address per extension and site. A newer one replaces it, and a cleared check forgets every note of its site: the clearance
 * covers the whole site. Only the engine notes an address, after the host policy let the page through, and only as its origin and
 * path (see [challengedPageAddress]).
 */
internal class ChallengedPages(
    private val clock: Clock = Clock.System,
) {
    private data class Key(
        val sourceId: String,
        val origin: String,
    )

    private class Noted(
        val page: String,
        val at: Instant,
    )

    private val lock = Mutex()
    private val pages = HashMap<Key, Noted>()

    suspend fun note(
        sourceId: String,
        origin: String,
        page: String,
    ) {
        val noted = Noted(page, clock.now())
        lock.withLock { pages[Key(sourceId, origin)] = noted }
    }

    /** The page noted for this extension and site, however long ago: the caller checks that the extension may still reach it. */
    suspend fun pageFor(
        sourceId: String,
        origin: String,
    ): String? = lock.withLock { pages[Key(sourceId, origin)]?.page }

    /**
     * The newest page of [origin] itself that any extension noted in the last [FRESH] minutes, for a Verify that names no extension
     * (the Browse, Search and Series cards). A page of another host is never offered: nothing checked that host for this caller.
     */
    suspend fun freshPageOn(origin: String): String? {
        val now = clock.now()
        return lock.withLock {
            pages.entries
                .filter { (key, noted) -> key.origin == origin && now - noted.at <= FRESH && parseWebUrl(noted.page)?.origin == origin }
                .maxByOrNull { it.value.at }
                ?.value
                ?.page
        }
    }

    /** A check at [origin] cleared: the notes of that site, from every extension, are moot. */
    suspend fun forgetSite(origin: String) {
        lock.withLock { pages.keys.removeAll { it.origin == origin } }
    }

    private companion object {
        val FRESH = 30.minutes
    }
}

/**
 * The address to open for a check met at [url], of which [page] is the parsed form: its origin and its path. The query, the fragment
 * and any credentials are left out, so a token in the address never reaches the browser or a log.
 */
internal fun challengedPageAddress(
    url: String,
    page: WebUrl,
): String {
    val afterAuthority = url.substringAfter("://").dropWhile { it != '/' && it != '?' && it != '#' }
    val path = afterAuthority.takeWhile { it != '?' && it != '#' }
    return page.origin + path.ifEmpty { "/" }
}
