package moe.boundless.desktop.ui.series

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ChapterStars
import moe.boundless.data.social.FriendsRepository
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalKoinOrNull
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.LocalLinkOpener
import moe.boundless.desktop.ui.rememberTitleHolder
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataViewModel
import moe.boundless.feature.series.sources.SourcesEvent
import moe.boundless.feature.series.sources.SourcesUiState
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.social.friends.TitleFriendsStripViewModel
import moe.boundless.feature.tracking.screen.TrackCardDestination
import moe.boundless.feature.tracking.screen.TrackCardEvent
import moe.boundless.feature.tracking.screen.TrackCardViewModel
import moe.boundless.kmp.ui.panel.PanelSegmented
import moe.boundless.kmp.ui.panel.SegmentedOption
import moe.boundless.ui.app.series.SeriesExtras
import org.koin.core.parameter.parametersOf

/**
 * The Mint page's parts for a title: tracking and what the databases know, each from its own holder kept with the title, with the
 * sources and copies the page already holds. Notices show on the page itself; a link a tracker asks for opens in the browser.
 */
@Composable
internal fun rememberMintExtras(
    series: SeriesRef,
    state: SeriesUiState,
    sources: SourcesUiState,
    onSources: (SourcesEvent) -> Unit,
    copies: SeriesCopiesUiState?,
    onCopies: (SeriesCopiesEvent) -> Unit,
): SeriesExtras {
    val header = state.header

    val tag = "${series.sourceId}:${series.mangaId}"

    val notices = LocalNotices.current

    val openLink = LocalLinkOpener.current

    val trackHolder = rememberTitleHolder<TrackCardViewModel>("track:$tag") { parametersOf(series) }

    val track by trackHolder.state.collectAsState()

    val sendTrack = remember(trackHolder) { { event: TrackCardEvent -> trackHolder.onEvent(event) } }

    val chapters = remember(state.trackableChapters) { state.trackableChapters.map { TrackChapter(it.id, it.number, it.isRead) } }

    val total = state.chapters.total.takeIf { it > 0 }

    val novel = header?.medium == SourceMedium.Novel

    LaunchedEffect(chapters, total, novel) { if (header != null) sendTrack(TrackCardEvent.Chapters(chapters, total, novel)) }

    LaunchedEffect(track.navRequest?.id) {
        val request = track.navRequest ?: return@LaunchedEffect

        when (val destination = request.destination) {
            is TrackCardDestination.OpenBrowser -> if (!openLink(destination.url)) notices(SeriesText.NO_BROWSER)
        }

        sendTrack(TrackCardEvent.NavHandled(request.id))
    }

    val metaHolder = rememberTitleHolder<MetadataViewModel>("metadata:$tag")

    val meta by metaHolder.state.collectAsState()

    val sendMeta = remember(metaHolder) { { event: MetadataEvent -> metaHolder.onEvent(event) } }

    val title = header?.title

    LaunchedEffect(title, novel) { if (!title.isNullOrBlank()) sendMeta(MetadataEvent.Load(listOf(title), novel)) }

    // A graph without the social module (a test of the series page) has no friends section.
    val friends =
        if (LocalKoinOrNull.current?.getOrNull<FriendsRepository>() != null) {
            val key = ChapterStars.titleKey(series)
            val stripHolder = rememberTitleHolder<TitleFriendsStripViewModel>("strip:$key", parameters = { parametersOf(key) })
            stripHolder.state.collectAsState().value
        } else {
            null
        }

    return SeriesExtras(
        friends = friends,
        track = track,
        onTrack = sendTrack,
        about = meta,
        onAbout = sendMeta,
        sources = sources,
        onSources = onSources,
        copies = copies,
        onCopies = onCopies,
    )
}
