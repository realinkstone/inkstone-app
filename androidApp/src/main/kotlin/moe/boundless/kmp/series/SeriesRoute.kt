package moe.boundless.kmp.series

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.account.AccountRepository
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesViewModel
import moe.boundless.feature.series.comments.CommentsRequest
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataViewModel
import moe.boundless.feature.series.sources.SeriesSourcesDestination
import moe.boundless.feature.series.sources.SeriesSourcesViewModel
import moe.boundless.feature.series.sources.SourcesEvent
import moe.boundless.feature.tracking.screen.TrackCardDestination
import moe.boundless.feature.tracking.screen.TrackCardEvent
import moe.boundless.feature.tracking.screen.TrackCardViewModel
import moe.boundless.kmp.comments.CommentsRoute
import moe.boundless.kmp.community.ShareResume
import moe.boundless.kmp.community.ShareSendSheet
import moe.boundless.kmp.details.CoverPicture
import moe.boundless.kmp.export.ExportSheetHost
import moe.boundless.kmp.library.assign.AssignCategoriesSheet
import moe.boundless.kmp.library.migration.MigrationTargetSheet
import moe.boundless.kmp.navigation.ReaderProfileDest
import moe.boundless.kmp.series.copies.rememberSeriesCopies
import moe.boundless.kmp.series.page.AndroidChapterDateFormats
import moe.boundless.kmp.series.page.asTrackChapters
import moe.boundless.kmp.series.page.chapterDateText
import moe.boundless.kmp.settings.tracking.openInBrowser
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.series.SeriesExtras
import moe.boundless.ui.app.series.SeriesHostActions
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.mp.KoinPlatform
import moe.boundless.ui.app.series.SeriesScreen as MintSeriesScreen

/**
 * A title's page: connects the shared [SeriesViewModel] to the stateless [SeriesScreen]. [onBack] leaves the screen. Opening a
 * chapter is the reader's, and the reader does not exist yet: the request is passed to [onOpenChapter], which the shell
 * accepts and ignores until the reader slice routes it. The Categories item of the overflow menu opens the Library's assignment
 * sheet for this title, which keeps its own state holder.
 */
