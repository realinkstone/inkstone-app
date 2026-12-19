package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.model.tts.MatchKind
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.PronunciationScope

/**
 * The stored pronunciation dictionary: a JSON array of entries. Reading is lenient: an entry with no id or no text to find is
 * dropped, a missing key takes its default, an unknown kind or scope takes the default, and a damaged file reads as empty.
 */
public object PronunciationJson {
    /** The most entries kept. */
    public const val MAX_ENTRIES: Int = 5_000

    private val json = Json { ignoreUnknownKeys = true }

    /** The entries stored as [text], none when it is empty or cannot be read. */
    public fun decode(text: String?): List<PronunciationEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { (it as? JsonObject)?.let(::entry) }.take(MAX_ENTRIES)
    }

    /** [entries] as the text stored. */
    public fun encode(entries: List<PronunciationEntry>): String =
        buildJsonArray {
            for (e in entries.take(MAX_ENTRIES)) {
                add(
                    buildJsonObject {
                        put("id", e.id)
                        put("match", e.match)
                        put("say", e.say)
                        e.ipa?.let { put("ipa", it) }
                        put("kind", e.kind.name)
                        put("caseSensitive", e.caseSensitive)
                        put("scope", e.scope.name)
                        e.scopeKey?.let { put("scopeKey", it) }
                        put("enabled", e.enabled)
                        e.note?.let { put("note", it) }
                    },
                )
            }
        }.toString()

    private fun entry(o: JsonObject): PronunciationEntry? {
        val id = o.text("id")?.takeIf { it.isNotEmpty() } ?: return null
        val match = o.text("match")?.takeIf { it.isNotEmpty() } ?: return null
        return PronunciationEntry(
            id = id,
            match = match,
            say = o.text("say").orEmpty(),
            ipa = o.text("ipa")?.takeIf { it.isNotBlank() },
            kind = o.text("kind")?.let { name -> MatchKind.entries.firstOrNull { it.name == name } } ?: MatchKind.Word,
            caseSensitive = (o["caseSensitive"] as? JsonPrimitive)?.booleanOrNull ?: false,
            scope =
                o.text("scope")?.let { name ->
                    PronunciationScope.entries.firstOrNull { it.name == name }
                } ?: PronunciationScope.Global,
            scopeKey = o.text("scopeKey")?.takeIf { it.isNotEmpty() },
            enabled = (o["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
            note = o.text("note")?.takeIf { it.isNotBlank() },
        )
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
