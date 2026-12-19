package moe.boundless.core.model.translation

import kotlin.math.abs
import kotlin.math.min

/** What to translate in a chapter and how to put it back together. */
public class TextPlan(
    /** The unique texts to translate, in the order they first appear. */
    public val units: List<String>,
    /** Per paragraph, the indexes into [units] that rebuild it, in order. Empty for a paragraph that is not translated. */
    public val paragraphUnits: List<List<Int>>,
    /** What goes between a paragraph's units: a space, or nothing when the target language is written without spaces. */
    public val joiner: String,
) {
    /**
     * The translated paragraphs: one string per entry of [paragraphs], the same length and order. [translated] holds the translation of each
     * unit, null where there is none. A paragraph that was skipped, or has a unit with no translation, keeps its original text: leaving a
     * sentence out would be worse than leaving it in the language it was written in.
     */
    public fun assemble(
        paragraphs: List<String>,
        translated: List<String?>,
    ): List<String> =
        paragraphs.mapIndexed { i, original ->
            val parts = ArrayList<String>()
            var whole = true
            for (unit in paragraphUnits.getOrElse(i) { emptyList() }) {
                val tidy = translated.getOrNull(unit)?.let(TextUnits::collapseSpaces).orEmpty()
                if (tidy.isEmpty()) {
                    whole = false
                    break
                }
                parts.add(tidy)
            }
            val joined = if (whole) TextUnits.collapseSpaces(parts.joinToString(joiner)) else ""
            joined.ifEmpty { original }
        }
}

/**
 * How a chapter's paragraphs become the pieces of text sent to the on-device translator, and how the translated pieces become paragraphs
 * again (the Flutter `text_unit_planner.dart`). A paragraph is one unit unless it is long; a long one is cut at sentence boundaries into
 * units of one to three sentences, because the translator does worse on very long inputs. Identical units across the chapter are translated
 * once.
 */
public object TextUnits {
    /** The longest a unit is, in characters. */
    public const val MAX_CHARS: Int = 500

    /** The same for Japanese, Chinese and Korean, whose characters each carry several times what a Latin letter does. */
    public const val MAX_CHARS_CJK: Int = 250

    /** The most sentences one unit of a long paragraph holds. */
    public const val MAX_SENTENCES: Int = 3

    /** About how many characters of a chapter are shown to the language identifier per sample. */
    public const val LANGUAGE_SAMPLE_CHARS: Int = 300

    private const val FOREIGN_SHARE = 0.8
    private const val MIN_PROSE = 20
    private const val TITLE_RUNES = 60
    private const val KANA_SHARE = 0.05
    private const val CUT_WINDOW = 4
    private const val CJK_FREE_SENTENCE_STOP = 0x3068
    private const val SMALL_TSU = 0x3063

    private val cjkSources = setOf("ja", "zh", "ko")

    /** The translator's languages that are not written in the Latin alphabet. */
    private val nonLatinSources =
        setOf(
            "ar",
            "be",
            "bg",
            "bn",
            "el",
            "fa",
            "gu",
            "he",
            "hi",
            "ja",
            "ka",
            "kn",
            "ko",
            "mk",
            "mr",
            "ru",
            "ta",
            "te",
            "th",
            "uk",
            "ur",
            "zh",
        )

    /** Marks that can end a sentence: . ! ? and the ellipsis, the CJK stops, the Arabic question mark and stop, the Devanagari danda. */
    private val stops: Set<Char> = ".!?…‥。！？．｡‼⁇⁈⁉؟۔।॥".toSet()

    /** Stops that end a sentence with nothing after them to tell: CJK text has no space between sentences. */
    private val hardStops: Set<Char> = "。！？．｡‼⁇⁈⁉".toSet()

    /** Quotes and brackets that close over the stop before them and so stay with their sentence. */
    private val closers: Set<Char> = "\"')]}»’”›」』】〉》〕〗〟）］｝".toSet()

