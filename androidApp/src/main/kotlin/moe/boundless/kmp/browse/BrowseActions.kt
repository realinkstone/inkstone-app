package moe.boundless.kmp.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.settings.network.security.SiteVerifier
import moe.boundless.ui.app.browse.SourceBrowseActions
import org.koin.mp.KoinPlatform

/**
 * What a source's page asks of the app beyond its state holder. Read opens the title page, where reading starts from the saved place
 * or the first chapter; a security check is finished in the site's own browser.
 */
@Composable
internal fun rememberBrowseActions(
    sourceId: String?,
    onOpenSeries: (SeriesRef) -> Unit,
): SourceBrowseActions =
    remember(sourceId, onOpenSeries) {
        SourceBrowseActions(
            onPlay = { card -> if (sourceId != null) onOpenSeries(SeriesRef(sourceId, card.mangaId)) },
            onPlayFirst = { card -> if (sourceId != null) onOpenSeries(SeriesRef(sourceId, card.mangaId)) },
            onVerify = { origin -> KoinPlatform.getKoin().get<SiteVerifier>().verify(origin) },
        )
    }
