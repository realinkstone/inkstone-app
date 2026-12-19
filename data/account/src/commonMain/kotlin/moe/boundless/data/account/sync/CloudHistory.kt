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
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.SUPABASE_URL
import moe.boundless.data.account.decimal
import moe.boundless.data.account.text
import moe.boundless.data.account.whole
import kotlin.time.Instant

private const val HISTORY = "$SUPABASE_URL/rest/v1/reading_history"
private const val PROGRESS = "$SUPABASE_URL/rest/v1/reading_progress"
private const val PAGE = 1_000

/** The id the Flutter app gives titles opened from a file on the device. They mean nothing to another device. */
internal const val LOCAL_SOURCE = "local"

/** True for a title that never goes to the account: Local Files, and the reader's own servers. */
internal fun staysOnDevice(sourceId: String): Boolean =
    sourceId == LOCAL_SOURCE ||
        moe.boundless.core.model.ServerSourceIds
            .isServer(sourceId)

internal fun HistoryRecord.toCloudJson(userId: String): JsonObject =
    buildJsonObject {
        put("user_id", userId)
        put("source_id", series.sourceId)
        put("manga_id", series.mangaId)
        put("chapter_id", chapterId)
        put("manga_title", title)
        put("medium", if (isNovel) "novel" else "manga")
        put("chapter_number", chapterNumber?.let { JsonPrimitive(it) } ?: JsonNull)
        put("chapter_title", chapterLabel)
        val cover = coverUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (cover != null) put("cover_url", cover)
        put("last_read_at", Instant.fromEpochMilliseconds(timestampEpochMillis).toString())
        put("updated_at", Instant.fromEpochMilliseconds(updatedAtEpochMillis).toString())
        put("progress_fraction", progressFraction)
        put("deleted_at", JsonNull)
    }

/** The history row a cloud row becomes here: the cloud has no chapter position, so the index stays 0 and a chapter is found by its id. */
internal fun parseHistoryRow(
    row: JsonObject,
    sourceLabels: Map<String, String>,
    timeReadMs: Long,
    nowMillis: Long,
): HistoryRecord? {
    val source = row.text("source_id")?.takeIf { it.isNotBlank() && !staysOnDevice(it) } ?: return null
    val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return null
    val chapter = row.text("chapter_id")?.takeIf(String::isNotBlank) ?: return null
    val readAt = row.text("last_read_at")?.let(::parseMillis) ?: nowMillis
    return HistoryRecord(
        series = SeriesRef(source, manga),
        chapterId = chapter,
        sourceLabel = sourceLabels[source] ?: source,
        title = row.text("manga_title")?.takeIf(String::isNotBlank) ?: manga,
        chapterLabel = row.text("chapter_title").orEmpty(),
        chapterIndex = 0,
        chapterNumber = row.decimal("chapter_number"),
        progressFraction = row.decimal("progress_fraction") ?: 0.0,
        timeReadMs = timeReadMs,
        isNovel = row.text("medium") == "novel",
        timestampEpochMillis = readAt,
        updatedAtEpochMillis = row.text("updated_at")?.let(::parseMillis) ?: readAt,
        coverUrl = row.text("cover_url")?.takeIf(String::isNotBlank),
    )
}

/** What `reading_progress` holds for one chapter. */
internal data class CloudProgress(
    val series: SeriesRef,
    val chapterId: String,
    val completed: Boolean,
    val timeReadMs: Long,
    /** The page the row stopped at: 0 for a row that says only finished or not, more for a chapter in progress. */
    val pageIndex: Int = 0,
    /** When the reading device made the row, by its own clock. */
    val updatedAtEpochMillis: Long = 0L,
    /** When the server last wrote the row, by the server's clock, or 0 for a row written before the column existed. */
    val syncedAtEpochMillis: Long = 0L,
)

/** One chapter's finished or unfinished state as it goes to `reading_progress`, with the time the reader made it. */
internal data class CloudMark(
    val series: SeriesRef,
    val chapterId: String,
    val completed: Boolean,
    val atIso: String,
)