    /** Marks a long stretch with no sentence stop is cut after: the comma, semicolon, colon and em dash, plain and CJK. */
    private val softStops: Set<Char> = ",;:，、；：—".toSet()

    /** Abbreviations whose full stop does not end a sentence. */
    private val abbreviations = setOf("mr", "mrs", "ms", "dr", "prof", "st", "vs", "mt")

    private val whitespace = Regex("\\s+")

    /** [text] with every run of whitespace, newlines included, as one space. */
    public fun collapseSpaces(text: String): String = text.replace(whitespace, " ").trim()

    private fun hasLetter(text: String): Boolean = text.any { it.isLetter() }

    /** How many letters [text] has, in any script. */
    public fun letterCount(text: String): Int = text.count { it.isLetter() }

    /**
     * Plans the translation of [paragraphs] written in [source] into [target]. A paragraph with no letters (a scene break such as `* * *`)
     * is skipped, and so is one that is mostly Latin letters when [source] is not written in them (an author's note, a watermark).
     */
    public fun plan(
        paragraphs: List<String>,
        source: String,
        target: String,
    ): TextPlan {
        val limit = if (source in cjkSources) MAX_CHARS_CJK else MAX_CHARS
        val skipLatin = source in nonLatinSources
        val units = ArrayList<String>()
        val index = HashMap<String, Int>()
        val perParagraph = ArrayList<List<Int>>(paragraphs.size)
        for (paragraph in paragraphs) {
            val text = collapseSpaces(paragraph)
            if (!hasLetter(text) || (skipLatin && mostlyLatin(text))) {
                perParagraph.add(emptyList())
                continue
            }
            val pieces = if (text.length <= limit) listOf(text) else splitLong(text, limit)
            perParagraph.add(
                pieces.map { piece ->
                    index.getOrPut(piece) {
                        units.add(piece)
                        units.size - 1
                    }
                },
            )
        }
        return TextPlan(units, perParagraph, if (target == "ja" || target == "zh") "" else " ")
    }

    private fun mostlyLatin(text: String): Boolean {
        val letters = letterCount(text)
        if (letters == 0) return false
        val latin =
            TextScripts.codePoints(text).count { r ->
                (r in 0x41..0x5A) || (r in 0x61..0x7A) || (r in 0xC0..0x24F && r != 0xD7 && r != 0xF7) || (r in 0x1E00..0x1EFF)
            }
        return latin.toDouble() / letters > FOREIGN_SHARE
    }

    /** The sentences of [text], each with its stop and closing quotes, in order. A stretch with no stop is one sentence. */
    public fun splitIntoSentences(text: String): List<String> {
        val tidy = collapseSpaces(text)
        return sentenceSpans(tidy).map { (start, end) -> tidy.substring(start, end).trim() }
    }

    private fun splitLong(
        text: String,
        limit: Int,
    ): List<String> {
        val out = ArrayList<String>()
        var from = 0
        var to = 0
        var count = 0

        fun flush() {
            if (count > 0) out.add(text.substring(from, to).trim())
            count = 0
        }
        for ((start, end) in sentenceSpans(text)) {
            if (end - start > limit) {
                flush()
                out.addAll(hardSplit(text.substring(start, end), limit))
                continue
            }
            if (count > 0 && (count >= MAX_SENTENCES || end - from > limit)) flush()
            if (count == 0) from = start
            to = end
            count++
        }
        flush()
        return out
    }

    // The (start, end) of each sentence of the tidy [text]. Pieces with no letters ('...', a lone quote) stay with the sentence before them.
    private fun sentenceSpans(text: String): List<Pair<Int, Int>> {
        val spans = ArrayList<Pair<Int, Int>>()
        var start = 0
        var i = 0
        while (i < text.length) {
            if (text[i] !in stops) {
                i++
                continue
            }
            var run = i + 1
            while (run < text.length && text[run] in stops) run++
            var end = run
            while (end < text.length && text[end] in closers) end++
            if (endsSentence(text, i, run, end)) {
                spans.add(start to end)
                while (end < text.length && text[end] == ' ') end++
                start = end
            }
            i = end
        }
        if (start < text.length) spans.add(start to text.length)

        val merged = ArrayList<Pair<Int, Int>>()
        var carried: Int? = null
        for ((s, e) in spans) {
            if (hasLetter(text.substring(s, e))) {
                merged.add((carried ?: s) to e)
                carried = null
            } else if (merged.isNotEmpty()) {
                merged[merged.size - 1] = merged.last().first to e
            } else if (carried == null) {
                carried = s
            }
        }
        return merged.ifEmpty { spans }
    }

