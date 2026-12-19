package moe.boundless.desktop.webview

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** What a page needs from the rest of the browser: the runtime, the sites seen, and the look of the windows. */
internal class CdpEnvironment(
    val runtime: ChromiumRuntime,
    val origins: OriginLog,
    val dark: () -> Boolean,
)

/**
 * One page of the Edge or Chrome of this PC, driven over the DevTools protocol. Only the methods a page needs are used (evaluate,
 * cookies, a script for the start of each document, the agent), and the Runtime domain is never enabled, because a page can tell when
 * something listens to it.
 *
 * A page starts as a tab of the background browser, which has no window, so a check or a script never takes the keyboard from the
 * reader. When the reader has to see it, a browser in a window of its own takes its place and loads the page the first one had
 * reached; the cookies are copied across, so what the first one earned carries over.
 *
 * The page does its work on a thread of its own, one task at a time in the order asked. Its first task makes the page, and the first
 * page of the app starts the browser, so everything asked meanwhile waits in line and runs in order once the page is up.
 */
internal class CdpPage(
    private val env: CdpEnvironment,
    private val spec: PageSpec,
    private val listener: PageListener,
) : BrowserPage {
    /** A browser and the page in it: its session for commands, and the bar beside the window when the reader sees it. */
    private class Engine(
        val process: BrowserProcess,
        val targetId: String,
        val session: String,
        val bar: PageBar?,
        val inWindow: Boolean,
    ) {
        var stopListening: () -> Unit = {}
    }

    private val agent = spec.userAgent ?: env.runtime.install.userAgent
    private val serial = Executors.newSingleThreadExecutor { task -> Thread(task, "boundless-page").apply { isDaemon = true } }
    private val closed = AtomicBoolean(false)
    private val reader = AtomicBoolean(spec.window != null)
    private val navigated = AtomicBoolean(false)

    @Volatile private var engine: Engine? = null

    @Volatile private var failure: String? = null

    @Volatile private var document: PendingDocument? = null

    @Volatile private var hint: String? = null

    // Written by the socket's thread, which hears the events in order.
    @Volatile private var mainUrl = ""

    @Volatile private var unreachableUrl = ""

    @Volatile private var navigationError: String? = null

    // Touched only by the page's own thread.
    private val documentScripts = mutableListOf<String>()
    private var lastUrl: String? = null

    init {
        serial.execute {
            try {
                val made = open(spec.window)
                try {
                    prepare(made)
                } catch (e: Throwable) {
                    dispose(made)
                    throw e
                }
                engine = made
            } catch (e: Throwable) {
                fail(e)
            }
        }
    }

    /** Makes a page: a tab out of sight when [window] is null, else a browser in a window for the reader. */
    private fun open(window: WindowSpec?): Engine {
        if (window == null) {
            val process = env.runtime.acquire()
            try {
                val created = call(process, "Target.createTarget", buildJsonObject { put("url", BLANK) })
                val targetId = text(created, "targetId") ?: error("The browser made no page.")
                return attach(process, targetId, bar = null, inWindow = false)
            } catch (e: Throwable) {
                env.runtime.release()
                throw e
            }
        }
        val process = env.runtime.openWindow(WindowPlacement.over(AppWindows.main()))
        try {
            val targetId = awaitPageTarget(process)
            val bar = PageBar(window, env.dark, { listener.onDone() }, hint)
            val made = attach(process, targetId, bar, inWindow = true)
            onEventThread { bar.show(process.pid) }
            return made
        } catch (e: Throwable) {
            env.runtime.closeWindow(process)
            throw e
        }
    }

    private fun attach(
        process: BrowserProcess,
        targetId: String,
        bar: PageBar?,
        inWindow: Boolean,
    ): Engine {
        val attached =
            call(
                process,
                "Target.attachToTarget",
                buildJsonObject {
                    put("targetId", targetId)
                    put("flatten", true)
                },
            )
        val session = text(attached, "sessionId") ?: error("The browser gave no session.")
        val made = Engine(process, targetId, session, bar, inWindow)
        process.connection.onEvents(session) { method, params -> onPageEvent(made, method, params) }
        val stopBrowser = process.connection.onBrowserEvents { method, params -> onBrowserEvent(made, method, params) }
        val stopExit = process.onExit { gone(made) }
        made.stopListening = {
            stopBrowser()
            stopExit()
            process.connection.forget(session)
        }
        return made
    }

    private fun awaitPageTarget(process: BrowserProcess): String {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WINDOW_SECONDS)
        while (System.nanoTime() < deadline) {
            val targets = call(process, "Target.getTargets", null)["targetInfos"]?.jsonArray.orEmpty()
            val page = targets.map { it.jsonObject }.firstOrNull { text(it, "type") == "page" }
            if (page != null) return text(page, "targetId").orEmpty()
            Thread.sleep(POLL_MILLIS)
        }
        error("The browser opened no window.")
    }

    /** Settles a new page to the page's terms: the agent, the events, and every script that runs at the start of a document. */
    private fun prepare(made: Engine) {
        // Only the Page domain is switched on, which a site cannot see; Runtime never is.
        command(made, "Page.enable").get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        val identity =
            buildJsonObject {
                put("userAgent", agent)
                put("acceptLanguage", LANGUAGES)
                put("userAgentMetadata", ChromiumAgent.metadata(env.runtime.install.major))
            }
        command(made, "Emulation.setUserAgentOverride", identity).get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // A page nobody looks at is still a page in front: it is not told it lost the focus, so its timers keep their pace.
        if (!made.inWindow) {
            command(made, "Emulation.setFocusEmulationEnabled", buildJsonObject { put("enabled", true) })
                .get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
        documentScripts.forEach { script -> addDocumentScript(made, script).get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
    }

    private fun fail(e: Throwable) {
        val reason = (e.cause ?: e).message ?: e::class.simpleName.orEmpty()
        failure = reason
        if (!closed.get()) listener.onFailed(reason)
    }

    private fun onPageEvent(
        owner: Engine,
        method: String,
        params: JsonObject,
    ) {
        when (method) {
            "Page.frameNavigated" -> {
                val frame = params["frame"] as? JsonObject
                if (frame != null && frame["parentId"] == null) {
                    mainUrl = text(frame, "url").orEmpty()
                    unreachableUrl = text(frame, "unreachableUrl").orEmpty()
                }
            }

            "Page.loadEventFired" -> {
                loaded(owner)
            }

            "Page.javascriptDialogOpening" -> {
                // A page out of sight that raises an alert would wait for a box nobody sees, so the box is answered here.
                if (!reader.get()) {
                    val answer =
                        buildJsonObject {
                            put("accept", true)
                            put("promptText", text(params, "defaultPrompt").orEmpty())
                        }
                    command(owner, "Page.handleJavaScriptDialog", answer)
                }
            }

            "Fetch.requestPaused" -> {
                paused(owner, params)
            }
        }
    }

    private fun loaded(owner: Engine) {
        if (!isCurrent(owner)) return
        val url = mainUrl
        when {
            url.startsWith(ERROR_PAGE) -> {
                val failed = unreachableUrl.ifEmpty { lastUrl.orEmpty() }
                listener.onLoadFailed(failed, navigationError ?: "The page could not be loaded.")
            }

            url.isNotEmpty() && !isStart(url) -> {
                listener.onLoaded(url)
            }
        }
    }

    private fun onBrowserEvent(
        owner: Engine,
        method: String,
        params: JsonObject,
    ) {
        if (text(params, "targetId") != owner.targetId) return
        when (method) {
            "Target.targetDestroyed" -> gone(owner)
            "Target.targetCrashed" -> if (!closed.get() && engine === owner) listener.onFailed("The browser page stopped.")
        }
    }

    /** The page's tab or window is gone, or its browser exited. A page that was taken down by the host says nothing. */
    private fun gone(owner: Engine) {
        if (closed.get() || (engine !== owner && engine != null)) return
        if (owner.inWindow) listener.onWindowClosed() else listener.onFailed("The browser engine stopped.")
    }

    /** Serves the markup the host was given as the answer for the one request of the page's own address, and lets the rest pass. */
    private fun paused(
        owner: Engine,
        params: JsonObject,
    ) {
        val requestId = text(params, "requestId") ?: return
        val pending = document
        val address = (params["request"] as? JsonObject)?.let { text(it, "url") }.orEmpty()
        val isDocument = text(params, "resourceType") == "Document"
        if (pending == null || !isDocument || !DevToolsReplies.sameAddress(address, pending.baseUrl)) {
            command(owner, "Fetch.continueRequest", buildJsonObject { put("requestId", requestId) })
            return
        }
        // Served once: whatever the page loads next goes to the network as usual.
        document = null
        val answer =
            buildJsonObject {
                put("requestId", requestId)
                put("responseCode", HTTP_OK)
                put(
                    "responseHeaders",
                    JsonArray(
                        listOf(
                            buildJsonObject {
                                put("name", "Content-Type")
                                put("value", "text/html; charset=utf-8")
                            },
                        ),
                    ),
                )
                put("body", Base64.getEncoder().encodeToString(pending.html.toByteArray(Charsets.UTF_8)))
            }
        command(owner, "Fetch.fulfillRequest", answer).whenComplete { _, _ -> command(owner, "Fetch.disable") }
    }

    /** The browser the host talks to now. A page that was replaced by a window says nothing more. */
    private fun isCurrent(owner: Engine): Boolean = !closed.get() && navigated.get() && engine === owner

    override fun load(url: String) {
        navigated.set(true)
        env.origins.record(url)
        step {
            lastUrl = url
            navigate(it, url)
        }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String,
    ) {
        navigated.set(true)
        env.origins.record(baseUrl)
        document = PendingDocument(baseUrl, html)
        step { ready ->
            lastUrl = baseUrl
            // The request for the document is held until the markup is given as its answer, so the page has the origin and the
            // cookies of its address with no request for the document going out.
            val patterns =
                buildJsonObject {
                    put(
                        "patterns",
                        JsonArray(
                            listOf(
                                buildJsonObject {
                                    put("urlPattern", "*")
                                    put("resourceType", "Document")
                                    put("requestStage", "Request")
                                },
                            ),
                        ),
                    )
                }
            command(ready, "Fetch.enable", patterns).whenComplete { _, error ->
                if (error == null) navigate(ready, baseUrl) else listener.onLoadFailed(baseUrl, error.message.orEmpty())
            }
        }
    }

    private fun navigate(
        ready: Engine,
        url: String,
    ) {
        navigationError = null
        command(ready, "Page.navigate", buildJsonObject { put("url", url) }).whenComplete { reply, error ->
            if (error != null) {
                if (isCurrent(ready)) listener.onLoadFailed(url, error.message.orEmpty())
            } else {
                navigationError = text(reply, "errorText")?.takeIf { it != ABORTED }
            }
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
            command(ready, "Runtime.evaluate", params)
                .orTimeout(EVALUATE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .whenComplete { reply, error -> done(DevToolsReplies.evaluation(reply?.toString(), error)) }
        }
    }

    override fun cookies(
        origin: String,
        done: (List<BrowserCookie>?) -> Unit,
    ) {
        step(onFailure = { done(null) }) { ready ->
            val params = buildJsonObject { put("urls", JsonArray(listOf(JsonPrimitive(origin)))) }
            command(ready, "Network.getCookies", params)
                .orTimeout(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .whenComplete { reply, error -> done(if (error == null) DevToolsReplies.cookies(reply?.toString()) else null) }
        }
    }

    override fun show(window: WindowSpec) {
        reader.set(true)
        step(onFailure = { listener.onFailed(it) }) { old ->
            val shown = old.bar
            if (shown != null) {
                onEventThread { shown.toFront() }
                return@step
            }
            // The window gets a browser of its own and loads the page the hidden one reached. The hidden one goes once it is replaced.
            val url = lastUrl ?: mainUrl.takeIf { it.isNotBlank() && !isStart(it) }
            try {
                val cookies = env.runtime.exportCookies(old.process)
                val next = open(window)
                try {
                    cookies?.let { env.runtime.importCookies(next.process, it) }
                    prepare(next)
                } catch (e: Throwable) {
                    dispose(next)
                    throw e
                }
                engine = next
                if (!url.isNullOrBlank()) navigate(next, url)
            } catch (e: Throwable) {
                fail(e)
                return@step
            }
            dispose(old)
        }
    }

    override fun setHint(text: String?) {
        hint = text
        step { ready -> ready.bar?.let { shown -> onEventThread { shown.setHint(text) } } }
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

    /** Takes a page down: its tab, or its window and the browser in it, after what the reader earned is kept. */
    private fun dispose(old: Engine) {
        old.stopListening()
        if (old.inWindow) {
            runCatching { env.runtime.keepCookiesOf(old.process) }
            old.bar?.let { shown -> onEventThread { shown.dispose() } }
            env.runtime.closeWindow(old.process)
        } else {
            runCatching { old.process.connection.call("Target.closeTarget", buildJsonObject { put("targetId", old.targetId) }) }
            env.runtime.release()
        }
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
    ): CompletableFuture<JsonObject> = command(target, "Page.addScriptToEvaluateOnNewDocument", buildJsonObject { put("source", script) })

    private fun command(
        target: Engine,
        method: String,
        params: JsonObject? = null,
    ): CompletableFuture<JsonObject> = target.process.connection.call(method, params, target.session)

    // A command of the browser itself, waited for: only the page's own thread makes these.
    private fun call(
        process: BrowserProcess,
        method: String,
        params: JsonObject?,
    ): JsonObject = process.connection.call(method, params).get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)

    private fun text(
        from: JsonObject?,
        key: String,
    ): String? = (from?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private class PendingDocument(
        val baseUrl: String,
        val html: String,
    )

    private companion object {
        const val BLANK = "about:blank"

        /** The blank page, or the little page a window starts on: neither is a page the source asked for. */
        fun isStart(url: String): Boolean = url == BLANK || url.startsWith("data:")

        const val ERROR_PAGE = "chrome-error:"
        const val ABORTED = "net::ERR_ABORTED"
        const val LANGUAGES = "en-US,en"
        const val POLL_MILLIS = 100L
        const val WINDOW_SECONDS = 15L
        const val COMMAND_TIMEOUT_SECONDS = 15L
        const val EVALUATE_TIMEOUT_SECONDS = 20L
        const val HTTP_OK = 200
    }
}
