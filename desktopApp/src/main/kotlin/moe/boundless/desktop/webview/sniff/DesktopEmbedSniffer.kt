package moe.boundless.desktop.webview.sniff

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeWatch
import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffRequest
import moe.boundless.core.webview.SniffResult
import moe.boundless.core.webview.SniffedMedia
import moe.boundless.desktop.webview.BrowserStartException
import moe.boundless.desktop.webview.CdpChannel
import moe.boundless.desktop.webview.CdpException
import moe.boundless.desktop.webview.ChromiumAgent
import moe.boundless.desktop.webview.DevToolsReplies
import moe.boundless.desktop.webview.Evaluation
import moe.boundless.desktop.webview.HostJson
import moe.boundless.desktop.webview.PageScripts
import moe.boundless.desktop.webview.warn
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Times and limits of the sniffer. A test shortens them. */
internal class SniffSettings(
    /** How often a run reads the page for a security check. */
    val pollMillis: Long = ChallengePage.POLL_MILLIS,
    /** How often the start script runs again while no media was seen. */
    val startEveryMillis: Long = SniffScripts.RUN_EVERY_MILLIS,
    /** How long a command to the browser is waited for before the run is given up. */
    val commandMillis: Long = COMMAND_MILLIS,
    /** How long the cookies of a found file are waited for; the file is reported without them after that. */
    val cookieMillis: Long = COOKIE_MILLIS,
    /** How many runs share the browser at once. */
    val concurrent: Int = CONCURRENT,
) {
    companion object {
        const val COMMAND_MILLIS = 15_000L
        const val COOKIE_MILLIS = 3_000L
        const val CONCURRENT = 2
    }
}

/**
 * The Windows [EmbedSniffer]: opens a player page in a tab of the Edge or Chrome of the PC, out of sight, and reports the first media
 * file the page asks for. It follows `docs/design/video-embed-sniffing.md` and does what the Android sniffer does with a WebView:
 *
 *  - one tab per run in the browser the web view host keeps (so a check the viewer cleared carries over through the shared cookie
 *    store), closed when the run ends;
 *  - every request the page makes is held until the run has judged it ([SniffRequests]): an ad or tracker host is answered with an
 *    empty 204, the first media request ends the run (and is answered with a 204 too, so a one time address is not used up), anything
 *    else goes on;
 *  - popups, downloads, file choosers, dialogs and navigations off the page's site are refused ([SniffNavigation]);
 *  - playback is started muted by a script ([SniffScripts]), and a security check that only a person can finish ends the run as
 *    [SniffFailure.NeedsCheck].
 *
 * A player in an iframe of another site is a tab of its own to the browser, so each such frame is attached to and set up like the page.
 * A run never hangs: it ends at [SniffRequest.timeoutMillis] at the latest, and cancelling the caller closes the tab.
 *
 * A page the viewer has to work on ([SniffRequest.assisted]: a picture check the app never does for them) is shown in a window of the
 * browser over the app's, with a bar that says what it is for. Nothing is started, clicked or read for the viewer there; the run only
 * judges what the page asks for, and ends when the page gives its stream (the window closes), or as [SniffFailure.Cancelled] when the
 * viewer closes the window. With no window of the app on screen there is nobody to show it to, and the run is [SniffFailure.Unsupported].
 */
internal class DesktopEmbedSniffer(
    private val browsers: BrowserSource,
    private val errors: ErrorLog,
    private val settings: SniffSettings = SniffSettings(),
) : EmbedSniffer {
    private val permits = Semaphore(settings.concurrent)

    override suspend fun sniff(request: SniffRequest): SniffResult {
        // A page the viewer has to work on is shown in a window of the browser, which the run asks the source for.
        return permits.withPermit {
            val run = SniffRun(browsers, request, errors, settings)
            try {
                withContext(Dispatchers.IO) { run.execute() }
            } finally {
                run.dispose()
            }
        }
    }
}

