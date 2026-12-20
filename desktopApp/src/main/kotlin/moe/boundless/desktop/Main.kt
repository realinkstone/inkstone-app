package moe.boundless.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import moe.boundless.core.common.LogLevel
import moe.boundless.core.database.DatabaseHealth
import moe.boundless.core.diagnostics.JournalErrorLog
import moe.boundless.core.diagnostics.installCrashHook
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.sources.install.LaunchUpdateSweep
import moe.boundless.data.sources.webview.challenge.KeepSitesVerified
import moe.boundless.desktop.app.AccountStartup
import moe.boundless.desktop.app.DataServices
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.app.DesktopUpdateScheduling
import moe.boundless.desktop.app.LookEnvironmentFeeder
import moe.boundless.desktop.app.Smoke
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.AppleDataMigration
import moe.boundless.desktop.platform.ComposeWindowFrame
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.DownloadPresence
import moe.boundless.desktop.platform.FullscreenFlag
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.platform.InstanceRole
import moe.boundless.desktop.platform.LaunchArguments
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.platform.MacDockIcon
import moe.boundless.desktop.platform.MacOpenEvents
import moe.boundless.desktop.platform.ProtocolRegistration
import moe.boundless.desktop.platform.SavedWindow
import moe.boundless.desktop.platform.SingleInstance
import moe.boundless.desktop.platform.StartWithWindows
import moe.boundless.desktop.platform.TaskbarProgress
import moe.boundless.desktop.platform.WindowFocus
import moe.boundless.desktop.platform.WindowMemory
import moe.boundless.desktop.platform.WindowsChrome
import moe.boundless.desktop.platform.discord.DiscordExit
import moe.boundless.desktop.platform.discord.DiscordPlatformBridge
import moe.boundless.desktop.platform.systemThemeOfHost
import moe.boundless.desktop.resilience.ErrorGuard
import moe.boundless.desktop.resilience.GuardedWindowErrors
import moe.boundless.desktop.resilience.RenderSetting
import moe.boundless.desktop.resilience.Resilience
import moe.boundless.desktop.resilience.StartupGate
import moe.boundless.desktop.resilience.installUncaughtHandler
import moe.boundless.desktop.ui.DesktopEnvironment
import moe.boundless.desktop.ui.DesktopRoot
import moe.boundless.desktop.ui.community.FriendsLinks
import moe.boundless.desktop.ui.community.GuildLinks
import moe.boundless.desktop.ui.shell.AppTray
import moe.boundless.feature.settings.appearance.LookEnvironmentHub
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.settings.updates.UpdateCenter
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.tracking.TrackingStarter
import java.awt.Dimension
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.system.exitProcess

private val MIN_WINDOW = Dimension(720, 520)
private val START_SIZE = DpSize(1180.dp, 780.dp)

/** The exit code of a start that stopped at the gate, which showed its dialog first. */
private const val STARTUP_FAILED = 2

/**
 * Starts Boundless on the desktop. One process per user: a second launch hands its arguments (a `boundless://` link) to the first
 * and exits. The first starts the object graph over the data folder, tells the look service what the system says, and opens the
 * window.
 */
