package moe.boundless.desktop.webview

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The Edge or Chrome of this PC as the web view host uses it. Two kinds of browser run from it:
 *
 *  - the **background** browser, with no window at all, runs the checks and the scripts out of sight. It keeps its cookies and
 *    storage in one profile folder under [root], the single place "clear saved logins and browser data" has to empty. It starts the
 *    first time a page is wanted and closes again [IDLE_MILLIS] after the last page, so a reader who never meets a check pays nothing;
 *  - a **window** browser, one for each window the reader sees, in the browser's app mode with a profile of its own that goes with it.
 *    A browser keeps its profile locked, so it cannot share the background browser's: the cookies are copied into the window when it
 *    opens and back into the background browser when it closes, which is what makes the two behave as one store.
 *
 * Starting and stopping the background browser are slow, so they are done one at a time under [lifecycle] and never under [lock],
 * which guards only the few fields and is never held across a wait.
 */
internal class ChromiumRuntime(
    val install: SystemBrowser,
    private val root: Path,
    /** How long the background browser stays open after its last page. A test shortens it. */
    private val idleMillis: Long = IDLE_MILLIS,
) {
    private val lock = Any()
    private val lifecycle = Any()
    private var background: BrowserProcess? = null
    private var failure: BrowserStartException? = null
    private var failedAt = 0L
    private var users = 0
    private var idleStop: ScheduledFuture<*>? = null
    private val windows = mutableSetOf<BrowserProcess>()
    private val hooked = AtomicBoolean(false)

    @Volatile private var shuttingDown = false
    private val timer: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "boundless-browser-idle").apply { isDaemon = true } }

    private val profile: Path = root.resolve("profile")
    private val wipeMarker: Path = root.resolve("wipe-pending")

    // The browsers close with the app. The hook is added with the first browser, so a run that never needs one adds none.
    private fun hookOnce() {
        if (hooked.compareAndSet(false, true)) runCatching { Runtime.getRuntime().addShutdownHook(Thread { shutdown() }) }
    }

    /** True while the background browser is running in this process. */
    val started: Boolean get() = synchronized(lock) { background?.alive == true }

    /**
     * The background browser, started now when it is not, and counted as in use until [release]. Call from a worker thread: starting
     * takes a second or two. A start that failed is remembered for a short while, so a missing browser does not make every page wait.
     */
    fun acquire(): BrowserProcess {
        running()?.let { return it }
        return synchronized(lifecycle) {
            // Another page may have started it while this one waited its turn.
            running()?.let { return@synchronized it }
            synchronized(lock) {
                failure?.let { if (System.nanoTime() - failedAt < FAILURE_MEMORY_NANOS) throw it }
            }
            val started =
                try {
                    startBackground()
                } catch (e: BrowserStartException) {
                    synchronized(lock) {
                        failure = e
                        failedAt = System.nanoTime()
                    }
                    throw e
                }
            synchronized(lock) {
                failure = null
                background = started
                users++
            }
            // The app began to exit while the browser started: nothing will close it later, so it is closed now.
            if (shuttingDown) {
                started.stop()
                throw BrowserStartException("The app is closing.")
            }
            started
        }
    }

    // The running background browser, counted as used by one more page, or null when there is none.
    private fun running(): BrowserProcess? =
        synchronized(lock) {
            val live = background?.takeIf { it.alive } ?: return null
            idleStop?.cancel(false)
            idleStop = null
            users++
            live
        }

    /** The page that [acquire]d the background browser is done with it. The browser closes if nobody uses it for a while. */
    fun release() {
        synchronized(lock) {
            if (users > 0) users--
            if (users == 0 && background != null && !shuttingDown) {
                idleStop?.cancel(false)
                idleStop = timer.schedule({ stopIfIdle() }, idleMillis, TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun stopIfIdle() {
        synchronized(lifecycle) {
            val stopping =
                synchronized(lock) {
                    if (users > 0) return
                    background.also { background = null }
                }
            stopping?.stop()
        }
    }

    private fun startBackground(): BrowserProcess {
        hookOnce()
        if (Files.exists(wipeMarker)) runCatching { wipeFiles() }
        Files.createDirectories(root)
        StaleBrowsers.reap(profile)
        sweepWindows()
        return BrowserProcess.launch(BrowserProcess.backgroundCommand(install.executable, profile), profile, deleteProfile = false)
    }

    /** Opens a browser in a window for the reader, with a throwaway profile. Call from a worker thread. */
    fun openWindow(bounds: WindowBounds): BrowserProcess {
        hookOnce()
        Files.createDirectories(root)
        val folder = Files.createTempDirectory(root, WINDOW_PREFIX)
        val opened = BrowserProcess.launch(BrowserProcess.windowCommand(install.executable, folder, bounds), folder, deleteProfile = true)
        synchronized(lock) { windows += opened }
        if (shuttingDown) {
            closeWindow(opened)
            throw BrowserStartException("The app is closing.")
        }
        return opened
    }

    /** The browsers open for the reader's windows, for a test that plays the reader. */
    internal fun openWindowsForTest(): List<BrowserProcess> = synchronized(lock) { windows.toList() }

    /** A window's browser is closed: it is forgotten, and a throwaway profile is gone with it. */
    fun closeWindow(opened: BrowserProcess) {
        synchronized(lock) { windows -= opened }
        opened.stop()
    }

    /** Every cookie [from] holds, as the protocol reports them. Null when they cannot be read. */
    fun exportCookies(from: BrowserProcess): JsonArray? =
        runCatching {
            from.connection
                .call("Storage.getCookies")
                .get(COMMAND_SECONDS, TimeUnit.SECONDS)["cookies"]
                ?.jsonArray
        }.getOrNull()

    /** Puts [cookies] in the store of [into]. The cookies a browser could not take are skipped; the others are kept. */
    fun importCookies(
        into: BrowserProcess,
        cookies: JsonArray,
    ) {
        val settable = CookieTransfer.settable(cookies)
        if (settable.isEmpty()) return
        runCatching {
            into.connection
                .call("Storage.setCookies", buildJsonObject { put("cookies", JsonArray(settable)) })
                .get(COMMAND_SECONDS, TimeUnit.SECONDS)
        }
    }

    /** Copies the cookies of a window's browser into the background browser, so what the reader earned is kept. */
    fun keepCookiesOf(window: BrowserProcess) {
        val cookies = exportCookies(window) ?: return
        if (cookies.isEmpty()) return
        val store = runCatching { acquire() }.getOrNull() ?: return
        try {
            importCookies(store, cookies)
        } finally {
            release()
        }
    }

    /** Closes the background browser and empties its folder at once. True when all of it went. */
    fun wipeNow(): Boolean =
        synchronized(lifecycle) {
            val running =
                synchronized(lock) {
                    idleStop?.cancel(false)
                    idleStop = null
                    background.also { background = null }
                }
            running?.stop()
            runCatching { wipeFiles() }.isSuccess && !Files.exists(profile)
        }

    /** Asks for the folder to be emptied the next time the browser starts, which is how what could not be deleted now goes. */
    fun requestWipeAtNextStart() {
        runCatching {
            Files.createDirectories(root)
            Files.writeString(wipeMarker, "wipe")
        }
    }

    private fun wipeFiles() {
        BrowserProcess.deleteTree(profile)
        StaleBrowsers.forget(profile)
        Files.deleteIfExists(wipeMarker)
    }

    private fun sweepWindows() {
        runCatching {
            Files.list(root).use { entries ->
                entries.filter { it.fileName.toString().startsWith(WINDOW_PREFIX) && Files.isDirectory(it) }.toList()
            }
        }.getOrDefault(emptyList()).forEach { folder ->
            StaleBrowsers.reap(folder)
            BrowserProcess.deleteTree(folder)
        }
    }

    /** Closes every browser this runtime started. It runs as the app exits, and must not hang it. */
    fun shutdown() {
        shuttingDown = true
        val all =
            synchronized(lock) {
                idleStop?.cancel(false)
                (listOfNotNull(background) + windows).also {
                    background = null
                    windows.clear()
                }
            }
        val workers = all.map { process -> Thread { runCatching { process.stop() } }.apply { isDaemon = true }.also { it.start() } }
        workers.forEach { it.join(SHUTDOWN_JOIN_MILLIS) }
        timer.shutdownNow()
    }

    companion object {
        const val IDLE_MILLIS = 45_000L
        private const val FAILURE_MEMORY_NANOS = 30_000_000_000L
        private const val COMMAND_SECONDS = 15L
        private const val SHUTDOWN_JOIN_MILLIS = 7_000L
        private const val WINDOW_PREFIX = "window-"
    }
}

/** Turns the cookies the protocol reports into the ones it accepts, so a store can be copied into another browser. */
internal object CookieTransfer {
    private val sameSites = setOf("Strict", "Lax", "None")

    /** The cookies of [reported] in the form `Storage.setCookies` takes. A cookie the protocol could not set again is left out. */
    fun settable(reported: JsonArray): List<JsonElement> = reported.mapNotNull { entry -> (entry as? JsonObject)?.let(::convert) }

    private fun convert(cookie: JsonObject): JsonObject? {
        val name = text(cookie, "name") ?: return null
        val domain = text(cookie, "domain") ?: return null
        // A cookie in a partition (CHIPS) is keyed by the top site as well, in a form that differs between versions.
        if (cookie["partitionKey"] != null) return null
        val secure = cookie["secure"]?.jsonPrimitive?.booleanOrNull ?: false
        val path = text(cookie, "path") ?: "/"
        val host = domain.removePrefix(".")
        if (host.isEmpty()) return null
        val expires = cookie["expires"]?.jsonPrimitive?.doubleOrNull
        val session = cookie["session"]?.jsonPrimitive?.booleanOrNull ?: (expires == null || expires <= 0)
        return buildJsonObject {
            put("name", name)
            put("value", text(cookie, "value").orEmpty())
            // A cookie with a leading dot is for the whole domain. One without is for exactly that host, which the protocol sets
            // from an address and no domain.
            put("url", (if (secure) "https://" else "http://") + host + path)
            if (domain.startsWith(".")) put("domain", domain)
            put("path", path)
            put("secure", secure)
            put("httpOnly", cookie["httpOnly"]?.jsonPrimitive?.booleanOrNull ?: false)
            text(cookie, "sameSite")?.takeIf { it in sameSites }?.let { put("sameSite", it) }
            if (!session && expires != null) put("expires", expires)
        }
    }

    private fun text(
        cookie: JsonObject,
        key: String,
    ): String? = (cookie[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
