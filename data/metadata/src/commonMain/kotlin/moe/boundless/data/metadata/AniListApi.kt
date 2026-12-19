package moe.boundless.data.metadata

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import kotlin.coroutines.cancellation.CancellationException

private const val ENDPOINT = "https://graphql.anilist.co"

// AniList lists web and light novels as manga of the format NOVEL, so a comic is searched without them and a novel among them only.
private const val SEARCH_COMIC =
    "query(\$q:String){Page(perPage:5){media(search:\$q,type:MANGA,format_not_in:[NOVEL]){id title{romaji english native} synonyms}}}"
private const val SEARCH_NOVEL =
    "query(\$q:String){Page(perPage:5){media(search:\$q,type:MANGA,format_in:[NOVEL]){id title{romaji english native} synonyms}}}"
private const val MEDIA =
    "query(\$id:Int){Media(id:\$id,type:MANGA){id siteUrl isAdult format countryOfOrigin status " +
        "title{romaji english native} synonyms startDate{year month day} endDate{year month day} chapters volumes " +
        "averageScore meanScore popularity favourites rankings{rank type allTime context} " +
        "stats{scoreDistribution{score amount} statusDistribution{status amount}} " +
        "tags{name rank isGeneralSpoiler isMediaSpoiler category} bannerImage " +
        "externalLinks{site url type isDisabled} " +
        "staff(perPage:12,sort:[RELEVANCE,ID]){edges{role node{name{full} image{large medium}}}} " +
        "characters(perPage:25,sort:[ROLE,RELEVANCE,ID]){edges{role node{name{full} image{large medium}}}}}}"

