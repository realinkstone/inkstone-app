package moe.boundless.data.sources.engine

import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.SourceLimits

/**
 * Turns every way a source can fail into the `AppError` of the design document, "Error mapping", and writes it to the
 * error log. The engine is the one recorder of load and call failures, so a screen gets them without doing anything. The
 * `AppError` message names the source as the reader knows it, the log keeps the id.
 */
internal class EngineErrors(
    private val sourceId: String,
    private val sourceName: String,
    private val hostPolicy: HostPolicy,
    private val errorLog: ErrorLog,
) {
    fun loadFailed(detail: String): AppError {
        errorLog.record("Extension \"$sourceId\" failed to load: $detail", source = sourceId)
        return AppError.Source("$sourceName failed to load: $detail")
    }

    /** The source loaded and is usable, but its code or its constructor reported an error on the way. */
    fun loadedWithError(detail: String) {
        errorLog.record("Extension \"$sourceId\" reported an error while loading: $detail", LogLevel.Warning, source = sourceId)
    }

    fun missingMethods(): AppError {
        errorLog.record("Extension \"$sourceId\" does not export a Source class with the required methods.", source = sourceId)
        return AppError.Source("$sourceName does not export a Source class with the required methods.")
    }

    fun unavailable(): AppError {
        errorLog.record("Extension \"$sourceId\" is no longer available.")
        return AppError.NotFound("$sourceName is no longer available.")
    }

    fun threwSynchronously(
        method: String,
        detail: String,
    ): AppError {
        errorLog.record("Extension \"$sourceId\".$method threw synchronously: $detail", source = sourceId)
        return failed(detail)
    }

    fun timedOut(method: String): AppError {
        errorLog.record(
            "Extension \"$sourceId\".$method failed: no answer within ${SourceLimits.engineCall.inWholeSeconds} seconds",
            source = sourceId,
        )
        return AppError.Network("$sourceName did not answer in time.")
    }

    fun unreadable(method: String): AppError {
        errorLog.record("Extension \"$sourceId\".$method failed: the result is not valid JSON", source = sourceId)
        return AppError.Parse("$sourceName returned something the app cannot read for $method.")
    }

    /**
     * The failure a `settle` message reports. `blocked` and `notFound` carry only text. `challenge` becomes
     * [AppError.Challenge] only when its origin passes [HostPolicy.verifiedChallengeOrigin], and then with the origin
     * that call returned, never the script's text. A source can throw such an object itself, so any other case, a
     * missing origin included, is a plain [AppError.Source].
     */
    suspend fun fromThrow(
        method: String,
        threw: CallSettlement.Threw,
    ): AppError {
        val stack = threw.stack?.let { "\n$it" }.orEmpty()
        errorLog.record("Extension \"$sourceId\".$method failed: ${threw.message}$stack", source = sourceId)
        return when (HostErrorKind.fromWire(threw.kind)) {
            HostErrorKind.Blocked -> {
                AppError.Blocked(threw.message)
            }

            HostErrorKind.NotFound -> {
                AppError.NotFound(threw.message)
            }

            HostErrorKind.Challenge -> {
                hostPolicy.verifiedChallengeOrigin(sourceId, threw.origin)?.let { AppError.Challenge(it, threw.message) }
                    ?: failed(threw.message)
            }

            HostErrorKind.Source, null -> {
                failed(threw.message)
            }
        }
    }

    private fun failed(message: String): AppError =
        AppError.Source("$sourceName failed: ${if (isRunaway(message)) RUNAWAY_MESSAGE else message}")

    /** A host channel handler broke its promise not to throw. The script gets a plain refusal. */
    fun handlerBroke(
        channel: String,
        detail: String?,
    ) {
        errorLog.record("Extension \"$sourceId\" host channel $channel failed: ${detail ?: "unknown error"}", LogLevel.Warning)
    }

    internal companion object {
        private const val RUNAWAY_MESSAGE = "The script ran too long and was stopped."

        /**
         * Whether a failure means the runtime stopped a runaway script. QuickJS cannot resume what it stopped, so the call
         * that script belonged to may never settle. The runtime says so with its own sentence, or with the bare word
         * `interrupted` when the stop reached the script as an exception; a message a source chose is neither.
         */
        fun isRunaway(message: String): Boolean = message == "interrupted" || message.startsWith("The script ran too long")
    }
}