/** The PostgREST calls on `reading_history` (what was opened) and `reading_progress` (what was finished and how long it took). */
internal class CloudHistoryApi(
    transport: HttpTransport,
    private val userAgent: String,
) {
    private val http = JsonHttp(transport)

    /**
     * The live history rows of [userId], as raw rows so the caller can pair each with its reading time. The order is the whole key,
     * as pages by offset need: chapter ids such as "1" repeat across titles.
     */
    suspend fun fetchHistory(
        token: String,
        userId: String,
    ): Outcome<List<JsonObject>> =
        read(
            HISTORY,
            token,
            "user_id=eq.${percentEncode(userId)}&deleted_at=is.null&order=updated_at.asc,source_id.asc,manga_id.asc,chapter_id.asc",
        )

    /** Every progress row of [userId]: a chapter can carry reading time without ever being marked finished. */
    suspend fun fetchProgress(
        token: String,
        userId: String,
    ): Outcome<List<CloudProgress>> =
        when (val rows = read(PROGRESS, token, "user_id=eq.${percentEncode(userId)}&order=source_id.asc,manga_id.asc,chapter_id.asc")) {
            is Outcome.Failure -> {
                rows
            }

            is Outcome.Success -> {
                Outcome.Success(
                    rows.value.mapNotNull { row ->
                        val source = row.text("source_id")?.takeIf { it.isNotBlank() && !staysOnDevice(it) } ?: return@mapNotNull null
                        val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                        val chapter = row.text("chapter_id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                        CloudProgress(
                            SeriesRef(source, manga),
                            chapter,
                            (row["completed"] as? JsonPrimitive)?.content == "true",
                            row.whole("time_read_ms") ?: 0L,
                            row.whole("page_index")?.toInt() ?: 0,
                            row.text("updated_at")?.let(::parseMillis) ?: 0L,
                        )
                    },
                )
            }
        }

    /**
     * The progress rows that reached the server after [sinceIso], oldest first. That is the server's own `synced_at`, not the reading
     * device's `updated_at`: a chapter read offline at 12:00 and uploaded at 13:00 carries 12:00 and was never seen by a device that had
     * synced at 12:30. A row written before `synced_at` existed has none and is judged by its `updated_at` as it always was.
     */
    suspend fun fetchProgressSince(
        token: String,
        userId: String,
        sinceIso: String,
    ): Outcome<List<CloudProgress>> {
        val since = percentEncode(sinceIso)
        val arrived = "or=(synced_at.gt.$since,and(synced_at.is.null,updated_at.gt.$since))"
        val order = "order=synced_at.asc.nullsfirst,updated_at.asc,source_id.asc,manga_id.asc,chapter_id.asc"
        return when (val rows = read(PROGRESS, token, "user_id=eq.${percentEncode(userId)}&$arrived&$order")) {
            is Outcome.Failure -> {
                rows
            }

            is Outcome.Success -> {
                Outcome.Success(
                    rows.value.mapNotNull { row ->
                        val source = row.text("source_id")?.takeIf { it.isNotBlank() && !staysOnDevice(it) } ?: return@mapNotNull null
                        val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                        val chapter = row.text("chapter_id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                        CloudProgress(
                            SeriesRef(source, manga),
                            chapter,
                            (row["completed"] as? JsonPrimitive)?.content == "true",
                            row.whole("time_read_ms") ?: 0L,
                            row.whole("page_index")?.toInt() ?: 0,
                            row.text("updated_at")?.let(::parseMillis) ?: 0L,
                            row.text("synced_at")?.let(::parseMillis) ?: 0L,
                        )
                    },
                )
            }
        }
    }

    /** Adds or updates [rows], keyed by reader, title and chapter. */
    suspend fun upsertHistory(
        token: String,
        userId: String,
        rows: List<HistoryRecord>,
    ): Outcome<Unit> {
        // Rows with and without a cover differ in keys, and PostgREST refuses a mixed bulk body.
        for (body in rows.map { it.toCloudJson(userId) }.sameShape()) {
            val sent = write(HISTORY, token, body)
            if (sent is Outcome.Failure) return sent
        }
        return Outcome.Success(Unit)
    }

    /** Marks chapters finished or not, each with the time the reader did it. The reading time is left out, so it is never lowered. */
    suspend fun upsertMarks(
        token: String,
        userId: String,
        marks: List<CloudMark>,
    ): Outcome<Unit> =
        write(
            PROGRESS,
            token,
            buildJsonArray {
                for (mark in marks) {
                    add(
                        buildJsonObject {
                            put("user_id", userId)
                            put("source_id", mark.series.sourceId)
                            put("manga_id", mark.series.mangaId)
                            put("chapter_id", mark.chapterId)
                            put("page_index", 0)
                            put("completed", mark.completed)
                            put("updated_at", mark.atIso)
                        },
                    )
                }
            },
        )

    private suspend fun read(
        table: String,
        token: String,
        filter: String,
    ): Outcome<List<JsonObject>> {
        val rows = mutableListOf<JsonObject>()
        var offset = 0
        while (true) {
            val url = "$table?select=*&$filter&limit=$PAGE&offset=$offset"
            when (val page = http.sendArray(TransportRequest("GET", url, postgrestHeaders(token, userAgent)))) {
                is Outcome.Failure -> {
                    return page
                }

                is Outcome.Success -> {
                    rows += page.value.mapNotNull { it as? JsonObject }
                    if (page.value.size < PAGE) return Outcome.Success(rows)
                    offset += PAGE
                }
            }
        }
    }

    private suspend fun write(
        table: String,
        token: String,
        body: JsonArray,
    ): Outcome<Unit> {
        val request =
            TransportRequest(
                method = "POST",
                url = "$table?on_conflict=user_id,source_id,manga_id,chapter_id",
                headers =
                    postgrestHeaders(token, userAgent) +
                        ("Content-Type" to "application/json") +
                        ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                body = body.toString(),
                // An upsert sets the rows it names, so twice is the same as once.
                repeatable = true,
            )
        return when (val sent = http.send(request, bodyExpected = false)) {
            is Outcome.Failure -> sent
            is Outcome.Success -> Outcome.Success(Unit)
        }
    }
}
