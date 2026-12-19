package moe.boundless.desktop.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.desktop.ui.common.ContextMenuArea
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.MenuEntry
import moe.boundless.desktop.ui.tabs.TabsText
import moe.boundless.desktop.ui.tabs.coverRef
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalLibraryCard
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.browse.LocalTitleFacts
import moe.boundless.ui.app.browse.TitleFactsStore
import moe.boundless.ui.app.mintAccentFor
import moe.boundless.ui.app.mintShade
import moe.boundless.ui.app.stats.LocalCoverImage
import moe.boundless.ui.app.stats.LocalCoverRef
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintTheme
import org.koin.core.Koin

/**
 * Hosts a shared Mint screen on the desktop: the reader's accent (gold unless they picked another), the desktop cover loader, Escape
 * for the back press, the right click menu on each title of a list, and a copy to the clipboard that says so.
 */
@Composable
internal fun MintHost(content: @Composable () -> Unit) {
    val clipboard = LocalClipboardWriter.current
    val notices = LocalNotices.current
    val koin = LocalKoinOrNull.current
    val facts = remember(koin) { koin?.let(::factsFor) }
    val copy: (String) -> Unit = remember(clipboard, notices) { { text -> if (clipboard.write(text)) notices(TabsText.COPIED) } }
    MintTheme(
        accent = mintAccentFor(MaterialTheme.panel.look.accent.id),
        shade = MaterialTheme.panel.look.mintShade(),
        compactTops = MaterialTheme.panel.look.compactTops,
    ) {
        CompositionLocalProvider(
            LocalCoverImage provides { ref, modifier -> RemoteImage(ref, modifier) },
            LocalCover provides { ref, blurred, modifier -> RemoteImage(ref, modifier, blurred = blurred) },
            LocalCoverRef provides { title -> coverRef(title.coverUrl, title.series.sourceId, title.coverHeaders) },
            LocalBackHandler provides { enabled, onBack -> BackHandler(enabled, onBack) },
            LocalLibraryCard provides { _, menu, card ->
                ContextMenuArea(entries = { menu().map { MenuEntry(it.label, it.enabled, onClick = it.onClick) } }) { card() }
            },
            LocalTitleMenu provides { menu, row ->
                ContextMenuArea(entries = { menu().map { MenuEntry(it.label, it.enabled, onClick = it.onClick) } }) { row() }
            },
            LocalCopyText provides copy,
            LocalMintDesktop provides true,
            LocalTitleFacts provides (facts ?: LocalTitleFacts.current),
            content = content,
        )
    }
}

private var heroFacts: Pair<Koin, TitleFactsStore>? = null

/** The synopsis and tags of the hero titles, kept for the window's Koin so each is asked of its source once. */
private fun factsFor(koin: Koin): TitleFactsStore =
    heroFacts?.takeIf { it.first === koin }?.second
        ?: TitleFactsStore(koin.get<SourceRuntime>(), CoroutineScope(SupervisorJob() + Dispatchers.Default)).also { heroFacts = koin to it }
