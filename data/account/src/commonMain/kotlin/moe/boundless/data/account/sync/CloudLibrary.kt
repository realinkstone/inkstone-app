package moe.boundless.data.account.sync

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.SUPABASE_PUBLISHABLE_KEY
import moe.boundless.data.account.SUPABASE_URL
import moe.boundless.data.account.small
import moe.boundless.data.account.text
import kotlin.time.Instant

private const val TABLE = "$SUPABASE_URL/rest/v1/library_entries"
private const val PAGE_SIZE = 1_000
internal const val PUSH_CHUNK = 200
private const val REFERER = "Referer"
private const val ASCII_LIMIT = 128

/** One row of the cloud's `library_entries` table, the columns the Flutter app writes. */
internal data class CloudLibraryRow(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
    val coverReferer: String?,
    val addedAt: String,
    val updatedAt: String,
    val tags: List<String>,
    val status: String?,
    val chapters: Int?,
    /** When the cloud retired the title, or null for a live row. */
    val deletedAt: String? = null,
) {
    companion object {
        /** The cloud row of [entry]. A cover that is not a web address (a photo on this device) means nothing to another device, so it is left out. */
        fun of(entry: LibraryEntry): CloudLibraryRow =
            CloudLibraryRow(
                series = entry.series,
                title = entry.title,
                coverUrl = entry.coverUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                coverReferer =
                    entry.imageHeaders
                        ?.entries
                        ?.firstOrNull { it.key.equals(REFERER, ignoreCase = true) }
                        ?.value,
                addedAt = Instant.fromEpochMilliseconds(entry.addedAtEpochMillis).toString(),
                updatedAt = Instant.fromEpochMilliseconds(entry.updatedAtEpochMillis).toString(),
                tags = entry.genres,
                status = entry.status,
                chapters = entry.knownChapterCount,
            )
    }
}

/** The entry a cloud row becomes on this device: only what the cloud stores, every device-only field at its starting value. */
internal fun CloudLibraryRow.toEntry(
    nowMillis: Long,
    sourceLabel: String = series.sourceId,
    medium: SourceMedium? = null,
): LibraryEntry =
    LibraryEntry(
        series = series,
        sourceLabel = sourceLabel,
        title = title,
        subtitle = status,
        coverUrl = coverUrl,
        imageHeaders = coverReferer?.let { mapOf(REFERER to it) },
        genres = tags,
        contentRating = null,
        status = status,
        medium = medium,
        knownChapterCount = chapters,
        newChapterCount = 0,
        pinned = false,
        trackerScore = null,
        latestChapterAtEpochMillis = null,
        addedAtEpochMillis = parseMillis(addedAt) ?: nowMillis,
        updatedAtEpochMillis = parseMillis(updatedAt) ?: nowMillis,
        categoryIds = emptySet(),
        lastCheckedAtEpochMillis = null,
    )

/** [this] split into arrays whose objects all have the same keys, which PostgREST needs for a bulk insert. */
internal fun List<JsonObject>.sameShape(): List<JsonArray> = groupBy { it.keys }.values.map { JsonArray(it) }

internal fun parseMillis(text: String): Long? = runCatching { Instant.parse(text).toEpochMilliseconds() }.getOrNull()

internal fun CloudLibraryRow.toJson(userId: String): JsonObject =
    buildJsonObject {
        put("user_id", userId)
        put("source_id", series.sourceId)
        put("manga_id", series.mangaId)
        put("title", title)
        // A row with no cover leaves the columns out, so a push never writes a null over a good cover the cloud already has.
        if (coverUrl != null) {
            put("cover_url", coverUrl)
            put("cover_referer", coverReferer?.let { JsonPrimitive(it) } ?: JsonNull)
        }
        put("added_at", addedAt)
        put("updated_at", updatedAt)
        put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
        put("status", status?.let { JsonPrimitive(it) } ?: JsonNull)
        put("chapters", chapters?.let { JsonPrimitive(it) } ?: JsonNull)
        put("deleted_at", JsonNull)
    }

