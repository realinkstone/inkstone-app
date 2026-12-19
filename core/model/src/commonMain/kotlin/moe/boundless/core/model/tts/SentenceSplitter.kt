package moe.boundless.core.model.tts

/** What a piece of a chapter is, so each can get its own voice and pause. */
public enum class SegmentKind {
    Narration,
    Dialogue,
    Heading,
    SceneBreak,
}

/** One sentence (or a break) to say, with what follows it. */
public data class SpeechSegment(
    val text: String,
    val kind: SegmentKind,
    /** The character who says this piece, when the paragraph names one of the known characters next to it; null otherwise. */
    val speaker: String? = null,
    /** This is the last piece of its paragraph, so a paragraph pause follows. */
    val endsParagraph: Boolean = false,
)

/**
 * Cuts a chapter's text into the pieces a voice says one at a time. A piece is a sentence; what is inside quotation marks is
 * [SegmentKind.Dialogue] and the rest [SegmentKind.Narration], so `"I know," she whispered.` is two pieces with the quote marks
 * left out of the speech. A line of stars or dashes is a scene break and a short first line like `Chapter 12` a heading. Pure, so
 * both platforms split a chapter the same way.
 */
public object SentenceSplitter {
    private val sceneBreak = Regex("""^\s*([*~=_\-#•◆◇◈✦]\s*){3,}$""")

    // Prologue, Epilogue and Interlude stand alone; Chapter, Episode, Volume and Part need a number after them, so a sentence that
    // starts "Part of me wanted to run." is not taken for a heading.
    private val heading =
        Regex(
            """^\s*((prologue|epilogue|interlude)\b.{0,60}|(chapter|ch\.?|episode|ep\.?|volume|vol\.?|part)\s*""" +
                """(\d+|[ivxlcdm]+\b|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|""" +
                """sixteen|seventeen|eighteen|nineteen|twenty)\b.{0,60})$""",
            RegexOption.IGNORE_CASE,
        )
    private val CJK_ENDS = setOf('。', '！', '？', '｡')
    private val openQuotes = setOf('"', '“', '「', '『', '«')
    private val closeQuotes = setOf('"', '”', '」', '』', '»')
    private val abbreviations =
        setOf(
            "mr",
            "mrs",
            "ms",
            "dr",
            "prof",
            "sr",
            "jr",
            "st",
            "vs",
            "etc",
            "no",
            "vol",
            "ch",
            "fig",
            "inc",
            "ltd",
            "co",
            "a.m",
            "p.m",
            "u.s",
            "u.k",
            "e.g",
            "i.e",
            "approx",
            "dept",
            "gen",
            "col",
            "capt",
            "lt",
            "sgt",
            "rev",
            "hon",
            "mt",
        )

    /** The pieces of [text], paragraph by paragraph. A heading is only taken from the very first line. */
    public fun split(
        text: String,
        names: List<String> = emptyList(),
    ): List<SpeechSegment> {
        val out = ArrayList<SpeechSegment>()
        val paragraphs = text.replace("\r\n", "\n").split(Regex("""\n\s*\n|\n"""))
        var first = true
        for (raw in paragraphs) {
            val paragraph = raw.trim()
            if (paragraph.isEmpty()) continue
            when {
                // A paragraph of nothing but marks ("...", a row of dots or stars) is a beat of silence, not words to read.
                sceneBreak.matches(paragraph) || paragraph.none { it.isLetterOrDigit() } -> {
                    out += SpeechSegment("", SegmentKind.SceneBreak, endsParagraph = true)
                }

                first && heading.matches(paragraph) -> {
                    out += SpeechSegment(paragraph, SegmentKind.Heading, endsParagraph = true)
                }

                else -> {
                    val pieces = attribute(pieces(paragraph), names)
                    for ((i, piece) in pieces.withIndex()) {
                        out += piece.copy(endsParagraph = i == pieces.lastIndex)
                    }
                }
            }
            first = false
        }
        return out
    }

    private val speechVerbs =
        Regex(
            """\b(said|says|asked|asks|replied|replies|whispered|shouted|muttered|answered|called|exclaimed|murmured|""" +
                """snapped|added|cried|yelled|continued|explained|declared|responded|remarked|laughed|sighed|urged|""" +
                """demanded|suggested|announced|mused|growled|hissed)\b""",
            RegexOption.IGNORE_CASE,
        )

    // A line of dialogue belongs to the known character named beside it with a verb of speaking, after the quote or before it:
    // `"Is that real?" Changjuan asked.` and `Changjuan said, "Is that real?"`. Without a name next to it the line has no speaker.
    private fun attribute(
        pieces: List<SpeechSegment>,
        names: List<String>,
    ): List<SpeechSegment> {
        if (names.isEmpty()) return pieces

        fun tagged(piece: SpeechSegment?): String? {
            if (piece == null || piece.kind != SegmentKind.Narration || !speechVerbs.containsMatchIn(piece.text)) return null
            return names.firstOrNull { name ->
                name.isNotBlank() && Regex("""\b${Regex.escape(name.trim())}\b""", RegexOption.IGNORE_CASE).containsMatchIn(piece.text)
            }
        }
        return pieces.mapIndexed { i, piece ->
            if (piece.kind != SegmentKind.Dialogue) {
                piece
            } else {
                piece.copy(speaker = tagged(pieces.getOrNull(i + 1)) ?: tagged(pieces.getOrNull(i - 1)))
            }
        }
    }

