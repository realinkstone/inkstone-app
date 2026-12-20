package moe.boundless.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import moe.boundless.core.preferences.AppLanguagePreferences
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.platform.OpenedFiles
import moe.boundless.desktop.platform.WindowCommands
import moe.boundless.desktop.resilience.Resilience
import moe.boundless.desktop.ui.common.BlurSettingStore
import moe.boundless.desktop.ui.common.EdgeBlurPolicy
import moe.boundless.desktop.ui.common.LocalEdgeBlur
import moe.boundless.desktop.ui.inkstone.InkstoneDesktop
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.LocalPageHost
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.PageHost
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.onboarding.OnboardingHost
import moe.boundless.desktop.ui.security.LockCover
import moe.boundless.desktop.ui.security.LockGuarded
import moe.boundless.desktop.ui.shell.DesktopShell
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.desktop.ui.shell.LocalSidebarStore
import moe.boundless.desktop.ui.shell.OpenedFilesEffect
import moe.boundless.desktop.ui.shell.SidebarStore
import moe.boundless.desktop.ui.shell.TitleBarColors
import moe.boundless.desktop.ui.shell.WheelScrollLayer
import moe.boundless.desktop.ui.shell.rememberSystemMotionReduced
import moe.boundless.desktop.update.DesktopAppUpdates
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.ProvideAppLanguage
import org.koin.core.Koin

/** The window's keys: the shortcuts go to the page that is showing, Escape to the newest thing that can be backed out of. */
internal class WindowKeys(
    val bus: ShortcutBus = ShortcutBus(),
    val back: BackStack = BackStack(),
) {
    /** True while App Lock covers the window: no shortcut and no back key reaches the page under the lock screen. */
    @Volatile
    var locked: Boolean = false

    /** True while the reader fills the window: it keeps Control B for its bookmark, so the sidebar shortcut stands aside. */
    @Volatile
    var readerInFront: Boolean = false

    /** True while the window is covered because nobody touched it for the Lock After time. */
    var idleHidden: Boolean by mutableStateOf(false)

    /** True between the first touch after an idle cover and the moment the gate has answered. */
    var relockPending: Boolean by mutableStateOf(false)

    /** Handles [event] and says whether it was used, so a key nobody wanted still reaches the field that has the focus. */
    fun onKey(event: KeyEvent): Boolean = if (locked) false else handleKey(event)

    private fun handleKey(event: KeyEvent): Boolean =
        when (val shortcut = shortcutOf(event)) {
            null -> false
            Shortcut.Back -> back.back()
            Shortcut.ToggleSidebar -> !readerInFront && bus.emit(shortcut).let { true }
            else -> bus.emit(shortcut).let { true }
        }

    /** The back and forward buttons of the mouse, as a browser has them. True when the press was used. */
    fun onMouse(
        back: Boolean,
        forward: Boolean,
    ): Boolean =
        when {
            locked -> false
            back -> this.back.back()
            forward -> bus.emit(Shortcut.Forward).let { true }
            else -> false
        }
}

/** What the window needs from the app: the object graph, the folders, the picture loader and the keys. */
internal class DesktopEnvironment(
    val koin: Koin,
    val paths: DesktopPaths,
    val images: DesktopImageLoader,
    val keys: WindowKeys = WindowKeys(),
    val files: OpenedFiles = OpenedFiles(),
    val commands: WindowCommands = WindowCommands(),
)

