package moe.boundless.feature.series.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import kotlin.coroutines.CoroutineContext

/**
 * What a saved title learns when the page has its chapter list (design section 5.4): the library raises the stored total, never
 * calls it news and clears the new chapters, and the read marks of chapters the source no longer lists are dropped. A title
 * that is not saved learns nothing. The work finishes when the screen goes away and a failure is not shown: the repositories
 * log it, and the next list brings the same news again.
 */
internal class ListedChapters(
    private val series: SeriesRef,
    private val library: LibraryRepository,
    private val readMarks: ReadMarks,
    private val scope: CoroutineScope,
    private val lane: CoroutineContext,
) {
    /** The list now holds [count] chapters, whose ids are [liveIds]. An empty set prunes nothing, as the store defines it. */
    fun noted(
        count: Int,
        liveIds: Set<String>,
    ) {
        scope.launch(lane) {
            withContext(NonCancellable) {
                val entry = library.get(series) ?: return@withContext
                library.noteViewed(series, count)
                // A list under half of what the title has shown is a page the source cut short far more often than chapters it took
                // down, and pruning by it would drop the marks of every chapter it left out, for good: it prunes nothing then.
                val shown = entry.knownChapterCount
                val partial = shown != null && count * 2 < shown
                readMarks.prune(series, if (partial) emptySet() else liveIds)
            }
        }
    }
}
