package moe.boundless.core.model.tts

/**
 * The plain text form of a pronunciation dictionary, one entry a line, so a reader can paste a list from a forum or share theirs:
 *
 *     duge = doo-guh
 *     杜哥 = doo-guh
 *     Xiao Ming = shyow meeng | ʃjaʊ mɪŋ
 *
 * A line is `match = say`, with `| ipa` after it for phonemes. A line that starts with `#` or is empty is skipped, and so is one with no `=`.
 */
public object PronunciationBulk {
    /** The entries [text] holds. [scope] and [scopeKey] are given to every one. */
    public fun parse(
        text: String,
        scope: PronunciationScope = PronunciationScope.Global,
        scopeKey: String? = null,
    ): List<PronunciationEntry> {
        val out = ArrayList<PronunciationEntry>()
        for ((index, raw) in text.lines().withIndex()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val equals = line.indexOf('=')
            if (equals <= 0) continue
            val match = line.substring(0, equals).trim()
            val rest = line.substring(equals + 1)
            val bar = rest.indexOf('|')
            val say = (if (bar >= 0) rest.substring(0, bar) else rest).trim()
            val ipa = if (bar >= 0) rest.substring(bar + 1).trim().ifEmpty { null } else null
            if (match.isEmpty() || (say.isEmpty() && ipa == null)) continue
            out +=
                PronunciationEntry(
                    id = "bulk-$index-${match.hashCode()}",
                    match = match,
                    say = say,
                    ipa = ipa,
                    scope = scope,
                    scopeKey = scopeKey,
                )
        }
        return out
    }

    /** [entries] as lines [parse] reads back. The scope and the switches are not part of the text. */
    public fun format(entries: List<PronunciationEntry>): String =
        entries.joinToString("\n") { e ->
            buildString {
                append(e.match).append(" = ").append(e.say)
                e.ipa?.let { append(" | ").append(it) }
            }
        }
}
