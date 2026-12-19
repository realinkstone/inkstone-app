package moe.boundless.kmp.series.page

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration

/** How many times the usual touch slop a sideways drag travels before the pager takes it. */
internal const val PAGER_SLOP_FACTOR = 2.2f

/**
 * A pager that needs a longer sideways drag to start than a list needs a vertical one, so scrolling a list never turns the page by
 * drifting. Only the pager's own drag reads the larger slop: the pages are given the usual one back, so their lists scroll as before.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SteadyPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    beyondViewportPageCount: Int = 0,
    key: ((index: Int) -> Any)? = null,
    pageContent: @Composable PagerScope.(page: Int) -> Unit,
) {
    val usual = LocalViewConfiguration.current
    val wider =
        remember(usual) {
            object : ViewConfiguration by usual {
                override val touchSlop: Float get() = usual.touchSlop * PAGER_SLOP_FACTOR
            }
        }
    CompositionLocalProvider(LocalViewConfiguration provides wider) {
        HorizontalPager(state = state, modifier = modifier, beyondViewportPageCount = beyondViewportPageCount, key = key) { page ->
            CompositionLocalProvider(LocalViewConfiguration provides usual) { pageContent(page) }
        }
    }
}
