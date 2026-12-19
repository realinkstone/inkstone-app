package moe.boundless.core.network

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.time.TimeSource

/** What a connection test found. */
public sealed interface ConnectionTestResult {
    /** The server answered, in [millis] milliseconds. Any HTTP answer counts as reachable. */
    public data class Connected(
        val millis: Long,
    ) : ConnectionTestResult

    /** No answer came, and [message] says why in the reader's words. */
    public data class Failed(
        val message: String,
    ) : ConnectionTestResult
}

/** One request to the app's own server, made the way the app makes them, to tell the reader whether the app can reach the internet. */
public interface ConnectionTester {
    public suspend fun test(): ConnectionTestResult
}

internal class TransportConnectionTester(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val target: String = TARGET,
) : ConnectionTester {
    override suspend fun test(): ConnectionTestResult {
        val started = TimeSource.Monotonic.markNow()
        val request =
            TransportRequest(method = "GET", url = target, headers = mapOf("User-Agent" to userAgent), timeoutMillis = TIMEOUT_MILLIS)
        return when (val answer = transport.execute(request)) {
            is Outcome.Success -> ConnectionTestResult.Connected(started.elapsedNow().inWholeMilliseconds)
            is Outcome.Failure -> ConnectionTestResult.Failed(wording(answer.error))
        }
    }

    internal companion object {
        const val TARGET = "https://boundless.moe"
        const val TIMEOUT_MILLIS = 10_000L
        const val TIMED_OUT = "The connection timed out."
        const val SECURE = "A secure connection could not be made."

        /** The reader's words for a failure: a timeout, a refused secure connection, or no connection at all. */
        fun wording(error: AppError): String {
            val text = error.message
            return when {
                TIMEOUT_WORDS.any { text.contains(it, ignoreCase = true) } -> TIMED_OUT
                SECURE_WORDS.any { text.contains(it, ignoreCase = true) } -> SECURE
                else -> "No connection. $text".trim()
            }
        }

        private val TIMEOUT_WORDS = listOf("timeout", "timed out")
        private val SECURE_WORDS = listOf("ssl", "tls", "handshake", "certificate")
    }
}
