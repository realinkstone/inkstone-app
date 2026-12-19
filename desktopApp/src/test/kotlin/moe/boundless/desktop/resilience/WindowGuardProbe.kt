package moe.boundless.desktop.resilience

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.LogLevel
import moe.boundless.core.diagnostics.JournalErrorLog
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.awt.Component
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess
import kotlin.time.Clock

/**
 * Run in a process of its own by [WindowGuardTest], because a test JVM is headless. It opens a real window wired as Main wires it
 * (the guard as the window's exception handler, and a new window when the guard asks for one), clicks a box whose handler throws,
 * then clicks a box that makes the composition throw, and prints what it saw. Compose Desktop's own answer to either failure is an
 * error dialog and then a close request, which Main turns into the end of the app.
 */
@OptIn(ExperimentalComposeUiApi::class)
object WindowGuardProbe {
    /** The exit code of a machine with no desktop to open a window on. */
    const val NO_DISPLAY = 77

    private const val HALF = 0.5f
    private const val SETTLE_MILLIS = 400L
    private const val REBUILD_MILLIS = 2_500L
    private const val POLL_MILLIS = 100L
    private const val CLICK_MILLIS = 40L
    private const val WAIT_TRIES = 100

    @JvmStatic
    fun main(args: Array<String>) {
        if (GraphicsEnvironment.isHeadless()) exitProcess(NO_DISPLAY)
        val journalFile = Path.of(args[0])
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val journal = JournalErrorLog(FileSystem.SYSTEM, journalFile.toOkioPath(), Clock.System, DefaultDispatcherProvider, scope)
        val notices = CopyOnWriteArrayList<String>()
        val rebuildRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val guard =
            ErrorGuard(
                record = { journal.record(it, LogLevel.Error, "guard") },
                notice = { notices += it },
                rebuildWindow = { rebuildRequests.tryEmit(Unit) },
            )
        val closeRequests = AtomicInteger()
        val clicksHandled = AtomicInteger()
        val showingAfterClick = AtomicBoolean()
        val windowAfterComposition = AtomicBoolean()
        val newWindowTookClick = AtomicBoolean()
        val reached = AtomicBoolean()

        application(exitProcessOnExit = false) {
            var generation by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { rebuildRequests.collect { generation++ } }
            // The drill runs in the application, not in a window: a window whose composition failed in the render pass loses its effects.
            LaunchedEffect(Unit) {
                val first = awaitWindow(except = null)
                click(first.layer, first.layer.width / 4, first.layer.height / 2)
                delay(SETTLE_MILLIS)
                showingAfterClick.set(first.window.isShowing)
                click(first.layer, first.layer.width * 3 / 4, first.layer.height / 2)
                delay(REBUILD_MILLIS)
                val second = awaitWindow(except = first.window)
                windowAfterComposition.set(second.window.isShowing && generation == 1)
                click(second.layer, second.layer.width / 4, second.layer.height / 2)
                delay(SETTLE_MILLIS)
                newWindowTookClick.set(clicksHandled.get() == 2)
                reached.set(true)
                exitApplication()
            }
            key(generation) {
                CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides GuardedWindowErrors(guard)) {
                    Window(
                        onCloseRequest = {
                            closeRequests.incrementAndGet()
                            exitApplication()
                        },
                        state = rememberWindowState(size = DpSize(480.dp, 320.dp)),
                        focusable = false,
                    ) {
                        var broken by remember { mutableStateOf(false) }
                        if (broken) error("composition failed")
                        Row(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.fillMaxHeight().fillMaxWidth(HALF).clickable {
                                    clicksHandled.incrementAndGet()
                                    error("click handler failed")
                                },
                            )
                            Box(Modifier.fillMaxSize().clickable { broken = true })
                        }
                    }
                }
            }
        }

        val written = awaitJournal(journalFile)
        println("REACHED=${reached.get()}")
        println("SHOWING_AFTER_CLICK=${showingAfterClick.get()}")
        println("WINDOW_AFTER_COMPOSITION=${windowAfterComposition.get()}")
        println("NEW_WINDOW_TOOK_CLICK=${newWindowTookClick.get()}")
        println("CLOSE_REQUESTS=${closeRequests.get()}")
        println("NOTICED=${ErrorGuard.NOTICE in notices}")
        println("JOURNAL_CLICK=${"click handler failed" in written}")
        println("JOURNAL_COMPOSITION=${"composition failed" in written}")
        exitProcess(0)
    }

    private class Shown(
        val window: ComposeWindow,
        val layer: Component,
    )

    private suspend fun awaitWindow(except: ComposeWindow?): Shown {
        repeat(WAIT_TRIES) {
            for (window in java.awt.Window
                .getWindows()
                .filterIsInstance<ComposeWindow>()) {
                if (window === except || !window.isShowing) continue
                findLayer(window)?.takeIf { it.isShowing && it.width > 0 && it.height > 0 }?.let {
                    delay(SETTLE_MILLIS)
                    return Shown(window, it)
                }
            }
            delay(POLL_MILLIS)
        }
        error("no window showed its drawing surface")
    }

    // Skiko's layer is an anonymous subclass of its own class.
    private fun findLayer(parent: Component): Component? {
        if (parent.javaClass.name.startsWith("org.jetbrains.skiko.SkiaLayer")) return parent
        return (parent as? Container)?.components?.firstNotNullOfOrNull { findLayer(it) }
    }

    private fun click(
        target: Component,
        x: Int,
        y: Int,
    ) {
        val now = System.currentTimeMillis()
        val button = MouseEvent.BUTTON1
        target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_MOVED, now, 0, x, y, 0, false))
        target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_PRESSED, now, InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, button))
        target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_RELEASED, now + CLICK_MILLIS, 0, x, y, 1, false, button))
        target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_CLICKED, now + CLICK_MILLIS, 0, x, y, 1, false, button))
    }

    /** The journal writes on a thread of its own, so the file is read until both entries are in it. */
    private fun awaitJournal(file: Path): String {
        var text = ""
        repeat(WAIT_TRIES) {
            text = runCatching { Files.readString(file) }.getOrDefault("")
            if ("click handler failed" in text && "composition failed" in text) return text
            Thread.sleep(POLL_MILLIS)
        }
        return text
    }
}
