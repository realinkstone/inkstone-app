package moe.boundless.data.metadata

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import kotlin.coroutines.cancellation.CancellationException

private const val BASE = "https://api.mangabaka.org"
private const val SEARCH_LIMIT = 10
private const val NOT_FOUND = 404
private const val HEX = "0123456789ABCDEF"
private const val ASCII_LIMIT = 128

/** The anonymous reads of MangaBaka: a search by name and the full record of one series. */
internal class MangaBakaApi(
    private val transport: HttpTransport,
    private val userAgent: String,
) {
    /** The series that match [query], best first. [novel] asks for novels only, otherwise they are left out. */
    suspend fun search(
        query: String,
        novel: Boolean,
    ): Outcome<List<MatchCandidate>> {
        val type = if (novel) "type=novel" else "type_not=novel"
        return when (val body = get("$BASE/v1/series/search?q=${encode(query)}&limit=$SEARCH_LIMIT&$type")) {
            is Outcome.Failure -> body
            is Outcome.Success -> Outcome.Success(body.value?.let(::parseSearch).orEmpty())
        }
    }

    /** The full record of the series [id], or null when MangaBaka has none. */
    suspend fun series(id: Int): Outcome<SeriesMetadata?> =
        when (val body = get("$BASE/v1/series/$id")) {
            is Outcome.Failure -> body
            is Outcome.Success -> Outcome.Success(body.value?.let(::parseSeries))
        }

    /** The series related to [id]. A failure is an empty list: relations are a bonus, never a reason to lose the record. */
    suspend fun relations(id: Int): List<RelatedSeries> =
        (get("$BASE/v1/series/$id/relationships?limit=20") as? Outcome.Success)?.value?.let(::parseRelations).orEmpty()

    /** The series [id]'s readers also read, most shared first. */
    suspend fun alsoLike(id: Int): List<RelatedSeries> =
        (get("$BASE/v2/series/$id/readers-also-like?limit=12") as? Outcome.Success)?.value?.let(::parseAlsoLike).orEmpty()

    // A 404 is an answer (nothing there), not a failure.
    private suspend fun get(url: String): Outcome<JsonObject?> {
        val sent =
            try {
                transport.execute(TransportRequest("GET", url, mapOf("User-Agent" to userAgent, "Accept" to "application/json")))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                return Outcome.Failure(AppError.Network(failure.message ?: "The request failed."))
            }
        val response =
            when (sent) {
                is Outcome.Failure -> return sent
                is Outcome.Success -> sent.value
            }
        if (response.status == NOT_FOUND) return Outcome.Success(null)
        if (response.status !in
            200..299
        ) {
            return Outcome.Failure(AppError.Http(response.status, "MangaBaka returned HTTP ${response.status}."))
        }
        val parsed = runCatching { Json.parseToJsonElement(response.body.decodeToString()) }.getOrNull() as? JsonObject
        return if (parsed ==
            null
        ) {
            Outcome.Failure(AppError.Parse("MangaBaka sent an answer that could not be read."))
        } else {
            Outcome.Success(parsed)
        }
    }

    private fun encode(value: String): String =
        buildString {
            for (byte in value.encodeToByteArray()) {
                val c = byte.toInt() and 0xFF
                if (c < ASCII_LIMIT && (c.toChar().isLetterOrDigit() || c.toChar() in "-._~")) {
                    append(c.toChar())
                } else {
                    append('%').append(HEX[c shr 4]).append(HEX[c and 15])
                }
            }
        }
}
