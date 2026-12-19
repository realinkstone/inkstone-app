package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost

/** Finding the mark an event names. */
internal object MarkLookup {
    /**
     * The mark with [markId]: the row of the marks sheet when that is open, which is the list the reader tapped on, else the
     * store. Null when there is none.
     */
    suspend fun find(
        host: ReaderHost,
        markId: String,
    ): NovelMark? =
        (host.current.sheet as? ReaderSheet.Marks)?.marks?.firstOrNull { it.id == markId }
            ?: host.services.marks.markById(markId)
}
