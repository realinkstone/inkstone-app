package moe.boundless.desktop.webview

import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import java.awt.Component
import java.awt.Container
import java.awt.Window
import java.awt.event.WindowEvent
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JWindow
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

/**
 * The real browser against a local site, run in a process of its own: a test JVM is headless and cannot open a window, and the
 * browser needs one. [BrowserProbeTest] starts this and reads what it prints. It follows the contract of `WebViewHost` the way the
 * source engine does: a check, scripts in a page out of sight, a login, a page, the clearing, and a handle cancelled.
 *
 * Usage: `BrowserProbe system` drives the Edge or Chrome of the PC, the way the app does. `BrowserProbe component <bundle folder>`
 * drives the optional Chromium component. Prints `PASS name` or `FAIL name: reason` for each step, and exits 0 only when all passed.
 */
internal object BrowserProbe {
    /** The exit code of a run that had no display, which the test reads as a skip. */
    const val NO_DISPLAY = 3

    /** The exit code of a run on a PC with no Edge or Chrome, which the test reads as a skip. */
    const val NO_BROWSER = 4
    private const val STEP_SECONDS = 60L

    /** What the probe drives: the pages, the agent they present and its major, and how a reader's window is reached. */
    private class Engine(
        val pages: BrowserPages,
        val userAgent: String,
        val major: Int,
        /** Set for the Edge or Chrome of the PC: the windows are another program's, and a bar of the app sits on each. */
        val runtime: ChromiumRuntime?,
    )

