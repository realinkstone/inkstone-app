package moe.boundless.feature.reader.novel.marks

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Keeps `NovelText.marks` true to the store for the chapter on screen, so a renderer decorates the text from the state alone. The
 * opener and the chapter stepper build every body with no marks, so this watches `NovelMarks.observeChapter` for the chapter
 * whose text is on screen and puts the latest list into the body whenever either side changes: a mark added or removed
 * anywhere, a body that came in after the marks did. It starts watching when the reader opens and again whenever the chapter
 * on screen is another one, and a list is published only when it differs from the one the body holds. Used on the lane only.
 */
internal class MarkedText(
    private val host: ReaderHost,
) {
    private var job: Job? = null
    private var watching: String? = null
    private var latest: List<NovelMark>? = null
    private var leaving = false

    /** A chapter opened: its marks are read now, before its text is there, so they are ready when it comes. */
    fun begin(chapterId: String) {
        stop()
        leaving = false
        watch(chapterId)
    }

    /** The reader is leaving or its title changed: nothing is watched and a later event does not start watching again. */
    fun leave() {
        leaving = true
        stop()
    }

    /** Watches the marks of [chapterId], unless they are watched already. */
    fun watch(chapterId: String) {
        if (watching == chapterId && job?.isActive == true) return
        job?.cancel()
        watching = chapterId
        latest = null
        val chapter = ChapterRef(host.chapter.series, chapterId)
        job =
            host.scope.launch(host.lane) {
                // The store's flows do not throw (a refused read is an empty list), so this is only the net under a detached coroutine.
                runDetached(onFailure = {}) {
                    host.services.marks.observeChapter(chapter).collect { marks ->
                        if (watching == chapterId) {
                            latest = marks
                            publish()
                        }
                    }
                }
            }
    }

    /** The body on screen may be a new one: watches its chapter and puts the marks in. A body that is not a novel changes nothing. */
    fun refresh() {
        if (leaving) return
        val text = (host.current.body as? ReaderBody.Novel)?.text ?: return
        watch(text.chapterId)
        publish()
    }

    private fun stop() {
        job?.cancel()
        job = null
        watching = null
        latest = null
    }

    private fun publish() {
        // Highlight offsets belong to the original's paragraphs: a translation shows none, and the translator puts them back.
        if (host.current.translation.novel.showingTranslation) return
        val marks = latest ?: return
        val id = watching ?: return
        if (stale(host.current.body, id, marks)) {
            host.update { state ->
                val body = state.body
                if (body is ReaderBody.Novel && stale(body, id, marks)) {
                    state.copy(body = ReaderBody.Novel(body.text.copy(marks = marks)))
                } else {
                    state
                }
            }
        }
    }

    // The identity test keeps a report at 20 a second from comparing lists; equality keeps an empty list from being republished.
    private fun stale(
        body: ReaderBody,
        chapterId: String,
        marks: List<NovelMark>,
    ): Boolean = body is ReaderBody.Novel && body.text.chapterId == chapterId && body.text.marks !== marks && body.text.marks != marks
}