@OptIn(FlowPreview::class, ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    val paths = DesktopPaths.current()
    Files.createDirectories(paths.dataDirectory)
    if ("--smoke" in args) exitProcess(runSmoke(paths))
    val minimized = LaunchArguments.MINIMIZED in args
    val role = SingleInstance.claim(paths.instanceLockFile, paths.instancePortFile, LaunchArguments.forwardable(args.toList()))
    if (role !is InstanceRole.Primary) exitProcess(0)
    // Before any window or Skiko class exists: the last run is read, the rendering is decided and the diagnostics are written.
    val session = Resilience.begin(args.toList(), paths)
    StartupGate.probe()?.let { failure ->
        StartupGate.show(failure)
        role.close()
        exitProcess(STARTUP_FAILED)
    }

    // A Mac's first run copies the SwiftUI app's data (never changing it), before anything opens the database.
    MacOpenEvents.install()
    AppleDataMigration.runOnMac(HostOs.current, System.getenv(), Paths.get(System.getProperty("user.home")), paths) {
        System.err.println(it)
    }
    val koin = startDesktopGraph(paths, desktopReportHeader())
    // A library a newer Boundless wrote is left alone: the start ends here with what to do, before anything reads the database.
    StartupGate.newerLibrary(koin.get<DatabaseHealth>().state)?.let { failure ->
        StartupGate.show(failure)
        role.close()
        exitProcess(STARTUP_FAILED)
    }
    val lookService = koin.get<LookService>()
    installCrashHook(koin.get<JournalErrorLog>())
    // The last steps before a crash are kept on disk, and a run that ended with no goodbye is reported at the next start.
    moe.boundless.core.common.Breadcrumbs
        .install(koin.get<moe.boundless.core.diagnostics.FileBreadcrumbs>())
    val crashWatch = koin.get<moe.boundless.core.diagnostics.CrashWatch>()
    crashWatch.report(crashWatch.begin(), null)
    Runtime.getRuntime().addShutdownHook(Thread { crashWatch.exit() })
    koin.get<TrackingStarter>().start()
    val services = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lookService.start(LookPlatform.Windows)
    DataServices(koin, paths, services).start()
    LookEnvironmentFeeder(koin.get<LookEnvironmentHub>(), systemThemeOfHost()).start(services)
    DesktopUpdateScheduling.start(services, koin.get(), koin.get(), koin.get(), koin.get())
    // Keep Sites Verified, and the source update check a while after the window is up, as on the phones.
    koin.get<KeepSitesVerified>().start()
    services.launch {
        delay(DesktopUpdateScheduling.LAUNCH_DELAY)
        runCatching { koin.get<LaunchUpdateSweep>().runIfEnabled() }
            .onFailure { System.err.println("The update check at launch failed: ${it.message}") }
    }
    // Inkstone keeps everything on this computer: no account, sync or presence service is started.
    ProtocolRegistration().ensure(ProtocolRegistration.currentLauncher())
    runCatching { StartWithWindows.current().repointStale() }
    val images =
        DesktopImageLoader(
            koin.get<ImageRequestResolver>(),
            koin.get<ImageDescrambleGateway>(),
            paths.cacheDirectory.resolve("images"),
        )
    val environment = DesktopEnvironment(koin, paths, images)
    val journal = koin.get<JournalErrorLog>()
    val guard =
        ErrorGuard(
            record = { journal.record(it, LogLevel.Error, "guard") },
            notice = Resilience.notices::post,
            leaveScreen = environment.commands::recoverScreen,
            graphicsFailed = { session.settings.write(RenderSetting(session.settings.read().preference, afterCrash = true)) },
            // The notice host of the old window goes away with it, so notices wait for the new one.
            rebuildWindow = {
                Resilience.notices.detach()
                environment.commands.rebuildWindow()
            },
        )
    installUncaughtHandler(guard, journal::recordCrash)
    val links = koin.get<AppLinkRequests>()
    val updates = koin.get<UpdateCenter>()
    val downloads =
        koin
            .get<DownloadStore>()
            .observeQueue()
            .map(DownloadPresence::of)
            .distinctUntilChanged()
    // The silent check for a newer release, so About already knows when it opens. A failure is a quiet no.
    services.launch { runCatching { updates.checkAtLaunch(DesktopBuild.VERSION) } }

    val windowFile = paths.dataDirectory.resolve("window.properties")
    val saved = WindowMemory.load(windowFile)

    application {
        val windowIcon = remember { loadWindowIcon() ?: fallbackIcon() }
        val windowState =
            rememberWindowState(
                size = saved?.let { DpSize(it.width.dp, it.height.dp) } ?: START_SIZE,
                position = saved?.place() ?: WindowPosition.PlatformDefault,
                placement = if (saved?.maximized == true) WindowPlacement.Maximized else WindowPlacement.Floating,
            )
        // The size and place of the normal window, kept while it is maximized so the next run restores both.
        val normal = remember { NormalBounds(saved) }
        val fullscreen = remember { FullscreenFlag() }
        val persist: () -> Unit = {
            normal.update(windowState, fullscreen.on)
            WindowMemory.save(windowFile, normal.saved(windowState.placement == WindowPlacement.Maximized))
        }
        LaunchedEffect(windowState) {
            snapshotFlow { Triple(windowState.size, windowState.position, windowState.placement) }
                .debounce(WINDOW_SAVE_DELAY_MILLIS)
                .collect { persist() }
        }
        // A minimized window is not looked at, so background passes (renewing security checks) wait for it to come back.
        LaunchedEffect(windowState) {
            val front = koin.get<moe.boundless.core.common.AppForeground>()
            snapshotFlow { !windowState.isMinimized }.collect { front.set(it) }
        }
        val quit: () -> Unit = {
            persist()
            exitApplication()
        }
        val downloading by downloads.collectAsState(DownloadPresence())
        // While chapters download, closing the window keeps the app in the tray, and the end of the downloads ends the app.
        var visible by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { environment.commands.quitRequests.collect { quit() } }
        LaunchedEffect(downloading.pending, visible) { if (!visible && !downloading.pending) quit() }
        if (downloading.pending || !visible) {
            AppTray(downloading, windowIcon, environment.commands) { updates.check(DesktopBuild.VERSION) }
        }
        // A window whose redraw loop died is made again: a new key is a new window, a new composition and a new redraw loop.
        var generation by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { environment.commands.rebuildRequests.collect { generation++ } }
        // An exception in a click handler or a composition is logged and shown as a notice; Compose would end the window by default.
        key(generation) {
            CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides GuardedWindowErrors(guard)) {
                Window(
                    visible = visible,
                    onCloseRequest = { if (downloading.pending) visible = false else quit() },
                    state = windowState,
                    title = WINDOW_TITLE,
                    // The Mac draws the bundle's icon in the system shape; a window icon would replace it in the Dock.
                    icon = windowIcon.takeIf { HostOs.current != HostOs.MacOs },
                    onPreviewKeyEvent = environment.keys::onKey,
                ) {
                    window.minimumSize = MIN_WINDOW
                    // A run from Gradle has no bundle, so the Dock would show Java's icon; the app's own picture is given instead.
                    if (HostOs.current == HostOs.MacOs && System.getProperty("compose.application.resources.dir") == null) {
                        LaunchedEffect(Unit) { MacDockIcon.set() }
                    }
                    val scale = LocalDensity.current.density
                    LaunchedEffect(window, scale) {
                        session.diagnostics.update { it.copy(renderInUse = window.renderApi.name, scale = scale) }
                        window.onRenderApiChanged {
                            session.diagnostics.update { it.copy(renderInUse = "${window.renderApi.name} (changed after a fallback)") }
                        }
                    }
                    val dark =
                        lookService.look
                            .collectAsState()
                            .value.dark
                    LaunchedEffect(dark) {
                        WindowsChrome.setDarkTitleBar(window, dark)
                        // Where the window has grown and the new pixels are not painted yet, the app's own colour shows and not black or white.
                        WindowsChrome.paintBehind(window, if (dark) BACKDROP_DARK else BACKDROP_LIGHT)
                    }
                    val bringForward: () -> Unit = {
                        visible = true
                        windowState.isMinimized = false
                        window.toFront()
                        WindowFocus.focusPages(window)
                    }
                    // A link or a file opened while the app runs arrives from the second process: queue it for the shell and bring the
                    // window forward, out of the taskbar or the tray first.
                    LaunchedEffect(role) {
                        merge(role.forwarded, MacOpenEvents.events).collect { text ->
                            val file = LaunchArguments.fileOf(text)
                            if (file != null) {
                                environment.files.offer(file)
                            } else if (!GuildLinks.offer(text) && !FriendsLinks.offer(text)) {
                                links.offer(text)
                            }
                            bringForward()
                        }
                    }
                    LaunchedEffect(Unit) { environment.commands.showRequests.collect { bringForward() } }
                    // The Run key starts the app minimized, so signing in to Windows does not throw a window over the desktop.
                    LaunchedEffect(Unit) { if (minimized) windowState.isMinimized = true }
                    LaunchedEffect(downloading) { TaskbarProgress.show(window, downloading) }
                    // The keys of the shortcuts need the pages to hold the focus: a window that opened maximized does not give it to them.
                    DisposableEffect(window) {
                        val stop = WindowFocus.keepKeysInPages(window)
                        onDispose { stop() }
                    }
                    // The flag of the full screen lives above the key of the window: a window that is made again while the screen is taken
                    // takes it again, and the exact bounds the first window had are still known to give back.
                    val frame = remember(window, windowState) { ComposeWindowFrame(window, windowState, fullscreen, WINDOW_TITLE) }
                    LaunchedEffect(frame) { frame.resume() }
                    CompositionLocalProvider(LocalWindowFrame provides frame) { DesktopRoot(environment) }
                }
            }
        }
    }
    // The card leaves the profile however the window ended, within a moment so quitting is not slowed.
    DiscordExit.clear(koin)
    // Nothing may keep the process alive once the window is gone, whatever the closing of a part throws: the exit is also what
    // removes the crash marker, so a run that ends here is not taken for a crash.
    try {
        // The reader that was open when the window closed is still writing its position: give it a moment before the parts stop.
        kotlinx.coroutines.runBlocking {
            moe.boundless.feature.reader.ReaderFlushes
                .settle()
        }
        images.close()
        services.cancel()
        role.close()
        koin.close()
    } finally {
        exitProcess(0)
    }
}

