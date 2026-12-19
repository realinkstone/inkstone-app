package moe.boundless.desktop.resilience

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import java.awt.Window

/** What the guard did with one exception. */
internal enum class GuardOutcome {
    /** Written to the journal, with a notice the first time. */
    Reported,

    /** The same failure again within a few seconds: counted, not written, no notice. */
    Repeat,

    /** The same failure kept coming: the screen was asked to leave, so it stops failing. */
    Tripped,
}

/**
 * Where an exception nobody caught ends up instead of ending the app: the click handler that threw, the composition that failed,
 * a thread of the pool. Compose Desktop closes the window on such an exception by default, which is what made one bad click end the
 * whole reader. The guard writes it to the journal and shows one quiet notice; the same failure in a quick run is written three
 * times and then only counted, and a failure that will not stop after [TRIP_AFTER] times in [WINDOW_MILLIS] calls [leaveScreen], so
 * a screen that fails while it draws cannot spin the window. It never throws.
 */
internal class ErrorGuard(
    private val record: (String) -> Unit,
    private val notice: (String) -> Unit,
    private val leaveScreen: () -> Unit = {},
    private val graphicsFailed: () -> Unit = {},
    private val rebuildWindow: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Burst(
        var since: Long,
        var count: Int = 0,
    )

    private val bursts = HashMap<String, Burst>()
    private var graphicsHandled = false
    private val rebuilds = ArrayDeque<Long>()

    fun report(
        where: String,
        error: Throwable,
    ): GuardOutcome = runCatching { handle(where, error) }.getOrDefault(GuardOutcome.Repeat)

    @Synchronized
    private fun handle(
        where: String,
        error: Throwable,
    ): GuardOutcome {
        val now = clock()
        if (bursts.size > MAX_SIGNATURES) bursts.clear()
        val key = signatureOf(error)
        val burst = bursts[key]?.takeIf { now - it.since <= WINDOW_MILLIS } ?: Burst(now).also { bursts[key] = it }
        burst.count++
        val frozen = isRenderPassFailure(error)
        val outcome =
            when {
                burst.count == TRIP_AFTER -> GuardOutcome.Tripped
                burst.count > QUIET_AFTER -> GuardOutcome.Repeat
                else -> GuardOutcome.Reported
            }
        if (burst.count <= QUIET_AFTER) {
            safely { record("Caught in $where\n${error.stackTraceToString()}") }
            if (burst.count == 1 && !frozen) safely { notice(NOTICE) }
        } else if (burst.count == QUIET_AFTER + 1) {
            safely { record("The same failure keeps repeating ($key). Its repeats are not written for ${WINDOW_MILLIS / MILLIS} seconds.") }
        }
        if (outcome == GuardOutcome.Tripped) {
            burst.count = 0
            burst.since = now
            safely { notice(TRIPPED_NOTICE) }
            safely { leaveScreen() }
        }
        if (frozen) rebuildAfterFailure(now)
        if (!graphicsHandled && isGraphicsFailure(error)) {
            graphicsHandled = true
            safely { graphicsFailed() }
            safely { notice(GRAPHICS_NOTICE) }
        }
        return outcome
    }

    // A failure inside the render pass ends the redraw loop of that window: the window stays but never draws again. A new window
    // draws again, but one that fails as it opens must not be rebuilt for ever, so only [MAX_REBUILDS] per [REBUILD_WINDOW_MILLIS].
    private fun rebuildAfterFailure(now: Long) {
        while (rebuilds.isNotEmpty() && now - rebuilds.first() > REBUILD_WINDOW_MILLIS) rebuilds.removeFirst()
        if (rebuilds.size < MAX_REBUILDS) {
            rebuilds.addLast(now)
            safely { rebuildWindow() }
            safely { notice(REBUILT_NOTICE) }
        } else {
            safely { notice(FROZEN_NOTICE) }
        }
    }

    private inline fun safely(action: () -> Unit) {
        runCatching(action)
    }

    companion object {
        const val QUIET_AFTER = 3
        const val TRIP_AFTER = 8
        const val WINDOW_MILLIS = 10_000L
        private const val MAX_SIGNATURES = 64
        private const val MILLIS = 1_000L

        const val NOTICE = "Something went wrong and was recovered. The details are in the Error Log."
        const val TRIPPED_NOTICE = "This page kept failing, so Inkstone went back to the library."
        const val GRAPHICS_NOTICE = "Drawing failed. Inkstone will use compatibility mode the next time it starts."
        const val REBUILT_NOTICE = "Inkstone recovered the window after an error. The details are in the Error Log."
        const val FROZEN_NOTICE = "The window stopped drawing. Please close Inkstone and open it again."
        const val MAX_REBUILDS = 2
        const val REBUILD_WINDOW_MILLIS = 60_000L

        /** The exception class and the first frame it was thrown from, so one bug is one signature however often it fires. */
        fun signatureOf(error: Throwable): String {
            val root = generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }.take(CAUSE_DEPTH).last()
            val frame = root.stackTrace.firstOrNull()
            return "${root.javaClass.name}@${frame?.className}.${frame?.methodName}:${frame?.lineNumber}"
        }

        /** Whether [error] comes from the drawing layer: Skiko's own failures, or a driver that refused a call. */
        fun isGraphicsFailure(error: Throwable): Boolean =
            generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }
                .take(CAUSE_DEPTH)
                .any { it.javaClass.name == "org.jetbrains.skiko.RenderException" }

        /** Whether [error] was thrown inside the render pass, which ends that window's redraw loop for good. */
        fun isRenderPassFailure(error: Throwable): Boolean =
            generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }
                .take(CAUSE_DEPTH)
                .any { cause -> cause.stackTrace.any { it.className.startsWith("org.jetbrains.skiko.redrawer.") } }

        private const val CAUSE_DEPTH = 12
    }
}

