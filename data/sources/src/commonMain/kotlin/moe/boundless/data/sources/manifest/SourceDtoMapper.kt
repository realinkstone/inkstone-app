package moe.boundless.data.sources.manifest

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.sources.SourceLimits

/**
 * The listing this DTO describes, or null when it declares a medium the app cannot open or is marked as only for
 * another app. A copy installed before keeps working; it is just not listed.
 */
internal fun SourceDto.toListingOrNull(): SourceListing? {
    if (tags.any { it.trim().lowercase() in OTHER_APP_TAGS }) return null
    val sourceMedium = medium.toMediumOrNull() ?: return null
    return SourceListing(
        id = id,
        name = name ?: id,
        version = version ?: DEFAULT_VERSION,
        medium = sourceMedium,
        description = description,
        capabilities = capabilities.take(SourceLimits.MAX_LISTING_CAPABILITIES),
        website = website,
        iconUrl = iconUrl,
        contentRating = contentRating.toRating(),
        language = language,
        sha256 = sha256,
        hosts = hosts.take(SourceLimits.MAX_LISTING_HOSTS),
        settingsSchema = settingsSchema.take(SourceLimits.MAX_LISTING_FIELDS).mapNotNull { it.toFieldOrNull() },
    )
}

private const val DEFAULT_VERSION = "0.0.0"

/** Repository tags that keep a source to a different app. */
private val OTHER_APP_TAGS = setOf("sumizuri-exclusive")

/** No medium is a repository older than the field, which means comics. Anime and video are video; anything else is unsupported. */
private fun String?.toMediumOrNull(): SourceMedium? =
    when (this) {
        null, "comics" -> SourceMedium.Comics
        "novel" -> SourceMedium.Novel
        "both" -> SourceMedium.Both
        "anime", "video" -> SourceMedium.Video
        else -> null
    }

private fun String?.toRating(): SourceContentRating =
    when (this) {
        "mature" -> SourceContentRating.Mature
        "adult" -> SourceContentRating.Restricted
        else -> SourceContentRating.Safe
    }

/** A field that cannot be read back, because it names no key, is dropped rather than failing the whole listing. */
private fun SettingsFieldDto.toFieldOrNull(): SettingsField? {
    val text = label.orEmpty()
    val mappedOptions =
        options.take(SourceLimits.MAX_FIELD_OPTIONS).map {
            SettingsOption(
                value = it.value.asText(),
                label =
                    it.label ?: it.value.asText(),
            )
        }
    return when (type) {
        "section" -> SettingsField.Section(label = text)
        "toggle" -> key?.let { SettingsField.Toggle(it, text, default = default.asBooleanOrNull()) }
        "select" -> key?.let { SettingsField.Select(it, text, mappedOptions, default = default.asTextOrNull()) }
        "multiSelect" -> key?.let { SettingsField.MultiSelect(it, text, mappedOptions, default = default.asTextListOrNull()) }
        else -> key?.let { SettingsField.Text(it, text, secure = secure, placeholder = placeholder) }
    }
}

private fun JsonElement.asText(): String = (this as? JsonPrimitive)?.contentOrNull ?: toString()

private fun JsonElement?.asTextOrNull(): String? =
    when (this) {
        null, JsonNull -> null
        else -> asText()
    }

private fun JsonElement?.asBooleanOrNull(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

private fun JsonElement?.asTextListOrNull(): List<String>? = (this as? JsonArray)?.map { it.asText() }
