package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.model.tts.CharacterVoice
import moe.boundless.core.model.tts.Dynamics
import moe.boundless.core.model.tts.PauseSettings
import moe.boundless.core.model.tts.SkipRules
import moe.boundless.core.model.tts.TtsSettings
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.core.model.tts.VoiceShaping

/** The stored read aloud settings as one JSON object. Reading is lenient: a missing key takes its default and a damaged file reads as the defaults. */
public object TtsSettingsJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** The settings stored as [text]. */
    public fun decode(text: String?): TtsSettings {
        if (text.isNullOrBlank()) return TtsSettings()
        val o = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return TtsSettings()
        val d = TtsSettings()
        val s = o.obj("shaping")
        val p = o.obj("pauses")
        val k = o.obj("skip")
        return TtsSettings(
            tier = o.str("tier")?.let { n -> TtsTier.entries.firstOrNull { it.name == n } } ?: d.tier,
            narrationVoice = VoiceId.parse(o.str("narration")),
            dialogueVoice = VoiceId.parse(o.str("dialogue")),
            shaping =
                VoiceShaping(
                    depthSemitones = s.num("depth") ?: 0.0,
                    warmthDb = s.num("warmth") ?: 0.0,
                    presenceDb = s.num("presence") ?: 0.0,
                    brightnessDb = s.num("brightness") ?: 0.0,
                    dynamics = s.str("dynamics")?.let { n -> Dynamics.entries.firstOrNull { it.name == n } } ?: Dynamics.Off,
                    roomPercent = s.int("room") ?: 0,
                    speed = s.num("speed") ?: 1.0,
                    paceVariancePercent = s.int("pace") ?: 0,
                ).clamped(),
            pauses =
                PauseSettings(
                    p.int("comma") ?: d.pauses.commaMs,
                    p.int("sentence") ?: d.pauses.sentenceMs,
                    p.int("paragraph") ?: d.pauses.paragraphMs,
                    p.int("scene") ?: d.pauses.sceneBreakMs,
                    p.int("title") ?: d.pauses.titleMs,
                    p.int("ellipsis") ?: d.pauses.ellipsisMs,
                    p.int("dash") ?: d.pauses.dashMs,
                ).clamped(),
            skip =
                SkipRules(
                    authorNotes = k.bool("authorNotes") ?: d.skip.authorNotes,
                    links = k.bool("links") ?: d.skip.links,
                    headings = k.bool("headings") ?: d.skip.headings,
                    brackets = k.bool("brackets") ?: d.skip.brackets,
                    custom = (k?.get("custom") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                ),
            autoAdvance = o.bool("autoAdvance") ?: d.autoAdvance,
            autoButtonReadsAloud = o.bool("autoButtonReadsAloud") ?: d.autoButtonReadsAloud,
            vocalSounds = o.bool("vocalSounds") ?: d.vocalSounds,
            characters =
                (o.get("characters") as? JsonArray)?.mapNotNull { e ->
                    val c = e as? JsonObject ?: return@mapNotNull null
                    val name = c.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    CharacterVoice(name, VoiceId.parse(c.str("voice")))
                } ?: emptyList(),
        )
    }

    /** [settings] as the text stored. */
    public fun encode(settings: TtsSettings): String =
        buildJsonObject {
            put("tier", settings.tier.name)
            settings.narrationVoice?.let { put("narration", it.key) }
            settings.dialogueVoice?.let { put("dialogue", it.key) }
            put(
                "shaping",
                buildJsonObject {
                    val s = settings.shaping
                    put("depth", s.depthSemitones)
                    put("warmth", s.warmthDb)
                    put("presence", s.presenceDb)
                    put("brightness", s.brightnessDb)
                    put("dynamics", s.dynamics.name)
                    put("room", s.roomPercent)
                    put("speed", s.speed)
                    put("pace", s.paceVariancePercent)
                },
            )
            put(
                "pauses",
                buildJsonObject {
                    val p = settings.pauses
                    put("comma", p.commaMs)
                    put("sentence", p.sentenceMs)
                    put("paragraph", p.paragraphMs)
                    put("scene", p.sceneBreakMs)
                    put("title", p.titleMs)
                    put("ellipsis", p.ellipsisMs)
                    put("dash", p.dashMs)
                },
            )
            put(
                "skip",
                buildJsonObject {
                    val k = settings.skip
                    put("authorNotes", k.authorNotes)
                    put("links", k.links)
                    put("headings", k.headings)
                    put("brackets", k.brackets)
                    put("custom", buildJsonArray { k.custom.forEach { add(JsonPrimitive(it)) } })
                },
            )
            put("autoAdvance", settings.autoAdvance)
            put("autoButtonReadsAloud", settings.autoButtonReadsAloud)
            put("vocalSounds", settings.vocalSounds)
            put(
                "characters",
                buildJsonArray {
                    for (c in settings.characters) {
                        add(
                            buildJsonObject {
                                put("name", c.name)
                                c.voice?.let { put("voice", it.key) }
                            },
                        )
                    }
                },
            )
        }.toString()

    private fun JsonObject?.str(key: String): String? = (this?.get(key) as? JsonPrimitive)?.contentOrNull

    private fun JsonObject?.num(key: String): Double? = (this?.get(key) as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject?.int(key: String): Int? = (this?.get(key) as? JsonPrimitive)?.intOrNull

    private fun JsonObject?.bool(key: String): Boolean? = (this?.get(key) as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject?.obj(key: String): JsonObject? = this?.get(key) as? JsonObject
}
