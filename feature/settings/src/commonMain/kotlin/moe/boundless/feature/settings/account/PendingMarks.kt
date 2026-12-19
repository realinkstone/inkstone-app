package moe.boundless.feature.settings.account

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarkChange

/** The read marks that wait to go to the account, as the text the device keeps them in. */
internal object PendingMarks {
    fun encode(changes: List<ReadMarkChange>): String? =
        if (changes.isEmpty()) {
            null
        } else {
            JsonArray(
                changes.mapNotNull { change ->
                    val chapter = change.chapterIds.firstOrNull() ?: return@mapNotNull null
                    buildJsonObject {
                        put("s", change.series.sourceId)
                        put("m", change.series.mangaId)
                        put("c", chapter)
                        put("r", change.read)
                        put("t", change.atEpochMillis)
                    }
                },
            ).toString()
        }

    /** What was kept, or nothing when the text cannot be read: a lost mark is better than a crash. */
    fun decode(text: String?): List<ReadMarkChange> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            (Json.parseToJsonElement(text) as? JsonArray).orEmpty().mapNotNull { element ->
                val row = element as? JsonObject ?: return@mapNotNull null
                ReadMarkChange(
                    SeriesRef((row["s"] as JsonPrimitive).content, (row["m"] as JsonPrimitive).content),
                    listOf((row["c"] as JsonPrimitive).content),
                    (row["r"] as JsonPrimitive).boolean,
                    (row["t"] as JsonPrimitive).long,
                )
            }
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: ClassCastException) {
            emptyList()
        } catch (_: NullPointerException) {
            emptyList()
        }
    }
}
