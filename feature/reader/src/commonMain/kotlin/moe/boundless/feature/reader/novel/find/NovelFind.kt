package moe.boundless.feature.reader.novel.find

import moe.boundless.core.model.reader.novel.ProseFind
import moe.boundless.core.model.reader.novel.ProseMatch
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.novel.viewport.NovelAutoScroll
import moe.boundless.feature.reader.novel.viewport.NovelPosition
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Find in Chapter (ported from the find half of the Flutter prose reader and `prose_find.dart`). `OpenFind` shows the bar
 * (`ReaderSheet.Find`) and stops auto scroll; each `FindQuery` searches the paragraphs on screen (`ProseFind.find`: case
 * insensitive, whitespace folded, at most 2000 hits, never across a paragraph) and starts on the first hit at or after the
 * paragraph the reader is on; `FindStep` moves to the next or the previous hit and wraps. The hits are in `NovelText.matches` with
 * `currentMatch`, the bar carries the query, the count and the index, and every move of the current hit is a landing at its place
 * (`FindLanding`). The hits are true to the text on screen: another chapter, or the same text changed, searches again and keeps
 * the current hit, and closing the bar, or any sheet taking its place, clears them. Used on the lane only.
 */
internal class NovelFind(
    private val host: ReaderHost,
    private val position: NovelPosition,
    private val autoScroll: NovelAutoScroll,
) {
    // The list of paragraphs the hits were found in, and the chapter it belonged to.
    private var searched: List<String>? = null
    private var searchedChapter: String? = null

    /** Shows the bar over the text on screen. A text that is not there (loading, failed, empty) has nothing to search. */
    fun open() {
        if (position.text() == null || host.current.sheet != null) return
        autoScroll.stop()
        host.update { it.copy(sheet = ReaderSheet.Find()) }
    }

    /** The find field changed: searches, and shows the first hit from the reader's place. */
    fun query(text: String) {
        val found = position.text() ?: return
        if (host.current.sheet !is ReaderSheet.Find) return
        val matches = ProseFind.find(found.paragraphs, text)
        val current = if (matches.isEmpty()) -1 else ProseFind.firstMatchFrom(matches, position.report()?.paragraph ?: 0)
        publish(found, text, matches, current)
        reveal(found, matches, current)
    }

    /** The next ([delta] 1) or previous (-1) hit, wrapping. Nothing happens without hits. */
    fun step(delta: Int) {
        val found = position.text() ?: return
        val sheet = host.current.sheet as? ReaderSheet.Find ?: return
        val matches = found.matches
        if (matches.isEmpty()) return
        val current = ProseFind.step(found.currentMatch, delta, matches.size)
        publish(found, sheet.query, matches, current)
        reveal(found, matches, current)
    }

    /** Closes the bar and clears the hits. Returns whether a bar was open, which is what Escape asks first. */
    fun close(): Boolean {
        if (host.current.sheet !is ReaderSheet.Find) return false
        clearHits()
        host.update { it.copy(sheet = null) }
        return true
    }

    /** A sheet is closing and the bar is the one: the hits go, and the sheets controller takes the bar away. */
    fun sheetClosing() {
        if (host.current.sheet is ReaderSheet.Find) clearHits()
    }

    /**
     * Keeps the hits true to what is on screen, before any event is handled. A new chapter or a changed text searches again with
     * the query in the bar (the first hit for a new chapter, the same one otherwise); hits with no bar are cleared.
     */
    fun sync() {
        val sheet = host.current.sheet
        val found = position.text()
        if (sheet !is ReaderSheet.Find) {
            if (found != null && (found.matches.isNotEmpty() || found.currentMatch != NO_MATCH)) clearHits()
            searched = null
            searchedChapter = null
            return
        }
        if (found == null || searched === found.paragraphs) return
        val sameChapter = searchedChapter == found.chapterId
        val matches = ProseFind.find(found.paragraphs, sheet.query)
        val current =
            when {
                matches.isEmpty() -> NO_MATCH
                sameChapter -> sheet.current.coerceIn(0, matches.lastIndex)
                else -> 0
            }
        publish(found, sheet.query, matches, current)
    }

    private fun publish(
        found: NovelText,
        query: String,
        matches: List<ProseMatch>,
        current: Int,
    ) {
        searched = found.paragraphs
        searchedChapter = found.chapterId
        host.update { state ->
            val body = state.body as? ReaderBody.Novel ?: return@update state
            state.copy(
                body = ReaderBody.Novel(body.text.copy(matches = matches, currentMatch = current)),
                sheet = ReaderSheet.Find(query = query, matchCount = matches.size, current = current),
            )
        }
    }

    private fun clearHits() {
        searched = null
        searchedChapter = null
        host.update { state ->
            val body = state.body as? ReaderBody.Novel ?: return@update state
            if (body.text.matches.isEmpty() && body.text.currentMatch == NO_MATCH) {
                state
            } else {
                state.copy(body = ReaderBody.Novel(body.text.copy(matches = emptyList(), currentMatch = NO_MATCH)))
            }
        }
    }

    // The renderer puts the hit on screen: a page for a paged novel, a line near the top for a scrolling one.
    private fun reveal(
        found: NovelText,
        matches: List<ProseMatch>,
        current: Int,
    ) {
        val hit = matches.getOrNull(current) ?: return
        position.land(FindLanding.fractionOf(found.paragraphs, hit))
    }

    private companion object {
        const val NO_MATCH = -1
    }
}
