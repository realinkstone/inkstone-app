package moe.boundless.desktop.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.EmptyBlock
import moe.boundless.desktop.ui.account.AccountSyncScreen
import moe.boundless.desktop.ui.account.ProfileScreen
import moe.boundless.desktop.ui.backup.BackupScreen
import moe.boundless.desktop.ui.browse.CatalogueGridPage
import moe.boundless.desktop.ui.browse.SourceBrowsePage
import moe.boundless.desktop.ui.comments.CommentsScreen
import moe.boundless.desktop.ui.comments.ThreadCommentsScreen
import moe.boundless.desktop.ui.common.DialogLayer
import moe.boundless.desktop.ui.common.LocalDialogLayer
import moe.boundless.desktop.ui.common.rememberScrollEdges
import moe.boundless.desktop.ui.community.CommunityPages
import moe.boundless.desktop.ui.downloads.DownloadQueueScreen
import moe.boundless.desktop.ui.downloads.DownloadsScreen
import moe.boundless.desktop.ui.errorlog.ErrorLogScreen
import moe.boundless.desktop.ui.libpages.CategoriesScreen
import moe.boundless.desktop.ui.libpages.DuplicatesScreen
import moe.boundless.desktop.ui.libpages.MigrationScreen
import moe.boundless.desktop.ui.libpages.MissingScreen
import moe.boundless.desktop.ui.libpages.UpdatesScreen
import moe.boundless.desktop.ui.local.LocalFilesScreen
import moe.boundless.desktop.ui.moderation.ModerationScreen
import moe.boundless.desktop.ui.more.MorePages
import moe.boundless.desktop.ui.network.NetworkScreen
import moe.boundless.desktop.ui.reader.ReaderHost
import moe.boundless.desktop.ui.reader.ReadingSettingsPage
import moe.boundless.desktop.ui.security.SecurityPage
import moe.boundless.desktop.ui.security.TrackerLibraryScreen
import moe.boundless.desktop.ui.security.TrackingScreen
import moe.boundless.desktop.ui.series.SeriesScreen
import moe.boundless.desktop.ui.servers.ServersScreen
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.desktop.ui.sources.CatalogScreen
import moe.boundless.desktop.ui.sources.SourceSettingsScreen
import moe.boundless.desktop.ui.sources.SourcesScreen
import moe.boundless.desktop.ui.storage.StorageScreen
import moe.boundless.desktop.ui.tabs.StatsScreen
import moe.boundless.desktop.ui.tabs.UpcomingScreen
import moe.boundless.desktop.ui.tabs.UpcomingSettingsScreen
import moe.boundless.desktop.ui.textreplace.TextReplaceScreen
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.desktop.ui.tabs.UpdatesScreen as UpdatesTabScreen

/**
 * A page pushed over the tabs: the toolbar with the back button and the actions, the large title that folds into it as the content
 * scrolls, and the content under them. Every pushed page is drawn inside one so they share the same margins and the same way back.
 *
 * The page puts no blur or fade over its content as a whole, not even behind a dialog, because a page holds controls that stay in
 * place (a search field, a toolbar, the Merge button at its foot) and an effect that records and replays its content would blur them.
 * The soft edge belongs to each scrolling container in the content (`listEdgeFade`, `gridEdgeFade`, `scrollEdgeFade`), so a control
 * kept beside the container is never drawn through it. Behind a dialog the page is only dimmed, by the dialog's own scrim.
 */
@Composable
internal fun PushedPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val navigator = LocalNavigator.current
    val layer = remember { DialogLayer() }
    // Only watches the scrolling under the header, to fold the large title into the toolbar; it draws nothing over the content.
    val edges = rememberScrollEdges()
    CompositionLocalProvider(LocalDialogLayer provides layer) {
        Box(modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PushedHeader(title, subtitle, edges, { if (onBack != null) onBack() else navigator.pop() }, actions)
                Box(Modifier.weight(1f).fillMaxSize().nestedScroll(edges.connection)) { content() }
            }
            // The dialogs of the page are drawn here, over the header too, so the dimming covers the whole page.
            layer.Draw()
        }
    }
}

