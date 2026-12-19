package moe.boundless.core.model.tts

/**
 * Turns a chapter's text into what should be said by dropping what the reader chose to skip. Pronunciation is [PronunciationEngine].
 * Pure, so both platforms agree on one test.
 */
public object SpeechTextPrep {
    private val authorNoteLine =
        Regex(
            """^\s*[\[(<*]*\s*(a\s*/\s*n|t\s*/\s*n|e\s*/\s*n|tln|author'?s?\s+notes?|translator'?s?\s+notes?|editor'?s?\s+notes?)\b.*$""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
        )
    private val bracketedNote =
        Regex("""[\[(]\s*(a\s*/\s*n|t\s*/\s*n|tln|author'?s?\s+note|translator'?s?\s+note)\b[^\])]*[\])]""", RegexOption.IGNORE_CASE)
    private val link = Regex("""(https?://|www\.)\S+""", RegexOption.IGNORE_CASE)
    private val squareBrackets = Regex("""\[[^\]\n]*]""")
    private val asterisks = Regex("""\*+[^*\n]+\*+""")

    private val stutter = Regex("""\b([A-Za-z])-([A-Za-z]+)""")
    private val stretched = Regex("""(\p{L})\1{3,}""")
    private val marks = Regex("""([!?])[!?]{2,}""")
    private val emphasis = Regex("""[*_]{1,3}([^*_\n]+)[*_]{1,3}""")
    private val spacedDots = Regex("""\.\s\.(\s\.)+""")

    /**
     * [text] the way a voice should be given it: a stutter ("W-What") is the word without the letter an engine would spell out, a
     * stretched sound ("Nooooo") is cut to three letters, a run of "!!!" or "?!?!" is one mark, markdown emphasis loses its stars,
     * spaced dots (". . .") become one ellipsis, and typographic dashes and dots become the plain ones the engines read well.
     */
    public fun normalize(text: String): String {
        var out = text
        out =
            stutter.replace(out) { m ->
                val letter = m.groupValues[1]
                val word = m.groupValues[2]
                if (word.startsWith(letter, ignoreCase = true)) word else m.value
            }
        out = stretched.replace(out) { it.groupValues[1].repeat(3) }
        out = marks.replace(out) { it.groupValues[1] }
        out = emphasis.replace(out) { it.groupValues[1] }
        out = spacedDots.replace(out, "\u2026")
        return out.replace("\u00A0", " ").replace(Regex("""[ \t]{2,}"""), " ")
    }

    /** [text] with what [rules] skip taken out. Blank lines left behind are collapsed. */
    public fun skip(
        text: String,
        rules: SkipRules,
    ): String {
        var out = text
        if (rules.authorNotes) out = authorNoteLine.replace(out, "").let { bracketedNote.replace(it, "") }
        if (rules.links) out = link.replace(out, "")
        if (rules.brackets) out = asterisks.replace(squareBrackets.replace(out, ""), "")
        for (pattern in rules.custom) {
            val regex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: continue
            out = regex.replace(out, "")
        }
        return out.replace(Regex("""[ \t]+\n"""), "\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
    }

    /** [segments] without headings when [rules] skip them. */
    public fun withoutHeadings(
        segments: List<SpeechSegment>,
        rules: SkipRules,
    ): List<SpeechSegment> = if (rules.headings) segments.filter { it.kind != SegmentKind.Heading } else segments
}