    // The sentences of one paragraph, each marked as said or told.
    private fun pieces(paragraph: String): List<SpeechSegment> {
        val out = ArrayList<SpeechSegment>()
        val run = StringBuilder()
        var inQuote = false
        var closer = '"'

        fun flush() {
            val text = run.toString().trim()
            run.clear()
            if (text.isEmpty()) return
            val kind = if (inQuote) SegmentKind.Dialogue else SegmentKind.Narration
            for (sentence in sentences(text)) {
                for (part in splitAtDashes(sentence)) {
                    for (clause in splitAtClauses(part)) {
                        out +=
                            SpeechSegment(clause, kind)
                    }
                }
            }
        }

        for (ch in paragraph) {
            if (!inQuote && ch in openQuotes) {
                flush()
                inQuote = true
                closer = closerFor(ch)
            } else if (inQuote && (ch == closer || ch in closeQuotes)) {
                flush()
                inQuote = false
            } else {
                run.append(ch)
            }
        }
        // A quote that never closes is still said.
        flush()
        return out
    }

    private fun closerFor(open: Char): Char =
        when (open) {
            '“' -> '”'
            '「' -> '」'
            '『' -> '』'
            '«' -> '»'
            else -> '"'
        }

    /** The sentences of [text], split after . ! ? and … unless the dot ends an abbreviation or an initial. */
    public fun sentences(text: String): List<String> {
        val out = ArrayList<String>()
        val builder = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            builder.append(ch)
            if (ch in CJK_ENDS) {
                // The full width marks of Chinese and Japanese end a sentence with no space after them.
                while (i + 1 < text.length && text[i + 1] in CJK_ENDS) {
                    i++
                    builder.append(text[i])
                }
                val sentence = builder.toString().trim()
                if (sentence.isNotEmpty()) out += sentence
                builder.clear()
            } else if (ch == '.' || ch == '!' || ch == '?' || ch == '…') {
                // Take the rest of a run of marks (...?!) together.
                while (i + 1 < text.length && (text[i + 1] == '.' || text[i + 1] == '!' || text[i + 1] == '?' || text[i + 1] == '…')) {
                    i++
                    builder.append(text[i])
                }
                val atEnd = i + 1 >= text.length
                val spaceNext = !atEnd && text[i + 1].isWhitespace()
                if ((atEnd || spaceNext) && !endsAbbreviation(builder)) {
                    val sentence = builder.toString().trim()
                    if (sentence.isNotEmpty()) out += sentence
                    builder.clear()
                }
            }
            i++
        }
        val rest = builder.toString().trim()
        if (rest.isNotEmpty()) out += rest
        return out
    }

    // A long sentence is cut at the commas (and semicolons and colons) that sit between two real clauses, so the comma pause is the
    // reader's own. A comma inside a number, after a short opener ("Yes, sir") or before a short tag ("..., he said") is left alone: cutting
    // there would give the engine fragments with no tune.
    private fun splitAtClauses(sentence: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < sentence.length - 1) {
            val ch = sentence[i]
            if ((ch == ',' || ch == ';' || ch == ':') && sentence[i + 1] == ' ') {
                val left = sentence.substring(start, i + 1).trim()
                val right = sentence.substring(i + 1).trim()
                if (words(left) >= CLAUSE_WORDS && words(right) >= CLAUSE_WORDS &&
                    !(i > 0 && sentence[i - 1].isDigit() && sentence[i + 2].isDigit())
                ) {
                    out += left
                    start = i + 1
                }
            }
            i++
        }
        val rest = sentence.substring(start).trim()
        if (rest.isNotEmpty()) out += rest
        return if (out.isEmpty()) listOf(sentence) else out
    }

    private fun words(text: String): Int = text.split(' ').count { word -> word.any { it.isLetterOrDigit() } }

    private const val CLAUSE_WORDS = 4

    // A dash that breaks a sentence ends the piece before it, so the voice stops there for the dash pause: "I thought-" and "it was over".
    private fun splitAtDashes(sentence: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < sentence.length) {
            val ch = sentence[i]
            val breaks = ch == '\u2014' || (ch == '\u2013' && i > 0 && sentence[i - 1] == ' ')
            if (breaks && i + 1 < sentence.length) {
                val left = sentence.substring(start, i + 1).trim()
                val right = sentence.substring(i + 1).trim()
                if (left.count { it.isLetterOrDigit() } >= 2 && right.any { it.isLetterOrDigit() }) {
                    out += left
                    start = i + 1
                }
            }
            i++
        }
        val rest = sentence.substring(start).trim()
        if (rest.isNotEmpty()) out += rest
        return if (out.isEmpty()) listOf(sentence) else out
    }

    // "Mr." and "J." do not end a sentence; a lone dot after a longer word does.
    private fun endsAbbreviation(builder: StringBuilder): Boolean {
        if (builder.isEmpty() || builder.last() != '.') return false
        if (builder.length >= 2 && builder[builder.length - 2] == '.') return false
        var start = builder.length - 2
        while (start >= 0 && (builder[start].isLetter() || builder[start] == '.')) start--
        val original = builder.substring(start + 1, builder.length - 1)
        if (original.isEmpty()) return false
        // A single capital is an initial: "J. R. R. Tolkien".
        if (original.length == 1 && original[0].isUpperCase()) return true
        val word = original.lowercase()
        return word in abbreviations
    }
}
