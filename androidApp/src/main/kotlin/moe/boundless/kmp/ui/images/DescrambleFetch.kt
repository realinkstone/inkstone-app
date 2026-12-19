package moe.boundless.kmp.ui.images

import coil3.network.HttpException
import coil3.network.NetworkClient
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequest
import okio.Buffer
import okio.ForwardingSink
import okio.Sink
import okio.buffer
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/** A scrambled picture could not be put back together, or its response was not usable. Carries a message safe to show. */
internal class DescrambleException(
    message: String,
) : IOException(message)

/**
 * The scrambled path of ADR 0011, and the only place a picture's bytes enter Kotlin: fetch the body with its response
 * headers, hand both to [gateway] on [gatewayContext] (never the main thread), and return the bytes it gives back for the
 * platform to decode. Nothing is cached: the result is decoded and dropped, as the ADR says.
 *
 * A status outside 200 to 299 throws Coil's [HttpException], the same failure the plain path gives. A body above
 * [maxBytes] throws before it is all in memory, because a source picks the address and must not be able to fill the heap.
 */
internal suspend fun fetchDescrambled(
    client: NetworkClient,
    request: ImageRequest,
    gateway: ImageDescrambleGateway,
    gatewayContext: CoroutineContext = Dispatchers.Default,
    maxBytes: Long = MAX_SCRAMBLED_BODY_BYTES,
): ByteArray {
    val body =
        client.executeRequest(NetworkRequest(url = request.url, headers = coilHeaders(request))) { response ->
            if (response.code !in SUCCESS_CODES) throw HttpException(response)
            val source = response.body ?: throw DescrambleException("The server sent no picture.")
            val buffer = Buffer()
            val capped = CappedSink(buffer, maxBytes).buffer()
            source.writeTo(capped)
            capped.flush()
            FetchedBody(buffer.readByteArray(), responseHeaders(response.headers.asMap()))
        }
    return when (val outcome = withContext(gatewayContext) { gateway.descramble(body.bytes, body.headers, request.recipe) }) {
        is Outcome.Success -> outcome.value
        is Outcome.Failure -> throw DescrambleException(outcome.error.message)
    }
}

/** The most a scrambled picture's response may be: far above any real page, far below what could hurt. */
internal const val MAX_SCRAMBLED_BODY_BYTES: Long = 64L * 1024 * 1024

private val SUCCESS_CODES = 200..299

private class FetchedBody(
    val bytes: ByteArray,
    val headers: Map<String, String>,
)

/** The request's headers in Coil's type, after the same filtering the plain path uses. */
internal fun coilHeaders(request: ImageRequest): NetworkHeaders {
    val builder = NetworkHeaders.Builder()
    for ((name, value) in networkHeaders(request)) builder.set(name, value)
    return builder.build()
}

/** Passes bytes on until the total passes [limit], then fails, so a long body is refused as it arrives. */
private class CappedSink(
    delegate: Sink,
    private val limit: Long,
) : ForwardingSink(delegate) {
    private var written = 0L

    override fun write(
        source: Buffer,
        byteCount: Long,
    ) {
        written += byteCount
        if (written > limit) throw DescrambleException("The picture is larger than the limit of $limit bytes.")
        super.write(source, byteCount)
    }
}
