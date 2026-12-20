package moe.boundless.data.sources.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.CastMember
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.RelatedTitle
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.TitlePhoto
import moe.boundless.core.model.contentRatingFromGenres
import moe.boundless.core.model.contentRatingFromMinimumAge
import moe.boundless.core.model.raisedContentRating
import moe.boundless.data.sources.descramble.DescrambleRecipe
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Turns the plain JSON a source returns into domain types, a port of the `fromJson` factories of the Flutter models.
 * Every function returns null for an item it cannot read, so a caller skips that item and keeps the rest of the list.
 * An item is unreadable when it has no usable id, or when a field has the wrong type (Dart threw a cast error there and
 * failed the whole call).
 */
internal object JsonSourceMapper {
    /** A title from a search result or from `mangaInfo`. The source's own `mangaId` is required. */
    fun manga(json: JsonObject): SourceManga? {
        val mangaId = json["mangaId"].idOrNull() ?: return null
        val fields = FieldReader(json)
        // A site's markup often leaves a space at either end of the name, which then indents the first line of a title.
        val title = fields.text("title")?.trim()?.takeIf { it.isNotEmpty() } ?: UNTITLED
        val image = fields.text("image")
        val summary = if (fields.present("desc")) fields.text("desc") else fields.text("summary")
        val tags = fields.list("tags")?.map { it.interpolated() }.orEmpty()
        val chapterCount = fields.number("chapters")?.toInt()
        val completed = fields.flag("completed") ?: false
        val publisher = fields.text("publisher")
        val status = fields.text("status")
        val ageRating = fields.number("ageRating")
        val medium = fields.text("medium")
        val author = fields.text("author")
        val communityRating = fields.number("rating")
        val volumesId = fields.text("volumesId")
        // Wide art and a logo, as Cno.to and ARY Plus send them; an address that is not a web one is left out.
        val backdrop = fields.text("backdrop")?.takeIf(::isWebAddress)
        val logo = fields.text("logo")?.takeIf(::isWebAddress)
        if (!fields.readable) return null
        return SourceManga(
            mangaId = mangaId,
            title = title,
            image = image,
            headers = foldReferer(declaredReferer(json), stringMapOrNull(json["headers"])),
            summary = summary,
            tags = tags,
            chapterCount = chapterCount,
            completed = completed,
            publisher = publisher,
            status = status,
            // What the source declared, raised by what the title's own genres say (see contentRatingFromGenres).
            contentRating = raisedContentRating(contentRatingFromMinimumAge(ageRating), contentRatingFromGenres(tags)),
            medium =
                medium?.let {
                    when (it) {
                        NOVEL -> SourceMedium.Novel
                        "anime", "video" -> SourceMedium.Video
                        else -> SourceMedium.Comics
                    }
                },
            author = author,
            communityRating = communityRating,
            volumesId = volumesId,
            backdrop = backdrop,
            logo = logo,
            banner = looseText(json["banner"])?.takeIf(::isWebAddress),
            year = looseYear(json["year"]),
            cast = looseObjects(json["cast"], MAX_CAST).mapNotNull(::castMember),
            photos = looseObjects(json["photos"], MAX_PHOTOS).mapNotNull(::photo),
            related = looseObjects(json["related"], MAX_RELATED).mapNotNull { related(it, mangaId) }.distinctBy { it.mangaId },
            trailer = looseText(json["trailer"])?.takeIf { it.startsWith("https://") },
        )
    }

    // The title page extras below are read leniently: a wrong type drops that field, or that one entry, and the title still maps.

    private fun castMember(json: JsonObject): CastMember? {
        val name = looseText(json["name"]) ?: return null
        return CastMember(
            name = name,
            image = looseText(json["image"])?.takeIf(::isWebAddress),
            role = looseText(json["role"]),
            feed = looseId(json["feed"]),
        )
    }

    private fun photo(json: JsonObject): TitlePhoto? {
        val url = looseText(json["url"])?.takeIf(::isWebAddress) ?: return null
        val kind = if (looseText(json["kind"])?.lowercase() == "poster") TitlePhoto.Kind.Poster else TitlePhoto.Kind.Still
        return TitlePhoto(url = url, kind = kind)
    }

    private fun related(
        json: JsonObject,
        ownId: String,
    ): RelatedTitle? {
        val id = looseId(json["mangaId"])?.takeIf { it != ownId } ?: return null
        return RelatedTitle(
            mangaId = id,
            title = looseText(json["title"]) ?: return null,
            image = looseText(json["image"])?.takeIf(::isWebAddress),
            year = looseYear(json["year"]),
        )
    }