/** Which pages a [RouteHost] draws: all of them, the ones beside the sidebar, or the reader that fills the window. */
internal enum class HostScope { All, Content, Reader }

/**
 * Where the content area of the shell is in the window, so a page drawn beside the sidebar paints the slice of the window's backdrop
 * that is under it and the blobs of the ambient field do not jump at the edge of the sidebar. A window without a sidebar has none.
 */
@Stable
internal class ContentFrame {
    /** The top left of the content area in the window, in pixels. */
    var origin by mutableStateOf(IntOffset.Zero)

    /** The size of the window, in pixels. */
    var window by mutableStateOf(IntSize.Zero)
}

/**
 * Plays the page change of the stack: reads the new stack while composing so the first frame of a change already shows its first
 * pose, plays it, and gives Escape the way back. One of these runs in a window; a [RouteHost] that is not told otherwise runs it.
 */
@Composable
internal fun PageHostDriver() {
    val navigator = LocalNavigator.current
    val host = LocalPageHost.current
    val reduce = LocalReduceMotion.current
    val top = navigator.top
    val depth = navigator.stack.size
    host.plan(top, depth, reduce)
    LaunchedEffect(top, depth) { host.run() }
    if (top != null) BackHandler { navigator.pop() }
}

/**
 * The pages in front of the tabs, or nothing while a tab shows. Pages slide over each other as on the Mac. With [scope]
 * [HostScope.Content] only the pages that sit beside the sidebar are drawn, with [HostScope.Reader] only the reader that covers the
 * window.
 */
@Composable
internal fun RouteHost(
    modifier: Modifier = Modifier,
    scope: HostScope = HostScope.All,
    frame: ContentFrame? = null,
    drive: Boolean = scope == HostScope.All,
) {
    val navigator = LocalNavigator.current
    val host = LocalPageHost.current
    if (drive) PageHostDriver()
    val layers = pageLayers(navigator.top, host.leaving, host.kind).filter { scope.draws(it.route) }
    Box(modifier.fillMaxSize()) {
        // A page keeps its place by its route, so one that goes from the front to leaving is moved and not built again.
        for (layer in layers) {
            key(layer.route) { PageLayer(layer.route, layer.role, host, frame.takeIf { scope == HostScope.Content }) }
        }
    }
}

private fun HostScope.draws(route: Route): Boolean =
    when (this) {
        HostScope.All -> true
        HostScope.Content -> route !is Route.Reader
        HostScope.Reader -> route is Route.Reader
    }

/** A page of the host and what it does in the change in progress. */
internal data class HostLayer(
    val route: Route,
    val role: PageRole,
)

/** The pages to draw, the one underneath first: while a change plays that is two, and at rest the page in front alone. */
internal fun pageLayers(
    top: Route?,
    leaving: Route?,
    kind: PageKind,
): List<HostLayer> =
    when (kind) {
        PageKind.Rest -> {
            listOfNotNull(top?.let { HostLayer(it, PageRole.Arriving) })
        }

        PageKind.Pop, PageKind.WhooshOut -> {
            listOfNotNull(top?.let { HostLayer(it, PageRole.Uncovered) }, leaving?.let { HostLayer(it, PageRole.Leaving) })
        }

        PageKind.Fade -> {
            listOfNotNull(
                leaving?.takeIf { it != top }?.let { HostLayer(it, PageRole.Leaving) },
                top?.let { HostLayer(it, PageRole.Arriving) },
            )
        }

        PageKind.Push, PageKind.WhooshIn -> {
            listOfNotNull(leaving?.let { HostLayer(it, PageRole.Covered) }, top?.let { HostLayer(it, PageRole.Arriving) })
        }
    }

