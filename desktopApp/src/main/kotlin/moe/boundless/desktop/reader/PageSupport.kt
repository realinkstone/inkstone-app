package moe.boundless.desktop.reader

import java.io.IOException
import java.io.InterruptedIOException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.http.HttpTimeoutException

/** The size in pixels of a picture as its header gives it, before anything is decoded. */
internal data class PageDims(
    val width: Int,
    val height: Int,
) {
    /** Width over height. */
    val aspect: Double get() = width.toDouble() / height
}

/** Why a page did not load, in the few words a reader can use. */
internal enum class PageErrorKind {
    /** The machine is offline or the host could not be reached. Worth trying again when the connection is back. */
    NoConnection,

    /** The host did not answer in time. */
    TimedOut,

    /** The host answered with an error status. */
    ServerError,

    /** Anything else: a picture that would not decode, a broken descramble. */
    Unknown,
    ;

    internal companion object {
        private const val MAX_CAUSE_DEPTH = 6

        /** The reason for [error], looking down its causes: a timeout is a kind of I/O failure, so it is judged before the others. */
        fun of(error: Throwable?): PageErrorKind {
            var current = error
            var depth = 0
            while (current != null && depth < MAX_CAUSE_DEPTH) {
                when (current) {
                    is PageHttpException -> return ServerError
                    is SocketTimeoutException, is HttpTimeoutException, is InterruptedIOException -> return TimedOut
                    is UnknownHostException, is NoRouteToHostException, is SocketException -> return NoConnection
                }
                current = current.cause
                depth += 1
            }
            return Unknown
        }
    }
}

/** A page answered with an error status. */
internal class PageHttpException(
    val status: Int,
) : IOException("The page answered $status.")

/** How many bytes of a page have come, and how many there will be when the host said. */
internal data class PageFetchProgress(
    val loaded: Long,
    val total: Long?,
)