@Composable
internal fun SeriesRoute(
    series: SeriesRef,
    onBack: () -> Unit,
    onOpenChapter: (ChapterRef) -> Unit,
    onOpenTracking: () -> Unit = {},
    onOpenMigration: (titleKeys: List<String>, targetId: String) -> Unit = { _, _ -> },
    onOpenSource: (SeriesRef) -> Unit = {},
    onOpenReader: (ReaderProfileDest) -> Unit = {},
) {
    // Keyed by the title, so a screen shown for another title gets its own holder.
    val viewModel = koinViewModel<SeriesViewModel>(key = series.toString(), parameters = { parametersOf(series) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SeriesEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val sourcesModel = koinViewModel<SeriesSourcesViewModel>(key = "sources-$series", parameters = { parametersOf(series) })
    val sources by sourcesModel.state.collectAsStateWithLifecycle()
    val onSourcesEvent: (SourcesEvent) -> Unit = remember(sourcesModel) { sourcesModel::onEvent }
    var categoriesOpen by rememberSaveable { mutableStateOf(false) }
    val openCategories: () -> Unit = remember { { categoriesOpen = true } }
    val closeCategories: () -> Unit = remember { { categoriesOpen = false } }
    var exportOpen by rememberSaveable { mutableStateOf(false) }
    var migrateOpen by rememberSaveable { mutableStateOf(false) }
    var shareOpen by rememberSaveable { mutableStateOf(false) }
    val koin = remember { KoinPlatform.getKoin() }
    val signedIn by remember(koin) { koin.get<AccountRepository>().signedIn }.collectAsStateWithLifecycle()
    val openExport: () -> Unit = remember { { exportOpen = true } }
    val titles = remember(series) { listOf(series) }
    // Start Reading on a share card asks for a resume once the chapters are known, as the Continue button does.
    val canResume = state.resume != null
    LaunchedEffect(canResume) {
        if (canResume && ShareResume.take(series)) onEvent(SeriesEvent.Resume)
    }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(SeriesEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is SeriesDestination.OpenChapter -> onOpenChapter(destination.chapter)
            }
        },
    )
    NavRequestEffect(
        request = sources.navRequest,
        onHandled = { id -> onSourcesEvent(SourcesEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is SeriesSourcesDestination.OpenSeries -> onOpenSource(destination.series)
            }
        },
    )
    // The other sources holding the title, once its name is known. Another copy replaces this page, as a linked source does.
    val copies = rememberSeriesCopies(series, state.header, onOpenSeries = onOpenSource, onOpenChapter = onOpenChapter)
    val request = remember(series) { CommentsRequest(series) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Tracking: the card's own holder, told which chapters are read so a tracker can follow.
    val trackModel = koinViewModel<TrackCardViewModel>(key = "track_$series", parameters = { parametersOf(series) })
    val track by trackModel.state.collectAsStateWithLifecycle()
    val trackChapters = remember(state.trackableChapters) { state.trackableChapters.asTrackChapters() }
    val novel = state.header?.medium == SourceMedium.Novel
    LaunchedEffect(trackChapters, state.trackerTotal, novel) {
        trackModel.onEvent(TrackCardEvent.Chapters(trackChapters, state.trackerTotal, novel))
    }
    NavRequestEffect(
        request = track.navRequest,
        onHandled = { trackModel.onEvent(TrackCardEvent.NavHandled(it)) },
        perform = { destination -> if (destination is TrackCardDestination.OpenBrowser) openInBrowser(context, destination.url) },
    )
    // What the databases know, looked up by the title's name once it is known.
    val title = state.header?.title
    val metaModel = koinViewModel<MetadataViewModel>(key = "metadata_${state.header?.sourceName}_$title")
    val about by metaModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(title, novel) { if (!title.isNullOrBlank()) metaModel.onEvent(MetadataEvent.Load(listOf(title), novel)) }
    val coverPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                scope.launch {
                    val path = CoverPicture.prepare(context, uri)
                    onEvent(if (path != null) SeriesEvent.SetCustomCover(path) else SeriesEvent.CoverPictureFailed)
                }
            }
        }
    var commentsOpen by rememberSaveable { mutableStateOf(false) }
    val extras =
        SeriesExtras(
            track = track,
            onTrack = trackModel::onEvent,
            about = about,
            onAbout = metaModel::onEvent,
            sources = sources,
            onSources = onSourcesEvent,
            copies = copies?.state,
            onCopies = copies?.onEvent ?: {},
        )
    // A file is no title the server knows, a Restricted title cannot be shared, and a share needs the account.
    val canShare = signedIn && series.sourceId != "local" && state.header?.rating != ContentRating.Restricted
    val host =
        SeriesHostActions(
            onOpenComments = { commentsOpen = true },
            onOpenTracking = onOpenTracking,
            onEditCategories = openCategories,
            onChangeCover = { coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            // A file the reader imported has no other source to move to.
            onMigrate = if (series.sourceId != "local") ({ migrateOpen = true }) else null,
            onExport = openExport,
            onShare = if (canShare) ({ shareOpen = true }) else null,
        )
    val formats = remember(context) { AndroidChapterDateFormats(context) }
    val now = remember { System.currentTimeMillis() }
    MintHost {
        MintSeriesScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            host = host,
            chapterDate = { time -> chapterDateText(time, now, formats) },
            extras = extras,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
        )
    }
    if (commentsOpen) {
        BackHandler { commentsOpen = false }
        CommentsRoute(request = request, onBack = { commentsOpen = false })
    }
    val shareHeader = state.header
    if (shareOpen && shareHeader != null) {
        ShareSendSheet(
            draft =
                ShareDraft(
                    series = series,
                    sourceName = shareHeader.sourceName,
                    title = shareHeader.title,
                    cover = shareHeader.cover?.url,
                    synopsis = shareHeader.synopsis.orEmpty(),
                    novel = shareHeader.medium == SourceMedium.Novel,
                    rating = shareHeader.rating,
                    chapterCount = state.chapters.total.takeIf { it > 0 },
                ),
            onDismiss = { shareOpen = false },
        )
    }
    if (categoriesOpen) AssignCategoriesSheet(series = titles, onDismiss = closeCategories)
    if (migrateOpen) {
        MigrationTargetSheet(
            titles = titles,
            onPick = { targetId ->
                migrateOpen = false
                onOpenMigration(titles.map { libraryKey(it) }, targetId)
            },
            onDismiss = { migrateOpen = false },
        )
    }
    val header = state.header
    if (exportOpen && header != null) {
        val target =
            remember(series, header.title, header.cover, header.medium) {
                ExportTarget(
                    series,
                    header.title,
                    header.cover?.url,
                    header.medium == SourceMedium.Novel,
                )
            }
        ExportSheetHost(target = target, onDismiss = { exportOpen = false })
    }
}