/** Hands the exceptions Compose catches in a window to the [guard], so the window stays open. */
@OptIn(ExperimentalComposeUiApi::class)
internal class GuardedWindowErrors(
    private val guard: ErrorGuard,
) : WindowExceptionHandlerFactory {
    /** The one handler every window of the app shares. */
    fun handler(): WindowExceptionHandler = WindowExceptionHandler { error -> guard.report("the window", error) }

    override fun exceptionHandler(window: Window): WindowExceptionHandler = handler()
}

/**
 * Notices raised before the window shows them, or from a thread that has no window. The window attaches its notice host when it
 * exists and the waiting ones are shown then; with no host a notice waits, at most [LIMIT] of them.
 */
internal class NoticeRelay {
    private val waiting = ArrayDeque<String>()
    private var target: ((String) -> Unit)? = null

    @Synchronized
    fun post(text: String) {
        val host = target
        if (host != null) {
            host(text)
        } else {
            if (waiting.size >= LIMIT) waiting.removeFirst()
            waiting.addLast(text)
        }
    }

    @Synchronized
    fun attach(host: (String) -> Unit) {
        target = host
        while (waiting.isNotEmpty()) host(waiting.removeFirst())
    }

    @Synchronized
    fun detach() {
        target = null
    }

    private companion object {
        const val LIMIT = 3
    }
}

/**
 * Makes the [guard] the last word on an exception that ends a thread. A thread named `main` is the one whose end ends the process, so
 * its last words go to [lastWords] at once; every other thread, the event queue included, reports to the guard and carries on.
 */
internal fun installUncaughtHandler(
    guard: ErrorGuard,
    lastWords: (String) -> Unit,
) {
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        if (thread.name == "main") {
            runCatching { lastWords("Uncaught exception in main\n${error.stackTraceToString()}") }
        } else {
            guard.report("thread ${thread.name}", error)
        }
    }
}