    private fun looseObjects(
        element: JsonElement?,
        cap: Int,
    ): List<JsonObject> = (element as? JsonArray)?.filterIsInstance<JsonObject>()?.take(cap).orEmpty()

    /** An id may come as text or as a whole number. */
    private fun looseId(element: JsonElement?): String? =
        looseText(element) ?: looseNumber(element)?.takeIf { it == floor(it) }?.toLong()?.toString()

    /** A year as text (`'2026'`, `'2019 to 2021'`) or as a number. */
    private fun looseYear(element: JsonElement?): String? =
        looseText(element) ?: looseNumber(element)?.takeIf { it == floor(it) && it > 0 }?.toInt()?.toString()

    private fun isWebAddress(text: String): Boolean = text.startsWith("https://") || text.startsWith("http://")

    fun chapter(json: JsonObject): SourceChapter? {
        val id = json["id"].idOrNull() ?: return null
        val fields = FieldReader(json)
        val name = fields.text("name") ?: DEFAULT_CHAPTER_NAME
        val number = fields.number("number") ?: 0.0
        val time = fields.number("time")?.toLong()
        val scanlator = fields.text("group")
        val volume = fields.text("volume")
        if (!fields.readable) return null
        return SourceChapter(
            id = id,
            name = name,
            number = number,
            timeEpochMillis = time,
            scanlator = scanlator,
            volume = volume,
            season = looseWhole(json["season"])?.takeIf { it >= 0 },
            seasonLabel = looseText(json["seasonName"]),
            seasonCover = looseText(json["seasonCover"])?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
            thumbnail = looseText(json["thumbnail"])?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
            durationSeconds = durationSeconds(json["duration"]),
            summary = looseText(json["summary"]),
            title = looseText(json["title"]),
            language = looseText(json["language"])?.trim()?.lowercase()?.ifEmpty { null },
        )
    }