// The tray needs an icon, and a build that lost icon.png would lose the tray with it: a bone I on the ink plate stands in.
private fun fallbackIcon(): BitmapPainter {
    val size = 64
    val image = java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = java.awt.Color(0x0B, 0x0B, 0x0C)
    g.fillRoundRect(0, 0, size, size, 14, 14)
    g.color = java.awt.Color(0xEC, 0xE7, 0xDB)
    g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 44)
    val metrics = g.fontMetrics
    g.drawString("I", (size - metrics.stringWidth("I")) / 2, (size + metrics.ascent - metrics.descent) / 2)
    g.dispose()
    return BitmapPainter(image.toComposeImageBitmap())
}

// Windows and Linux draw the taskbar icon edge to edge, so they get the plate without the Mac's margin.
private fun loadWindowIcon(): BitmapPainter? {
    val name = if (HostOs.current == HostOs.MacOs) "icon.png" else "icon-windows.png"
    val loader = Thread.currentThread().contextClassLoader ?: return null
    return (loader.getResourceAsStream(name) ?: loader.getResourceAsStream("icon.png"))
        ?.use { ImageIO.read(it) }
        ?.let { BitmapPainter(it.toComposeImageBitmap()) }
}

/** `--smoke`: the checks of [Smoke] with no window. The report is printed and kept in the data folder. */
private fun runSmoke(paths: DesktopPaths): Int {
    val report = StringBuilder()
    val passed = Smoke.run(report)
    print(report)
    runCatching { Files.writeString(paths.dataDirectory.resolve("smoke.txt"), report.toString()) }
    return if (passed) 0 else 1
}

private const val WINDOW_SAVE_DELAY_MILLIS = 400L
private val WINDOW_TITLE = "Inkstone"
private val BACKDROP_DARK = java.awt.Color(0x0B0B0C)
private val BACKDROP_LIGHT = java.awt.Color(0xF4F1EA)

private fun SavedWindow.place(): WindowPosition? = if (x != null && y != null) WindowPosition(x.dp, y.dp) else null

/** The size and place of the window while it is in its normal state, so a maximized window still remembers what it was before. */
private class NormalBounds(
    saved: SavedWindow?,
) {
    private var width = saved?.width ?: START_SIZE.width.value
    private var height = saved?.height ?: START_SIZE.height.value
    private var x = saved?.x
    private var y = saved?.y

    fun update(
        state: WindowState,
        fullscreen: Boolean,
    ) {
        if (fullscreen || state.placement != WindowPlacement.Floating || state.isMinimized) return
        width = state.size.width.value
        height = state.size.height.value
        if (state.position.isSpecified) {
            x = state.position.x.value
            y = state.position.y.value
        }
    }

    fun saved(maximized: Boolean) = SavedWindow(width, height, x, y, maximized)
}
