package moe.boundless.desktop.ui.series

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.library.ChapterStars
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.data.social.SharesRepository
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.platform.SystemPictureClipboard
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.EmptyBlock
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalKoinOrNull
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.RoundButton
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.common.AssignCategoriesDialog
import moe.boundless.desktop.ui.common.FitGrid
import moe.boundless.desktop.ui.common.FitSpec
import moe.boundless.desktop.ui.common.GridScrollbar
import moe.boundless.desktop.ui.common.ListScrollbar
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.common.LocalLinkOpener
import moe.boundless.desktop.ui.common.MigrationTargetDialog
import moe.boundless.desktop.ui.common.Tip
import moe.boundless.desktop.ui.common.migrationKeys
import moe.boundless.desktop.ui.common.progressiveFadingEdges
import moe.boundless.desktop.ui.community.ShareLogic
import moe.boundless.desktop.ui.community.ShareResume
import moe.boundless.desktop.ui.community.ShareSendHost
import moe.boundless.desktop.ui.community.rememberSignedIn
import moe.boundless.desktop.ui.details.CoverPicture
import moe.boundless.desktop.ui.downloads.ArtifactDialog
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberTitleHolder
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.SeriesViewModel
import moe.boundless.feature.series.copies.SeriesCopiesDestination
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesRequest
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.copies.SeriesCopiesViewModel
import moe.boundless.feature.series.sources.SeriesSourcesDestination
import moe.boundless.feature.series.sources.SeriesSourcesViewModel
import moe.boundless.feature.series.sources.SourcesEvent
import moe.boundless.feature.series.sources.SourcesUiState
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.panel.fadingBarBackdrop
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.series.SeriesHostActions
import org.koin.core.parameter.parametersOf
import java.awt.datatransfer.DataFlavor
import java.io.File
import moe.boundless.ui.app.series.SeriesScreen as MintSeriesScreen

/** The source id of imported files: a title from one has no other source to move to and nothing to share. */
private const val LOCAL_SOURCE = "local"

