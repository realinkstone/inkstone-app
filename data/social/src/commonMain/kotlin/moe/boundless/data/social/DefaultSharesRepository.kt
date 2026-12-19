package moe.boundless.data.social

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.SharePage
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.community.ShareSkip
import moe.boundless.core.model.community.ShareSkipReason
import moe.boundless.core.model.community.TitleShare

internal class DefaultSharesRepository(
    private val http: CommunityHttp,
) : SharesRepository {
    override suspend fun send(
        draft: ShareDraft,
        line: ShareLine,
        to: List<String>,
    ): CommunityResult<ShareSendResult> {
        // A title of the reader's own server is never sent to ours.
        if (ServerSourceIds.isServer(draft.series.sourceId)) {
            return CommunityResult.Failure(CommunityError.Invalid("Titles from your own server cannot be shared."))
        }
        val d = draft.trimmed()
        val body =
            buildJsonObject {
                put("to", JsonArray(to.map { JsonPrimitive(it) }))
                put("sourceId", d.series.sourceId)
                put("mangaId", d.series.mangaId)
                put("sourceName", d.sourceName)
                put("title", d.title)
                put("cover", d.cover?.let { JsonPrimitive(it) } ?: JsonNull)
                put("synopsis", d.synopsis)
                put("kind", if (d.novel) "novel" else "comic")
                put("rating", d.rating?.wire()?.let { JsonPrimitive(it) } ?: JsonNull)
                put("chapterCount", d.chapterCount?.let { JsonPrimitive(it) } ?: JsonNull)
                put("line", line.storedName)
            }
        return http.post("/social/shares", body).read("The share answer could not be read.") { root ->
            ShareSendResult(
                sent = root.words("sent"),
                skipped =
                    root.items("skipped").mapNotNull { row ->
                        row.say("username")?.let { ShareSkip(it, ShareSkipReason.of(row.text("reason"))) }
                    },
            )
        }
    }

    override suspend fun list(
        box: ShareBox,
        offset: Int,
    ): CommunityResult<SharePage> =
        http
            .get("/social/shares", listOf("box" to box.key, "offset" to offset.coerceAtLeast(0).toString()))
            .read("The shares could not be read.") { root ->
                val items = root.items("items").mapNotNull { parseShare(it) }
                SharePage(items, root.small("total") ?: items.size, root.flag("more") ?: false, root.small("unopened") ?: 0)
            }

    override suspend fun open(id: String) = http.post("/social/shares/${encode(id)}/open").unit()

    override suspend fun remove(id: String) = http.post("/social/shares/${encode(id)}/remove").unit()
}

private fun ContentRating.wire(): String? =
    when (this) {
        ContentRating.Unknown -> "unknown"
        ContentRating.Mature -> "mature"
        ContentRating.Restricted -> null
    }

/** A share, or null when it lacks an id, a person on each side, a title or a source and manga id. */
internal fun parseShare(row: JsonObject): TitleShare? {
    val id = row.say("id") ?: return null
    val from = parsePerson(row["from"].asObject()) ?: return null
    val to = parsePerson(row["to"].asObject()) ?: return null
    val sourceId = row.say("sourceId") ?: return null
    val mangaId = row.say("mangaId") ?: return null
    val title = row.say("title") ?: return null
    val created = row.moment("createdAt") ?: 0L
    return TitleShare(
        id = id,
        from = from,
        to = to,
        series = SeriesRef(sourceId, mangaId),
        sourceName = row.say("sourceName") ?: sourceId,
        title = title,
        cover = row.say("cover"),
        synopsis = row.text("synopsis").orEmpty(),
        novel = row.text("kind") == "novel",
        rating =
            when (row.text("rating")) {
                "unknown" -> ContentRating.Unknown
                "mature" -> ContentRating.Mature
                else -> null
            },
        chapterCount = row.small("chapterCount"),
        line = ShareLine.parse(row.text("line")),
        createdAtMillis = created,
        expiresAtMillis = row.moment("expiresAt") ?: (created + SEVEN_DAYS),
        openedAtMillis = row.moment("openedAt"),
    )
}

private const val SEVEN_DAYS = 7 * 86_400_000L