    @JvmStatic
    fun main(args: Array<String>) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            println("SKIP there is no display to open a window on")
            exitProcess(NO_DISPLAY)
        }
        val root = Files.createTempDirectory("boundless-probe")
        val engine = engineOf(args, root)
        val server = site()
        server.start()
        val port = server.address.port
        val origin = "http://127.0.0.1:$port"
        // Another host name is another cookie jar, so a login starts with no cookie even after the check left some for the first.
        val loginOrigin = "http://localhost:$port"
        var failed = 0

        fun step(
            name: String,
            body: () -> Unit,
        ) {
            try {
                // A page that closed disposes its window a moment later, so the last step's window is waited out, not mistaken for this one.
                awaitNoFrame("")
                body()
                println("PASS $name")
            } catch (e: Throwable) {
                failed++
                println("FAIL $name: ${e::class.simpleName}: ${e.message}")
                // A window the failed step left would fail every step after it, and keep the browser from closing at the end.
                runCatching { SwingUtilities.invokeAndWait { shown().forEach { it.dispose() } } }
            }
        }

        val host =
            DesktopWebViewHost(
                engine.pages,
                ThreadScheduler("probe-host"),
                engine.userAgent,
                appVisible = { true },
                errors = NoErrorLog,
            )
        val noChallenges =
            object : ChallengeSolver {
                override val pendingOrigins: StateFlow<Set<String>> = MutableStateFlow(emptySet())

                override fun solve(
                    request: ChallengeRequest,
                    callback: ChallengeCallback,
                ): Cancellable {
                    callback.onResult(ChallengeResult(solved = false))
                    return Cancellable { }
                }
            }

        step("the agent is Chrome's reduced one") {
            check(host.userAgent.contains("Chrome/${engine.major}.0.0.0")) { host.userAgent }
        }

        step("a check clears, and reports the page, the cookies and the agent") {
            val done = CompletableFuture<ChallengeResult>()
            host.solveChallenge(ChallengeRequest("$origin/challenge", origin, host.userAgent, mayOpenBrowser = false)) { done.complete(it) }
            val result = done.get(STEP_SECONDS, TimeUnit.SECONDS)
            check(result.solved) { "not solved: $result" }
            check(result.cookieHeader.orEmpty().contains("cf_clearance=token123")) { "cookies: ${result.cookieHeader}" }
            check(result.cookieHeader.orEmpty().contains("seen=1")) { "cookies: ${result.cookieHeader}" }
            check(result.html.orEmpty().contains("ok ok ok")) { "html: ${result.html?.take(80)}" }
            check(result.userAgent == host.userAgent) { "agent: ${result.userAgent}" }
            val expires = result.cookieExpiresAtEpochMillis ?: error("no expiry for cf_clearance")
            check(expires - System.currentTimeMillis() in 3_000_000..3_700_000) { "expiry in ${expires - System.currentTimeMillis()} ms" }
        }

        step("a script runs in markup given with a base address, in the shared cookie store") {
            val done = CompletableFuture<ScriptResult>()
            val script =
                "window.__boundlessPost('result', JSON.stringify({c: document.cookie, href: location.href, " +
                    "ua: navigator.userAgent, w: window.innerWidth, wd: navigator.webdriver}));"
            host.runScript(
                ScriptRequest("<html><body>hi</body></html>", null, "$origin/base/", script, false, host.userAgent),
                noChallenges,
            ) { done.complete(it) }
            val value = (done.get(STEP_SECONDS, TimeUnit.SECONDS) as? ScriptResult.Value) ?: error("script failed")
            val json = value.json.orEmpty()
            check(json.contains("seen=1")) { "the cookie of the check is not visible: $json" }
            check(json.contains("\"href\":\"$origin/base/\"")) { "base address: $json" }
            check(json.contains("Chrome/${engine.major}.0.0.0")) { "agent: $json" }
            check(!json.contains("Edg/") && !json.contains("Headless")) { "the agent gives the browser away: $json" }
            check(json.contains("\"wd\":false")) { "navigator.webdriver is not false: $json" }
            println("INFO script saw: $json")
        }

        step("a script given before the page's own scripts runs first") {
            val done = CompletableFuture<ScriptResult>()
            val script =
                "window.__early = 'yes'; document.addEventListener('DOMContentLoaded', function() { " +
                    "window.__boundlessPost('result', JSON.stringify({early: window.__early, title: document.title})); });"
            host.runScript(ScriptRequest(null, "$origin/page", origin, script, true, host.userAgent), noChallenges) { done.complete(it) }
            val value = (done.get(STEP_SECONDS, TimeUnit.SECONDS) as? ScriptResult.Value) ?: error("script failed")
            check(value.json.orEmpty().contains("\"early\":\"yes\"")) { value.json.orEmpty() }
        }

        step("a script that runs after the page reports an error the page raised") {
            val done = CompletableFuture<ScriptResult>()
            val script = "window.__boundlessPost('error', 'nope ' + document.title);"
            host.runScript(ScriptRequest(null, "$origin/page", origin, script, false, host.userAgent), noChallenges) { done.complete(it) }
            val failure = done.get(STEP_SECONDS, TimeUnit.SECONDS)
            check(
                failure is ScriptResult.Failure && failure.message.startsWith("nope ") && failure.message.contains("Ready"),
            ) { failure.toString() }
        }

        step("a page that cannot be loaded fails the script") {
            val done = CompletableFuture<ScriptResult>()
            host.runScript(
                ScriptRequest(null, "http://127.0.0.1:1/never", "http://127.0.0.1:1", "1", false, host.userAgent),
                noChallenges,
            ) {
                done.complete(it)
            }
            val failure = done.get(STEP_SECONDS, TimeUnit.SECONDS)
            check(failure is ScriptResult.Failure) { failure.toString() }
        }

        step("a login keeps the page open with no cookie, then captures them on Done") {
            val done = CompletableFuture<LoginResult>()
            host.captureLogin(LoginRequest("$loginOrigin/nologin", loginOrigin, host.userAgent)) { done.complete(it) }
            val frame = awaitFrame("Log in to localhost")
            // To look at the window by eye: BOUNDLESS_PROBE_HOLD=<milliseconds> keeps the first login window open that long.
            System.getenv("BOUNDLESS_PROBE_HOLD")?.toLongOrNull()?.let { Thread.sleep(it) }
            pressDone(frame)
            awaitHint(frame, WebViewText.LOGIN_MISSING)
            check(!done.isDone) { "the login ended with no cookie" }
            // The reader logs in on the page: the site sets its cookie, and Done is pressed again.
            readerOpens(engine, host, loginOrigin, "/login")
            pressDone(frame)
            val result = done.get(STEP_SECONDS, TimeUnit.SECONDS)
            check(result.captured) { "not captured: $result" }
            check(result.cookieHeader.orEmpty().contains("session=s1")) { "cookies: ${result.cookieHeader}" }
            check(result.userAgent == host.userAgent) { "agent: ${result.userAgent}" }
            val expires = result.longestCookieExpiresAtEpochMillis ?: error("no expiry")
            check(expires - System.currentTimeMillis() in 6_500_000..7_300_000) { "expiry in ${expires - System.currentTimeMillis()} ms" }
        }

        step("closing the window of a login gives up") {
            val done = CompletableFuture<LoginResult>()
            host.captureLogin(LoginRequest("$loginOrigin/nologin", loginOrigin, host.userAgent)) { done.complete(it) }
            val frame = awaitFrame("Log in to localhost")
            closeWindow(engine, frame, "Sign in")
            check(!done.get(STEP_SECONDS, TimeUnit.SECONDS).captured)
        }

        step("a page for the reader closes on Done") {
            val done = CompletableFuture<Unit>()
            host.showPage("$origin/page") { done.complete(Unit) }
            val frame = awaitFrame("127.0.0.1")
            pressDone(frame)
            done.get(STEP_SECONDS, TimeUnit.SECONDS)
        }

        step("a page out of sight moves in front of the reader, loads again there and keeps its cookies") {
            val loads = LinkedBlockingQueue<String>()
            val listener =
                object : PageListener {
                    override fun onLoaded(url: String) {
                        loads.add(url)
                    }

                    override fun onLoadFailed(
                        url: String,
                        message: String,
                    ) = Unit

                    override fun onFailed(message: String) {
                        loads.add("failed: $message")
                    }

                    override fun onDone() = Unit

                    override fun onWindowClosed() = Unit
                }
            val page = engine.pages.create(PageSpec(userAgent = null), listener)
            page.runAtDocumentStart("window.__early = 'carried';") { }
            page.load("$origin/page")
            val first = loads.poll(STEP_SECONDS, TimeUnit.SECONDS)
            check(first == "$origin/page") { "the page did not load out of sight: $first" }
            check(shown().none { barOrFrameTitle(it) != null }) { "a window is showing before the reader was asked" }
            page.setHint("Finish the check")
            page.show(WindowSpec(WindowKind.Check, "127.0.0.1"))
            val frame = awaitFrame("Security check for 127.0.0.1")
            check(loads.poll(STEP_SECONDS, TimeUnit.SECONDS) == "$origin/page") { "the page did not load in the window" }
            val title = CompletableFuture<Evaluation>()
            page.evaluate("document.title + ' ' + window.__early") { title.complete(it) }
            val read = title.get(STEP_SECONDS, TimeUnit.SECONDS)
            check(read.value == "Ready carried") { "title: ${read.value} error: ${read.error}" }
            check(descendants(frame).filterIsInstance<JLabel>().any { it.text == "Finish the check" }) { "the hint is not in the window" }
            page.close()
            awaitNoFrame("Security check for 127.0.0.1")
        }

        step("a cancelled handle closes its window and reports nothing") {
            val done = CompletableFuture<LoginResult>()
            val handle = host.captureLogin(LoginRequest("$loginOrigin/nologin", loginOrigin, host.userAgent)) { done.complete(it) }
            awaitFrame("Log in to localhost")
            handle.cancel()
            awaitNoFrame("Log in to localhost")
            check(!done.isDone) { "a cancelled login still answered" }
        }

        step("the background browser closes when idle, and starts again with the cookies it kept") {
            val runtime = engine.runtime
            if (runtime != null) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(STEP_SECONDS)
                while (runtime.started && System.nanoTime() < deadline) Thread.sleep(100)
                check(!runtime.started) { "the background browser did not close when it was idle" }
                val done = CompletableFuture<ScriptResult>()
                val script = "window.__boundlessPost('result', JSON.stringify(document.cookie));"
                host.runScript(ScriptRequest(null, "$origin/page-without-cookies", origin, script, false, host.userAgent), noChallenges) {
                    done.complete(it)
                }
                val value = (done.get(STEP_SECONDS, TimeUnit.SECONDS) as? ScriptResult.Value) ?: error("script failed")
                check(value.json.orEmpty().contains("seen=1")) { "the cookie the first browser kept is gone: ${value.json}" }
                check(runtime.started) { "the page did not start the browser again" }
            }
        }

        step("clearing the browser data empties the cookies") {
            val cleared = CompletableFuture<Boolean>()
            host.clearBrowserData { cleared.complete(it) }
            check(cleared.get(STEP_SECONDS, TimeUnit.SECONDS)) { "not cleared" }
            val done = CompletableFuture<ScriptResult>()
            host.runScript(
                ScriptRequest(
                    null,
                    "$origin/page-without-cookies",
                    origin,
                    "window.__boundlessPost('result', JSON.stringify(document.cookie));",
                    false,
                    host.userAgent,
                ),
                noChallenges,
            ) { done.complete(it) }
            val value = (done.get(STEP_SECONDS, TimeUnit.SECONDS) as? ScriptResult.Value) ?: error("script failed")
            check(value.json == "\"\"") { "cookies after clearing: ${value.json}" }
        }

        engine.runtime?.shutdown()
        server.stop(0)
        // The browser may hold a file of its profile for a moment after it closed, so the folder is deleted with retries.
        BrowserProcess.deleteTree(root)
        println(if (failed == 0) "ALL PASSED" else "$failed FAILED")
        exitProcess(if (failed == 0) 0 else 1)
    }

    private fun engineOf(
        args: Array<String>,
        root: Path,
    ): Engine {
        if (args.firstOrNull() == "component") {
            val bundle =
                BrowserBundle.open(Path.of(args[1])) ?: run {
                    println("FAIL bundle: ${args[1]} is not a browser bundle")
                    exitProcess(2)
                }
            val environment = JcefEnvironment(JcefRuntime(bundle, root), OriginLog(root.resolve("origins.txt")), dark = { false })
            return Engine(JcefPages(environment), bundle.userAgent, bundle.chromiumMajor, runtime = null)
        }
        val system =
            SystemBrowser.locate() ?: run {
                println("SKIP this PC has no Microsoft Edge or Google Chrome")
                exitProcess(NO_BROWSER)
            }
        println("INFO driving ${system.name} ${system.major} at ${system.executable}")
        val runtime = ChromiumRuntime(system, root.resolve("browser"), idleMillis = PROBE_IDLE_MILLIS)
        val pages = CdpPages(CdpEnvironment(runtime, OriginLog(root.resolve("origins.txt")), dark = { false }))
        return Engine(pages, system.userAgent, system.major, runtime)
    }

    /**
     * The reader opens [path] of [origin] in the window they have open: in a window of the Edge or Chrome of the PC that is a second
     * client of the window's own browser, which navigates as a person typing the address would; in the component the cookie store is
     * shared, so a page out of sight does it.
     */
    private fun readerOpens(
        engine: Engine,
        host: DesktopWebViewHost,
        origin: String,
        path: String,
    ) {
        val runtime = engine.runtime
        if (runtime == null) {
            evaluateIn(host, origin, path)
            return
        }
        val process = runtime.openWindowsForTest().single()
        val targets =
            process.connection
                .call("Target.getTargets")
                .get(STEP_SECONDS, TimeUnit.SECONDS)["targetInfos"]!!
                .jsonArray
        val target =
            targets
                .map { it.jsonObject }
                .first { it["type"]!!.jsonPrimitive.content == "page" }["targetId"]!!
                .jsonPrimitive.content
        val attach =
            buildJsonObject {
                put("targetId", target)
                put("flatten", true)
            }
        val session =
            process.connection
                .call(
                    "Target.attachToTarget",
                    attach,
                ).get(STEP_SECONDS, TimeUnit.SECONDS)["sessionId"]!!
                .jsonPrimitive.content
        process.connection
            .call("Page.navigate", buildJsonObject { put("url", "$origin$path") }, session)
            .get(STEP_SECONDS, TimeUnit.SECONDS)
        Thread.sleep(SETTLE_MILLIS)
    }

    /** Runs a page in the browser the way a reader's login would: loads [path] so the site sets its cookie. */
    private fun evaluateIn(
        host: DesktopWebViewHost,
        origin: String,
        path: String,
    ) {
        val done = CompletableFuture<ScriptResult>()
        host.runScript(
            ScriptRequest(null, "$origin$path", origin, "window.__boundlessPost('result', '1');", false, host.userAgent),
            object : ChallengeSolver {
                override val pendingOrigins: StateFlow<Set<String>> = MutableStateFlow(emptySet())

                override fun solve(
                    request: ChallengeRequest,
                    callback: ChallengeCallback,
                ): Cancellable = Cancellable { }
            },
        ) { done.complete(it) }
        done.get(STEP_SECONDS, TimeUnit.SECONDS)
    }

    private fun site(): HttpServer {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)

        fun route(
            path: String,
            body: (HttpExchange) -> String,
            cookies: List<String> = emptyList(),
        ) {
            server.createContext(path) { exchange ->
                val bytes = body(exchange).toByteArray()
                exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                cookies.forEach { exchange.responseHeaders.add("Set-Cookie", it) }
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        route(
            "/challenge",
            {
                "<html><head><title>Just a moment...</title></head><body>Checking<script>" +
                    "setTimeout(function(){ fetch('/clear').then(function(){ document.title='Cleared'; " +
                    "document.body.textContent = 'ok '.repeat(200); }); }, 1200);</script></body></html>"
            },
        )
        route("/clear", { "ok" }, listOf("cf_clearance=token123; Path=/; Max-Age=3600; HttpOnly", "seen=1; Path=/; Max-Age=3600"))
        route(
            "/page",
            {
                "<html><head><title>Local page</title></head><body>page<script>window.addEventListener('load',function(){document.title='Ready'});</script></body></html>"
            },
        )
        route("/nologin", { "<html><head><title>Sign in</title></head><body>Sign in</body></html>" })
        route(
            "/login",
            { "<html><head><title>Signed in</title></head><body>Signed in</body></html>" },
            listOf("session=s1; Path=/; Max-Age=7200"),
        )
        route("/page-without-cookies", { "<html><head><title>Plain</title></head><body>plain</body></html>" })
        return server
    }

    /** The windows of the app on screen: the component's frames, or the bars the app puts beside a browser's window. */
    private fun shown(): List<Window> = Window.getWindows().filter { it.isShowing && (it is JFrame || it is JWindow) }

    /** What names a window: a frame's title, or the first label of a bar. Null for a window that is neither. */
    private fun barOrFrameTitle(window: Window): String? =
        when (window) {
            is JFrame -> {
                window.title.takeIf { it.isNotEmpty() && window.x > -1000 }
            }

            is JWindow -> {
                descendants(window)
                    .filterIsInstance<JLabel>()
                    .firstOrNull()
                    ?.text
                    ?.takeIf { it.isNotBlank() }
            }

            else -> {
                null
            }
        }

    private fun awaitFrame(titleStart: String): Window {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(STEP_SECONDS)
        while (System.nanoTime() < deadline) {
            shown().firstOrNull { barOrFrameTitle(it)?.startsWith(titleStart) == true }?.let { return it }
            Thread.sleep(50)
        }
        error("no window titled $titleStart")
    }

    private fun awaitNoFrame(titleStart: String) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (System.nanoTime() < deadline) {
            if (shown().none { barOrFrameTitle(it)?.startsWith(titleStart) == true }) return
            Thread.sleep(50)
        }
        error("the window $titleStart is still showing")
    }

    private fun pressDone(frame: Window) {
        SwingUtilities.invokeAndWait { descendants(frame).filterIsInstance<JButton>().first { it.text == WebViewText.DONE }.doClick() }
    }

    /** The reader closes [frame]: the component's frame gets the close the title bar sends; a browser's window gets WM_CLOSE. */
    private fun closeWindow(
        engine: Engine,
        frame: Window,
        pageTitle: String,
    ) {
        if (engine.runtime == null) {
            SwingUtilities.invokeAndWait { frame.dispatchEvent(WindowEvent(frame, WindowEvent.WINDOW_CLOSING)) }
            return
        }
        val titleBuffer = CharArray(TITLE_LENGTH)
        val classBuffer = CharArray(TITLE_LENGTH)
        var closed = false
        // The page may still be loading, and the window is titled by the page once it has.
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(STEP_SECONDS)
        val seen = mutableSetOf<String>()
        while (!closed && System.nanoTime() < deadline) {
            User32.INSTANCE.EnumWindows(
                { window: WinDef.HWND, _ ->
                    if (User32.INSTANCE.IsWindowVisible(window)) {
                        val classLength = User32.INSTANCE.GetClassName(window, classBuffer, classBuffer.size)
                        val titleLength = User32.INSTANCE.GetWindowText(window, titleBuffer, titleBuffer.size)
                        if (String(classBuffer, 0, classLength) == "Chrome_WidgetWin_1") seen += String(titleBuffer, 0, titleLength)
                        val isBrowser = String(classBuffer, 0, classLength) == "Chrome_WidgetWin_1"
                        if (isBrowser && String(titleBuffer, 0, titleLength).contains(pageTitle)) {
                            User32.INSTANCE.PostMessage(window, WinUser.WM_CLOSE, null, null)
                            closed = true
                        }
                    }
                    true
                },
                null,
            )
            if (!closed) Thread.sleep(200)
        }
        check(closed) { "no browser window titled $pageTitle to close, saw $seen" }
    }

    private fun awaitHint(
        frame: Window,
        text: String,
    ) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (System.nanoTime() < deadline) {
            if (descendants(frame).filterIsInstance<JLabel>().any { it.text == text }) return
            Thread.sleep(50)
        }
        error("the hint \"$text\" never showed")
    }

    private fun descendants(root: Component): List<Component> =
        if (root is Container) listOf(root) + root.components.flatMap(::descendants) else listOf(root)

    private const val SETTLE_MILLIS = 800L
    private const val PROBE_IDLE_MILLIS = 2_000L
    private const val TITLE_LENGTH = 256
}
