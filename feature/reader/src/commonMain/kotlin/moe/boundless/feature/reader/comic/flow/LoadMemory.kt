package moe.boundless.feature.reader.comic.flow

import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.ReaderHost

/**
 * What the flow remembers about the comic on screen, keyed by chapter id where a stitched strip holds more than one. It all goes
 * when the book is replaced (a step, a reload, a retry), so each once per load flag starts over with the chapter it belongs to.
 *
 * The holder never says that a book was replaced, and the lane orders steps, not whole calls, so the flow looks again at the
 * body whenever it resumes: [book] notes a replacement by the identity of the chapter list, which `LandingHandled` keeps and
 * every load changes. A call that suspended compares [generation] with the one it began under. Used on the lane only.
 */
internal class LoadMemory(
    private val host: ReaderHost,
) {
    /** Counts the books seen. A call that suspended and finds another number must stop. */
    var generation: Int = 0
        private set

    /** The latest report of the chapter in view, or null before the first of this book and after a chapter was stitched on. */
    var latest: ReaderEvent.ComicViewport? = null

    /** Chapters a report has named as in view: only those were seen, so only those can be credited as read by scrolling past. */
    val shown: MutableSet<String> = HashSet()

    /** Chapters whose last page has produced a frame, by a `PageDecoded` for it or a report that says so. */
    val lastDecoded: MutableSet<String> = HashSet()

    /** Chapters Auto Advance has stepped away from. */
    val autoAdvanced: MutableSet<String> = HashSet()

    /** Chapters whose end finished the series. */
    val finishedLast: MutableSet<String> = HashSet()

    private var seen: List<ComicChapter>? = null
    private val onReplaced = mutableListOf<() -> Unit>()

    /** Calls [action] whenever the book on screen is replaced, after the memory was cleared. */
    fun whenReplaced(action: () -> Unit) {
        onReplaced += action
    }

    /** The comic on screen, or null while the body is anything else. Notes a replaced book first. */
    fun book(): ComicBook? {
        val book = (host.current.body as? ReaderBody.Comic)?.book
        if (book?.chapters !== seen) replaced(book?.chapters)
        return book
    }

    /** The chapter [chapterId] of the book on screen, or null. */
    fun chapter(chapterId: String): ComicChapter? = book()?.chapters?.firstOrNull { it.chapterId == chapterId }

    /** Whether the book of generation [token] is still the one on screen. */
    fun isCurrent(token: Int): Boolean {
        book()
        return generation == token
    }

    /** The flow itself stitched a chapter on: the book is the same load, so nothing is forgotten but the report. */
    fun adopted() {
        seen = (host.current.body as? ReaderBody.Comic)?.book?.chapters
        latest = null
    }

    /** A reader is opening: whatever an earlier one left is gone. */
    fun reset() {
        replaced((host.current.body as? ReaderBody.Comic)?.book?.chapters)
    }

    /** Records [viewport] as the latest, and what it says about the chapter it names. */
    fun note(viewport: ReaderEvent.ComicViewport) {
        latest = viewport
        shown += viewport.chapterId
        if (viewport.lastPageDecoded) lastDecoded += viewport.chapterId
    }

    private fun replaced(chapters: List<ComicChapter>?) {
        seen = chapters
        generation += 1
        latest = null
        shown.clear()
        lastDecoded.clear()
        autoAdvanced.clear()
        finishedLast.clear()
        for (action in onReplaced) action()
    }
}
