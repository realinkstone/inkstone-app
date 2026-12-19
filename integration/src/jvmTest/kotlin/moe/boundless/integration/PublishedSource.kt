package moe.boundless.integration

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okio.ByteString.Companion.encodeUtf8

/** The repository every flow test publishes to. */
internal const val REPO_URL = "https://repo.example/repo"

/** One source a test publishes to its repository, with the fields a manifest entry carries. */
internal data class PublishedSource(
    val id: String,
    val code: String,
    val name: String = id,
    val version: String = "1.0.0",
    val hosts: List<String> = emptyList(),
    /** `mature` or `adult` as a manifest spells it, or null for a safe source. */
    val rating: String? = null,
    val settingsSchema: JsonArray = JsonArray(emptyList()),
) {
    /** The lower case hex SHA-256 a repository publishes for [code]. */
    val sha256: String get() = code.encodeUtf8().sha256().hex()
}

/** The text of the `versioning.json` a repository serves for [sources]. */
internal fun manifestOf(sources: Collection<PublishedSource>): String =
    buildJsonObject {
        putJsonArray("sources") {
            sources.forEach { source ->
                add(
                    buildJsonObject {
                        put("id", source.id)
                        put("name", source.name)
                        put("version", source.version)
                        put("sha256", source.sha256)
                        source.rating?.let { put("contentRating", it) }
                        putJsonArray("hosts") { source.hosts.forEach { add(it) } }
                        put("settingsSchema", source.settingsSchema)
                    },
                )
            }
        }
    }.toString()
