package moe.boundless.data.tracking

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.security.SecureRandomBytes
import moe.boundless.core.testing.FakeHttpTransport

/** A random source that counts up, so a verifier is the same on every run. */
internal class CountingRandom : SecureRandomBytes {
    private var next = 0

    override fun bytes(count: Int): ByteArray = ByteArray(count) { (next++ % 251).toByte() }
}

internal const val AGENT = "BoundlessTest/1"

/** The value of a success, or a failed assertion. */
internal fun <T> Outcome<T>.value(): T {
    check(this is Outcome.Success) { "expected success but got $this" }
    return value
}

internal fun Outcome<*>.error(): AppError {
    check(this is Outcome.Failure) { "expected a failure but got $this" }
    return error
}

/** A transport that answers each request in turn from [answers], and remembers them. */
internal fun scripted(vararg answers: Pair<Int, String>): FakeHttpTransport {
    var index = 0
    return FakeHttpTransport { _: TransportRequest ->
        val (status, body) = answers[minOf(index++, answers.size - 1)]
        FakeHttpTransport.ok(body, status)
    }
}