    // Whether the run of stops at [stopStart, stopEnd), with any closing marks up to [end], ends a sentence.
    private fun endsSentence(
        text: String,
        stopStart: Int,
        stopEnd: Int,
        end: Int,
    ): Boolean {
        if (end >= text.length) return true
        val next = text[end]
        val hard = (stopStart until stopEnd).any { text[it] in hardStops }
        if (hard) {
            // 「行こう！」と言った: the words after a closing quote that carry on the sentence stay with it.
            return !(end > stopEnd && (next.code == CJK_FREE_SENTENCE_STOP || next.code == SMALL_TSU))
        }
        if (next != ' ') return false
        var after = end
        while (after < text.length && text[after] == ' ') after++
        if (after >= text.length) return true
        // A sentence does not start in lower case: "Dr. smith", "...!" he said.
        if (lowerCaseAt(text, after)) return false
        return !(stopEnd - stopStart == 1 && text[stopStart] == '.' && abbreviationBefore(text, stopStart))
    }

    private fun lowerCaseAt(
        text: String,
        index: Int,
    ): Boolean {
        val c = text[index].toString()
        return c != c.uppercase() && c == c.lowercase()
    }

    private fun abbreviationBefore(
        text: String,
        dot: Int,
    ): Boolean {
        var start = dot
        while (start > 0 && text[start - 1].isLetter()) start--
        val word = text.substring(start, dot).lowercase()
        return (word.length == 1 && word[0].code < 0x80) || word in abbreviations
    }