/** The anonymous reads of AniList's GraphQL API: a search by name and the record of one manga. */
internal class AniListApi(
    private val transport: HttpTransport,
    private val userAgent: String,
) {
    suspend fun search(
        query: String,
        novel: Boolean = false,
    ): Outcome<List<MatchCandidate>> =
        when (val body = post(if (novel) SEARCH_NOVEL else SEARCH_COMIC, buildJsonObject { put("q", query) })) {
            is Outcome.Failure -> body
            is Outcome.Success -> Outcome.Success(parseAniListSearch(body.value))
        }

    suspend fun media(id: Int): Outcome<AniListRecord?> =
        when (val body = post(MEDIA, buildJsonObject { put("id", id) })) {
            is Outcome.Failure -> body
            is Outcome.Success -> Outcome.Success(parseAniListMedia(body.value))
        }

    private suspend fun post(
        query: String,
        variables: JsonObject,
    ): Outcome<JsonObject> {
        val body =
            buildJsonObject {
                put("query", query)
                put("variables", variables)
            }
        val sent =
            try {
                transport.execute(
                    TransportRequest(
                        "POST",
                        ENDPOINT,
                        mapOf("User-Agent" to userAgent, "Accept" to "application/json", "Content-Type" to "application/json"),
                        body.toString(),
                        // Every document here is a query.
                        repeatable = true,
                    ),
                )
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
        if (response.status !in
            200..299
        ) {
            return Outcome.Failure(AppError.Http(response.status, "AniList returned HTTP ${response.status}."))
        }
        val parsed = runCatching { Json.parseToJsonElement(response.body.decodeToString()) }.getOrNull() as? JsonObject
        return if (parsed ==
            null
        ) {
            Outcome.Failure(AppError.Parse("AniList sent an answer that could not be read."))
        } else {
            Outcome.Success(parsed)
        }
    }
}

/** What AniList says, ready to merge into a record. */
internal data class AniListRecord(
    val id: Int,
    val url: String?,
    val title: String,
    val altTitles: List<String>,
    val score: Int?,
    val rankings: List<String>,
    val tags: List<MetaTag>,
    val staff: List<MetaPerson>,
    val characters: List<MetaPerson>,
    val links: List<MetaLink>,
    val banner: String?,
    val chapters: Int?,
    val volumes: Int?,
    val adult: Boolean?,
    val status: String?,
    val favourites: Int?,
    val readers: Int?,
    val scoreDistribution: List<MetaBucket>,
    val listDistribution: List<MetaBucket>,
)

/** AniList's status words in the labels the rest of the app uses; a not yet released title says nothing of a stall. */
private fun statusLabel(key: String): String? =
    when (key) {
        "RELEASING" -> "Ongoing"
        "FINISHED" -> "Completed"
        "HIATUS" -> "On hiatus"
        "CANCELLED" -> "Cancelled"
        "NOT_YET_RELEASED" -> "Upcoming"
        else -> null
    }

private fun listLabel(key: String): String =
    when (key) {
        "CURRENT" -> "Reading"
        "PLANNING" -> "Planning"
        "COMPLETED" -> "Completed"
        "DROPPED" -> "Dropped"
        "PAUSED" -> "Paused"
        "REPEATING" -> "Rereading"
        else -> key.lowercase().replaceFirstChar { it.uppercase() }
    }

private fun JsonObject.rows(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().mapNotNull { it.obj() }

internal fun parseAniListSearch(body: JsonObject): List<MatchCandidate> =
    body["data"].obj()?.get("Page").obj()?.rows("media").orEmpty().mapNotNull { media ->
        val id = media.whole("id") ?: return@mapNotNull null
        val title = media["title"].obj()
        val names =
            listOfNotNull(title?.text("romaji"), title?.text("english"), title?.text("native")) +
                (media["synonyms"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        MatchCandidate(id, names.distinct())
    }

private fun fuzzy(date: JsonObject?): String? {
    val year = date?.whole("year") ?: return null
    return year.toString()
}

private fun rankLabel(row: JsonObject): String? {
    if (row.flag("allTime") != true) return null
    val rank = row.whole("rank")?.takeIf { it > 0 } ?: return null
    val context = row.text("context") ?: return null
    return "#$rank ${context.replaceFirstChar { it.uppercase() }} (all time)"
}

internal fun parseAniListMedia(body: JsonObject): AniListRecord? {
    val media = body["data"].obj()?.get("Media").obj() ?: return null
    val id = media.whole("id") ?: return null
    val title = media["title"].obj()
    val main = title?.text("english") ?: title?.text("romaji") ?: title?.text("native") ?: return null
    val score = media.whole("averageScore")?.takeIf { it > 0 }
    return AniListRecord(
        id = id,
        url = media.text("siteUrl"),
        title = main,
        altTitles = listOfNotNull(title?.text("romaji"), title?.text("native")).filter { it != main },
        score = score,
        rankings = media.rows("rankings").mapNotNull(::rankLabel),
        tags =
            media.rows("tags").mapNotNull { tag ->
                val name = tag.text("name") ?: return@mapNotNull null
                MetaTag(name, isGenre = false, spoiler = tag.flag("isGeneralSpoiler") == true || tag.flag("isMediaSpoiler") == true)
            },
        staff = edges(media, "staff"),
        characters = edges(media, "characters"),
        links =
            media.rows("externalLinks").mapNotNull { link ->
                if (link.flag("isDisabled") == true) return@mapNotNull null
                val kind =
                    when (link.text("type")) {
                        "STREAMING" -> "read"
                        "INFO" -> "info"
                        else -> return@mapNotNull null
                    }
                val url = link.text("url")?.let(::webLinkOrNull) ?: return@mapNotNull null
                MetaLink(link.text("site") ?: url, url, kind)
            },
        banner = media.text("bannerImage"),
        chapters = media.whole("chapters"),
        volumes = media.whole("volumes"),
        adult = media.flag("isAdult"),
        status = media.text("status")?.let(::statusLabel),
        favourites = media.whole("favourites")?.takeIf { it > 0 },
        readers = media.whole("popularity")?.takeIf { it > 0 },
        scoreDistribution =
            media["stats"]
                .obj()
                ?.rows("scoreDistribution")
                .orEmpty()
                .mapNotNull { row ->
                    val score = row.whole("score") ?: return@mapNotNull null
                    MetaBucket(score.toString(), row.whole("amount") ?: 0)
                }.sortedBy { it.label.toInt() },
        listDistribution =
            media["stats"]
                .obj()
                ?.rows("statusDistribution")
                .orEmpty()
                .mapNotNull { row ->
                    val key = row.text("status") ?: return@mapNotNull null
                    MetaBucket(listLabel(key), row.whole("amount") ?: 0).takeIf { it.count > 0 }
                }.sortedByDescending { it.count },
    )
}

private fun edges(
    media: JsonObject,
    key: String,
): List<MetaPerson> =
    media[key].obj()?.rows("edges").orEmpty().mapNotNull { edge ->
        val name =
            edge["node"]
                .obj()
                ?.get("name")
                .obj()
                ?.text("full") ?: return@mapNotNull null
        val image = edge["node"].obj()?.get("image").obj()
        MetaPerson(
            name = name,
            role = edge.text("role")?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "",
            imageUrl = (image?.text("large") ?: image?.text("medium"))?.takeUnless { it.endsWith("/default.jpg") },
        )
    }

/** Folds what AniList says into [base]: its own score replaces the relayed one, and tags, links and people it adds are kept. */
internal fun SeriesMetadata.mergedWith(other: AniListRecord): SeriesMetadata {
    val scoreRow = other.score?.let { MetaScore("AniList", it.toDouble(), 100, it.toString()) }
    val scores = if (scoreRow == null) scores else scores.filter { it.site != "AniList" } + scoreRow
    val known = tags.map { it.name.lowercase() }.toSet()
    val seen = links.map { it.url }.toSet()
    return copy(
        scores = scores,
        tags = tags + other.tags.filter { it.name.lowercase() !in known },
        links = links + other.links.filter { it.url !in seen },
        rankings = rankings + other.rankings,
        staff = staff + other.staff,
        characters = characters + other.characters,
        bannerUrl = bannerUrl ?: other.banner,
        totalChapters = totalChapters ?: other.chapters,
        totalVolumes = totalVolumes ?: other.volumes,
        sources = sources + "AniList",
        favourites = other.favourites,
        readers = other.readers,
        scoreDistribution = other.scoreDistribution,
        listDistribution = other.listDistribution,
        status = mergedStatus(status, other.status),
        trackerStatus = other.status?.takeIf { it != status },
    )
}

// Either database saying the title is stalled wins over the other's Ongoing; otherwise the first word stands, the second fills a gap.
private fun mergedStatus(
    first: String?,
    second: String?,
): String? {
    fun stalled(label: String?) = label == "On hiatus" || label == "Cancelled"
    return when {
        stalled(first) -> first
        stalled(second) -> second
        else -> first ?: second
    }
}

/** A record made of AniList alone, for a title MangaBaka does not have. */
internal fun AniListRecord.asRecord(): SeriesMetadata =
    SeriesMetadata(
        id = id,
        title = title,
        nativeTitle = null,
        alternateTitles = altTitles,
        type = null,
        status = status,
        originalLanguage = null,
        contentRating = null,
        synopsis = null,
        startDate = null,
        endDate = null,
        totalChapters = chapters,
        totalVolumes = volumes,
        licensedInEnglish = null,
        publishers = emptyList(),
        tags = tags,
        scores =
            listOfNotNull(
                score?.let {
                    MetaScore("AniList", it.toDouble(), 100, it.toString())
                },
            ),
        popularityRank = null,
        authors = emptyList(),
        artists = emptyList(),
        links = links,
        url = url,
        provider = "AniList",
        rankings = rankings,
        staff = staff,
        characters = characters,
        bannerUrl = banner,
        sources = listOf("AniList"),
        favourites = favourites,
        readers = readers,
        scoreDistribution = scoreDistribution,
        listDistribution = listDistribution,
    )
