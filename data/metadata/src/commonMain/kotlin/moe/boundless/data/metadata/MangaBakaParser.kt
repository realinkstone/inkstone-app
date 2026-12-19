package moe.boundless.data.metadata

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

private const val SITE_MANGABAKA = "MangaBaka"

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject

internal fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.content
        ?.trim()
        ?.takeIf(String::isNotEmpty)

internal fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

internal fun JsonObject.whole(key: String): Int? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

private fun JsonObject.rows(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().mapNotNull { it.obj() }

private fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)
            ?.takeIf { p ->
                p.isString
            }?.content
            ?.trim()
            ?.takeIf(String::isNotEmpty)
    }

/** Every name the series goes by, the main one first and without repeats. */
internal fun titlesOf(series: JsonObject): List<String> =
    buildList {
        series.text("title")?.let(::add)
        series.text("romanized_title")?.let(::add)
        series.text("native_title")?.let(::add)
        series.rows("titles").forEach { row -> row.text("title")?.let(::add) }
    }.distinct()

/**
 * The name to show for a series: the first of its names written in Latin letters, English ones first, so a Korean or Japanese title
 * gives way to its English or romanized name. A series with no Latin name keeps its main one.
 */
internal fun displayTitle(series: JsonObject): String? {
    val english =
        (series["secondary_titles"].obj()?.get("en") as? JsonArray).orEmpty().mapNotNull { it.obj()?.text("title") } +
            series.rows("titles").filter { it.text("language")?.startsWith("en") == true }.mapNotNull { it.text("title") }
    val candidates = (english + titlesOf(series)).distinct()
    return candidates.firstOrNull(::isLatin) ?: candidates.firstOrNull()
}

// Mostly letters below U+0250 (Basic Latin to Latin Extended-B): a name in English, or romanized.
private fun isLatin(name: String): Boolean {
    val letters = name.filter { it.isLetter() }
    return letters.isNotEmpty() && letters.count { it.code < LATIN_LIMIT } * 2 > letters.length
}

private const val LATIN_LIMIT = 0x0250

/** The id a series answers under: a merged series points at the one it became. */
private fun idOf(series: JsonObject): Int? {
    val own = series.whole("id") ?: return null
    return if (series.text("state") == "merged") series.whole("merged_with") ?: own else own
}

internal fun parseSearch(body: JsonObject): List<MatchCandidate> {
    // A merged series and the one it became are one candidate, and it goes by the names of both.
    val byId = LinkedHashMap<Int, MutableList<String>>()
    for (row in (body["data"] as? JsonArray).orEmpty()) {
        val series = row.obj() ?: continue
        val id = idOf(series) ?: continue
        byId.getOrPut(id) { mutableListOf() }.addAll(titlesOf(series))
    }
    return byId.map { (id, titles) -> MatchCandidate(id, titles.distinct()) }
}

internal fun parseSeries(body: JsonObject): SeriesMetadata? {
    val series = body["data"].obj() ?: return null
    val id = series.whole("id") ?: return null
    val titles = titlesOf(series)
    val main = titles.firstOrNull() ?: return null
    val published = series["published"].obj()
    val rating = series.number("rating")
    val ratingCount = series.whole("rating_count")
    val popularity =
        series["popularity"]
            .obj()
            ?.get("global")
            .obj()
            ?.whole("current")
    return SeriesMetadata(
        id = id,
        title = main,
        nativeTitle = series.text("native_title"),
        alternateTitles = titles.drop(1),
        type = series.text("type")?.let(::typeLabel),
        status = series.text("status")?.let(::statusLabel),
        originalLanguage = series.text("original_language")?.uppercase(),
        contentRating = series.text("content_rating"),
        synopsis = series.text("description"),
        startDate = published?.text("start_date"),
        endDate = published?.text("end_date"),
        totalChapters = series.whole("total_chapters"),
        totalVolumes = series.whole("final_volume"),
        licensedInEnglish = series.flag("is_licensed"),
        publishers = series.rows("publishers").mapNotNull { it.text("name") }.distinct(),
        tags = tagsOf(series),
        scores =
            buildList {
                if (rating != null &&
                    rating > 0
                ) {
                    add(MetaScore(SITE_MANGABAKA, rating, 100, rating.toInt().toString(), ratingCount?.takeIf { it > 0 }))
                }
                addAll(relayedScores(series))
            },
        popularityRank = popularity?.takeIf { it > 0 },
        authors = series.strings("authors"),
        artists = series.strings("artists"),
        links = linksOf(series),
        url = series.text("canonical_url"),
    )
}

