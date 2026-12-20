package moe.boundless.data.sources.manifest

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** One `sources` entry of a repository's `versioning.json`, exactly as published. Mapped, never exposed. */
@Serializable
internal data class SourceDto(
    val id: String,
    val name: String? = null,
    val version: String? = null,
    val medium: String? = null,
    val description: String? = null,
    val capabilities: List<String> = emptyList(),
    val website: String? = null,
    val iconUrl: String? = null,
    @SerialName("contentRating") val contentRating: String? = null,
    val language: String? = null,
    val sha256: String? = null,
    val hosts: List<String> = emptyList(),
    val settingsSchema: List<SettingsFieldDto> = emptyList(),
    /** Lowercase labels for the whole source, such as `hentai` or `sumizuri-exclusive`. Unknown ones are ignored. */
    val tags: List<String> = emptyList(),
)

@Serializable
internal data class SettingsFieldDto(
    val type: String? = null,
    val key: String? = null,
    val label: String? = null,
    val secure: Boolean = false,
    val placeholder: String? = null,
    val default: JsonElement? = null,
    val options: List<SettingsOptionDto> = emptyList(),
)

@Serializable
internal data class SettingsOptionDto(
    val value: JsonElement,
    val label: String? = null,
)
