package moe.boundless.desktop.ui.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.settings.network.security.SiteVerifier
import moe.boundless.ui.app.browse.BrowseLibraryActions
import moe.boundless.ui.app.browse.SourceBrowseActions

/**
 * What a source's page asks of the desktop beyond its holder. Read opens the title page, which starts from the saved place or the first
 * chapter; a security check finishes in the site's own browser; the cover menu saves through the window's library.
 */
@Composable
internal fun rememberBrowseActions(
    sourceId: String?,
    state: () -> SourceBrowseUiState?,
): SourceBrowseActions {
    val navigator = LocalNavigator.current
    val koin = LocalKoin.current
    val library = rememberBrowseLibrary()
    val current by rememberUpdatedState(state)
    return remember(navigator, koin, library, sourceId) {
        val open = { card: TitleCard -> if (sourceId != null) navigator.push(Route.Series(sourceId, card.mangaId)) }
        val verifier = koin.getOrNull<SiteVerifier>()
        SourceBrowseActions(
            onPlay = open,
            onPlayFirst = open,
            library =
                object : BrowseLibraryActions {
                    override fun add(
                        sourceId: String,
                        card: TitleCard,
                    ) {
                        val now = current() ?: return
                        val source = now.source ?: return
                        library.add(card, source, now.medium)
                    }

                    override fun remove(
                        sourceId: String,
                        card: TitleCard,
                    ) {
                        val source = current()?.source ?: return
                        library.remove(card, source)
                    }
                },
            onVerify = verifier?.let { v -> { origin: String -> v.verify(origin) } },
        )
    }
}
