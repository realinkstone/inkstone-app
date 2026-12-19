package moe.boundless.kmp.comments

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.series.comments.CommentsRequest

/**
 * The comments of the title of [chapter], opened from the reader's Comments button: a pushed page with the same comments as the
 * series page, with "This chapter" on offer and the chapter counted as read for the spoilers.
 */
@Composable
internal fun ChapterCommentsRoute(
    chapter: ChapterRef,
    onBack: () -> Unit,
) {
    val request = remember(chapter) { CommentsRequest(chapter.series, chapter.chapterId) }
    CommentsRoute(request = request, onBack = onBack)
}

/**
 * The comments of the thread a shared link names (`boundless.moe/series/THREAD`), read by its id alone. The page says which title
 * the thread is about once it has loaded, since nothing else on it does.
 */
@Composable
internal fun ThreadCommentsRoute(
    threadId: String,
    onBack: () -> Unit,
) {
    val request = remember(threadId) { CommentsRequest(series = null, threadId = threadId) }
    CommentsRoute(request = request, onBack = onBack)
}
