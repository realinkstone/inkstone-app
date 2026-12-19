package moe.boundless.feature.backup.engine

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LinkedSource

/** The `linkedSources` array of a library record as the file spells it: `extensionId`, `mangaId` and `sourceLabel` per link. */
internal object LinkedSourcesCodec {
    /** The array as compact text, or null for no links. */
    fun encode(links: List<LinkedSource>): String? {
        if (links.isEmpty()) return null
        val array =
            buildJsonArray {
                for (link in links) {
                    add(
                        buildJsonObject {
                            put("extensionId", link.series.sourceId)
                            put("mangaId", link.series.mangaId)
                            put("sourceLabel", link.sourceLabel)
                        },
                    )
                }
            }
        return array.toString()
    }

    /** The links of [text], in file order. A member that is not a complete link is skipped; damaged text gives none. */
    fun decode(text: String?): List<LinkedSource> {
        if (text == null) return emptyList()
        val array =
            try {
                Json.parseToJsonElement(text) as? JsonArray
            } catch (failure: SerializationException) {
                null
            } ?: return emptyList()
        return array.mapNotNull { element ->
            val member = element as? JsonObject ?: return@mapNotNull null
            val source = member.text("extensionId") ?: return@mapNotNull null
            val manga = member.text("mangaId") ?: return@mapNotNull null
            val label = member.text("sourceLabel") ?: return@mapNotNull null
            LinkedSource(SeriesRef(source, manga), label)
        }
    }

    private fun JsonObject.text(name: String): String? =
        (this[name] as? JsonPrimitive)
            ?.takeIf {
                it.isString
            }?.contentOrNull
            ?.takeIf { it.isNotEmpty() }
}
