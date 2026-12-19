package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/** [HttpFetcher] backed by Ktor, using the platform's own engine: OkHttp on Android, NSURLSession on Apple. */
public class KtorHttpFetcher internal constructor(
    private val client: HttpClient,
    private val connectionLost: (Throwable) -> Boolean,
) : HttpFetcher {
    public constructor(client: HttpClient) : this(client, ::connectionWasLost)

    override suspend fun getText(url: String): Outcome<HttpTextResponse> = fetch(url, null)

    override suspend fun getText(
        url: String,
        maxBytes: Long,
    ): Outcome<HttpTextResponse> = fetch(url, maxBytes)

    private suspend fun fetch(
        url: String,
        maxBytes: Long?,
    ): Outcome<HttpTextResponse> =
        try {
            readAgainIfLost(url, maxBytes)?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.Network(HttpFetcher.TOO_LARGE))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Network(readableFailure(failure.message) ?: "The request failed."))
        }

    // A GET changes nothing, so one whose kept connection had died is read once more (see [connectionWasLost]).
    private suspend fun readAgainIfLost(
        url: String,
        maxBytes: Long?,
    ): HttpTextResponse? =
        try {
            read(url, maxBytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            if (!connectionLost(failure)) throw failure
            read(url, maxBytes)
        }

    // Null when the body is longer than [maxBytes]. The read stops one byte past the cap, whatever the headers claimed.
    private suspend fun read(
        url: String,
        maxBytes: Long?,
    ): HttpTextResponse? {
        val response = client.get(url)
        if (maxBytes == null) return HttpTextResponse(status = response.status.value, body = response.bodyAsText())
        if ((response.headers["Content-Length"]?.toLongOrNull() ?: 0L) > maxBytes) return null
        val channel = response.bodyAsChannel()
        val out = Buffer()
        val chunk = ByteArray(READ_CHUNK)
        while (true) {
            val read = channel.readAvailable(chunk, 0, chunk.size)
            if (read < 0) break
            out.write(chunk, 0, read)
            if (out.size > maxBytes) return null
        }
        return HttpTextResponse(status = response.status.value, body = out.readByteArray().decodeToString())
    }

    private companion object {
        const val READ_CHUNK = 8 * 1024
    }
}
