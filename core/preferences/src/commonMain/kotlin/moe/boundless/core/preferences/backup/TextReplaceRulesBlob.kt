package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.preferences.reader.TextReplaceJson
import moe.boundless.core.preferences.reader.TextReplaceRules

/**
 * `text_replace_rules_store_v1` over [TextReplaceRules]. The whole document is the blob. A restore merges it in by rule id and
 * time, as the Flutter store did, so rules edited here since the file was written are kept and a deletion only removes a rule it
 * is newer than.
 */
internal class TextReplaceRulesBlob(
    private val rules: TextReplaceRules,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.TEXT_REPLACE, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject = TextReplaceJson.encode(rules.document.first())

    override suspend fun apply(incoming: JsonObject) {
        val other = TextReplaceJson.decode(incoming)
        rules.update { it.merge(other) }
    }

    private companion object {
        val FIELDS = setOf("rules", "removed", "titleOff")
    }
}