    /** The optional episode fields of a chapter are read leniently: a field of the wrong type is dropped and the chapter still maps. */
    private fun looseText(element: JsonElement?): String? =
        (element as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.ifEmpty { null }

    /** A finite number from a JSON number or a numeric string. Text, a boolean, `null` and anything else is absent. */
    private fun looseNumber(element: JsonElement?): Double? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content
            .trim()
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() && abs(it) < Int.MAX_VALUE }
    }

    private fun looseWhole(element: JsonElement?): Int? = looseNumber(element)?.takeIf { it == floor(it) }?.toInt()

    /** `duration` is seconds. A value over [EPISODE_MILLIS_ABOVE] cannot be seconds (over 27 hours), so it is read as milliseconds. */
    private fun durationSeconds(element: JsonElement?): Int? {
        val raw = looseNumber(element)?.roundToInt() ?: return null
        if (raw <= 0) return null
        return (if (raw > EPISODE_MILLIS_ABOVE) raw / EPISODE_MILLIS_PER_SECOND else raw).takeIf { it > 0 }
    }

    /**
     * The result of `getChapterDetails`. A `referer` is folded into the headers, an explicit `Referer` header wins.
     *
     * An optional boolean `scrambled` asks the platform to put every page back in order after it fetches it (ADR 0011). Leave it
     * out when the script descrambles the pages itself, as `App.descrambleImage` does. Absent, `null` or anything but a JSON
     * boolean reads as false, and the rest of the chapter still maps.
     */
    fun chapterContent(json: JsonObject): ChapterContent? {
        val fields = FieldReader(json)
        val referer = fields.text("referer")
        val raw = fields.list("pages").orEmpty()
        val pages = ArrayList<String>(raw.size)
        val recipes = LinkedHashMap<String, String>()
        val pageHeaders = LinkedHashMap<String, Map<String, String>>()
        for (entry in raw) {
            // A page is its address, or an object with the address as `uri`, optional `headers` of its own and a `descramble` recipe.
            if (entry is JsonObject) {
                val uri = ((entry["uri"] ?: entry["url"]) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
                pages += uri
                stringMapOrNull(entry["headers"])?.takeIf { it.isNotEmpty() }?.let { pageHeaders[uri] = it }
                val recipe = entry["descramble"]
                if (recipe != null && recipe !is JsonNull) {
                    // A recipe the app will not run (not a permutation, too many tiles) makes the chapter unreadable, not a jigsaw.
                    val parsed = (recipe as? JsonObject)?.let { DescrambleRecipe.fromSource(it) } ?: return null
                    recipes[uri] = parsed.encode()
                }
            } else {
                pages += entry.interpolated()
            }
        }
        val text = fields.text("text")
        if (!fields.readable) return null
        return ChapterContent(
            pages = pages,
            headers = foldReferer(referer, stringMapOrNull(json["headers"])),
            text = text,
            scrambled = scrambledFlag(json),
            pageRecipes = recipes,
            pageHeaders = pageHeaders,
            book = bookFile(json),
        )
    }

    /**
     * The optional `book` of a chapter: `{ url, headers? }`, the file an EPUB, MOBI or PDF chapter is. Like `scrambled`, a new key
     * must not cost a chapter its pages, so a `book` that is not an object with an http or https `url` is left out, not unreadable.
     */
    private fun bookFile(json: JsonObject): BookFile? {
        val book = json["book"] as? JsonObject ?: return null
        val url =
            (book["url"] as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
                ?.trim()
                .orEmpty()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return null
        return BookFile(url = url, headers = stringMapOrNull(book["headers"]))
    }

    /** The result of `getChapterDates`. A date that is not a number is left out, and no `remaining` means done. */
    fun chapterDates(json: JsonObject): ChapterDates? {
        val fields = FieldReader(json)
        val remaining = fields.number("remaining") ?: 0.0
        if (!fields.readable) return null
        val times =
            (json["dates"] as? JsonObject)
                .orEmpty()
                .mapNotNull { (chapterId, value) ->
                    val primitive = value as? JsonPrimitive
                    val millis =
                        primitive
                            ?.takeIf { !it.isString }
                            ?.content
                            ?.toDoubleOrNull()
                            ?.toLong()
                    millis?.let { chapterId to it }
                }.toMap()
        return ChapterDates(times = times, done = remaining <= 0)
    }

    /** True only for a JSON `true`. A new key must not cost a chapter its pages, so a wrong type is false, not unreadable. */
    private fun scrambledFlag(json: JsonObject): Boolean {
        val primitive = json["scrambled"] as? JsonPrimitive ?: return false
        return !primitive.isString && primitive.content == "true"
    }

    /** The manga level `referer` convenience field. Anything but non blank text is ignored, as Dart ignored it. */
    private fun declaredReferer(json: JsonObject): String? = (json["referer"] as? JsonPrimitive)?.takeIf { it.isString }?.content

    /**
     * Adds [referer] to [headers] as `Referer`. A header the source declared itself wins, whatever its case, and a blank
     * referer adds nothing. Null when there is neither a header map nor a referer to add.
     */
    private fun foldReferer(
        referer: String?,
        headers: Map<String, String>?,
    ): Map<String, String>? {
        if (referer.isNullOrBlank()) return headers
        if (headers != null && headers.keys.any { it.equals(REFERER, ignoreCase = true) }) return headers
        return buildMap {
            put(REFERER, referer)
            headers?.let(::putAll)
        }
    }

    private const val UNTITLED = "Untitled"
    private const val EPISODE_MILLIS_ABOVE = 100_000
    private const val EPISODE_MILLIS_PER_SECOND = 1000
    private const val DEFAULT_CHAPTER_NAME = "Chapter"
    private const val NOVEL = "novel"
    private const val REFERER = "Referer"
    private const val MAX_CAST = 40
    private const val MAX_PHOTOS = 40
    private const val MAX_RELATED = 30
}

/**
 * A copy with [fallback] merged into [SourceManga.headers]: a key the result already declared wins, any other fallback
 * key is added. The same instance comes back when nothing is added. Some sources attach an auth header to their JSON calls
 * but not to the image URLs they return, so the headers that worked for the image's origin fill the gap.
 */
internal fun SourceManga.withFallbackHeaders(fallback: Map<String, String>?): SourceManga {
    if (fallback == null) return this
    val current = headers
    val merged = fallback + current.orEmpty()
    if (current != null && merged.size == current.size) return this
    return copy(headers = merged)
}

/** Fills [ChapterContent.headers] with [fallback] when the source gave none. A novel has no image to look one up for. */
internal fun ChapterContent.withFallbackHeaders(fallback: Map<String, String>?): ChapterContent =
    if (headers != null ||
        fallback == null
    ) {
        this
    } else {
        copy(headers = fallback)
    }
