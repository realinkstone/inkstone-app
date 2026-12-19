package moe.boundless.desktop.webview

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.desktop.platform.ExternalLinks
import org.cef.CefApp
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefDevToolsClient
import org.cef.browser.CefFrame
import org.cef.browser.HeadlessBrowser
import org.cef.callback.CefCallback
import org.cef.callback.CefJSDialogCallback
import org.cef.handler.CefFocusHandler
import org.cef.handler.CefFocusHandlerAdapter
import org.cef.handler.CefJSDialogHandler
import org.cef.handler.CefJSDialogHandlerAdapter
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefRequestHandler
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

/** What a page needs from the rest of the browser: the engine, the sites seen, and the look of the windows. */
internal class JcefEnvironment(
    val runtime: JcefRuntime,
    val origins: OriginLog,
    val dark: () -> Boolean,
)

/**
 * One page of Chromium, driven over the DevTools protocol the browser itself exposes to the app. Only the methods a page needs are
 * used (evaluate, cookies, a script for the start of each document, the agent), and the Runtime domain is never enabled, because a
 * page can tell when something listens to it.
 *
 * A page starts as a [HeadlessBrowser], with no window, so a check or a script never takes the keyboard from the reader. When the
 * reader has to see it, a browser in a window takes its place and loads the page the first one had reached: the cookies are the
 * browser's own and are shared, so what the first one earned carries over.
 *
 * The page does its work on a thread of its own, one task at a time in the order asked. Its first task makes the page, and the first
 * page of the app starts the engine, so everything asked meanwhile waits in line and runs in order once the page is up.
 */
