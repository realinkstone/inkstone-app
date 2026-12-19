package moe.boundless.kmp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.tabs.coverRef
import moe.boundless.kmp.ui.images.CoverImage
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.browse.LocalTitleFacts
import moe.boundless.ui.app.browse.TitleFactsStore
import moe.boundless.ui.app.mintAccentFor
import moe.boundless.ui.app.mintShade
import moe.boundless.ui.app.stats.LocalCoverImage
import moe.boundless.ui.app.stats.LocalCoverRef
import moe.boundless.ui.mint.MintTheme
import org.koin.mp.KoinPlatform

/**
 * Hosts a shared Mint screen in the Android app: the reader's accent (gold unless they picked another), the fonts, and the Android
 * cover loader and the activity back handler in their slots.
 */
@Composable
internal fun MintHost(content: @Composable () -> Unit) {
    MintTheme(
        accent = mintAccentFor(MaterialTheme.panel.look.accent.id),
        shade = MaterialTheme.panel.look.mintShade(),
        compactTops = MaterialTheme.panel.look.compactTops,
    ) {
        CompositionLocalProvider(
            LocalCoverImage provides { ref, modifier -> CoverImage(ref = ref, blurred = false, modifier = modifier) },
            LocalCover provides { ref, blurred, modifier -> CoverImage(ref = ref, blurred = blurred, modifier = modifier) },
            LocalBackHandler provides { enabled, onBack -> BackHandler(enabled = enabled, onBack = onBack) },
            LocalCoverRef provides { title -> coverRef(title.coverUrl, title.series.sourceId, title.coverHeaders) },
            LocalTitleFacts provides heroFacts,
            content = content,
        )
    }
}

/** A Mint page under the safe area; [content] gets the padding and whether to animate (off under Reduce Motion). */
@Composable
internal fun MintPage(content: @Composable (PaddingValues, Boolean) -> Unit) {
    val animate = !rememberReduceMotion()
    MintHost { content(WindowInsets.safeDrawing.asPaddingValues(), animate) }
}

/** The synopsis and tags of the hero titles, kept for the life of the app so each is asked of its source once. */
private val heroFacts: TitleFactsStore by lazy {
    TitleFactsStore(KoinPlatform.getKoin().get<SourceRuntime>(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
}
