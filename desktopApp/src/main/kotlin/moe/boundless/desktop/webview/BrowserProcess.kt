package moe.boundless.desktop.webview

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * One running Edge or Chrome that the host drives: the process, the DevTools socket to it and the profile folder it keeps its data
 * in. [deleteProfile] is set for the throwaway profile of a window the reader looks at, which goes with the window.
 */
internal class BrowserProcess private constructor(
    private val process: Process,
    val connection: CdpConnection,
    private val profile: Path,
    private val deleteProfile: Boolean,
) {
    private val exitHandlers = CopyOnWriteArrayList<() -> Unit>()

    init {
        connection.closed.thenRun { exitHandlers.forEach { runCatching(it) } }
    }

    val pid: Long get() = process.pid()

    /** Calls [handler] when the browser exits or its socket breaks. Returns the call that stops listening. */
    fun onExit(handler: () -> Unit): () -> Unit {
        exitHandlers += handler
        if (connection.closed.isDone) runCatching(handler)
        return { exitHandlers -= handler }
    }

    /** False once the browser exited or its socket broke. */
    val alive: Boolean get() = process.isAlive && !connection.closed.isDone

    /**
     * Closes the browser: first politely, so it writes what it holds (the cookies of a persistent profile are written lazily), then by
     * force after [GRACE_MILLIS]. Every process it started goes too, and a throwaway profile is deleted.
     */
    fun stop() {
        if (process.isAlive) {
            runCatching { connection.call("Browser.close").get(CLOSE_MILLIS, TimeUnit.MILLISECONDS) }
            if (!process.waitFor(GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
                process.toHandle().descendants().forEach { runCatching { it.destroyForcibly() } }
                process.destroyForcibly()
                process.waitFor(GRACE_MILLIS, TimeUnit.MILLISECONDS)
            }
        }
        connection.close()
        if (deleteProfile) deleteTree(profile)
        StaleBrowsers.forget(profile)
    }

    companion object {
        private const val START_MILLIS = 30_000L
        private const val POLL_MILLIS = 100L
        private const val CLOSE_MILLIS = 1_500L
        private const val DISCOVER_MILLIS = 10_000L
        private const val GRACE_MILLIS = 2_500L
        private const val PORT_FILE = "DevToolsActivePort"

        /** The flags every browser the host starts has: the profile, a DevTools port on the loopback only, and a quiet start. */
        private fun common(profile: Path): List<String> =
            listOf(
                "--user-data-dir=$profile",
                "--remote-debugging-port=0",
                "--remote-debugging-address=127.0.0.1",
                "--no-first-run",
                "--no-default-browser-check",
                "--disable-extensions",
                "--disable-sync",
                "--disable-background-networking",
                "--disable-component-update",
                "--mute-audio",
                // A page the reader cannot see sits in a window Windows would treat as hidden and throttle: the timers of a check would
                // crawl. These keep such a page running as if the reader looked at it.
                "--disable-features=CalculateNativeWinOcclusion",
                "--disable-background-timer-throttling",
                "--disable-renderer-backgrounding",
                "--disable-backgrounding-occluded-windows",
            )

        /** The command line of the browser that runs pages out of sight: a full browser with no window at all. */
        fun backgroundCommand(
            browser: Path,
            profile: Path,
        ): List<String> =
            listOf(browser.toString()) + common(profile) +
                listOf(
                    // A page is automated by a person's tool, not by a script that says so: the flag that tells a site otherwise stays off.
                    "--disable-blink-features=AutomationControlled",
                    "--headless=new",
                    "--window-size=$VIEW_WIDTH,$VIEW_HEIGHT",
                    "about:blank",
                )

        /** The command line of a window for the reader: the browser's app mode, which has no tabs and no address bar. */
        fun windowCommand(
            browser: Path,
            profile: Path,
            bounds: WindowBounds,
        ): List<String> =
            listOf(browser.toString()) + common(profile) +
                listOf(
                    "--window-position=${bounds.x},${bounds.y}",
                    "--window-size=${bounds.width},${bounds.height}",
                    "--app=$WINDOW_START",
                )

        // Chrome ignores app mode for about:blank and opens a full window with tabs, so the window starts on a tiny page of its own.
        // The person's window has no automation flags: Chrome would show a warning bar for them.
        private const val WINDOW_START = "data:text/html,<title>Inkstone</title><style>html{background:%23000;color-scheme:dark}</style>"

        /** A normal desktop window. A tiny or zero viewport is itself a signal that a bot is looking. */
        const val VIEW_WIDTH = 1280
        const val VIEW_HEIGHT = 800

        /** Starts the browser with [command] and connects to it. Throws [BrowserStartException] when it does not come up. */
        fun launch(
            command: List<String>,
            profile: Path,
            deleteProfile: Boolean,
        ): BrowserProcess {
            Files.createDirectories(profile)
            Files.deleteIfExists(profile.resolve(PORT_FILE))
            val process =
                try {
                    ProcessBuilder(command)
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start()
                } catch (e: IOException) {
                    throw BrowserStartException("The browser could not be started: ${e.message.orEmpty()}", e)
                }
            StaleBrowsers.remember(profile, process)
            try {
                val endpoint = awaitEndpoint(profile, process)
                val connection = CdpConnection.connect(endpoint)
                // The browser tells which of its pages closed or crashed only to a socket that asked to hear about its targets.
                val discover = buildJsonObject { put("discover", true) }
                connection.call("Target.setDiscoverTargets", discover).get(DISCOVER_MILLIS, TimeUnit.MILLISECONDS)
                return BrowserProcess(process, connection, profile, deleteProfile)
            } catch (e: Throwable) {
                process.toHandle().descendants().forEach { runCatching { it.destroyForcibly() } }
                process.destroyForcibly()
                if (deleteProfile) runCatching { deleteTree(profile) }
                StaleBrowsers.forget(profile)
                throw e as? BrowserStartException ?: BrowserStartException("The browser did not come up: ${e.message.orEmpty()}", e)
            }
        }

        /** The socket address the browser writes to `DevToolsActivePort` in its profile once it listens. */
        private fun awaitEndpoint(
            profile: Path,
            process: Process,
        ): String {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(START_MILLIS)
            while (System.nanoTime() < deadline) {
                if (!process.isAlive) throw BrowserStartException("The browser exited as it started.")
                val lines = runCatching { Files.readAllLines(profile.resolve(PORT_FILE)) }.getOrDefault(emptyList())
                val port = lines.firstOrNull()?.trim()?.toIntOrNull()
                val path = lines.getOrNull(1)?.trim()
                if (port != null && !path.isNullOrEmpty()) return "ws://127.0.0.1:$port$path"
                Thread.sleep(POLL_MILLIS)
            }
            throw BrowserStartException("The browser did not open its DevTools port in time.")
        }

        /** Deletes [root] and what is in it. Windows holds a closed browser's files for a moment, so it tries a few times. */
        fun deleteTree(root: Path) {
            repeat(DELETE_TRIES) {
                if (runCatching { deleteOnce(root) }.isSuccess) return
                Thread.sleep(DELETE_WAIT_MILLIS)
            }
        }

        private fun deleteOnce(root: Path) {
            if (!Files.exists(root)) return
            Files.walk(root).use { walk -> walk.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }

        private const val DELETE_TRIES = 10
        private const val DELETE_WAIT_MILLIS = 300L
    }
}

/** Where a window for the reader opens, in the pixels of the screen. */
internal class WindowBounds(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/**
 * A browser the app started may outlive the app: a crash, or a kill from the task manager. The process is written down when it
 * starts, and the next run takes it down before it opens the same profile, which a running browser would otherwise keep locked.
 */
internal object StaleBrowsers {
    private const val FILE = "browser.pid"
    private const val START_TOLERANCE_MILLIS = 3_000L

    private fun fileOf(profile: Path): Path = profile.resolveSibling(profile.fileName.toString() + "." + FILE)

    fun remember(
        profile: Path,
        process: Process,
    ) {
        runCatching {
            val started =
                process
                    .toHandle()
                    .info()
                    .startInstant()
                    .map(Instant::toEpochMilli)
                    .orElse(0L)
            Files.writeString(fileOf(profile), "${process.pid()} $started")
        }
    }

    fun forget(profile: Path) {
        runCatching { Files.deleteIfExists(fileOf(profile)) }
    }

    /** Takes down the browser a previous run left on [profile], when it is still the same process that was written down. */
    fun reap(profile: Path) {
        runCatching {
            val file = fileOf(profile)
            if (!Files.exists(file)) return
            val parts = Files.readString(file).trim().split(' ')
            val live = parts.firstOrNull()?.toLongOrNull()?.let { ProcessHandle.of(it).orElse(null) }
            val started = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            if (live != null && started > 0) {
                val liveStart =
                    live
                        .info()
                        .startInstant()
                        .map(Instant::toEpochMilli)
                        .orElse(-1L)
                if (kotlin.math.abs(liveStart - started) <= START_TOLERANCE_MILLIS) {
                    live.descendants().forEach { runCatching { it.destroyForcibly() } }
                    live.destroyForcibly()
                }
            }
            Files.deleteIfExists(file)
        }
    }
}
