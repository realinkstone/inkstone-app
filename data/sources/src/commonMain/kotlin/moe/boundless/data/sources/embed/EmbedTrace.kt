package moe.boundless.data.sources.embed

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import moe.boundless.core.common.AppError
import kotlin.coroutines.CoroutineContext

/**
 * What became of one embed entry, for the debug device sweep. [via] is the resolver's name, `sniffer` for the web view, or `none` when
 * nothing tried it; [outcome] is `found`, `pending`, `no-resolver`, `no-stream`, `timeout`, `blocked`, `needs-check`, `unsupported`
 * or `network`. [streamUrls] are the addresses a `found` entry led to, so a stream can be traced back to the entry it came from.
 */
public class EmbedTraceEntry(
    public val pageHost: String,
    public val label: String,
    public val server: String?,
    public val via: String,
    public val outcome: String,
    public val millis: Long,
    public val streamUrls: List<String>,
)

/**
 * Collects an [EmbedTraceEntry] for every embed entry opened inside the coroutine it is part of (`withContext(EmbedTrace())`). Nothing
 * collects unless a caller puts one in the context, so the app itself never pays for it.
 */
public class EmbedTrace : CoroutineContext.Element {
    override val key: CoroutineContext.Key<*> get() = Key

    private val noted = MutableStateFlow<List<EmbedTraceEntry>>(emptyList())

    /** The entries noted so far, in the order they finished. */
    public val entries: List<EmbedTraceEntry> get() = noted.value

    internal fun note(entry: EmbedTraceEntry) {
        noted.update { it + entry }
    }

    public companion object Key : CoroutineContext.Key<EmbedTrace>
}

internal suspend fun currentEmbedTrace(): EmbedTrace? = currentCoroutineContext()[EmbedTrace.Key]

/** The outcome word of what a resolver lookup gave. */
internal fun traceOutcome(result: EmbedResult): String =
    when (result) {
        is EmbedResult.Streams -> "found"
        is EmbedResult.Pending -> "pending"
        is EmbedResult.NoResolver -> "no-resolver"
        is EmbedResult.Skipped -> traceOutcome(result.error)
    }

internal fun traceOutcome(error: AppError): String =
    when {
        error is AppError.Challenge -> "needs-check"
        error is AppError.Blocked -> "blocked"
        error is AppError.Network || error is AppError.Http -> "network"
        error.message.contains("not a web address", ignoreCase = true) -> "unsupported"
        else -> "no-stream"
    }
