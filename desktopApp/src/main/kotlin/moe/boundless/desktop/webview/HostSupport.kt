package moe.boundless.desktop.webview

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.ErrorLog
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * The one thread every state machine of the host runs on, and its clock. The shared code calls the host from any thread and a page
 * calls back from the browser's own, so each run moves its work here and never needs a lock. A test replaces it with a clock it winds.
 */
internal interface HostScheduler {
    fun now(): Long

    fun post(task: () -> Unit)

    fun postDelayed(
        delayMillis: Long,
        task: () -> Unit,
    ): Cancellable
}

internal class ThreadScheduler(
    name: String,
) : HostScheduler {
    private val executor: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { runnable -> Thread(runnable, name).apply { isDaemon = true } }

    override fun now(): Long = System.nanoTime() / NANOS_PER_MILLI

    override fun post(task: () -> Unit) {
        runCatching { executor.execute(guarded(task)) }
    }

    override fun postDelayed(
        delayMillis: Long,
        task: () -> Unit,
    ): Cancellable {
        val handle = runCatching { executor.schedule(guarded(task), delayMillis, TimeUnit.MILLISECONDS) }.getOrNull()
        return Cancellable { handle?.cancel(false) }
    }

    // A task that throws would end its run silently, and the shared code would wait for its own timeout. The error is not hidden: it
    // goes to the uncaught handler, which the app's crash hook writes to the journal.
    private fun guarded(task: () -> Unit): Runnable =
        Runnable {
            try {
                task()
            } catch (e: Throwable) {
                Thread.currentThread().uncaughtExceptionHandler?.uncaughtException(Thread.currentThread(), e)
            }
        }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}

/** What every run needs from the host: the pages, the thread, the agent, whether the app is on screen, and where to say what went wrong. */
internal class HostContext(
    val pages: BrowserPages,
    val scheduler: HostScheduler,
    val userAgent: String,
    val appVisible: () -> Boolean,
    val errors: ErrorLog,
) {
    /** The agent to ask a page to present: null when [asked] is blank or already the browser's own. */
    fun agentOverride(asked: String): String? = asked.takeIf { it.isNotBlank() && it != userAgent }
}

/** One read of a page while a check loads. */
internal class Snapshot(
    val title: String,
    val length: Int,
    val events: List<String>,
)

/** Reads of the small JSON the page scripts return, and the few address and cookie rules the runs share. */
internal object HostJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun snapshot(text: String): Snapshot? =
        parseObject(text)?.let { read ->
            Snapshot(
                title = string(read, "t").orEmpty(),
                length = read["l"]?.jsonPrimitive?.int ?: 0,
                events = array(read, "e").mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() },
            )
        }

    /** The reports a script queued: pairs of kind and text, in the order they came. */
    fun reports(text: String): List<Pair<String, String>> =
        runCatching {
            json.parseToJsonElement(text).jsonArray.mapNotNull { entry ->
                val pair = entry.jsonArray
                if (pair.size < 2) null else pair[0].jsonPrimitive.content to pair[1].jsonPrimitive.content
            }
        }.getOrDefault(emptyList())

    fun parseObject(text: String): JsonObject? = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()

    fun string(
        read: JsonObject,
        key: String,
    ): String? = runCatching { read[key]?.jsonPrimitive?.content }.getOrNull()

    private fun array(
        read: JsonObject,
        key: String,
    ): JsonArray = runCatching { read[key]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())

    /** `name=value; name=value`, or null when there is no cookie. */
    fun cookieHeader(cookies: List<BrowserCookie>?): String? =
        cookies?.takeIf { it.isNotEmpty() }?.joinToString("; ") { "${it.name}=${it.value}" }

    /** The scheme, host and port of [url] without a path, or null when it has none. */
    fun originOf(url: String): String? =
        runCatching {
            val uri = URI(url)
            val scheme = uri.scheme ?: return null
            val host = uri.host ?: return null
            if (uri.port > 0) "$scheme://$host:${uri.port}" else "$scheme://$host"
        }.getOrNull()

    fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

    /** Whether [current] is the page [asked] for: the same host and the same path, ignoring a closing slash. */
    fun sameDocument(
        current: String?,
        asked: String,
    ): Boolean {
        if (current == null) return false
        return runCatching {
            val a = URI(current)
            val b = URI(asked)
            a.host.equals(b.host, ignoreCase = true) && a.path.orEmpty().trimEnd('/') == b.path.orEmpty().trimEnd('/')
        }.getOrDefault(false)
    }
}

/** Records [message] as a warning, the way the host tells the reader's error log that a browser could not do its job. */
internal fun ErrorLog.warn(message: String) = record(message, moe.boundless.core.common.LogLevel.Warning)