    // Cuts [text], which is longer than [limit], into the fewest pieces of about equal length, each at most [limit], at a space or soft stop
    // near where an even cut falls, and anywhere else for writing without spaces.
    private fun hardSplit(
        text: String,
        limit: Int,
    ): List<String> {
        val out = ArrayList<String>()
        var rest = text
        while (rest.length > limit) {
            val pieces = (rest.length + limit - 1) / limit
            val cut = cutPoint(rest, (rest.length + pieces - 1) / pieces, limit)
            out.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trimStart()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }

    // Where to cut [rest], longer than [limit]: the space or soft stop nearest [ideal] within a quarter of it, never past [limit].
    private fun cutPoint(
        rest: String,
        ideal: Int,
        limit: Int,
    ): Int {
        var best = -1
        for (i in (ideal - ideal / CUT_WINDOW)..min(limit, ideal + ideal / CUT_WINDOW)) {
            val boundary = rest[i] == ' ' || rest[i - 1] in softStops
            if (boundary && (best < 0 || abs(i - ideal) < abs(best - ideal))) best = i
        }
        return if (best > 0) best else safeCut(rest, ideal)
    }

    // [index], moved back so it falls between two characters, not inside a surrogate pair or between a letter and its combining marks.
    private fun safeCut(
        text: String,
        index: Int,
    ): Int {
        var cut = index
        if (text[cut - 1].isHighSurrogate()) cut--
        while (cut > 1 && isMark(text[cut])) cut--
        return cut
    }

    private fun isMark(c: Char): Boolean =
        when (c.category) {
            CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK -> true
            else -> false
        }

    /**
     * Pieces of a chapter to show the language identifier: up to about [LANGUAGE_SAMPLE_CHARS] characters of running prose from 50%, 25% and
     * 75% of the way through, middle first so a tie goes to the middle. A paragraph under 20 characters, a title, a chapter heading or a
     * scene break is not prose. A chapter with no prose at all (nothing but short lines) is sampled from its short lines instead.
     */
    public fun languageSamples(paragraphs: List<String>): List<String> {
        if (paragraphs.isEmpty()) return emptyList()
        for (strict in listOf(true, false)) {
            val samples = ArrayList<String>()
            for (at in listOf(0.5, 0.25, 0.75)) {
                val sample = sampleFrom(paragraphs, (paragraphs.size * at).toInt(), strict)
                if (sample.isNotEmpty() && sample !in samples) samples.add(sample)
            }
            if (samples.isNotEmpty()) return samples
        }
        return emptyList()
    }

    private fun sampleFrom(
        paragraphs: List<String>,
        from: Int,
        strict: Boolean,
    ): String {
        val parts = ArrayList<String>()
        var length = 0
        var step = 0
        // Past the last paragraph the walk starts again at the first, so a chapter whose prose is all near the start is still sampled.
        while (step < paragraphs.size && length < LANGUAGE_SAMPLE_CHARS) {
            val text = collapseSpaces(paragraphs[(from + step) % paragraphs.size])
            step++
            val usable = if (strict) isProse(text) else hasLetter(text)
            if (!usable) continue
            parts.add(text)
            length += text.length + 1
        }
        val joined = parts.joinToString(" ")
        return if (joined.length > LANGUAGE_SAMPLE_CHARS) joined.substring(0, safeCut(joined, LANGUAGE_SAMPLE_CHARS)) else joined
    }

    private fun isProse(text: String): Boolean = text.length >= MIN_PROSE && hasLetter(text) && !looksLikeTitle(text)

    // A short line with no sentence ending is a title or a chapter heading.
    private fun looksLikeTitle(text: String): Boolean {
        if (TextScripts.codePoints(text).size > TITLE_RUNES) return false
        var end = text.length
        while (end > 0 && text[end - 1] in closers) end--
        return end == 0 || text[end - 1] !in stops
    }

    /** Whether at least 5% of the letters of [text] are kana, which is what makes a Chinese-looking text Japanese: Han characters alone do not. */
    public fun hasKana(text: String): Boolean {
        val letters = letterCount(text)
        if (letters == 0) return false
        val kana =
            TextScripts.codePoints(text).count { r ->
                (r in 0x3041..0x3096) || (r in 0x309D..0x309F) || (r in 0x30A1..0x30FA) || (r in 0x30FC..0x30FF)
            }
        return kana.toDouble() / letters >= KANA_SHARE
    }

    /** How much of [result] is writing in [script]: the count of characters of that script, which is how a page's language is told apart. */
    public fun scriptScore(
        result: RecognitionResult,
        script: OcrScript,
    ): Int {
        var score = 0
        for (block in result.blocks) {
            for (line in block.lines) {
                for (c in TextScripts.codePoints(line.text)) {
                    val own =
                        when (script) {
                            OcrScript.Latin -> (c in 0x41..0x5A) || (c in 0x61..0x7A) || (c in 0xC0..0x24F)
                            OcrScript.Korean -> (c in 0xAC00..0xD7AF) || (c in 0x1100..0x11FF) || (c in 0x3130..0x318F)
                            OcrScript.Japanese -> (c in 0x3040..0x30FF) || (c in 0x3400..0x9FFF)
                            OcrScript.Chinese -> c in 0x3400..0x9FFF
                        }
                    if (own) score++
                }
            }
        }
        return score
    }

    /** Whether at least 5% of the characters the recognizer found on a page are kana: Han characters alone read as Chinese. */
    public fun pageHasKana(result: RecognitionResult): Boolean {
        var kana = 0
        var total = 0
        for (block in result.blocks) {
            for (line in block.lines) {
                for (c in TextScripts.codePoints(line.text)) {
                    total++
                    if (c in 0x3040..0x30FF) kana++
                }
            }
        }
        return total > 0 && kana.toDouble() / total >= KANA_SHARE
    }
}