/** The content of the window: the theme from the look service, the services the screens read, and the shell. */
@Composable
internal fun DesktopRoot(environment: DesktopEnvironment) {
    val holders = remember { ScreenHolders() }
    DisposableEffect(holders) { onDispose { holders.close() } }
    val look by environment.koin
        .get<LookService>()
        .look
        .collectAsState()
    val languages = remember { environment.koin.getOrNull<AppLanguagePreferences>()?.language ?: flowOf(null) }
    val language by languages.collectAsState(remember(languages) { runBlocking { languages.first() } })
    val notices = remember { Notices() }
    val navigator = remember { Navigator() }
    val pageHost = remember { PageHost() }
    LaunchedEffect(navigator, environment.keys) {
        snapshotFlow { navigator.top is Route.Reader }.collect { environment.keys.readerInFront = it }
    }
    val sidebarStore = remember { SidebarStore.File(environment.paths.dataDirectory.resolve("sidebar.properties")) }
    val edgeBlur =
        remember {
            EdgeBlurPolicy.forThisRun(
                BlurSettingStore(environment.paths.dataDirectory.resolve("blur.properties")),
                compatibility = Resilience.current?.decision?.compatibility == true,
            )
        }
    val systemReduced = rememberSystemMotionReduced()
    val reduceMotion = look.effectsReduced || systemReduced
    var confirm by remember { mutableStateOf<ConfirmRequest?>(null) }
    val ask: (String, String, String, () -> Unit) -> Unit =
        remember {
            { title, body, label, onConfirm ->
                confirm =
                    ConfirmRequest(title, body, label, onConfirm)
            }
        }

    val osTextScale = rememberOsTextScale()
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(baseDensity.density, baseDensity.fontScale * osTextScale),
        LocalKoin provides environment.koin,
        LocalKoinOrNull provides environment.koin,
        LocalHolders provides holders,
        LocalDesktopPaths provides environment.paths,
        LocalImageLoader provides environment.images,
        LocalShortcuts provides environment.keys.bus,
        LocalBackStack provides environment.keys.back,
        LocalNavigator provides navigator,
        LocalNotices provides notices::show,
        LocalConfirm provides ask,
        LocalOpenedFiles provides environment.files,
        LocalWindowCommands provides environment.commands,
        LocalReduceMotion provides reduceMotion,
        LocalTooltips provides (LocalWindowFrame.current.parent != null),
        LocalPageHost provides pageHost,
        LocalSidebarStore provides sidebarStore,
        LocalEdgeBlur provides edgeBlur,
    ) {
        DisposableEffect(notices) {
            Resilience.notices.attach(notices::show)
            onDispose { Resilience.notices.detach() }
        }
        LaunchedEffect(navigator) { environment.commands.recoverRequests.collect { navigator.clear() } }
        ProvideAppLanguage(language) {
            BoundlessTheme(look) {
                val panel = MaterialTheme.panel
                TitleBarColors(panel.background, panel.border, panel.text)
                BackdropBehind {
                    WheelLayerFor(navigator) {
                        Box(Modifier.fillMaxSize().mouseHistory(environment.keys)) {
                            AmbientBackdrop(Modifier.fillMaxSize())
                            LockGuarded(environment.keys) {
                                // Inkstone's own screens; the Boundless desktop shell is no longer shown.
                                FullscreenKeys()
                                // Inkstone's own updates start before its screens read them; a second call does nothing.
                                remember(environment) {
                                    DesktopAppUpdates.start(environment.koin, environment.paths, environment.commands)
                                }
                                InkstoneDesktop(environment.koin, environment.paths)
                                OpenedFilesEffect()
                            }
                            NoticeHost(notices, Modifier.align(Alignment.BottomCenter))
                            confirm?.let { ConfirmOverlay(it, onDismiss = { confirm = null }) }
                            LockCover(environment.keys)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The smooth wheel for every page, except the reader: it turns its pages and zooms by the wheel itself, so it gets the events as they
 * come. Reading the page in front here keeps that choice to this small scope.
 */
@Composable
private fun WheelLayerFor(
    navigator: Navigator,
    content: @Composable () -> Unit,
) {
    WheelScrollLayer(glide = navigator.top !is Route.Reader, content = content)
}

/** The back and forward buttons of the mouse go back and forward in the pages, as in a browser. The press is taken before any page sees it. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.mouseHistory(keys: WindowKeys): Modifier =
    onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { event ->
        val buttons = event.buttons
        if (keys.onMouse(buttons.isBackPressed, buttons.isForwardPressed)) event.changes.forEach { it.consume() }
    }
