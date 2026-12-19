package moe.boundless.data.sources.state

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import migrations.InstalledSourceEntity
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium

/** Switches are stored as 0 or 1: the built-in Boolean mapping does not work in a migration file. */
internal fun Boolean.toColumn(): Long = if (this) 1L else 0L

internal fun InstalledSourceEntity.toModel(): InstalledSource =
    InstalledSource(
        id = id,
        name = name,
        version = version,
        repoUrl = repoUrl,
        medium = medium.toMedium(),
        description = description,
        website = website,
        iconUrl = iconUrl,
        rating = rating.toRating(),
        language = language,
        sha256 = sha256,
        hosts = decodeStringList(hostsJson),
        settingsSchema = SettingsSchemaJson.decode(settingsSchemaJson),
        enabled = enabled != 0L,
        pinned = pinned != 0L,
        alwaysIncognito = alwaysIncognito != 0L,
        allowAllHosts = allowAllHosts != 0L,
        ratingOverride = ratingOverride?.toRating(),
        pinnedFeedIds = decodeStringList(pinnedFeedIdsJson),
    )

internal fun SourceMedium.toColumn(): String =
    when (this) {
        SourceMedium.Comics -> "comics"
        SourceMedium.Novel -> "novel"
        SourceMedium.Both -> "both"
        SourceMedium.Video -> "video"
    }

/** A row with no known medium is a comics source, as a listing with no medium is. */
private fun String.toMedium(): SourceMedium =
    if (this == "anime") SourceMedium.Video else SourceMedium.entries.firstOrNull { it.toColumn() == this } ?: SourceMedium.Comics

internal fun SourceContentRating.toColumn(): String = name.lowercase()

/** An unknown name reads as safe, as the Dart `firstWhere` did, for the declared rating and the override alike. */
private fun String.toRating(): SourceContentRating =
    SourceContentRating.entries.firstOrNull { it.toColumn() == this } ?: SourceContentRating.Safe

internal fun encodeStringList(values: List<String>): String = JsonArray(values.map(::JsonPrimitive)).toString()

/** Reads a stored list of text; anything that is not a JSON array reads as empty rather than failing a listing. */
internal fun decodeStringList(text: String): List<String> {
    val array =
        try {
            Json.parseToJsonElement(text) as? JsonArray
        } catch (_: IllegalArgumentException) {
            null
        } ?: return emptyList()
    return array.mapNotNull { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.contentOrNull }
}
