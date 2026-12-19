package moe.boundless.data.sources.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsLibraries
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.model.SourceFeed
import moe.boundless.data.sources.SourceLimits
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * One loaded source on its own [JsRuntime]. It owns the call lifecycle (admission, timeout, cancellation, a close that
 * waits for the calls in flight), reads the script's outbox through an [OutboxPump] and routes each message: `settle`,
 * `console` and `timer` here, every other channel to its [HostChannelHandler] in a coroutine of its own.
 *
 * Created by [JsSourceEngineLoader], which calls [start] once.
 */
internal class JsSourceEngine(
    override val sourceId: String,
    private val sourceName: String,
    private val runtime: JsRuntime,
    private val services: HostServices,
    handlers: List<HostChannelHandler>,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    console: ConsoleSink,
) : SourceEngine {
    private val errors = EngineErrors(sourceId, sourceName, services.hostPolicy, services.errorLog)
    private val registry = CallRegistry()
    private val context = HostContext(sourceId, sourceName, services, KnownHeaders())
    private val slowCalls = SlowCalls(sourceId, services.errorLog, clock)
    private val handlerByChannel = handlers.associateBy { it.channel }
    private val consoleRelay = ConsoleRelay(sourceId, sourceName, services.errorLog, console, ConsoleLogGate(clock))
    private val scope =
        CoroutineScope(
            SupervisorJob() + dispatchers.default +
                CoroutineExceptionHandler { _, failure -> errors.handlerBroke("engine", failure.message) },
        )
    private val pump = OutboxPump(runtime, ::route)
    private val timers =
        EngineTimers(scope, dispatchers.default, onStorm = ::timersRanAway) { timerId -> resume(EnginePrelude.fire(timerId), "timer.js") }
    private var declaredFeeds: List<SourceFeed> = emptyList()

    /** Set when a call timed out or was cancelled: what its script scheduled may still be running when the engine goes idle. */
    @Volatile
    private var cutShort = false

    @Volatile
    private var dead = false

    /** Calls in a row cut short by their caller on a runtime that cannot stop a script, reset by a call that answers. */
    private val cutStreak = MutableStateFlow(0)

    /** Admits [MAX_HANDLERS] host requests at once, so a script that fires thousands cannot flood the engine's own work. */
    private val handlerSlots = Semaphore(MAX_HANDLERS)

    override val feeds: List<SourceFeed> get() = declaredFeeds

    override val isDead: Boolean get() = dead

    /**
     * Evaluates the prelude, the libraries and the source, and checks the `Source` class. Failure leaves the engine to be
     * [abandon]ed.
     *
     * The source's own evaluate is judged by what it left behind, as the Flutter app did: QuickJS fails an evaluate that
     * leaves a promise rejection unhandled even though the script went on to export a perfectly good class, so an error
     * from the source or from its constructor fails the load only when the `Source` class is then not usable.
     */
    suspend fun start(spec: SourceEngineSpec): Outcome<Unit> {
        val libraries: List<Pair<String, () -> String>> =
            buildList {
                add("prelude.js" to { EnginePrelude.bridge(spec.settings) })
                if (LibraryNeeds.cheerio(spec.sourceCode)) add("cheerio.slim.js" to JsLibraries::cheerio)
                if (LibraryNeeds.cryptoJs(spec.sourceCode)) add("cryptojs.slim.js" to JsLibraries::cryptoJs)
            }
        for ((name, script) in libraries) {
            val result = pump.run(script(), name)
            if (result is Outcome.Failure) return Outcome.Failure(errors.loadFailed(result.error.message))
        }
        val loaded = pump.run(spec.sourceCode + SOURCE_TAIL, "${spec.sourceId}/index.js")
        val constructed = pump.run(EnginePrelude.READY_CHECK, "ready.js")
        val ready =
            when (constructed) {
                is Outcome.Success -> constructed.value == "true"
                is Outcome.Failure -> (pump.run(EnginePrelude.CHECK_SOURCE, "ready.js") as? Outcome.Success)?.value == "true"
            }
        val detail = (loaded as? Outcome.Failure)?.error?.message ?: (constructed as? Outcome.Failure)?.error?.message
        if (!ready) return Outcome.Failure(detail?.let(errors::loadFailed) ?: errors.missingMethods())
        detail?.let(errors::loadedWithError)
        declaredFeeds = (pump.run(EnginePrelude.FEEDS, "feeds.js") as? Outcome.Success)?.value?.let(::parseFeeds).orEmpty()
        return Outcome.Success(Unit)
    }

    /** Releases a half started engine at once. Nothing can be in flight before [start] has succeeded. */
    suspend fun abandon() {
        if (registry.requestClose()) release()
    }

    override suspend fun hasMethod(name: String): Boolean {
        if (registry.isClosing()) return false
        val result = runtime.evaluate(EnginePrelude.hasMethod(name), "hasMethod.js")
        return (result as? Outcome.Success)?.value == "true"
    }

    override suspend fun call(
        method: String,
        args: List<JsonElement?>,
    ): Outcome<JsonElement?> {
        val admission = registry.admit() ?: return Outcome.Failure(errors.unavailable())
        val began = clock.now()
        val before = spentSoFar()
        var answered = false
        var timedOut = false
        var cancelledCall = false
        try {
            val outcome = withTimeoutOrNull(SourceLimits.engineCall) { execute(admission, method, args) }
            answered = outcome != null
            if (answered) cutStreak.value = 0
            if (!answered) {
                timedOut = true
                cutShort = true
            }
            return outcome ?: Outcome.Failure(errors.timedOut(method))
        } catch (cancelled: CancellationException) {
            cutShort = true
            cancelledCall = true
            throw cancelled
        } finally {
            withContext(NonCancellable) {
                slowCalls.report(method, clock.now() - began, spentSoFar() - before, answered)
                // A script that cannot be stopped may hold the runtime for good: nothing more is asked of it, the callers waiting
                // on it are released, and the next call is answered by a fresh engine.
                if (timedOut && !runtime.canInterrupt) {
                    retire()
                } else if (cancelledCall && !runtime.canInterrupt) {
                    // A caller that walks away may have left a looping script holding the runtime: a second one in a row, or one
                    // after a long wait, retires the engine so later calls get a fresh one.
                    val streak = cutStreak.updateAndGet { it + 1 }
                    if (streak >= CUT_LIMIT || clock.now() - began > LONG_CALL) retire()
                }
                if (registry.finish(admission.id)) {
                    release()
                } else if (cutShort && registry.inFlightCount() == 0) {
                    // Nobody waits for what the cut short call scheduled: its timers stop, so a loop of them cannot go on for good.
                    cutShort = false
                    timers.cancelAll()
                }
            }
        }
    }

    /** What the host has spent on this engine's requests and what its script has run, since the engine began. */
    private fun spentSoFar(): Waits = context.ledger.read() + Waits(scriptMillis = pump.scriptMillis)

    private suspend fun execute(
        admission: CallRegistry.Admission,
        method: String,
        args: List<JsonElement?>,
    ): Outcome<JsonElement?> {
        val started = pump.run(EnginePrelude.invoke(admission.id, method, args), "$method.js")
        if (started is Outcome.Failure && !admission.result.isCompleted && stopped(started.error.message, admission)) {
            return Outcome.Failure(errors.threwSynchronously(method, started.error.message))
        }
        return when (val settled = admission.result.await()) {
            is CallSettlement.Returned -> decode(method, settled.json)
            is CallSettlement.Threw -> Outcome.Failure(errors.fromThrow(method, settled))
            CallSettlement.Abandoned -> Outcome.Failure(errors.timedOut(method))
        }
    }

    /** Refuses new calls, releases the callers in flight with a timeout and lets the runtime go when the last one has ended. */
    private suspend fun retire() {
        dead = true
        registry.failAll(CallSettlement.Abandoned)
        registry.requestClose()
    }

    /** A script's timers ran away: the calls in flight can no longer be waited for, as with a runaway script. */
    private suspend fun timersRanAway(reason: String) {
        cutShort = true
        registry.failAll(CallSettlement.Threw(reason, stack = null, kind = null, origin = null))
    }

    /**
     * Whether a failed start of [admission]'s call ended it. It did when the runtime stopped a runaway script, or when the
     * method never got to its first await. Otherwise the failure was a stray unhandled rejection and the call goes on.
     *
     * The check reads the outbox too: a call that finished in the meantime has deleted its marker, and its `settle` is
     * only seen once read.
     */
    private suspend fun stopped(
        message: String,
        admission: CallRegistry.Admission,
    ): Boolean {
        if (EngineErrors.isRunaway(message)) return true
        val entered = pump.run(EnginePrelude.entered(admission.id), "entered.js")
        if (admission.result.isCompleted) return false
        return (entered as? Outcome.Success)?.value != "true"
    }

    /**
     * Runs a script that continues the source's promises. A runaway continuation is stopped by the runtime and the call it
     * belonged to can never settle, so the calls in flight fail now and not when their timeout runs out. Any other failure
     * is a stray unhandled rejection, which QuickJS reports as a failed evaluate and the source does not care about.
     */
    private suspend fun resume(
        script: String,
        name: String,
    ) {
        val outcome = pump.run(script, name)
        if (outcome is Outcome.Failure && EngineErrors.isRunaway(outcome.error.message)) {
            registry.failAll(CallSettlement.Threw(outcome.error.message, stack = null, kind = null, origin = null))
        }
    }

    private fun decode(
        method: String,
        json: String?,
    ): Outcome<JsonElement?> {
        if (json == null) return Outcome.Success(null)
        val element =
            try {
                Json.parseToJsonElement(json)
            } catch (_: SerializationException) {
                return Outcome.Failure(errors.unreadable(method))
            }
        return Outcome.Success(element.takeUnless { it is JsonNull })
    }

    override suspend fun knownHeaders(origin: String): Map<String, String>? = context.knownHeaders.forOrigin(origin)

    override suspend fun close() {
        if (registry.requestClose()) release()
    }

    /** Runs once, from whichever of [close], [abandon] or the last ending call saw the engine become idle. */
    private suspend fun release() {
        withContext(NonCancellable) {
            pump.close()
            scope.cancel()
        }
    }

    private suspend fun route(message: HostMessage) {
        when (message.channel) {
            HostChannels.SETTLE -> {
                timers.noteHostWork()
                settle(message.payload)
            }

            HostChannels.CONSOLE -> {
                consoleRelay.relay(message.payload)
            }

            HostChannels.TIMER -> {
                timers.handle(message.payload)
            }

            else -> {
                handlerByChannel[message.channel]?.let {
                    timers.noteHostWork()
                    launchHandler(it, message.payload)
                }
            }
        }
    }

    private suspend fun settle(payload: JsonObject) {
        val callId = payload.wholeNumberOrNull("callId") ?: return
        registry.settle(callId, CallSettlement.from(payload))
    }

    private fun launchHandler(
        handler: HostChannelHandler,
        payload: JsonObject,
    ) {
        scope.launch(dispatchers.io) {
            val reply =
                try {
                    handlerSlots.withPermit { handler.handle(payload, context) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (
                    @Suppress("TooGenericExceptionCaught") failure: Exception,
                ) {
                    errors.handlerBroke(handler.channel, failure.message)
                    HostReply.Reject(HostErrorKind.Source, "The app could not complete the request.")
                }
            deliver(payload, reply)
        }
    }

    /** Answers the script. A reply for an engine that has been released finds a closed runtime and is dropped there. */
    private suspend fun deliver(
        payload: JsonObject,
        reply: HostReply,
    ) {
        val id = payload.wholeNumberOrNull("id") ?: return
        val script =
            when (reply) {
                HostReply.None -> return
                is HostReply.Resolve -> EnginePrelude.settle(id, ok = true, value = reply.value)
                is HostReply.Reject -> EnginePrelude.reject(id, reply.kind, reply.message, reply.origin)
            }
        resume(script, "reply.js")
    }

    private companion object {
        /**
         * Ends the source with a statement whose value is `undefined`. QuickJS hands the value of a script's last
         * statement to Kotlin and fails on a circular object or a symbol, which `module.exports.default = module.exports`
         * would otherwise produce at the end of a source.
         */
        const val SOURCE_TAIL = "\n;void 0;"

        /** Most host requests of one engine in flight at once. */
        const val MAX_HANDLERS = 16

        /** Cut short calls in a row that retire an engine whose runtime cannot be stopped. */
        const val CUT_LIMIT = 2

        val LONG_CALL = 30.seconds
    }
}
