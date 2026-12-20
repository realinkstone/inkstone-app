package app.inkstone.ui.app

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef

/** What a card already showed of a title: enough to draw the top of its page before the source answers. */
internal data class SeriesPeek(
    val title: String,
    val cover: ImageRef?,
)

/** The titles last tapped, by title, so the page opens on the card's title and cover at once. */
internal object SeriesPeeks {
    private const val KEPT = 64
    private val peeks = LinkedHashMap<SeriesRef, SeriesPeek>()

    fun put(
        series: SeriesRef,
        peek: SeriesPeek,
    ) {
        peeks.remove(series)
        peeks[series] = peek
        while (peeks.size > KEPT) peeks.remove(peeks.keys.first())
    }

    operator fun get(series: SeriesRef): SeriesPeek? = peeks[series]
}

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalSharedCovers = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal val LocalPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The cover flies between a title's card and its page. Does nothing where no page change is running around it. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedCover(series: SeriesRef?): Modifier {
    val shared = LocalSharedCovers.current
    val page = LocalPageScope.current
    if (series == null || shared == null || page == null) return this
    return with(shared) {
        this@sharedCover.sharedElement(
            rememberSharedContentState(key = "cover:${series.sourceId}:${series.mangaId}"),
            animatedVisibilityScope = page,
        )
    }
}