/**
 * A title's page for [route]: connects the state holders of the title and of its sources to the stateless [SeriesPage], turns what
 * the holders ask for into pages (a chapter opens the reader, another source's copy replaces this page), and shows their notices.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
internal fun SeriesScreen(route: Route.Series) {
    val series = remember(route) { SeriesRef(route.sourceId, route.mangaId) }
    val tag = "${series.sourceId}:${series.mangaId}"
    val holder = rememberTitleHolder<SeriesViewModel>("series:$tag") { parametersOf(series) }
    val sourcesHolder = rememberTitleHolder<SeriesSourcesViewModel>("series-sources:$tag") { parametersOf(series) }
    val state by holder.state.collectAsState()
    val sources by sourcesHolder.state.collectAsState()
    // The other copies of the title are asked for once its name is known. A local file has none.
    val copiesTitle = (seriesBody(state) as? SeriesBody.Ready)?.header
    val copiesHolder =
        if (copiesTitle != null && series.sourceId != LOCAL_SOURCE) {
            val novel =
                when (copiesTitle.medium) {
                    SourceMedium.Novel -> true
                    SourceMedium.Comics -> false
                    SourceMedium.Both, SourceMedium.Video -> null
                }
            rememberTitleHolder<SeriesCopiesViewModel>("series-copies:$tag") {
                parametersOf(SeriesCopiesRequest(series, copiesTitle.title, novel))
            }
        } else {
            null
        }
    val copiesFlow = remember(copiesHolder) { copiesHolder?.state ?: MutableStateFlow(SeriesCopiesUiState()) }
    val copies by copiesFlow.collectAsState()
    val sendCopies = remember<(SeriesCopiesEvent) -> Unit>(copiesHolder) { { event -> copiesHolder?.onEvent(event) } }
    val send = remember(holder) { { event: SeriesEvent -> holder.onEvent(event) } }
    val sendSources = remember(sourcesHolder) { { event: SourcesEvent -> sourcesHolder.onEvent(event) } }
    val notices = LocalNotices.current
    val navigator = LocalNavigator.current
    val clipboard = LocalClipboardWriter.current

    // Start Reading on a share card opens this page and asks it to continue as the Continue button does, once it can.
    val canResume = state.resume != null
    LaunchedEffect(canResume) {
        if (canResume && ShareResume.take(series)) send(SeriesEvent.Resume)
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is SeriesDestination.OpenChapter -> {
                val chapter = destination.chapter
                navigator.push(Route.Reader(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId))
            }
        }
        send(SeriesEvent.NavHandled(request.id))
    }
    LaunchedEffect(sources.navRequest?.id) {
        val request = sources.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            // The copy of another source takes the place of this page, so Back goes to where this one was opened from.
            is SeriesSourcesDestination.OpenSeries -> {
                navigator.pop()
                navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            }
        }
        sendSources(SourcesEvent.NavHandled(request.id))
    }

    LaunchedEffect(copies.navRequest?.id) {
        val request = copies.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is SeriesCopiesDestination.OpenSeries -> {
                navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            }

            is SeriesCopiesDestination.OpenChapter -> {
                val chapter = destination.chapter
                navigator.push(Route.Reader(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId))
            }
        }
        sendCopies(SeriesCopiesEvent.NavHandled)
    }

    // The installed source knows its own website. A title has no address of its own here, so the menu opens the source's.
    val koin = LocalKoin.current
    val website by produceState<String?>(null, series.sourceId, koin) {
        value =
            koin
                .get<InstalledSourceRepository>()
                .get(series.sourceId)
                ?.website
                ?.takeIf { ExternalLinks.isWebAddress(it) }
    }
    val openLink = LocalLinkOpener.current
    val openTracking = remember(navigator) { { navigator.push(Route.Tracking) } }
    val mint = rememberMintExtras(series, state, sources, sendSources, copies.takeIf { copiesHolder != null }, sendCopies)
    val openComments = { navigator.push(Route.Comments(series.sourceId, series.mangaId, "")) }
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts) { shortcuts.events.collect { if (it == Shortcut.Refresh) send(SeriesEvent.Refresh) } }

    val holders = LocalHolders.current
    val scroll = remember(holders, tag) { holders.ofTitle(SeriesScrollMemory::class, "series-scroll:$tag") { SeriesScrollMemory() } }
    var categoriesOpen by remember { mutableStateOf(false) }
    var migrateOpen by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    val picker = LocalFilePicker.current
    val scope = rememberCoroutineScope()
    val signedIn = rememberSignedIn()
    val social = LocalKoinOrNull.current?.getOrNull<SharesRepository>() != null
    val canShare = social && ShareLogic.canShare(series.sourceId, signedIn, state.header?.rating)
    val setCover: suspend (() -> ByteArray?) -> Unit = { bytes ->
        val path = withContext(Dispatchers.IO) { bytes()?.let { CoverPicture.prepare(it) } }
        send(if (path != null) SeriesEvent.SetCustomCover(path) else SeriesEvent.CoverPictureFailed)
    }
    val host =
        SeriesHostActions(
            onOpenComments = if (series.sourceId == LOCAL_SOURCE) null else openComments,
            onOpenTracking = openTracking,
            onEditCategories = { categoriesOpen = true },
            onChangeCover = {
                scope.launch {
                    val file = picker.openFiles("Choose a cover picture", CoverPicture.EXTENSIONS).firstOrNull() ?: return@launch
                    setCover { CoverPicture.read(file) }
                }
            },
            onPasteCover = {
                scope.launch {
                    val bytes = withContext(Dispatchers.IO) { SystemPictureClipboard.read() }
                    if (bytes == null) notices(SeriesText.NO_CLIPBOARD_PICTURE) else setCover { bytes }
                }
            },
            onMigrate = if (series.sourceId == LOCAL_SOURCE) null else ({ migrateOpen = true }),
            onOpenWebsite = website?.let { url -> { if (!openLink(url)) notices(SeriesText.NO_BROWSER) } },
            onExport = { exportOpen = true },
            onShare = if (canShare) ({ shareOpen = true }) else null,
            onCopyLink = {
                val copied = clipboard.write(DiscordActivities.seriesLink(series))
                notices(if (copied) SeriesText.LINK_COPIED else SeriesText.LINK_FAILED)
            },
        )
    val now = remember { System.currentTimeMillis() }
    // A picture file dropped on the page becomes the cover, where the title takes one.
    val canReplace = state.customCover.canReplace
    val droppable =
        if (canReplace) {
            Modifier.dragAndDropTarget(
                shouldStartDragAndDrop = { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
                target =
                    object : DragAndDropTarget {
                        override fun onDrop(event: DragAndDropEvent): Boolean {
                            val transferable = event.awtTransferable
                            if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
                            val dropped = (transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>).orEmpty()
                            val file = dropped.filterIsInstance<File>().firstOrNull() ?: return false
                            scope.launch { setCover { CoverPicture.read(file.toPath()) } }
                            return true
                        }
                    },
            )
        } else {
            Modifier
        }
    MintHost {
        MintSeriesScreen(
            modifier = droppable,
            state = state,
            onEvent = send,
            onBack = { navigator.pop() },
            host = host,
            chapterDate = { time -> ChapterDates.text(time, now) },
            extras = mint,
            memory = scroll.page,
        )
    }
    if (categoriesOpen) AssignCategoriesDialog(listOf(series)) { categoriesOpen = false }
    if (migrateOpen) {
        MigrationTargetDialog(
            listOf(series),
            onPick = { target ->
                migrateOpen = false
                navigator.push(Route.Migration(migrationKeys(listOf(series)), target))
            },
            onDismiss = { migrateOpen = false },
        )
    }
    val header = state.header
    if (shareOpen && header != null) {
        ShareSendHost(ShareLogic.draftOf(series, header, state.chapters.total)) { shareOpen = false }
    }
    if (exportOpen && header != null) {
        val target =
            remember(series, header.title, header.cover, header.medium) {
                ExportTarget(series, header.title, header.cover?.url, header.medium == SourceMedium.Novel)
            }
        ArtifactDialog(target) { exportOpen = false }
    }
}
