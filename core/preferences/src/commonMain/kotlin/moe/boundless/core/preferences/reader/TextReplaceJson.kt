package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceEngine
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.model.reader.replace.TitleReplaceOverride

/**
 * The stored document of the text replacement rules, byte compatible with the Flutter `text_replace_rules_store_v1`: `rules`,
 * the record of `removed` ids with their time, and `titleOff` for the titles that switched rules off. Reading is lenient: a rule
 * with no id or pattern is dropped, a missing key takes its default, and a damaged top level reads as empty.
 */
public object TextReplaceJson {
    /** The `format` of an export file. */
    public const val EXPORT_FORMAT: String = "boundless-text-replace-rules"

    /** The largest export file that is read. */
    public const val MAX_IMPORT_BYTES: Int = 1024 * 1024

    private val json = Json { ignoreUnknownKeys = true }

    /** The document stored as [text], empty when there is none or it cannot be read. */
    public fun decode(text: String?): TextReplaceDocument {
        if (text.isNullOrBlank()) return TextReplaceDocument()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return TextReplaceDocument()
        return decode(root)
    }

    /** The document [root] holds. */
    public fun decode(root: JsonObject): TextReplaceDocument {
        val seen = HashSet<String>()
        val rules =
            root
                .array("rules")
                .orEmpty()
                .mapNotNull { rule(it) }
                .filter { seen.add(it.id) }
        val removed =
            root
                .obj("removed")
                .orEmpty()
                .mapNotNull { (id, stamp) -> stamp.longOrNull()?.let { id to it } }
                .toMap()
        val titles =
            root
                .obj("titleOff")
                .orEmpty()
                .mapNotNull { (key, value) ->
                    val entry = value as? JsonObject ?: return@mapNotNull null
                    key to
                        TitleReplaceOverride(
                            all = entry.bool("all") == true,
                            disabledRuleIds =
                                entry
                                    .array("disabledRuleIds")
                                    ?.names()
                                    .orEmpty()
                                    .toSet(),
                            updatedAt = entry["updatedAt"].longOrNull() ?: 0,
                        )
                }.toMap()
        return TextReplaceDocument(rules, removed, titles)
    }

    /** [document] as stored. */
    public fun encode(document: TextReplaceDocument): JsonObject =
        buildJsonObject {
            putJsonArray("rules") { document.rules.forEach { add(encode(it)) } }
            if (document.removed.isNotEmpty()) {
                putJsonObject("removed") { document.removed.forEach { (id, at) -> put(id, at) } }
            }
            if (document.titles.isNotEmpty()) {
                putJsonObject("titleOff") {
                    document.titles.forEach { (key, title) ->
                        putJsonObject(key) {
                            put("all", title.all)
                            putJsonArray("disabledRuleIds") { title.disabledRuleIds.sorted().forEach { add(JsonPrimitive(it)) } }
                            put("updatedAt", title.updatedAt)
                        }
                    }
                }
            }
        }

    /** [document] as the text kept in the preferences. */
    public fun encodeText(document: TextReplaceDocument): String = encode(document).toString()

    /** One rule as stored and as exported. */
    public fun encode(rule: TextReplaceRule): JsonObject =
        buildJsonObject {
            put("id", rule.id)
            put("name", rule.name)
            put("group", rule.group)
            put("pattern", rule.pattern)
            put("replacement", rule.replacement)
            put("isRegex", rule.isRegex)
            put("applyToContent", rule.applyToContent)
            put("applyToTitle", rule.applyToTitle)
            put("enabled", rule.enabled)
            put("order", rule.order)
            if (rule.includeSources.isNotEmpty()) putJsonArray("includeSources") { rule.includeSources.forEach { add(JsonPrimitive(it)) } }
            if (rule.excludeSources.isNotEmpty()) putJsonArray("excludeSources") { rule.excludeSources.forEach { add(JsonPrimitive(it)) } }
            if (rule.failing) put("failing", true)
            put("updatedAt", rule.updatedAt)
        }

    /** The export file of [document]: native JSON, rules only, in run order. */
    public fun export(document: TextReplaceDocument): String =
        buildJsonObject {
            put("format", EXPORT_FORMAT)
            put("version", 1)
            put("rules", buildJsonArray { document.ordered.forEach { add(encode(it)) } })
        }.toString()

    /** What [parseExport] found: the rules that pass the check a save makes, and how many did not. */
    public class Parsed(
        public val rules: List<TextReplaceRule>,
        public val rejected: Int,
    )

    /** The rules in an export file, each checked the way a save checks it, or null when [source] is not an export file. */
    public fun parseExport(source: String): Parsed? {
        if (source.length > MAX_IMPORT_BYTES) return null
        val root = runCatching { json.parseToJsonElement(source) as? JsonObject }.getOrNull() ?: return null
        if (root.text("format") != EXPORT_FORMAT) return null
        val list = root.array("rules") ?: return null
        val rules = ArrayList<TextReplaceRule>()
        var rejected = 0
        for (item in list) {
            val rule = rule(item)
            if (rule == null || TextReplaceEngine.validate(rule.pattern, rule.isRegex, rule.replacement) != null) {
                rejected++
            } else {
                rules += rule
            }
        }
        return Parsed(rules, rejected)
    }

    // Null when the element has no usable id or pattern.
    private fun rule(element: JsonElement): TextReplaceRule? {
        val item = element as? JsonObject ?: return null
        val id = item.text("id")?.takeIf { it.isNotEmpty() } ?: return null
        val pattern = item.text("pattern") ?: return null
        return TextReplaceRule(
            id = id,
            pattern = pattern,
            replacement = item.text("replacement").orEmpty(),
            name = item.text("name").orEmpty(),
            group = item.text("group").orEmpty(),
            isRegex = item.bool("isRegex") ?: true,
            applyToContent = item.bool("applyToContent") ?: true,
            applyToTitle = item.bool("applyToTitle") ?: false,
            enabled = item.bool("enabled") ?: true,
            order = item.number("order")?.takeIf { it.isFinite() }?.toInt() ?: 0,
            includeSources =
                item
                    .array("includeSources")
                    ?.names()
                    .orEmpty()
                    .filter { it.isNotEmpty() },
            excludeSources =
                item
                    .array("excludeSources")
                    ?.names()
                    .orEmpty()
                    .filter { it.isNotEmpty() },
            failing = item.bool("failing") ?: false,
            updatedAt = item["updatedAt"].longOrNull() ?: 0,
        )
    }

    private fun JsonElement?.longOrNull(): Long? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull || primitive.isString) return null
        return primitive.content
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?.toLong()
    }
}
