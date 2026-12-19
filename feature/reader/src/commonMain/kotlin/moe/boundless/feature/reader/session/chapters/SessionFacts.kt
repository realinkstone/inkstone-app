package moe.boundless.feature.reader.session.chapters

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.library.shouldRecordHistory
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.open.OpenedState
import moe.boundless.feature.reader.session.ReaderHost

/**
 * What the parts of the session read from the holder, so none of them derives it again: the opened title, the chapter on screen
 * in the reader's list, whether history is being written, and whether the reader is already leaving. Used on the lane only.
 */
internal class SessionFacts(
    private val host: ReaderHost,
) {
    /** True once the reader is leaving, so a late load or a late report publishes and writes nothing. */
    var closed: Boolean = false

    /** The opened title with its chapter list, or null before opening succeeded. */
    val ready: OpenResult.Ready? get() = host.session?.ready

    /** Place of the chapter on screen in the reader's list. */
    val index: Int get() = host.session?.index ?: 0

    /** The id of the chapter at [index] of the reader's list. */
    fun idAt(index: Int): String? =
        ready
            ?.list
            ?.chapters
            ?.getOrNull(index)
            ?.id

    /** The chapter at [index] as the history and the sinks name it. */
    fun refAt(index: Int): ChapterRef? = idAt(index)?.let { ChapterRef(host.chapter.series, it) }

    /** The place of [chapterId]. The chapter on screen wins, so a source that repeats an id keeps a step where it is. */
    fun indexOf(chapterId: String): Int {
        val list = ready?.list ?: return -1
        return if (idAt(index) == chapterId) index else list.indexOf(chapterId)
    }

    /** The chapter at [index] as the dock shows it, with its neighbours. */
    fun chapterAt(index: Int): ReaderChapter? = ready?.let { OpenedState.chapter(it.copy(index = index)) }

    /** Whether a history row, reading time and presence are written now (the session switch and Always Incognito both end it). */
    fun recording(): Boolean {
        val source = ready?.source ?: return false
        return shouldRecordHistory(host.services.incognito.active.value, source.alwaysIncognito)
    }

    /** Whether the body on screen came back from the source: a chapter that never loaded claims nothing when it is left. */
    fun bodyShown(): Boolean = host.current.body.let { it !is ReaderBody.Loading && it !is ReaderBody.Failed }

    /** The ids of the chapters read now, asked when a step needs them so a mark made elsewhere counts. */
    suspend fun readIds(): Set<String> =
        host.services.readMarks
            .observe(host.chapter.series)
            .first()
            .readChapterIds
}
