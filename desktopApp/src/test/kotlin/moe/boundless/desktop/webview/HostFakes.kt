package moe.boundless.desktop.webview

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver

/** A clock the test winds. A task runs when time reaches it, in the order of its time and then of its posting. */
internal class ManualScheduler : HostScheduler {
    private class Task(
        val at: Long,
        val order: Long,
        val body: () -> Unit,
    ) {
        var cancelled = false
    }

    private var time = 0L
    private var counter = 0L
    private val tasks = mutableListOf<Task>()

    override fun now(): Long = time

    override fun post(task: () -> Unit) {
        tasks += Task(time, counter++, task)
    }

    override fun postDelayed(
        delayMillis: Long,
        task: () -> Unit,
    ): Cancellable {
        val entry = Task(time + delayMillis, counter++, task)
        tasks += entry
        return Cancellable { entry.cancelled = true }
    }

    /** Runs what is due now, and what that posts, until nothing is left that is due. */
    fun settle() = advance(0)

    /** Moves the clock forward by [millis], running every task that falls due on the way. */
    fun advance(millis: Long) {
        val target = time + millis
        while (true) {
            val next = tasks.filter { !it.cancelled && it.at <= target }.minWithOrNull(compareBy<Task>({ it.at }, { it.order })) ?: break
            tasks.remove(next)
            time = maxOf(time, next.at)
            next.body()
        }
        time = target
        tasks.removeAll { it.cancelled }
    }
}

/** A page the test scripts: what it answers to a script, what it holds, and what the host did to it, in order. */
internal class FakePage(
    val spec: PageSpec,
    val listener: PageListener,
    private val answer: (String) -> Evaluation,
) : BrowserPage {
    val log = mutableListOf<String>()
    var cookies: List<BrowserCookie>? = emptyList()
    var closed = false
    var shownAs: WindowSpec? = null
    var hintShown: String? = null
    var documentStartScripts = mutableListOf<String>()
    val evaluated = mutableListOf<String>()

    override fun load(url: String) {
        log += "load $url"
    }

    override fun loadHtml(
        html: String,
        baseUrl: String,
    ) {
        log += "loadHtml $baseUrl"
    }

    override fun runAtDocumentStart(
        script: String,
        done: (Boolean) -> Unit,
    ) {
        log += "documentStart"
        documentStartScripts += script
        done(true)
    }

    override fun evaluate(
        script: String,
        done: (Evaluation) -> Unit,
    ) {
        evaluated += script
        done(answer(script))
    }

    override fun cookies(
        origin: String,
        done: (List<BrowserCookie>?) -> Unit,
    ) {
        log += "cookies $origin"
        done(cookies)
    }

    override fun show(window: WindowSpec) {
        log += "show ${window.kind}"
        shownAs = window
    }

    override fun setHint(text: String?) {
        hintShown = text
    }

    override fun close() {
        closed = true
        log += "close"
    }
}

/** Makes [FakePage]s and keeps them, with the answer each should give to a script. */
internal class FakePages(
    private val answer: (FakePage, String) -> Evaluation,
) : BrowserPages {
    val pages = mutableListOf<FakePage>()
    var cleared: Boolean? = null
    var clearResult = true

    override fun create(
        spec: PageSpec,
        listener: PageListener,
    ): BrowserPage {
        lateinit var made: FakePage
        made = FakePage(spec, listener) { script -> answer(made, script) }
        pages += made
        return made
    }

    override fun clearData(done: (Boolean) -> Unit) {
        cleared = clearResult
        done(clearResult)
    }
}

/** The errors the host recorded. */
internal class RecordingErrorLog : ErrorLog {
    val lines = mutableListOf<String>()

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        lines += message
    }
}

/** A challenge solver that answers each request as the test says, and remembers it. */
internal class FakeChallengeSolver(
    var result: ChallengeResult = ChallengeResult(solved = false),
) : ChallengeSolver {
    val requests = mutableListOf<ChallengeRequest>()
    var cancelled = false
    private val answered = mutableListOf<() -> Unit>()
    override val pendingOrigins: StateFlow<Set<String>> = MutableStateFlow(emptySet())

    override fun solve(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        requests += request
        answered += { callback.onResult(result) }
        return Cancellable { cancelled = true }
    }

    /** Answers every request waiting. */
    fun answerAll() {
        val waiting = answered.toList()
        answered.clear()
        waiting.forEach { it() }
    }
}
