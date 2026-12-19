package moe.boundless.data.sources.manifest

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing
import moe.boundless.data.sources.SourceLimits

private val manifestJson = Json { ignoreUnknownKeys = true }

/**
 * Turns the text of a repository's `versioning.json` into listings. One malformed or unsupported entry never takes
 * the rest of the catalog down: it is left out.
 */
internal object RepoManifestParser {
    fun parse(text: String): Outcome<List<SourceListing>> {
        val root =
            try {
                manifestJson.parseToJsonElement(text) as? JsonObject
            } catch (_: SerializationException) {
                null
            } ?: return Outcome.Failure(AppError.Parse(NOT_VALID_JSON))

        val sources = root["sources"] as? JsonArray ?: return Outcome.Success(emptyList())
        val listings =
            sources
                .asSequence()
                .take(SourceLimits.MAX_LISTINGS)
                .mapNotNull { element ->
                    try {
                        manifestJson.decodeFromJsonElement(SourceDto.serializer(), element).toListingOrNull()
                    } catch (_: SerializationException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }.toList()
        return Outcome.Success(listings)
    }

    private const val NOT_VALID_JSON = "That repo's manifest is not valid JSON."
}