private fun relationLabel(key: String): String =
    when (key) {
        "spin_off" -> "Spin-off"
        "main" -> "Main story"
        else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

private fun related(
    series: JsonObject,
    relation: String?,
    shared: Int?,
): RelatedSeries? {
    val id = series.whole("id") ?: return null
    val title = displayTitle(series) ?: return null
    val published = series["published"].obj()
    return RelatedSeries(
        id = id,
        title = title,
        type = series.text("type")?.let(::typeLabel),
        year = published?.text("start_date")?.take(YEAR_DIGITS),
        relation = relation?.let(::relationLabel),
        sharedReaders = shared,
        coverUrl = coverOf(series),
    )
}

// The v1 shape is a map of sizes to links, the v2 shape a map of sizes to maps with an `x1` link.
private fun coverOf(series: JsonObject): String? {
    val cover = series["cover"].obj() ?: return null
    return cover.text("x250") ?: cover["x250"].obj()?.text("x1")
}

private const val YEAR_DIGITS = 4

/** The series related to this one, from `/relationships`: each row names the relation and the series. */
internal fun parseRelations(body: JsonObject): List<RelatedSeries> =
    (body["data"] as? JsonArray).orEmpty().mapNotNull { row ->
        val data = row.obj() ?: return@mapNotNull null
        val series = data["series"].obj() ?: return@mapNotNull null
        related(series, data.text("relation_type") ?: "other", null)
    }

/** The series this one's readers also read, from `/readers-also-like`. */
internal fun parseAlsoLike(body: JsonObject): List<RelatedSeries> =
    (body["data"] as? JsonArray).orEmpty().mapNotNull { row ->
        val data = row.obj() ?: return@mapNotNull null
        val series = data["series"].obj() ?: return@mapNotNull null
        related(series, null, data.whole("shared_users"))
    }

private fun tagsOf(series: JsonObject): List<MetaTag> {
    val rows = series.rows("tags").ifEmpty { series.rows("tags_v2") }
    return rows.mapNotNull { row ->
        val name = row.text("name") ?: return@mapNotNull null
        MetaTag(name, isGenre = row.flag("is_genre") == true, spoiler = row.flag("is_spoiler") == true)
    }
}

// The scores other sites give it, which MangaBaka relays. A site with no score is left out.
private fun relayedScores(series: JsonObject): List<MetaScore> {
    val source = series["source"].obj() ?: return emptyList()
    val sites =
        listOf(
            Triple("anilist", "AniList", 100),
            Triple("my_anime_list", "MyAnimeList", 10),
            Triple("manga_updates", "MangaUpdates", 10),
            Triple("kitsu", "Kitsu", 100),
            Triple("shikimori", "Shikimori", 10),
            Triple("anime_planet", "Anime-Planet", 5),
        )
    return sites.mapNotNull { (key, name, outOf) ->
        val entry = source[key].obj() ?: return@mapNotNull null
        val value = (if (outOf == 100) entry.number("rating_normalized") else entry.number("rating")) ?: return@mapNotNull null
        if (value <= 0) return@mapNotNull null
        val shown = if (outOf == 100) value.toInt().toString() else decimals(value, if (outOf == 5) 1 else 2)
        MetaScore(name, value, outOf, shown)
    }
}

private fun decimals(
    value: Double,
    places: Int,
): String {
    val scale = if (places == 1) 10 else 100
    val whole = (value * scale).let { kotlin.math.round(it).toLong() }
    val text = (whole / scale).toString() + "." + (whole % scale).toString().padStart(places, '0')
    return text
}

private fun linksOf(series: JsonObject): List<MetaLink> {
    val seen = HashSet<String>()
    return (series.rows("links") + series.rows("links_v2")).mapNotNull { row ->
        // Piracy, social and news links are never shown.
        val kind =
            when (row.text("type")) {
                "webplatform" -> "read"
                "retailer" -> "buy"
                "publisher" -> "publisher"
                "info" -> "info"
                else -> return@mapNotNull null
            }
        val url = row.text("url")?.let(::webLinkOrNull) ?: return@mapNotNull null
        if (!seen.add(url)) null else MetaLink(row.text("name_display") ?: row.text("name") ?: url, url, kind)
    }
}

private fun typeLabel(key: String): String =
    when (key) {
        "manga" -> "Manga"
        "manhwa" -> "Manhwa"
        "manhua" -> "Manhua"
        "novel" -> "Novel"
        "oel" -> "OEL"
        "other" -> "Other"
        else -> key.replaceFirstChar { it.uppercase() }
    }

private fun statusLabel(key: String): String =
    when (key) {
        "releasing" -> "Ongoing"
        "finished" -> "Completed"
        "hiatus" -> "On hiatus"
        "cancelled" -> "Cancelled"
        "upcoming" -> "Upcoming"
        else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
