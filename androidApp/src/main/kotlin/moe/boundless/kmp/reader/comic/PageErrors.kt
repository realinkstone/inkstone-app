package moe.boundless.kmp.reader.comic

import coil3.network.HttpException
import java.io.InterruptedIOException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Why a page did not load, in the few words a reader can use. */
internal enum class PageErrorKind {
    /** The device is offline or the host could not be reached. Worth retrying when the connection is back. */
    NoConnection,

    /** The host did not answer in time. */
    TimedOut,

    /** The host answered with an error status. */
    ServerError,

    /** Anything else: a picture that would not decode, a broken descramble. */
    Unknown,
}

/** Sorts a failure into the four reasons the page error line names. */
internal object PageErrors {
    private const val MAX_CAUSE_DEPTH = 6

    /** The reason for [error], looking down its causes: a timeout is a kind of I/O failure, so it is judged before the others. */
    fun kindOf(error: Throwable?): PageErrorKind {
        var current = error
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            when (current) {
                is SocketTimeoutException, is InterruptedIOException -> return PageErrorKind.TimedOut
                is UnknownHostException, is NoRouteToHostException, is SocketException -> return PageErrorKind.NoConnection
                is HttpException -> return PageErrorKind.ServerError
            }
            current = current.cause
            depth += 1
        }
        return PageErrorKind.Unknown
    }
}