internal class JcefPage(
    private val env: JcefEnvironment,
    private val spec: PageSpec,
    private val listener: PageListener,
) : BrowserPage {
    /** A browser, the client that owns its handlers, and the window it sits in when the reader sees it. */
    private class Engine(
        val client: CefClient,
        val browser: CefBrowser,
        val window: BrowserWindow?,
        val dev: CefDevToolsClient,
    )

    private val serial = Executors.newSingleThreadExecutor { task -> Thread(task, "boundless-page").apply { isDaemon = true } }
    private val closed = AtomicBoolean(false)
    private val reader = AtomicBoolean(spec.window != null)
    private val navigated = AtomicBoolean(false)

    @Volatile private var engine: Engine? = null

    @Volatile private var failure: String? = null

    @Volatile private var document: PendingDocument? = null

    @Volatile private var hint: String? = null

    // Touched only by the page's own thread.
    private val documentScripts = mutableListOf<String>()
    private var lastUrl: String? = null

    init {
        serial.execute {
            try {
                val made = open(env.runtime.app(), spec.window)
                prepare(made)
                engine = made
            } catch (e: Throwable) {
                fail(e)
            }
        }
    }

    /** Makes a browser: one with no window when [window] is null, else one in a window for the reader. */
    private fun open(
        app: CefApp,
        window: WindowSpec?,
    ): Engine {
        val opened = CompletableFuture<Unit>()
        var client: CefClient? = null
        var browser: CefBrowser? = null
        var frames: BrowserWindow? = null
        try {
            if (window == null) {
                val made = app.createClient().also { client = it }
                install(made, opened)
                val headless = HeadlessBrowser(made, "about:blank", VIEW_WIDTH, VIEW_HEIGHT).also { browser = it }
                headless.createImmediately()
            } else {
                onEventThread {
                    BrowserWindow.useSystemLook()
                    val made = app.createClient().also { client = it }
                    install(made, opened)
                    val shown = made.createBrowser("about:blank", false, false).also { browser = it }
                    val frame =
                        BrowserWindow(shown.uiComponent, window, env.dark, { listener.onDone() }, { listener.onWindowClosed() }, hint)
                    frames = frame
                    frame.show()
                }
            }
            opened.get(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val ready = browser ?: error("The browser was not made.")
            // Without a window the page's own frame rate is all it draws at, and nobody is drawing it.
            if (window == null) (ready as HeadlessBrowser).setWindowlessFrameRate(HEADLESS_FRAME_RATE)
            return Engine(client ?: error("The browser has no client."), ready, frames, ready.devToolsClient)
        } catch (e: Throwable) {
            frames?.let { shown -> SwingUtilities.invokeLater { shown.dispose() } }
            browser?.let { runCatching { it.close(true) } }
            throw e
        }
    }

    /** Settles a new browser to the page's terms: the agent, and every script that runs at the start of a document. */
    private fun prepare(made: Engine) {
        // Only the Page domain is switched on, which a site cannot see; Runtime never is.
        command(made.dev, "Page.enable", null).get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        spec.userAgent?.let { agent ->
            val params = buildJsonObject { put("userAgent", agent) }
            command(made.dev, "Emulation.setUserAgentOverride", params).get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
        documentScripts.forEach { script -> addDocumentScript(made, script).get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
    }

    private fun fail(e: Throwable) {
        val reason = (e.cause ?: e).message ?: e::class.simpleName.orEmpty()
        failure = reason
        if (!closed.get()) listener.onFailed(reason)
    }

    private fun install(
        client: CefClient,
        opened: CompletableFuture<Unit>,
    ) {
        client.addLifeSpanHandler(
            object : CefLifeSpanHandlerAdapter() {
                override fun onAfterCreated(browser: CefBrowser) {
                    opened.complete(Unit)
                }

                // A page that opens another window gets it in place: a login that redirects through a pop-up still works, and no window
                // appears that the host does not know about.
                override fun onBeforePopup(
                    browser: CefBrowser,
                    frame: CefFrame,
                    targetUrl: String,
                    targetFrameName: String,
                ): Boolean {
                    // Only a web address: a page does not get to open a file or another scheme in the reader's window.
                    if (ExternalLinks.isWebAddress(targetUrl)) browser.loadURL(targetUrl)
                    return true
                }

                override fun onBeforeClose(browser: CefBrowser) {
                    client.dispose()
                }
            },
        )
        // A page the reader sees may take the keyboard when the reader clicks in it; one they do not see never does.
        client.addFocusHandler(
            object : CefFocusHandlerAdapter() {
                override fun onSetFocus(
                    browser: CefBrowser,
                    source: CefFocusHandler.FocusSource,
                ): Boolean = !reader.get()
            },
        )
        client.addLoadHandler(
            object : CefLoadHandlerAdapter() {
                override fun onLoadEnd(
                    browser: CefBrowser,
                    frame: CefFrame,
                    httpStatusCode: Int,
                ) {
                    if (frame.isMain && isCurrent(browser) && frame.url != BLANK) listener.onLoaded(frame.url)
                }

                override fun onLoadError(
                    browser: CefBrowser,
                    frame: CefFrame,
                    errorCode: CefLoadHandler.ErrorCode,
                    errorText: String,
                    failedUrl: String,
                ) {
                    if (frame.isMain && errorCode != CefLoadHandler.ErrorCode.ERR_ABORTED && isCurrent(browser)) {
                        listener.onLoadFailed(failedUrl, errorText)
                    }
                }
            },
        )
        client.addRequestHandler(
            object : CefRequestHandlerAdapter() {
                override fun getResourceRequestHandler(
                    browser: CefBrowser,
                    frame: CefFrame,
                    request: CefRequest,
                    isNavigation: Boolean,
                    isDownload: Boolean,
                    requestInitiator: String?,
                    disableDefaultHandling: BoolRef?,
                ): CefResourceRequestHandler? {
                    val pending = document
                    if (pending == null || !isNavigation || !frame.isMain || !DevToolsReplies.sameAddress(request.url, pending.baseUrl)) {
                        return null
                    }
                    return object : CefResourceRequestHandlerAdapter() {
                        override fun getResourceHandler(
                            browser: CefBrowser,
                            frame: CefFrame,
                            request: CefRequest,
                        ): CefResourceHandler {
                            // Served once: whatever the page loads next goes to the network as usual.
                            document = null
                            return StaticDocument(pending.html)
                        }
                    }
                }

                override fun onRenderProcessTerminated(
                    browser: CefBrowser,
                    status: CefRequestHandler.TerminationStatus,
                    errorCode: Int,
                    errorString: String?,
                ) {
                    if (isCurrent(browser)) listener.onFailed("The browser engine stopped.")
                }
            },
        )
        // A page out of sight that raises an alert would put a box on the reader's screen and wait for it, so the box is answered here.
        client.addJSDialogHandler(
            object : CefJSDialogHandlerAdapter() {
                override fun onJSDialog(
                    browser: CefBrowser,
                    originUrl: String?,
                    dialogType: CefJSDialogHandler.JSDialogType,
                    messageText: String?,
                    defaultPromptText: String?,
                    callback: CefJSDialogCallback,
                    suppressMessage: BoolRef?,
                ): Boolean {
                    if (reader.get()) return false
                    callback.Continue(true, defaultPromptText.orEmpty())
                    return true
                }
            },
        )
    }

    /** The browser the host talks to now. A browser that was replaced by a window says nothing more. */
    private fun isCurrent(browser: CefBrowser): Boolean = !closed.get() && navigated.get() && engine?.browser === browser

    override fun load(url: String) {
        navigated.set(true)
        env.origins.record(url)
        step {
            lastUrl = url
            it.browser.loadURL(url)
        }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String,
    ) {
        navigated.set(true)
        env.origins.record(baseUrl)
        document = PendingDocument(baseUrl, html)
        step {
            lastUrl = baseUrl
            it.browser.loadURL(baseUrl)
        }
    }

    override fun runAtDocumentStart(
        script: String,
        done: (Boolean) -> Unit,
    ) {
        step(onFailure = { done(false) }) { ready ->
            documentScripts += script
            addDocumentScript(ready, script)
                .orTimeout(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .whenComplete { _, error -> done(error == null) }
        }
    }

    override fun evaluate(
        script: String,
        done: (Evaluation) -> Unit,
    ) {
        step(onFailure = { done(Evaluation(null, it)) }) { ready ->
            val params =
                buildJsonObject {
                    put("expression", script)
                    put("returnByValue", true)
                }
            command(ready.dev, "Runtime.evaluate", params)
                .orTimeout(EVALUATE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .whenComplete { json, error -> done(DevToolsReplies.evaluation(json, error)) }
        }
    }

    override fun cookies(
        origin: String,
        done: (List<BrowserCookie>?) -> Unit,
    ) {
        step(onFailure = { done(null) }) { ready ->
            val params = buildJsonObject { put("urls", JsonArray(listOf(JsonPrimitive(origin)))) }
            command(ready.dev, "Network.getCookies", params)
                .orTimeout(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .whenComplete { json, error -> done(if (error == null) DevToolsReplies.cookies(json) else null) }
        }
    }

    override fun show(window: WindowSpec) {
        reader.set(true)
        step(onFailure = { listener.onFailed(it) }) { old ->
            val shown = old.window
            if (shown != null) {
                SwingUtilities.invokeLater { shown.toFront() }
                return@step
            }
            // The window gets a browser of its own and loads the page the hidden one reached. The hidden one goes once it is replaced.
            val url = lastUrl ?: old.browser.url
            try {
                val next = open(env.runtime.app(), window)
                prepare(next)
                engine = next
                if (!url.isNullOrBlank() && url != BLANK) next.browser.loadURL(url)
            } catch (e: Throwable) {
                fail(e)
                return@step
            }
            dispose(old)
        }
    }

    override fun setHint(text: String?) {
        hint = text
        step { ready -> ready.window?.let { shown -> SwingUtilities.invokeLater { shown.setHint(text) } } }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Behind whatever is still in line, so a page that is starting finishes making itself first and is then taken down.
        runCatching {
            serial.execute {
                engine?.let(::dispose)
                serial.shutdown()
            }
        }
    }

    /** Empties the web storage of each of [origins] and the cache, for "clear browser data". */
    fun clearStorage(
        origins: List<String>,
        done: (Boolean) -> Unit,
    ) {
        step(onFailure = { done(false) }) { ready ->
            val calls =
                origins.map { origin ->
                    command(
                        ready.dev,
                        "Storage.clearDataForOrigin",
                        buildJsonObject {
                            put("origin", origin)
                            put("storageTypes", "all")
                        },
                    )
                } + command(ready.dev, "Network.clearBrowserCache", null)
            CompletableFuture
                .allOf(*calls.toTypedArray())
                .orTimeout(CLEAR_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .whenComplete { _, error -> done(error == null) }
        }
    }

    /** Takes a browser and its window down. The client goes when the browser reports it is closed. */
    private fun dispose(old: Engine) {
        runCatching { old.browser.close(true) }
        old.window?.let { shown -> SwingUtilities.invokeLater { shown.dispose() } }
    }

    /** Queues [action] behind everything asked before it. [onFailure] hears why when the page could not start. */
    private fun step(
        onFailure: (String) -> Unit = {},
        action: (Engine) -> Unit,
    ) {
        runCatching {
            serial.execute {
                val ready = engine
                when {
                    closed.get() -> Unit
                    ready == null -> onFailure(failure ?: "The browser could not start.")
                    else -> action(ready)
                }
            }
        }
    }

    private fun addDocumentScript(
        target: Engine,
        script: String,
    ): CompletableFuture<String> = command(target.dev, "Page.addScriptToEvaluateOnNewDocument", buildJsonObject { put("source", script) })

    private fun command(
        dev: CefDevToolsClient,
        method: String,
        params: JsonObject?,
    ): CompletableFuture<String> = dev.executeDevToolsMethod(method, params?.toString())

    private fun onEventThread(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) {
            block()
        } else {
            try {
                SwingUtilities.invokeAndWait(block)
            } catch (e: InvocationTargetException) {
                throw e.cause ?: e
            }
        }
    }

    private class PendingDocument(
        val baseUrl: String,
        val html: String,
    )

    /** A document answered from memory, as a 200 with the markup the host was given. */
    private class StaticDocument(
        html: String,
    ) : CefResourceHandlerAdapter() {
        private val bytes = html.toByteArray(Charsets.UTF_8)
        private var offset = 0

        override fun processRequest(
            request: CefRequest,
            callback: CefCallback,
        ): Boolean {
            callback.Continue()
            return true
        }

        override fun getResponseHeaders(
            response: CefResponse,
            responseLength: IntRef,
            redirectUrl: StringRef,
        ) {
            response.mimeType = "text/html"
            response.status = HTTP_OK
            responseLength.set(bytes.size)
        }

        override fun readResponse(
            dataOut: ByteArray,
            bytesToRead: Int,
            bytesRead: IntRef,
            callback: CefCallback,
        ): Boolean {
            val count = minOf(bytesToRead, bytes.size - offset)
            if (count <= 0) {
                bytesRead.set(0)
                return false
            }
            System.arraycopy(bytes, offset, dataOut, 0, count)
            offset += count
            bytesRead.set(count)
            return true
        }
    }

    private companion object {
        const val BLANK = "about:blank"

        /** A normal desktop browser window. A tiny or zero viewport is itself a signal that a bot is looking. */
        const val VIEW_WIDTH = 1280
        const val VIEW_HEIGHT = 800
        const val HEADLESS_FRAME_RATE = 10
        const val START_TIMEOUT_SECONDS = 30L
        const val COMMAND_TIMEOUT_SECONDS = 15L
        const val EVALUATE_TIMEOUT_SECONDS = 20L
        const val CLEAR_TIMEOUT_SECONDS = 50L
        const val HTTP_OK = 200
    }
}
