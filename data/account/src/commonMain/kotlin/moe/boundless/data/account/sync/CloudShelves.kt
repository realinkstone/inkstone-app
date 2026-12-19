package moe.boundless.data.account.sync

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.SUPABASE_URL
import moe.boundless.data.account.small
import moe.boundless.data.account.text

private const val CATEGORIES = "$SUPABASE_URL/rest/v1/categories"
private const val MEMBERSHIPS = "$SUPABASE_URL/rest/v1/library_category_memberships"
private const val PAGE = 1_000

/** One row of the cloud's `categories` table: a shelf, the same on every device. */
internal data class CloudShelf(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val updatedAt: String,
)

/** One row of `library_category_memberships`: [series] is filed on the shelf [shelfId]. */
internal data class CloudMembership(
    val series: SeriesRef,
    val shelfId: String,
)

/** The PostgREST calls on the shelves and on which titles are filed where, as the Flutter app writes them. */
internal class CloudShelvesApi(
    transport: HttpTransport,
    private val userAgent: String,
) {
    private val http = JsonHttp(transport)

    /** The live shelves of [userId]. A shelf the reader deleted on another device (`deleted_at` set) is not here. */
    suspend fun fetchShelves(
        token: String,
        userId: String,
    ): Outcome<List<CloudShelf>> =
        read(CATEGORIES, token, "user_id=eq.${percentEncode(userId)}&deleted_at=is.null&order=sort_order.asc,id.asc") { row ->
            val id = row.text("id")?.takeIf(String::isNotBlank) ?: return@read null
            val name = row.text("name")?.takeIf(String::isNotBlank) ?: return@read null
            CloudShelf(id, name, row.small("sort_order") ?: 0, row.text("updated_at").orEmpty())
        }

    /** Which title sits on which shelf, for the live rows. */
    suspend fun fetchMemberships(
        token: String,
        userId: String,
    ): Outcome<List<CloudMembership>> =
        read(
            MEMBERSHIPS,
            token,
            "user_id=eq.${percentEncode(userId)}&deleted_at=is.null&order=source_id.asc,manga_id.asc,category_id.asc",
        ) { row ->
            val source = row.text("source_id")?.takeIf(String::isNotBlank) ?: return@read null
            val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return@read null
            val shelf = row.text("category_id")?.takeIf(String::isNotBlank) ?: return@read null
            CloudMembership(SeriesRef(source, manga), shelf)
        }

    /** Adds or updates [shelves], keyed by their id. */
    suspend fun upsertShelves(
        token: String,
        userId: String,
        shelves: List<CloudShelf>,
    ): Outcome<Unit> {
        val body =
            buildJsonArray {
                for (shelf in shelves) {
                    add(
                        buildJsonObject {
                            put("id", shelf.id)
                            put("user_id", userId)
                            put("name", shelf.name)
                            put("sort_order", shelf.sortOrder)
                            put("updated_at", shelf.updatedAt)
                            put("deleted_at", JsonNull)
                        },
                    )
                }
            }
        return write(CATEGORIES, "id", token, body)
    }

    /** Files titles on shelves, keyed by reader, title and shelf. [at] is the update time of every row. */
    suspend fun upsertMemberships(
        token: String,
        userId: String,
        links: List<CloudMembership>,
        at: String,
    ): Outcome<Unit> {
        val body =
            buildJsonArray {
                for (link in links) {
                    add(
                        buildJsonObject {
                            put("user_id", userId)
                            put("source_id", link.series.sourceId)
                            put("manga_id", link.series.mangaId)
                            put("category_id", link.shelfId)
                            put("updated_at", at)
                            put("deleted_at", JsonNull)
                        },
                    )
                }
            }
        return write(MEMBERSHIPS, "user_id,source_id,manga_id,category_id", token, body)
    }

    private suspend fun <T : Any> read(
        table: String,
        token: String,
        filter: String,
        parse: (JsonObject) -> T?,
    ): Outcome<List<T>> {
        val rows = mutableListOf<T>()
        var offset = 0
        while (true) {
            val url = "$table?select=*&$filter&limit=$PAGE&offset=$offset"
            when (val page = http.sendArray(TransportRequest("GET", url, postgrestHeaders(token, userAgent)))) {
                is Outcome.Failure -> {
                    return page
                }

                is Outcome.Success -> {
                    rows += page.value.mapNotNull { (it as? JsonObject)?.let(parse) }
                    if (page.value.size < PAGE) return Outcome.Success(rows)
                    offset += PAGE
                }
            }
        }
    }

    private suspend fun write(
        table: String,
        conflict: String,
        token: String,
        body: JsonArray,
    ): Outcome<Unit> {
        val request =
            TransportRequest(
                method = "POST",
                url = "$table?on_conflict=$conflict",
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
