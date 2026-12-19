package moe.boundless.feature.reader.sheets.chapters

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.ChapterRange
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.feature.reader.platform.AccountProgressSink

/**
 * Mark Read Up To Here (ported from `_markReadUpToHere`): every chapter of the reader's list in reading order, lower number to
 * higher, up to and including the one named is marked read by hand, which is not reading activity (`ReadOrigin.Manual`). The chapters already read are left as
 * they are, so a mark made by reading keeps its time. The view asks "Mark chapters read?" first. The reader hears how many were
 * marked, or why none were, and the account is told of each chapter newly marked, as the Flutter sheet queued its read completion
 * push. A chapter id the list repeats is marked once. Used on the lane only.
 */
internal class MarkReadUpTo(
    private val series: SeriesRef,
    private val marks: ReadMarks,
    private val account: AccountProgressSink,
    /** Tells the reader something once; the second argument is whether it is an error. */
    private val say: (text: String, isError: Boolean) -> Unit,
) {
    suspend fun run(
        chapters: List<SourceChapter>,
        chapterId: String,
    ) {
        val wanted = ChapterRange.idsThrough(chapters, chapterId)?.toCollection(LinkedHashSet()) ?: return
        val before = marks.observe(series).first().readChapterIds
        val fresh = wanted.filter { it !in before }
        if (fresh.isEmpty()) {
            say(ALREADY_READ, false)
            return
        }
        when (val outcome = marks.markRead(series, fresh, ReadOrigin.Manual)) {
            is Outcome.Failure -> {
                say(outcome.error.message, true)
            }

            is Outcome.Success -> {
                say(countText(outcome.value), false)
                runDetached(onFailure = {}) { fresh.forEach { account.finished(ChapterRef(series, it)) } }
            }
        }
    }

    /** The words the reader hears. */
    companion object {
        const val ALREADY_READ = "Those chapters are already read."

        fun countText(count: Int): String = if (count == 1) "Marked 1 chapter read." else "Marked $count chapters read."
    }
}
