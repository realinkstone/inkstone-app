package moe.boundless.desktop.webview

import org.cef.CefApp
import org.cef.CefSettings
import org.cef.SystemBootstrap
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists

/** Chromium could not start. The message is fit for the error log and for a reader. */
internal class BrowserStartException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Chromium itself, started once per process the first time a page is wanted. Starting loads about 270 MB of libraries and launches
 * the browser process, so nothing is paid by a reader who never meets a security check or a login. CEF cannot start twice in one
 * process, so it also stays up until the app exits; a page that closes returns its memory, the bare engine stays.
 *
 * Everything the browser keeps (cookies, web storage, the cache) lives in one folder under [root], the single place "clear saved
 * logins and browser data" has to empty.
 */
internal class JcefRuntime(
    private val bundle: BrowserBundle,
    private val root: Path,
) {
    private val lock = Any()
    private var app: CefApp? = null
    private var failure: BrowserStartException? = null

    private val profile: Path = root.resolve("profile")
    private val wipeMarker: Path = root.resolve("wipe-pending")

    /** True once Chromium is running in this process. */
    val started: Boolean get() = synchronized(lock) { app != null }

    /**
     * The running engine, started now when it is not. Call from a worker thread: the start hands work to the event thread and must
     * not be waited on from it. A failed start is remembered, so every later page fails at once with the same message.
     */
    fun app(): CefApp =
        synchronized(lock) {
            app?.let { return it }
            failure?.let { throw it }
            try {
                start().also { app = it }
            } catch (e: Throwable) {
                val reason = BrowserStartException("${WebViewText.START_FAILED} ${e.message.orEmpty()}".trim(), e)
                failure = reason
                throw reason
            }
        }

    /** Empties the browser's folder at once. Only for a browser that was never started in this process, which holds nothing open. */
    fun wipeNow(): Boolean = synchronized(lock) { app == null && runCatching { deleteProfile() }.isSuccess }

    /** Asks for the folder to be emptied the next time the browser starts, which is how what a running browser holds open goes too. */
    fun requestWipeAtNextStart() {
        runCatching {
            Files.createDirectories(root)
            Files.writeString(wipeMarker, "wipe")
        }
    }

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    private fun deleteProfile() {
        if (profile.exists()) profile.deleteRecursively()
        Files.deleteIfExists(wipeMarker)
    }

    private fun start(): CefApp {
        if (wipeMarker.exists()) runCatching { deleteProfile() }
        Files.createDirectories(profile)
        val folder = bundle.directory.toAbsolutePath()
        // The libraries load by their full path, in the order Windows needs them, and JCEF finds its helper next to them.
        System.setProperty("java.library.path", System.getProperty("java.library.path").orEmpty() + File.pathSeparator + folder)
        // JCEF's own loader asks for library names the bundle does not have.
        SystemBootstrap.setLoader { }
        runCatching { System.loadLibrary("jawt") }
        listOf("chrome_elf.dll", "libcef.dll", "jcef.dll").forEach { System.load(folder.resolve(it).toString()) }
        val settings =
            CefSettings().apply {
                windowless_rendering_enabled = true
                cache_path = profile.toString()
                user_agent = bundle.userAgent
                locale = "en-US"
                persist_session_cookies = false
                log_file = root.resolve("browser.log").toString()
                log_severity = CefSettings.LogSeverity.LOGSEVERITY_ERROR
            }
        val started = CefApp.getInstance(ARGUMENTS, settings)
        Runtime.getRuntime().addShutdownHook(Thread { disposeWithin(started) })
        return started
    }

    /**
     * Shuts Chromium down as the process exits. CEF waits for every browser to close, and a window the reader left open (or a page
     * that is slow to go) would hold the exit for ever, so it gets a few seconds on a thread of its own and the exit goes on after.
     */
    private fun disposeWithin(started: CefApp) {
        val worker = Thread { runCatching { started.dispose() } }.apply { isDaemon = true }
        worker.start()
        worker.join(DISPOSE_MILLIS)
    }

    private companion object {
        const val DISPOSE_MILLIS = 3_000L

        /**
         * A page out of sight sits in a window off the screen, which Windows would treat as hidden and throttle: the timers of a
         * check would crawl. These keep such a page running as if the reader looked at it.
         */
        val ARGUMENTS =
            arrayOf(
                "--disable-features=CalculateNativeWinOcclusion",
                "--disable-background-timer-throttling",
                "--disable-renderer-backgrounding",
                "--disable-backgrounding-occluded-windows",
                "--mute-audio",
            )
    }
}
