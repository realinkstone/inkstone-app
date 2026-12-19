package moe.boundless.feature.reader.comic.flow

import kotlinx.coroutines.plus
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.ReaderBudgets
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.rules.PageWindow
import moe.boundless.feature.reader.rules.PreloadGate
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Cache Ahead: the pages after the one on screen are fetched into the reader's disk cache before they are shown. The window is
 * `PageWindow.warmAhead` (the next 3, 8, 20 or all, never past the tier's ceiling), each page goes through the [PreloadGate] (a
 * few at a time, only on a connection the Preload setting allows) and then the platform `PageWarmer`. A warm decodes nothing and
 * touches no memory cache, so it cannot push out a page that is on screen. The gate is open while the screen is in front: stopping
 * it forgets what had not started and reopening asks again from where the reader is. Used on the lane only.
 */
internal class CacheAhead(
    private val host: ReaderHost,
) {
    private val gate =
        PreloadGate(
            scope = host.scope + host.lane,
            network = host.services.network,
            maxInFlight = { ReaderBudgets.of(host.services.device.tier).preloadInFlight },
        )

    // Pages already asked for, by address, so going back and forth over a window asks once.
    private val asked = HashSet<String>()

    // The page each chapter was last warmed from, so a report that only scrolled within a page asks for nothing.
    private val warmedFrom = HashMap<String, Int>()
    private var open = true

    // Where the reader is, kept while the gate is closed so opening it again warms from there.
    private var currentChapter: ComicChapter? = null
    private var currentPage = 0

    /** The reader is on [page] of [chapter]: the pages after it are warmed, once each. */
    fun reached(
        chapter: ComicChapter,
        page: Int,
    ) {
        val at = page.coerceIn(0, maxOf(0, chapter.pages.lastIndex))
        currentChapter = chapter
        currentPage = at
        if (!open || warmedFrom[chapter.chapterId] == at) return
        warmedFrom[chapter.chapterId] = at
        warm(chapter, at)
    }

    /** A chapter was stitched on: its first pages are warmed too, before the reader scrolls into them. */
    fun enteredAhead(chapter: ComicChapter) {
        if (open) warm(chapter, BEFORE_FIRST)
    }

    /** The book was replaced: what had not started belongs to a chapter the reader left. */
    fun reset() {
        gate.clearQueued()
        asked.clear()
        warmedFrom.clear()
        currentChapter = null
    }

    /** A reader is opening: the gate follows the connection from the start when the policy needs to know it. */
    fun opened() {
        open = true
        reset()
        if (host.current.comicSettings.preloadPolicy != NetworkGate.Always) gate.start()
    }

    /** The screen is covered or the app went away: nothing is fetched for pages nobody is looking at. */
    fun stop() {
        open = false
        gate.close()
        asked.clear()
        warmedFrom.clear()
    }

    /** The screen is back in front: the window is asked for again from where the reader is. */
    fun start() {
        if (open) return
        open = true
        val chapter = currentChapter ?: return
        reached(chapter, currentPage)
    }

    /** The reader is leaving. */
    fun close() {
        open = false
        gate.close()
    }

    private fun warm(
        chapter: ComicChapter,
        from: Int,
    ) {
        val settings = host.current.comicSettings
        val policy = settings.preloadPolicy
        if (policy == NetworkGate.Never) return
        // Only a policy that cares about the connection needs to know it.
        if (policy != NetworkGate.Always) gate.start()
        if (!gate.allows(policy)) return
        val budgets = ReaderBudgets.of(host.services.device.tier)
        for (index in PageWindow.warmAhead(from, chapter.pages.size, settings.cacheAhead, budgets)) {
            val ref = chapter.pages[index]
            if (!canWarm(ref) || !asked.add(ref.url)) continue
            gate.warm(policy, ref.url) { host.services.warmer.warm(ref, WARM_WIDTH_PX) }
        }
    }

    // A scrambled page leaves nothing in the disk cache to hit, and the loader fetches only http and https addresses (a page of
    // a download is a file the disk already holds), so a warm of either would be a fetch for nothing.
    private fun canWarm(ref: ImageRef): Boolean = PageWindow.canWarm(ref) && isFetchable(ref.url)

    private fun isFetchable(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    private companion object {
        // A hint a platform may ignore (Coil warms at one pixel): the warm fills the disk cache and decodes nothing.
        const val WARM_WIDTH_PX = 1080

        // Cache Ahead counts pages after the one given, so a chapter that has just been stitched on starts before its first.
        const val BEFORE_FIRST = -1
    }
}