@Composable
private fun PageLayer(
    route: Route,
    role: PageRole,
    host: PageHost,
    frame: ContentFrame?,
) {
    val background = MaterialTheme.colorScheme.background
    // Beside the sidebar the rush of the reader moves the whole window, so a page there only takes part in the slides and the fade.
    val windowMoves = frame != null
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val pose = if (windowMoves && host.kind.isWhoosh()) PagePose.Rest else host.pose(role)
                translationX = pose.dx * size.width
                scaleX = pose.scale
                scaleY = pose.scale
                alpha = pose.alpha
            }.background(background)
            // A page in front takes every pointer event over its area, so nothing under it, a tab or a page, is reached through it.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        if (frame == null) AmbientBackdrop(Modifier.fillMaxSize()) else WindowBackdropSlice(frame, Modifier.fillMaxSize())
        RoutePage(route)
    }
}

private fun PageKind.isWhoosh(): Boolean = this == PageKind.WhooshIn || this == PageKind.WhooshOut

/** The ambient backdrop of the whole window, shown only where this box is, lined up with the one drawn behind the sidebar. */
@Composable
private fun WindowBackdropSlice(
    frame: ContentFrame,
    modifier: Modifier = Modifier,
) {
    Layout(content = { AmbientBackdrop(Modifier.fillMaxSize()) }, modifier = modifier.clipToBounds()) { measurables, constraints ->
        val size = frame.window
        val placeable = measurables.first().measure(Constraints.fixed(size.width.coerceAtLeast(0), size.height.coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-frame.origin.x, -frame.origin.y) }
    }
}

/**
 * The screen of [route]. A page that is not built yet shows a note, so the way to it never dead ends. The page is keyed by its route,
 * so a title that replaces another title's page starts from a clean page and not from the one before it.
 */
@Composable
internal fun RoutePage(route: Route) {
    key(route) {
        when (route) {
            is Route.SourceBrowse -> SourceBrowsePage(route)

            is Route.CatalogueGrid -> CatalogueGridPage(route)

            is Route.Series -> SeriesScreen(route)

            is Route.Sources -> SourcesScreen(route)

            is Route.RepoCatalog -> CatalogScreen(route)

            is Route.SourceSettings -> SourceSettingsScreen(route)

            Route.Categories -> CategoriesScreen()

            Route.MissingSources -> MissingScreen()

            Route.MergeDuplicates -> DuplicatesScreen()

            Route.LibraryUpdates -> UpdatesScreen()

            is Route.Migration -> MigrationScreen(route)

            Route.Updates -> UpdatesTabScreen(pushed = true)

            Route.Upcoming -> UpcomingScreen(pushed = true)

            Route.UpcomingSettings -> UpcomingSettingsScreen()

            Route.Stats -> StatsScreen(pushed = true)

            Route.Downloads -> DownloadsScreen()

            Route.DownloadQueue -> DownloadQueueScreen()

            Route.LocalFiles -> LocalFilesScreen()

            Route.Servers -> ServersScreen()

            Route.Storage -> StorageScreen()

            Route.Backup -> BackupScreen()

            Route.ErrorLog -> ErrorLogScreen()

            Route.Network -> NetworkScreen()

            in MorePages.routes -> MorePages.Page(route)

            Route.AccountSync -> AccountSyncScreen()

            Route.Profile -> ProfileScreen()

            is Route.Comments -> CommentsScreen(route)

            is Route.ThreadComments -> ThreadCommentsScreen(route)

            Route.Moderation -> ModerationScreen()

            Route.Tracking -> TrackingScreen()

            Route.SourceSafety,
            Route.ParentalControls,
            Route.AppLock,
            Route.SourcePreferences,
            Route.ContentSettings,
            Route.Notifications,
            -> SecurityPage(route)

            is Route.Reader -> ReaderHost(route)

            is Route.TrackerLibrary -> TrackerLibraryScreen(route)

            is Route.ReadingSettings -> ReadingSettingsPage(route)

            Route.TextReplacement -> TextReplaceScreen()

            is CommunityRoute -> CommunityPages.Page(route)

            else -> ComingSoonPage(route)
        }
    }
}

@Composable
private fun ComingSoonPage(route: Route) {
    val title = route.title()
    PushedPage(title) { EmptyBlock(Icons.Outlined.Construction, title, "This page arrives in a later update.") }
}

/** A readable name for a route: its class name split into words. */
internal fun Route.title(): String =
    (this::class.simpleName ?: "Page")
        .replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
