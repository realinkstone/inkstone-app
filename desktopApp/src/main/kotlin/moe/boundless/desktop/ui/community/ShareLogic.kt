package moe.boundless.desktop.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.data.account.AccountRepository
import moe.boundless.desktop.ui.LocalKoinOrNull
import moe.boundless.feature.series.SeriesHeader

/** The rules of title shares that do not draw anything, so a test pins them with plain values. */
internal object ShareLogic {
    /** The source id of imported files: they have no source to send a friend to. */
    const val LOCAL_SOURCE = "local"

    /** Whether the title page offers Share With a Friend: signed in, not a local file, not a Restricted title. */
    fun canShare(
        sourceId: String,
        signedIn: Boolean,
        rating: ContentRating?,
    ): Boolean = signedIn && sourceId != LOCAL_SOURCE && rating != ContentRating.Restricted

    /** The card for the title page's own [header]. A source that serves both kinds counts as comics. */
    fun draftOf(
        series: SeriesRef,
        header: SeriesHeader,
        chapterTotal: Int,
    ): ShareDraft =
        ShareDraft(
            series = series,
            sourceName = header.sourceName,
            title = header.title,
            cover = header.cover?.url,
            synopsis = header.synopsis.orEmpty(),
            novel = header.medium == SourceMedium.Novel,
            rating = header.rating,
            chapterCount = chapterTotal.takeIf { it > 0 },
        )
}

/**
 * Start Reading on a share card opens the series page and asks it to resume once its chapters are known. The series page takes
 * the request when it can resume; a request that nobody took within [WINDOW_MILLIS] is dropped, so a later plain visit never resumes.
 */
internal object ShareResume {
    private const val WINDOW_MILLIS = 30_000L
    private val waiting = mutableMapOf<SeriesRef, Long>()

    fun request(
        series: SeriesRef,
        now: Long = System.currentTimeMillis(),
    ) {
        waiting[series] = now
    }

    /** True once for a request made for [series] less than [WINDOW_MILLIS] ago. */
    fun take(
        series: SeriesRef,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val at = waiting.remove(series) ?: return false
        return now - at <= WINDOW_MILLIS
    }
}

/** Whether a real account is signed in. False in a graph without accounts, as in the tests of a single page. */
@Composable
internal fun rememberSignedIn(): Boolean {
    val koin = LocalKoinOrNull.current
    val flow = remember(koin) { koin?.getOrNull<AccountRepository>()?.signedIn ?: MutableStateFlow(false) }
    val signedIn by flow.collectAsState()
    return signedIn
}
