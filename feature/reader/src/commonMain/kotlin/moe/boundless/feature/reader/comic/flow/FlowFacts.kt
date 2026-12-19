package moe.boundless.feature.reader.comic.flow

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.session.ReaderHost

/** What the flow reads of the opened title: the reader's chapter list and the read marks. Used on the lane only. */
internal class FlowFacts(
    private val host: ReaderHost,
) {
    /** The opened title with its chapter list, or null before opening succeeded. */
    val ready: OpenResult.Ready? get() = host.session?.ready

    /** The chapters in the reader's list. */
    val count: Int get() = ready?.list?.chapters?.size ?: 0

    /** The place of [chapterId] in the reader's list, or -1. */
    fun indexOf(chapterId: String): Int = ready?.list?.indexOf(chapterId) ?: -1

    /** The chapter at [index] of the reader's list as the pages loader names it. */
    fun refAt(index: Int): ChapterRef? {
        val id =
            ready
                ?.list
                ?.chapters
                ?.getOrNull(index)
                ?.id ?: return null
        return ChapterRef(host.chapter.series, id)
    }

    /** The ids read now, asked when a step target needs them so a mark made elsewhere counts. */
    suspend fun readIds(): Set<String> =
        host.services.readMarks
            .observe(host.chapter.series)
            .first()
            .readChapterIds
}
