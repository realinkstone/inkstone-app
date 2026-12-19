package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.reader.novel.NovelReaderPage
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.rules.ReaderKind

/**
 * The page of [Route.Reader]. One holder opens the chapter and says what the title is (a comic or webtoon, or a novel); the comic
 * reader draws a comic, and the novel reader draws a novel over the same holder, so the chapter is opened once.
 *
 * The holder is the one in [ReaderSessions], so the reader that comes back from a page pushed over it is the same one.
 */
@Composable
internal fun ReaderHost(route: Route.Reader) {
    val koin = LocalKoin.current
    val holders = LocalHolders.current
    val navigator = LocalNavigator.current
    val sessions = remember(holders, koin) { holders.of(ReaderSessions::class, "reader-sessions") { ReaderSessions(koin) } }
    val holder = remember(sessions, route) { sessions.holder(route) }
    val state by holder.state.collectAsState()
    // Until the chapter is open the kind is the default one, so only a ready reader can hand over to the novel page.
    val novel = state.phase == ReaderPhase.Ready && state.kind == ReaderKind.Novel
    if (novel) {
        // Leaving the stack is closing; a page pushed over the reader leaves the route in it, and the holder lives on.
        DisposableEffect(route) { onDispose { if (route !in navigator.stack) sessions.close(route) } }
        NovelReaderPage(holder)
    } else {
        ReaderScreen(route)
    }
}
