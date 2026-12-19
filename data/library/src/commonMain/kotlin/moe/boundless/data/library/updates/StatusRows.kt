package moe.boundless.data.library.updates

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import migrations.LibraryUpdateStatusEntity
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger

/** One source's figures as they sit in `sourcesJson`. A missing field reads as zero, as the Flutter record did. */
@Serializable
internal data class StoredSourceStat(
    val checked: Int = 0,
    val failed: Int = 0,
    val elapsedMs: Long = 0L,
    val tripped: Boolean = false,
)

/**
 * The per source figures of the last check as the text of one column. A text that does not parse reads as no figures, and a
 * source entry that does not parse is dropped on its own, because a damaged cell must not hide the whole last check.
 */
internal object StatusJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(sources: Map<String, SourceSweepStat>): String =
        buildJsonObject {
            for ((id, stat) in sources) {
                put(id, json.encodeToJsonElement(StoredSourceStat(stat.checked, stat.failed, stat.elapsedMs, stat.tripped)))
            }
        }.toString()

    fun decode(text: String): Map<String, SourceSweepStat> {
        val root =
            try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (malformed: SerializationException) {
                null
            } catch (malformed: IllegalArgumentException) {
                null
            } ?: return emptyMap()
        val sources = LinkedHashMap<String, SourceSweepStat>(root.size)
        for ((id, element) in root) {
            val stat =
                try {
                    json.decodeFromJsonElement(StoredSourceStat.serializer(), element)
                } catch (malformed: SerializationException) {
                    continue
                } catch (malformed: IllegalArgumentException) {
                    continue
                }
            sources[id] = SourceSweepStat(stat.checked, stat.failed, stat.elapsedMs, stat.tripped)
        }
        return sources
    }
}

/** The stored row as the domain reads it. A trigger this build does not know reads as a manual check, as the Flutter store did. */
internal fun LibraryUpdateStatusEntity.toStatus(): LibraryUpdateStatus =
    LibraryUpdateStatus(
        atEpochMillis = atEpochMillis,
        trigger = UpdateTrigger.entries.firstOrNull { it.name == triggerName } ?: UpdateTrigger.Manual,
        checked = checked.toInt(),
        skipped = skipped.toInt(),
        updated = updated.toInt(),
        failed = failed.toInt(),
        skippedMissing = skippedMissing.toInt(),
        skippedDisabled = skippedDisabled.toInt(),
        skippedUnreachable = skippedUnreachable.toInt(),
        durationMs = durationMs,
        sources = StatusJson.decode(sourcesJson),
    )