/** One run: a tab, the page in it, and the decisions about what the page asks for. All the state is touched on one thread. */
internal class SniffRun(
    private val browsers: BrowserSource,
    private val request: SniffRequest,
    private val errors: ErrorLog,
    private val settings: SniffSettings,
) {
    private val page = parseWebUrl(request.pageUrl)
    private val pageHost = page?.host.orEmpty()
    private val navigation = SniffNavigation(request.allowedHosts)
    private val watch = ChallengeWatch()
    private val outcome = CompletableDeferred<SniffResult>()
    private val executor =
        Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "boundless-sniff").apply { isDaemon = true } }

    // Read on the socket's thread, which decides each request at once, so they are safe to read there.
    private val claimed = AtomicBoolean(false)
    private val refused = AtomicInteger(0)
    private val refererPending = AtomicBoolean(!request.referer.isNullOrBlank())

    @Volatile private var finished = false

    @Volatile private var topSession = ""

    @Volatile private var mainFrameId = ""

    @Volatile private var mainUrl = ""

    // The lease is also read by the socket's thread, which answers each request; the rest is touched only by the run's own thread.
    @Volatile private var lease: BrowserLease? = null

    @Volatile private var targetId = ""
    private var pageLoaded = false
    private var showingCheck = false
    private var startedAt = 0L
    private var lastStartAt = 0L
    private var reading = false
    private var tick: ScheduledFuture<*>? = null
    private var deadline: ScheduledFuture<*>? = null
    private var stopBrowserEvents: () -> Unit = {}
    private val sessions = LinkedHashSet<String>()

    private val channel: CdpChannel get() = checkNotNull(lease).channel

    /** Starts the run and waits for its end. Cancelling the caller stops the wait; [dispose] then closes the tab. */
    suspend fun execute(): SniffResult {
        if (page == null) return SniffResult.Failed(SniffFailure.Blocked)
        post { start() }
        return outcome.await()
    }

    /** Closes the tab and the thread of the run. Safe to call at any time and more than once. */
    fun dispose() {
        finished = true
        try {
            executor.execute {
                teardown()
                executor.shutdown()
            }
        } catch (_: RejectedExecutionException) {
            // Already shut down: the run ended on its own.
        }
    }

    // MARK: Start

    private fun start() {
        startedAt = now()
        val borrowed =
            try {
                if (request.assisted) browsers.openWindow(page?.host.orEmpty()) else browsers.acquire()
            } catch (e: BrowserStartException) {
                errors.warn("The browser could not be started for a player page: ${e.message.orEmpty()}")
                finish(SniffResult.Failed(SniffFailure.Unsupported))
                return
            }
        if (borrowed == null) {
            // The app has no window on screen to put the page over: there is nobody to show it to.
            finish(SniffResult.Failed(SniffFailure.Unsupported))
            return
        }
        lease = borrowed
        try {
            open(borrowed)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errors.warn("A player page could not be opened in the browser: ${e.message.orEmpty()}")
            finish(SniffResult.Failed(if (e is CdpException) SniffFailure.NoStream else SniffFailure.Unsupported))
        }
    }

    private fun open(borrowed: BrowserLease) {
        val link = borrowed.channel
        // Nothing is saved: a download is refused and counted, never written.
        val noDownloads =
            buildJsonObject {
                put("behavior", "deny")
                put("eventsEnabled", true)
            }
        link.call("Browser.setDownloadBehavior", noDownloads).exceptionally { JsonObject(emptyMap()) }
        stopBrowserEvents = link.onBrowserEvents { method, params -> onBrowserEvent(method, params) }
        // A window the viewer sees opens with its page; a hidden run makes a tab of its own.
        targetId =
            borrowed.page
                ?: text(wait(link.call("Target.createTarget", buildJsonObject { put("url", BLANK) })), "targetId")
                ?: error("The browser made no page.")
        val attached =
            wait(
                link.call(
                    "Target.attachToTarget",
                    buildJsonObject {
                        put("targetId", targetId)
                        put("flatten", true)
                    },
                ),
            )
        val session = text(attached, "sessionId") ?: error("The browser gave no session.")
        topSession = session
        sessions += session
        link.onEvents(session) { method, params -> onSessionEvent(session, method, params) }
        wait(CompletableFuture.allOf(*setup(session, borrowed, top = true).toTypedArray()))
        val tree = wait(link.call("Page.getFrameTree", null, session))
        mainFrameId = text(tree["frameTree"] as? JsonObject, "frame", "id").orEmpty()
        deadline = executor.schedule({ guarded { onDeadline() } }, request.timeoutMillis, TimeUnit.MILLISECONDS)
        if (request.assisted) {
            // Nothing is read, started or clicked for the viewer; the run only waits for the media the page asks for, or for the window
            // to be closed, which is the viewer giving up.
            borrowed.gone?.thenRun { post { if (!claimed.get()) finish(SniffResult.Failed(SniffFailure.Cancelled)) } }
        } else {
            tick = executor.scheduleWithFixedDelay({ guarded { poll() } }, settings.pollMillis, settings.pollMillis, TimeUnit.MILLISECONDS)
        }
        navigate(session)
    }

    /** The commands that make a tab of the browser behave as the run wants: its identity, its scripts, its guards. */
    private fun setup(
        session: String,
        borrowed: BrowserLease,
        top: Boolean,
    ): List<CompletableFuture<*>> {
        val link = borrowed.channel
        val agent = request.userAgent.ifBlank { borrowed.userAgent }
        val identity =
            buildJsonObject {
                put("userAgent", agent)
                put("acceptLanguage", LANGUAGES)
                // The hints say what the header says, or a site that asks for them can tell the two apart.
                if (agent == ChromiumAgent.of(borrowed.major)) put("userAgentMetadata", ChromiumAgent.metadata(borrowed.major))
            }
        val everything =
            buildJsonObject {
                put(
                    "patterns",
                    JsonArray(
                        listOf(
                            buildJsonObject {
                                put("urlPattern", "*")
                                put("requestStage", "Request")
                            },
                        ),
                    ),
                )
            }
        val assisted = request.assisted
        val steps = mutableListOf<CompletableFuture<*>>()
        steps += link.call("Page.enable", null, session)
        steps += link.call("Fetch.enable", everything, session)
        steps += link.call("Emulation.setUserAgentOverride", identity, session)
        steps +=
            link.call(
                "Page.addScriptToEvaluateOnNewDocument",
                buildJsonObject { put("source", PageScripts.PROBE + SniffScripts.documentStart(frames = !assisted)) },
                session,
            )
        // The frames of another site are tabs of their own, and the browser says so as they appear.
        steps +=
            link.call(
                "Target.setAutoAttach",
                buildJsonObject {
                    put("autoAttach", true)
                    put("waitForDebuggerOnStart", true)
                    put("flatten", true)
                },
                session,
            )
        if (top && !assisted) {
            // A page nobody looks at is still a page in front, and a normal desktop size: a tiny viewport is a signal that a bot is here.
            // These shape the page and are not needed for it to be judged, so a browser that refuses one does not end the run.
            val tolerated = { call: CompletableFuture<JsonObject> -> call.exceptionally { JsonObject(emptyMap()) } }
            steps += tolerated(link.call("Emulation.setFocusEmulationEnabled", buildJsonObject { put("enabled", true) }, session))
            val metrics =
                buildJsonObject {
                    put("width", VIEW_WIDTH)
                    put("height", VIEW_HEIGHT)
                    put("deviceScaleFactor", 1)
                    put("mobile", false)
                }
            steps += tolerated(link.call("Emulation.setDeviceMetricsOverride", metrics, session))
            steps += tolerated(link.call("Page.setInterceptFileChooserDialog", buildJsonObject { put("enabled", true) }, session))
        }
        return steps
    }

    private fun navigate(session: String) {
        channel.call("Page.navigate", buildJsonObject { put("url", request.pageUrl) }, session).whenComplete { reply, error ->
            post {
                when {
                    error != null -> {
                        if (!finished) finish(SniffResult.Failed(SniffFailure.NoStream))
                    }

                    // The page itself did not come; a failed picture or script does not matter.
                    else -> {
                        if (text(reply, "errorText")?.takeIf { it != ABORTED } != null && !claimed.get()) {
                            finish(SniffResult.Failed(SniffFailure.NoStream))
                        }
                    }
                }
            }
        }
    }

    // MARK: Requests

    private fun onSessionEvent(
        session: String,
        method: String,
        params: JsonObject,
    ) {
        // Every request is held until it is answered, so the decision is made here and now, on the socket's thread, and only the
        // effects of it are handed on.
        if (method == "Fetch.requestPaused") {
            onPaused(session, params)
            return
        }
        post { handle(session, method, params) }
    }

    private fun onPaused(
        session: String,
        params: JsonObject,
    ) {
        val requestId = text(params, "requestId") ?: return
        val link = lease?.channel ?: return
        val asked = params["request"] as? JsonObject
        val url = text(asked, "url").orEmpty()
        val headers = asked?.get("headers") as? JsonObject
        val mainDocument = session == topSession && text(params, "resourceType") == DOCUMENT && text(params, "frameId") == mainFrameId
        val answer =
            when (passes(session, url, text(params, "resourceType").orEmpty(), mainDocument, headers)) {
                Fate.Pass -> {
                    link.call("Fetch.continueRequest", buildJsonObject { put("requestId", requestId) }, session)
                }

                Fate.PassWithReferer -> {
                    // The Referer of the entry is sent as it is written, as a WebView's own extra header is. A browser's own rules for
                    // a Referer would cut it to an origin, or drop it for a page that is not secure.
                    val sent = request.referer.orEmpty()
                    link.call("Fetch.continueRequest", withReferer(requestId, headers, sent), session)
                }

                Fate.Empty -> {
                    link.call("Fetch.fulfillRequest", emptyAnswer(requestId), session)
                }
            }
        answer.exceptionally { JsonObject(emptyMap()) }
    }

    /** What becomes of a request. [Empty] answers it with an empty 204, which is what ends an ad and a spent file. */
    private enum class Fate { Pass, PassWithReferer, Empty }

    private fun passes(
        session: String,
        url: String,
        type: String,
        mainDocument: Boolean,
        headers: JsonObject?,
    ): Fate {
        if (SniffBridge.isBridge(url)) {
            SniffBridge.read(url)?.let(::onReported)
            return Fate.Empty
        }
        if (claimed.get() || finished) return Fate.Empty
        if (mainDocument && !navigation.allows(url)) {
            onRefused()
            return Fate.Empty
        }
        // The first request of the page is the one the entry's Referer is for.
        val first = mainDocument && url == request.pageUrl && refererPending.compareAndSet(true, false)
        return when (val verdict = DesktopRequests.verdict(url, header(headers, "Accept"), type, pageHost)) {
            RequestVerdict.Pass -> {
                if (first) Fate.PassWithReferer else Fate.Pass
            }

            RequestVerdict.Block -> {
                Fate.Empty
            }

            is RequestVerdict.Media -> {
                // The Referer the request carries names the frame that asked (a cross site frame's origin).
                claim(verdict.media.copy(frameUrl = header(headers, "Referer")))
                Fate.Empty
            }
        }
    }

    // The request as it was, with its Referer set to [referer].
    private fun withReferer(
        requestId: String,
        headers: JsonObject?,
        referer: String,
    ): JsonObject {
        val others = headers?.entries.orEmpty().filterNot { it.key.equals("Referer", ignoreCase = true) }
        val all =
            others.map { (name, value) ->
                buildJsonObject {
                    put("name", name)
                    put("value", (value as? JsonPrimitive)?.contentOrNull.orEmpty())
                }
            } +
                buildJsonObject {
                    put("name", "Referer")
                    put("value", referer)
                }
        return buildJsonObject {
            put("requestId", requestId)
            put("headers", JsonArray(all))
        }
    }

    // A playlist the page's scripts found by its first bytes: judged as a request the run saw itself would be.
    private fun onReported(report: SniffBridge.Report) {
        if (claimed.get() || finished) return
        val verdict = SniffRequests.verdict(report.url, SniffScripts.PLAYLIST_TYPE, pageHost) as? RequestVerdict.Media ?: return
        claim(verdict.media.copy(frameUrl = report.frame.ifBlank { null }))
    }

    // A navigation the guards refused. During the first chain the page itself cannot be reached, so the run ends at once.
    private fun onRefused() {
        refused.incrementAndGet()
        if (navigation.firstChain) post { finish(SniffResult.Failed(SniffFailure.Blocked)) }
    }

    private fun claim(media: SniffedMedia) {
        if (!claimed.compareAndSet(false, true)) return
        post { complete(media) }
    }

    // The file is the answer. The cookies the browser holds for its host go with it; a browser that does not answer in time does not
    // hold the answer back.
    private fun complete(media: SniffedMedia) {
        if (finished) return
        val read =
            channel.call("Network.getCookies", buildJsonObject { put("urls", JsonArray(listOf(JsonPrimitive(media.url)))) }, topSession)
        read.orTimeout(settings.cookieMillis, TimeUnit.MILLISECONDS).whenComplete { reply, error ->
            val header = if (error == null) HostJson.cookieHeader(DevToolsReplies.cookies(reply?.toString())) else null
            post { finish(SniffResult.Found(listOf(media.copy(cookieHeader = header)))) }
        }
    }

    // MARK: Events

    private fun handle(
        session: String,
        method: String,
        params: JsonObject,
    ) {
        if (finished) return
        when (method) {
            "Page.frameNavigated" -> if (session == topSession) onFrameNavigated(params)

            "Page.loadEventFired" -> if (session == topSession) onLoaded()

            "Page.frameRequestedNavigation" -> if (session == topSession) onNavigationRequested(params)

            // A dialog has nobody to answer it: it is dismissed so the page's script goes on.
            "Page.javascriptDialogOpening" -> channel.call("Page.handleJavaScriptDialog", buildJsonObject { put("accept", false) }, session)

            "Target.attachedToTarget" -> onAttached(params)

            "Target.detachedFromTarget" -> text(params, "sessionId")?.let { forget(it) }

            "Inspector.targetCrashed" -> if (session == topSession) finish(SniffResult.Failed(SniffFailure.NoStream))
        }
    }

    private fun onFrameNavigated(params: JsonObject) {
        val frame = params["frame"] as? JsonObject ?: return
        if (frame["parentId"] == null) mainUrl = text(frame, "url").orEmpty()
    }

    private fun onNavigationRequested(params: JsonObject) {
        val url = text(params, "url").orEmpty()
        val onTheWeb = parseWebUrl(url) != null
        // An address that is not a web address (a custom scheme, `javascript:`, `intent:`) is refused as it is on the phones.
        if (!onTheWeb && !url.startsWith(BLANK) && text(params, "frameId") == mainFrameId) onRefused()
    }

    private fun onLoaded() {
        val url = mainUrl
        // The browser's own page for a load that failed: the page itself did not come.
        if (url.startsWith(ERROR_PAGE)) {
            if (!claimed.get()) finish(SniffResult.Failed(SniffFailure.NoStream))
            return
        }
        if (parseWebUrl(url) == null) return
        if (!pageLoaded) {
            pageLoaded = true
            navigation.settle(url)
        }
        if (!request.assisted) startPlayback()
    }

    private fun onAttached(params: JsonObject) {
        val child = text(params, "sessionId") ?: return
        val info = params["targetInfo"] as? JsonObject
        val type = text(info, "type").orEmpty()
        val waiting = (params["waitingForDebugger"] as? JsonPrimitive)?.booleanOrNull == true
        val borrowed = lease ?: return
        sessions += child
        channel.onEvents(child) { method, p -> onSessionEvent(child, method, p) }
        val steps =
            when (type) {
                // A frame of another site: set up like the page, minus what only the top has.
                "iframe", "page" -> setup(child, borrowed, top = false)

                // A worker has no page and no frames, but its requests are the page's: they are held and judged the same.
                else -> listOf(channel.call("Fetch.enable", everythingPatterns(), child))
            }
        // The target waits for this tab to be set up before it runs its first line, so a script of it never runs unobserved.
        CompletableFuture.allOf(*steps.toTypedArray()).handle { _, _ -> null }.thenRun {
            if (waiting) channel.call("Runtime.runIfWaitingForDebugger", null, child).exceptionally { JsonObject(emptyMap()) }
        }
    }

    private fun forget(session: String) {
        sessions -= session
        lease?.channel?.forget(session)
    }

    private fun onBrowserEvent(
        method: String,
        params: JsonObject,
    ) {
        when (method) {
            // A window the page opened: the run's page is the only one it wants.
            "Target.targetCreated" -> {
                val info = params["targetInfo"] as? JsonObject ?: return
                if (text(info, "type") == "page" && text(info, "openerId") == targetId && targetId.isNotEmpty()) {
                    text(info, "targetId")?.let { closeTarget(it) }
                }
            }

            "Target.targetDestroyed", "Target.targetCrashed" -> {
                if (text(params, "targetId") == targetId &&
                    targetId.isNotEmpty()
                ) {
                    // The viewer closing the window they were asked to work in is them giving up; a page that crashed gave no stream.
                    val ended =
                        if (request.assisted &&
                            method == "Target.targetDestroyed"
                        ) {
                            SniffFailure.Cancelled
                        } else {
                            SniffFailure.NoStream
                        }
                    post { finish(SniffResult.Failed(ended)) }
                }
            }

            "Browser.downloadWillBegin" -> {
                refused.incrementAndGet()
            }
        }
    }

    // MARK: Time

    private fun startPlayback() {
        lastStartAt = now()
        channel
            .call("Runtime.evaluate", buildJsonObject { put("expression", SniffScripts.start()) }, topSession)
            .exceptionally { JsonObject(emptyMap()) }
    }

    // One tick: start playback again when it has been a while, and read the page for a security check.
    private fun poll() {
        if (finished || reading || lease == null) return
        if (pageLoaded && now() - lastStartAt >= settings.startEveryMillis) startPlayback()
        reading = true
        val params =
            buildJsonObject {
                put("expression", PageScripts.SNAPSHOT)
                put("returnByValue", true)
            }
        channel
            .call("Runtime.evaluate", params, topSession)
            .orTimeout(settings.commandMillis, TimeUnit.MILLISECONDS)
            .whenComplete { reply, error ->
                post {
                    reading = false
                    onSnapshot(DevToolsReplies.evaluation(reply?.toString(), error))
                }
            }
    }

    // The title and length of the page, read by the rules of a security check. A check the page cannot clear by itself ends the run.
    private fun onSnapshot(read: Evaluation) {
        if (finished) return
        val snapshot = read.value?.let(HostJson::snapshot)
        showingCheck = snapshot != null && ChallengePage.isChallengeTitle(snapshot.title)
        val step =
            if (snapshot == null) {
                watch.onUnreadable(elapsed())
            } else {
                snapshot.events.forEach { watch.onProbe(it, elapsed()) }
                watch.onSnapshot(elapsed(), snapshot.title, snapshot.length)
            }
        if (step == ChallengeWatch.Step.GiveUpHidden && watch.needsPerson && showingCheck) finish(SniffResult.Failed(checkFailure()))
    }

    private fun onDeadline() {
        // A media request already claimed is about to end the run with its file; the clock does not take it away.
        if (claimed.get()) return
        finish(SniffResult.Failed(timeUp()))
    }

    private fun checkFailure(): SniffFailure.NeedsCheck {
        val current = parseWebUrl(mainUrl) ?: page
        return SniffFailure.NeedsCheck(current?.origin ?: request.pageUrl)
    }

    private fun timeUp(): SniffFailure {
        val origin = if (showingCheck) checkFailure().origin else null
        return SniffEnd.failure(origin, refused.get(), pageLoaded)
    }

    // MARK: End

    private fun finish(result: SniffResult) {
        if (finished && outcome.isCompleted) return
        finished = true
        tick?.cancel(false)
        deadline?.cancel(false)
        teardown()
        outcome.complete(result)
    }

    private fun teardown() {
        val borrowed = lease ?: return
        lease = null
        tick?.cancel(false)
        deadline?.cancel(false)
        stopBrowserEvents()
        val link = borrowed.channel
        sessions.toList().forEach { link.forget(it) }
        sessions.clear()
        if (targetId.isNotEmpty()) closeTarget(targetId, link)
        borrowed.close()
    }

    private fun closeTarget(
        id: String,
        link: CdpChannel? = lease?.channel,
    ) {
        link?.call("Target.closeTarget", buildJsonObject { put("targetId", id) })?.exceptionally { JsonObject(emptyMap()) }
    }

    // MARK: Helpers

    private fun post(task: () -> Unit) {
        try {
            executor.execute { guarded(task) }
        } catch (_: RejectedExecutionException) {
            // The run is over.
        }
    }

    // A task that throws would end the run silently and leave the engine waiting for its own timeout: the run ends with the cause.
    private fun guarded(task: () -> Unit) {
        try {
            task()
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errors.warn("The player page run failed: ${e::class.simpleName}: ${e.message.orEmpty()}")
            if (!outcome.isCompleted) finish(SniffResult.Failed(SniffFailure.NoStream))
        }
    }

    private fun <T> wait(future: CompletableFuture<T>): T =
        try {
            future.get(settings.commandMillis, TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.ExecutionException) {
            throw (e.cause as? Exception) ?: e
        } catch (e: java.util.concurrent.TimeoutException) {
            throw CdpException("The browser did not answer.", e)
        }

    private fun now(): Long = System.nanoTime() / NANOS_PER_MILLI

    private fun elapsed(): Long = now() - startedAt

    private fun everythingPatterns(): JsonObject =
        buildJsonObject {
            put(
                "patterns",
                JsonArray(
                    listOf(
                        buildJsonObject {
                            put("urlPattern", "*")
                            put("requestStage", "Request")
                        },
                    ),
                ),
            )
        }

    private fun emptyAnswer(requestId: String): JsonObject =
        buildJsonObject {
            put("requestId", requestId)
            put("responseCode", NO_CONTENT)
            put("responseHeaders", JsonArray(emptyList()))
        }

    private fun header(
        headers: JsonObject?,
        name: String,
    ): String? =
        headers
            ?.entries
            ?.firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.let { (it as? JsonPrimitive)?.contentOrNull }

    private fun text(
        from: JsonObject?,
        vararg path: String,
    ): String? {
        var current: JsonObject? = from
        for (key in path.dropLast(1)) current = current?.get(key) as? JsonObject
        return (current?.get(path.last()) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    }

    private companion object {
        const val BLANK = "about:blank"
        const val ERROR_PAGE = "chrome-error:"
        const val ABORTED = "net::ERR_ABORTED"
        const val DOCUMENT = "Document"
        const val LANGUAGES = "en-US,en"
        const val NO_CONTENT = 204
        const val NANOS_PER_MILLI = 1_000_000L
        const val VIEW_WIDTH = 1280
        const val VIEW_HEIGHT = 800
    }
}

/**
 * What a request is, as the browser reports it. The Android rules judge the address and the `Accept` header, which is all a WebView
 * gives. The browser also says what kind of request it is, and a request of the `Media` kind is a `<video>` or `<audio>` element
 * loading a file: whatever its address looks like, that is a file the page plays, so it counts as a video unless the address says it
 * is sound. This catches a player that loads `/stream?id=4` straight into its element, which the address and header cannot tell.
 */
internal object DesktopRequests {
    private val SOUND = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba")
    private const val MEDIA = "Media"
    private const val VIDEO_HINT = "video/*"

    fun verdict(
        url: String,
        accept: String?,
        resourceType: String,
        pageHost: String,
    ): RequestVerdict {
        val hint = if (resourceType == MEDIA && !isSound(url)) VIDEO_HINT else accept
        return SniffRequests.verdict(url, hint, pageHost)
    }

    private fun isSound(url: String): Boolean {
        val path = url.substringAfter("://").substringBefore('#').substringBefore('?')
        val tail = path.substringAfter('/', "").substringAfterLast('/')
        return '.' in tail && tail.substringAfterLast('.').lowercase() in SOUND
    }
}