internal fun parseCloudRow(row: JsonObject): CloudLibraryRow? {
    val source = row.text("source_id")?.takeIf(String::isNotBlank) ?: return null
    val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return null
    return CloudLibraryRow(
        series = SeriesRef(source, manga),
        title = row.text("title")?.takeIf(String::isNotBlank) ?: manga,
        coverUrl = row.text("cover_url")?.takeIf(String::isNotBlank),
        coverReferer = row.text("cover_referer")?.takeIf(String::isNotBlank),
        addedAt = row.text("added_at").orEmpty(),
        updatedAt = row.text("updated_at").orEmpty(),
        tags = (row["tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
        status = row.text("status")?.takeIf(String::isNotBlank),
        chapters = row.small("chapters"),
        deletedAt = row.text("deleted_at")?.takeIf(String::isNotBlank),
    )
}

/** The PostgREST calls on `library_entries`. A row is read as the signed in reader's own: the row rules of the project enforce it too. */
internal class CloudLibraryApi(
    transport: HttpTransport,
    private val userAgent: String,
) {
    private val http = JsonHttp(transport)

    /** Every live row of [userId], in pages, newest last. A row the cloud has retired (`deleted_at` set) is not here. */
    suspend fun fetchAll(
        token: String,
        userId: String,
    ): Outcome<List<CloudLibraryRow>> = fetch(token, "user_id=eq.${percentEncode(userId)}&deleted_at=is.null")

    /** The rows the cloud has retired, with the time of each: another device removed these titles. */
    suspend fun fetchRetired(
        token: String,
        userId: String,
    ): Outcome<List<CloudLibraryRow>> = fetch(token, "user_id=eq.${percentEncode(userId)}&deleted_at=not.is.null")

    private suspend fun fetch(
        token: String,
        filter: String,
    ): Outcome<List<CloudLibraryRow>> {
        val rows = mutableListOf<CloudLibraryRow>()
        var offset = 0
        while (true) {
            // Pages by offset need a total order: two sources can share a time and a title id, and a tie across a page edge would
            // skip one row and read another twice.
            val url = "$TABLE?select=*&$filter&order=updated_at.asc,source_id.asc,manga_id.asc&limit=$PAGE_SIZE&offset=$offset"
            when (val page = http.sendArray(TransportRequest("GET", url, headers(token)))) {
                is Outcome.Failure -> {
                    return page
                }

                is Outcome.Success -> {
                    rows += page.value.mapNotNull { (it as? JsonObject)?.let(::parseCloudRow) }
                    if (page.value.size < PAGE_SIZE) return Outcome.Success(rows)
                    offset += PAGE_SIZE
                }
            }
        }
    }

    /** Adds or updates [rows], keyed by reader, source and title. */
    suspend fun upsert(
        token: String,
        userId: String,
        rows: List<CloudLibraryRow>,
    ): Outcome<Unit> {
        // PostgREST refuses a bulk body whose objects differ in keys, so rows with and without a cover go in separate requests.
        for (body in rows.map { it.toJson(userId) }.sameShape()) {
            val request =
                TransportRequest(
                    method = "POST",
                    url = "$TABLE?on_conflict=user_id,source_id,manga_id",
                    headers =
                        headers(
                            token,
                        ) + ("Content-Type" to "application/json") + ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                    body = body.toString(),
                    // An upsert sets the rows it names, so twice is the same as once.
                    repeatable = true,
                )
            val sent = unit(http.send(request, bodyExpected = false))
            if (sent is Outcome.Failure) return sent
        }
        return Outcome.Success(Unit)
    }

    /** Retires one title in the cloud: its row stays, marked deleted, so another device's pull sees a removal and not a gap. */
    suspend fun retire(
        token: String,
        userId: String,
        series: SeriesRef,
        at: String,
    ): Outcome<Unit> {
        val url = "$TABLE?user_id=eq.${percentEncode(
            userId,
        )}&source_id=eq.${percentEncode(series.sourceId)}&manga_id=eq.${percentEncode(series.mangaId)}"
        val request =
            TransportRequest(
                method = "PATCH",
                url = url,
                headers = headers(token) + ("Content-Type" to "application/json") + ("Prefer" to "return=minimal"),
                body = buildJsonObject { put("deleted_at", at) }.toString(),
            )
        return unit(http.send(request, bodyExpected = false))
    }

    private fun headers(token: String): Map<String, String> = postgrestHeaders(token, userAgent)

    private fun unit(outcome: Outcome<JsonObject>): Outcome<Unit> =
        when (outcome) {
            is Outcome.Failure -> outcome
            is Outcome.Success -> Outcome.Success(Unit)
        }
}

internal fun postgrestHeaders(
    token: String,
    userAgent: String,
): Map<String, String> =
    mapOf(
        "apikey" to SUPABASE_PUBLISHABLE_KEY,
        "Authorization" to "Bearer $token",
        "User-Agent" to userAgent,
        "Accept" to "application/json",
    )

private const val HEX = "0123456789ABCDEF"

// Everything but the unreserved characters is percent encoded, so an id with a slash, a space or a comma cannot change the filter.
internal fun percentEncode(value: String): String =
    buildString {
        for (byte in value.encodeToByteArray()) {
            val c = byte.toInt() and 0xFF
            val plain = c < ASCII_LIMIT && (c.toChar().isLetterOrDigit() || c.toChar() in "-._~")
            if (plain) append(c.toChar()) else append('%').append(HEX[c shr 4]).append(HEX[c and 15])
        }
    }
