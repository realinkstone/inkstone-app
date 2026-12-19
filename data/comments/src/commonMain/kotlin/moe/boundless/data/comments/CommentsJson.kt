package moe.boundless.data.comments

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.time.Instant

// A tolerant reader: an unknown field is ignored and a missing one takes its default, as the Flutter models do for a server that
// predates a field. Only a field the room cannot work without (an id, a body status) makes a row unreadable.
private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun parseAuthor(element: JsonElement?): CommentAuthor? {
    val json = element as? JsonObject ?: return null
    return CommentAuthor(
        id = json.text("id") ?: return null,
        username = json.text("username").orEmpty(),
        displayName = json.text("displayName") ?: json.text("username").orEmpty(),
        avatarUrl = json.text("avatarUrl").orEmpty(),
        verified = json.flag("verified") ?: false,
        roleLabel = (json["role"] as? JsonObject)?.text("label"),
    )
}

internal fun parseComment(element: JsonElement): Comment? {
    val json = element as? JsonObject ?: return null
    val id = json.text("id") ?: return null
    val label = json.text("chapterLabel")
    val sent = (json["chapterNumber"] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
    val created = json.text("createdAt")?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() } ?: return null
    return Comment(
        id = id,
        parentId = json.text("parentId"),
        depth = json.int("depth") ?: 0,
        body = json.text("body"),
        isSpoiler = json.flag("isSpoiler") ?: false,
        chapterLabel = label,
        chapterNumber = ChapterNumbers.normalize(sent) ?: ChapterNumbers.parse(label),
        rating = json.int("rating"),
        gifUrl = json.text("gifUrl"),
        status = json.text("status") ?: "visible",
        createdAtMillis = created,
        blockedAuthor = json.flag("blockedAuthor") ?: false,
        author = parseAuthor(json["author"]),
        score = json.int("score") ?: 0,
        viewerVote = json.int("viewerVote"),
        reactions = (json["reactions"] as? JsonArray).orEmpty().mapNotNull(::parseReaction),
    )
}

internal fun parseReaction(entry: JsonElement): CommentReaction? {
    val reaction = entry as? JsonObject ?: return null
    return CommentReaction(
        emoji = reaction.text("emoji") ?: return null,
        count = reaction.int("count") ?: 0,
        reacted = reaction.flag("reacted") ?: false,
    )
}

internal fun parseThread(element: JsonElement): CommentThread? {
    val json = element as? JsonObject ?: return null
    return CommentThread(
        id = json.text("id") ?: return null,
        displayTitle = json.text("displayTitle").orEmpty(),
        coverUrl = json.text("coverUrl"),
        medium = json.text("medium") ?: "manga",
        locked = json.flag("locked") ?: false,
    )
}

internal fun parseGifPage(element: JsonElement): GifPage? {
    val json = element as? JsonObject ?: return null
    val list = json["gifs"] as? JsonArray ?: return null
    return GifPage(items = list.mapNotNull(::parseGif), next = json.text("next"))
}

// A GIF the picker cannot show (no animated address, no still) is left out, not a failure of the page.
internal fun parseGif(element: JsonElement): GifItem? {
    val json = element as? JsonObject ?: return null
    val url = json.text("url")?.takeIf(String::isNotBlank) ?: return null
    return GifItem(
        id = json.text("id") ?: url,
        title = json.text("title").orEmpty(),
        previewUrl = json.text("previewUrl")?.takeIf(String::isNotBlank) ?: url,
        previewWidth = json.int("previewWidth") ?: 0,
        previewHeight = json.int("previewHeight") ?: 0,
        url = url,
    )
}

internal fun JsonElement.asObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()
