package moe.boundless.core.model.library.duplicates

/** The dominant script of a title's letters. */
public enum class TitleScript { Latin, Cjk, Hangul, Cyrillic, Arabic, Thai, Other, None }

/**
 * A title folded to what identifies it: case, accents, punctuation, width, tags such as `(Official Colored)` and a leading `The`
 * no longer matter. The Flutter `NormalizedTitle`, with the same steps in the same order.
 */
public data class NormalizedTitle(
    /** Folded, lower case, punctuation as spaces, article and sequel marker removed. */
    val key: String,
    /** The core tokens joined without spaces. */
    val compact: String,
    /** The tokens without stop words. */
    val core: List<String>,
    /** A keyworded sequel marker only; null and 1 are the same. */
    val sequel: Int? = null,
    /** The digit tokens of the key, sorted. One trailing 1 is ignored. */
    val numbers: List<Long> = emptyList(),
    /** Edition tags such as raw or a language. */
    val editions: Set<String> = emptySet(),
    /** A novel tag after a separator or inside brackets. */
    val novelTag: Boolean = false,
    val year: Int? = null,
    val script: TitleScript = TitleScript.None,
) {
    public val isEmpty: Boolean get() = key.isEmpty()

    public companion object {
        public val Empty: NormalizedTitle = NormalizedTitle(key = "", compact = "", core = emptyList())
    }
}

/** The fewest code points a title may have to be matched on its words alone. */
public const val MIN_BOOK_TITLE_LENGTH: Int = 3

/**
 * Whether two titles read as one book: the same words once case, spacing and punctuation are folded, no sequel, number or edition
 * apart, and the same editions and novel tag on both sides ("Colored" next to the plain title is another entry on a site).
 */
public fun sameBook(
    a: NormalizedTitle,
    b: NormalizedTitle,
): Boolean {
    if (a.isEmpty || b.isEmpty) return false
    if (a.compact != b.compact) return false
    if (codePointCount(a.compact) < MIN_BOOK_TITLE_LENGTH) return false
    if (a.novelTag != b.novelTag) return false
    if (a.editions != b.editions) return false
    return (a.sequel ?: 1) == (b.sequel ?: 1) && a.numbers == b.numbers
}

/** [sameBook] for two raw titles. */
public fun sameBookTitle(
    a: String,
    b: String,
): Boolean = sameBook(normalizeTitle(a), normalizeTitle(b))

/** Normalises [raw]. Never throws and runs in linear time. */
public fun normalizeTitle(raw: String): NormalizedTitle {
    if (raw.isBlank()) return NormalizedTitle.Empty
    val folded = foldText(decodeEntities(raw).lowercase())
    val stripped = normalizeFolded(folded, strip = true)
    if (!stripped.isEmpty) return stripped
    // A title made only of tags keeps its words instead of vanishing.
    return normalizeFolded(folded, strip = false)
}

internal fun codePointCount(text: String): Int {
    var count = 0
    for (char in text) if (!char.isLowSurrogate()) count++
    return count
}

private fun codePointsOf(text: String): IntArray {
    val out = IntArray(codePointCount(text))
    var at = 0
    var i = 0
    while (i < text.length) {
        val high = text[i]
        if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            out[at++] = 0x10000 + ((high.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
            i += 2
        } else {
            out[at++] = high.code
            i++
        }
    }
    return out
}

private fun StringBuilder.appendCodePointOf(cp: Int) {
    if (cp < 0x10000) {
        append(cp.toChar())
    } else {
        val offset = cp - 0x10000
        append((0xD800 + (offset shr 10)).toChar())
        append((0xDC00 + (offset and 0x3FF)).toChar())
    }
}

private val entity = Regex("&(#x[0-9a-f]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);", RegexOption.IGNORE_CASE)

private fun decodeEntities(text: String): String {
    if ('&' !in text) return text
    return entity.replace(text) { match ->
        val body = match.groupValues[1].lowercase()
        when (body) {
            "amp" -> {
                "&"
            }

            "lt" -> {
                "<"
            }

            "gt" -> {
                ">"
            }

            "quot" -> {
                "\""
            }

            "apos" -> {
                "'"
            }

            "nbsp" -> {
                " "
            }

            else -> {
                val code = if (body.startsWith("#x")) body.substring(2).toIntOrNull(16) else body.substring(1).toIntOrNull()
                if (code == null || code <= 0 || code > 0x10FFFF || code in 0xD800..0xDFFF) {
                    match.value
                } else {
                    StringBuilder().apply { appendCodePointOf(code) }.toString()
                }
            }
        }
    }
}

private val romanGlyphs = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii")

// Halfwidth katakana U+FF66 to U+FF9D as fullwidth katakana, in order.
private const val HALFWIDTH_KATAKANA = "ヲァィゥェォャュョッーアイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワン"

private val foldTable: Map<Int, String> by lazy { buildFoldTable() }

private fun buildFoldTable(): Map<Int, String> {
    val table = HashMap<Int, String>()

    fun set(
        from: String,
        to: String,
    ) {
        for (char in from) table[char.code] = to
    }
    set("àáâãäåāăąǎǻ", "a")
    set("çćĉċč", "c")
    set("ďđð", "d")
    set("èéêëēĕėęěȇ", "e")
    set("ĝğġģ", "g")
    set("ĥħ", "h")
    set("ìíîïĩīĭįıǐ", "i")
    set("ĵ", "j")
    set("ķĸ", "k")
    set("ĺļľŀł", "l")
    set("ñńņňŉŋ", "n")
    set("òóôõöøōŏőǒǿơ", "o")
    set("ŕŗř", "r")
    set("śŝşšſș", "s")
    set("ţťŧț", "t")
    set("ùúûüũūŭůűųǔưǖǘǚǜ", "u")
    set("ŵ", "w")
    set("ýÿŷ", "y")
    set("źżž", "z")
    set("ạảấầẩẫậắằẳẵặ", "a")
    set("ẹẻẽếềểễệ", "e")
    set("ỉị", "i")
    set("ọỏốồổỗộớờởỡợ", "o")
    set("ụủứừửữự", "u")
    set("ỳỵỷỹ", "y")
    table[0xDF] = "ss"
    table[0xE6] = "ae"
    table[0x153] = "oe"
    table[0xFE] = "th"
    table[0x133] = "ij"
    table[0x451] = "е"
    table[0x439] = "и"
    table[0x3AC] = "α"
    table[0x3AD] = "ε"
    table[0x3AE] = "η"
    table[0x3AF] = "ι"
    table[0x3CC] = "ο"
    table[0x3CD] = "υ"
    table[0x3CE] = "ω"
    table[0x390] = "ι"
    table[0x3B0] = "υ"
    table[0x3CA] = "ι"
    table[0x3CB] = "υ"
    set("أإآ", "ا")
    table[0x649] = "ي"
    table[0x629] = "ه"
    set("‘’‚‛ʼʹ′`´", "'")
    set("“”„«»", "\"")
    set("‐‑‒–—―−", "-")
    set("×✕✖", " x ")
    table[0x2026] = "..."
    set("　           ", " ")
    set("​‌‍⁠­", "")
    table[0xB2] = "2"
    table[0xB3] = "3"
    table[0xB9] = "1"
    table[0xFB00] = "ff"
    table[0xFB01] = "fi"
    table[0xFB02] = "fl"
    table[0xFB03] = "ffi"
    table[0xFB04] = "ffl"
    for (n in 0 until 20) table[0x2460 + n] = (n + 1).toString()
    for (n in romanGlyphs.indices) {
        table[0x2160 + n] = romanGlyphs[n]
        table[0x2170 + n] = romanGlyphs[n]
    }
    return table
}

// The fold pass over code points: width, combining marks, kana, hangul jamo and the table. The text is lower case already.
private fun foldText(text: String): String {
    val runes = codePointsOf(text)
    val out = StringBuilder(text.length)
    var i = 0
    while (i < runes.size) {
        val r = runes[i]
        when {
            r < 0x80 -> {
                out.appendCodePointOf(r)
            }

            r in 0xFF01..0xFF5E -> {
                out.appendCodePointOf(r - 0xFEE0)
            }

            r in 0x0300..0x036F -> {}

            r in 0x064B..0x065F || r == 0x0670 || r == 0x0640 -> {}

            r in 0x30A1..0x30F6 -> {
                out.appendCodePointOf(r - 0x60)
            }

            r in 0xFF66..0xFF9D -> {
                var katakana = HALFWIDTH_KATAKANA[r - 0xFF66].code
                if (i + 1 < runes.size) {
                    val voiced = voicedOffset(katakana, runes[i + 1])
                    if (voiced > 0) {
                        katakana += voiced
                        i++
                    }
                }
                // The prolonged sound mark has no hiragana twin and stays as it is.
                out.appendCodePointOf(if (katakana in 0x30A1..0x30F6) katakana - 0x60 else katakana)
            }

            r == 0xFF9E || r == 0xFF9F -> {}

            r in 0x1100..0x1112 && i + 1 < runes.size -> {
                val vowel = runes[i + 1]
                if (vowel in 0x1161..0x1175) {
                    var trailing = 0
                    var used = 2
                    if (i + 2 < runes.size) {
                        val t = runes[i + 2]
                        if (t in 0x11A8..0x11C2) {
                            trailing = t - 0x11A7
                            used = 3
                        }
                    }
                    out.appendCodePointOf(0xAC00 + (r - 0x1100) * 588 + (vowel - 0x1161) * 28 + trailing)
                    i += used - 1
                } else {
                    out.appendCodePointOf(r)
                }
            }

            else -> {
                val mapped = foldTable[r]
                if (mapped != null) out.append(mapped) else out.appendCodePointOf(r)
            }
        }
        i++
    }
    return out.toString()
}

private fun isHalfwidthHaRow(katakana: Int): Boolean = katakana in 0x30CF..0x30DB && (katakana - 0x30CF) % 3 == 0

// How far a fullwidth katakana moves for the voicing mark after its halfwidth form; zero when the mark does not apply.
private fun voicedOffset(
    katakana: Int,
    mark: Int,
): Int {
    val voiceable =
        (katakana in 0x30AB..0x30C1 && katakana % 2 == 1) ||
            katakana == 0x30C4 ||
            katakana == 0x30C6 ||
            katakana == 0x30C8 ||
            isHalfwidthHaRow(katakana)
    return when {
        mark == 0xFF9E && voiceable -> 1
        mark == 0xFF9F && isHalfwidthHaRow(katakana) -> 2
        else -> 0
    }
}

private const val OTHER = 0
private const val LETTER = 1
private const val DIGIT = 2
private const val MARK = 3

private fun kindOf(cp: Int): Int {
    if (cp < 0x80) {
        return when (cp) {
            in 0x61..0x7A, in 0x41..0x5A -> LETTER
            in 0x30..0x39 -> DIGIT
            else -> OTHER
        }
    }
    if (cp > 0xFFFF) return if (cp in 0x20000..0x2FA1F) LETTER else OTHER
    return when (cp.toChar().category) {
        CharCategory.UPPERCASE_LETTER,
        CharCategory.LOWERCASE_LETTER,
        CharCategory.TITLECASE_LETTER,
        CharCategory.MODIFIER_LETTER,
        CharCategory.OTHER_LETTER,
        -> LETTER

        CharCategory.DECIMAL_DIGIT_NUMBER,
        CharCategory.LETTER_NUMBER,
        CharCategory.OTHER_NUMBER,
        -> DIGIT

        CharCategory.NON_SPACING_MARK,
        CharCategory.COMBINING_SPACING_MARK,
        CharCategory.ENCLOSING_MARK,
        -> MARK

        else -> OTHER
    }
}

private fun scriptOf(r: Int): TitleScript =
    when {
        r < 0x250 -> TitleScript.Latin

        r in 0x4E00..0x9FFF || r in 0x3400..0x4DBF || r in 0x3040..0x30FF || r in 0x31F0..0x31FF ||
            r in 0xF900..0xFAFF || r in 0x20000..0x2FA1F -> TitleScript.Cjk

        r in 0xAC00..0xD7AF || r in 0x1100..0x11FF || r in 0x3130..0x318F -> TitleScript.Hangul

        r in 0x0400..0x052F || r in 0x1C80..0x1C8F -> TitleScript.Cyrillic

        r in 0x0600..0x06FF || r in 0x0750..0x077F || r in 0xFB50..0xFDFF || r in 0xFE70..0xFEFF -> TitleScript.Arabic

        r in 0x0E00..0x0E7F -> TitleScript.Thai

        r in 0x1E00..0x1EFF || r in 0x250..0x2AF -> TitleScript.Latin

        else -> TitleScript.Other
    }

private fun dominantScript(key: String): TitleScript {
    val counts = HashMap<TitleScript, Int>()
    for (r in codePointsOf(key)) {
        if (kindOf(r) != LETTER) continue
        val script = scriptOf(r)
        counts[script] = (counts[script] ?: 0) + 1
    }
    var best = TitleScript.None
    var bestCount = 0
    for (script in orderedScripts) {
        val count = counts[script] ?: 0
        if (count > bestCount) {
            best = script
            bestCount = count
        }
    }
    return best
}

private val orderedScripts =
    listOf(
        TitleScript.Latin,
        TitleScript.Cjk,
        TitleScript.Hangul,
        TitleScript.Cyrillic,
        TitleScript.Arabic,
        TitleScript.Thai,
        TitleScript.Other,
    )

private val editionTags =
    mapOf(
        "raw" to "raw",
        "raws" to "raw",
        "official" to "official",
        "colored" to "colored",
        "colorized" to "colored",
        "colour" to "colored",
        "color" to "colored",
        "digital" to "digital",
        "uncensored" to "uncensored",
        "fan" to "fan",
        "fanmade" to "fan",
        "scan" to "scan",
        "scans" to "scan",
        "translated" to "translated",
        "english" to "english",
        "eng" to "english",
        "en" to "english",
        "spanish" to "spanish",
        "espanol" to "spanish",
        "es" to "spanish",
        "indonesian" to "indonesian",
        "indo" to "indonesian",
        "id" to "indonesian",
        "portuguese" to "portuguese",
        "pt" to "portuguese",
        "br" to "portuguese",
        "french" to "french",
        "fr" to "french",
        "german" to "german",
        "de" to "german",
        "russian" to "russian",
        "ru" to "russian",
        "turkish" to "turkish",
        "tr" to "turkish",
        "arabic" to "arabic",
        "ar" to "arabic",
        "vietnamese" to "vietnamese",
        "vi" to "vietnamese",
        "thai" to "thai",
        "th" to "thai",
        "italian" to "italian",
        "it" to "italian",
        "polish" to "polish",
        "pl" to "polish",
        "chinese" to "chinese",
        "zh" to "chinese",
        "cn" to "chinese",
        "japanese" to "japanese",
        "ja" to "japanese",
        "jp" to "japanese",
        "korean" to "korean",
        "ko" to "korean",
        "kr" to "korean",
    )

// Medium words say nothing about the series; a novel word is separate.
private val mediumTags = setOf("manga", "manhwa", "manhua", "webtoon", "comic", "doujinshi", "oneshot", "one-shot")
private val novelTags = setOf("novel", "ln", "wn")
private val statusTags = setOf("completed", "complete", "ongoing", "hiatus", "dropped", "end", "finished")

private class TagGroup {
    val editions = HashSet<String>()
    var novel = false
    var year: Int? = null
}

private fun isTagSeparator(char: Char): Boolean = char.isWhitespace() || char == ',' || char == '/' || char == '+'

private fun isYear(word: String): Boolean {
    if (word.length != 4 || !word.all { it in '0'..'9' }) return false
    val value = word.toInt()
    return value in 1950..2099
}

// The tags a bracket group of only tag words holds, or null when any word is not a tag word.
private fun tagsOf(inner: String): TagGroup? {
    val words = ArrayList<String>()
    val word = StringBuilder()
    for (char in inner) {
        if (isTagSeparator(char)) {
            if (word.isNotEmpty()) words += word.toString()
            word.clear()
        } else {
            word.append(char)
        }
    }
    if (word.isNotEmpty()) words += word.toString()
    if (words.isEmpty()) return null
    val group = TagGroup()
    var i = 0
    while (i < words.size) {
        val w = words[i]
        when {
            (w == "light" || w == "web") && i + 1 < words.size && words[i + 1] == "novel" -> {
                group.novel = true
                i++
            }

            w in novelTags -> {
                group.novel = true
            }

            w in editionTags -> {
                group.editions += editionTags.getValue(w)
            }

            w in mediumTags || w in statusTags -> {}

            isYear(w) -> {
                group.year = w.toInt()
            }

            else -> {
                return null
            }
        }
        i++
    }
    return group
}

private val stopWords = setOf("the", "a", "an", "of", "and", "to", "in", "on", "for", "with", "is", "at", "by")
private val romanSequels = mapOf("ii" to 2, "iii" to 3, "iv" to 4, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9)
private val sequelKeywords = setOf("season", "part", "pt", "vol", "volume", "book")
private const val SEP = "|"

private fun isOpener(char: Char): Boolean = char == '[' || char == '(' || char == '{' || char == '【'

private fun isCloser(char: Char): Boolean = char == ']' || char == ')' || char == '}' || char == '】'

// A bracket group is an opener, text with no bracket in it, and a closer, as the Flutter pattern reads.
private fun replaceBracketGroups(
    text: String,
    transform: (String) -> String,
): String {
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val char = text[i]
        if (isOpener(char)) {
            var j = i + 1
            while (j < text.length && !isOpener(text[j]) && !isCloser(text[j])) j++
            if (j < text.length && isCloser(text[j])) {
                out.append(transform(text.substring(i + 1, j)))
                i = j + 1
                continue
            }
        }
        out.append(char)
        i++
    }
    return out.toString()
}

private fun isDigits(token: String): Boolean = token.isNotEmpty() && token.all { it in '0'..'9' }

private fun isSpace(r: Int): Boolean = r == 0x20 || r in 0x09..0x0D

private fun plainNumber(token: String): Int? = if (token.length in 1..3 && isDigits(token)) token.toInt() else null

private fun sMarker(token: String): Int? =
    if (token.length in 2..3 && token[0] == 's' && isDigits(token.substring(1))) token.substring(1).toInt() else null

private fun ordinalNumber(token: String): Int? {
    val suffix = token.takeLast(2)
    if (token.length !in 3..5 || suffix !in setOf("st", "nd", "rd", "th")) return null
    return plainNumber(token.dropLast(2))
}

// Steps 5 to 10. With strip false the tag, trailing tag, sequel and article steps are skipped, which keeps the words of a title
// that is nothing but tags.
private fun normalizeFolded(
    folded: String,
    strip: Boolean,
): NormalizedTitle {
    val editions = HashSet<String>()
    var novelTag = false
    var year: Int? = null

    val bracketed =
        replaceBracketGroups(folded) { inner ->
            val tags = if (strip) tagsOf(inner) else null
            if (tags == null) {
                " $inner "
            } else {
                editions += tags.editions
                if (tags.novel) novelTag = true
                year = tags.year ?: year
                " "
            }
        }

    val cleaned = StringBuilder()
    val units = codePointsOf(bracketed.replace("'", "").replace("&", " and "))
    var atStart = true
    for (i in units.indices) {
        val r = units[i]
        val kind = kindOf(r)
        when {
            kind == MARK && atStart -> {
                cleaned.append(' ')
            }

            kind != OTHER -> {
                cleaned.appendCodePointOf(r)
                atStart = false
            }

            r == 0x3A -> {
                cleaned.append(" $SEP ")
                atStart = true
            }

            r == 0x2D && i > 0 && i + 1 < units.size && isSpace(units[i - 1]) && isSpace(units[i + 1]) -> {
                cleaned.append(" $SEP ")
                atStart = true
            }

            else -> {
                cleaned.append(' ')
                atStart = true
            }
        }
    }
    var tokens =
        cleaned
            .toString()
            .split(' ')
            .filter { it.isNotEmpty() }
            .toMutableList()

    if (strip) {
        var changed = true
        while (changed) {
            changed = false
            while (tokens.isNotEmpty() && tokens.last() == SEP) {
                tokens.removeAt(tokens.size - 1)
                changed = true
            }
            val words = tokens.count { it != SEP }
            if (tokens.size >= 2 && tokens[tokens.size - 2] == SEP && tokens.last() == "novel") {
                tokens = tokens.subList(0, tokens.size - 2).toMutableList()
                novelTag = true
                changed = true
                continue
            }
            if (tokens.size >= 3 && tokens[tokens.size - 3] == SEP && tokens.last() == "novel" &&
                (tokens[tokens.size - 2] == "light" || tokens[tokens.size - 2] == "web")
            ) {
                tokens = tokens.subList(0, tokens.size - 3).toMutableList()
                novelTag = true
                changed = true
                continue
            }
            if (tokens.isNotEmpty() && words - 1 >= 2) {
                val last = tokens.last()
                if (last == "raw" || last == "raws") {
                    tokens.removeAt(tokens.size - 1)
                    editions += "raw"
                    changed = true
                    continue
                }
                if (isYear(last)) {
                    year = last.toInt()
                    tokens.removeAt(tokens.size - 1)
                    changed = true
                    continue
                }
            }
        }
    }
    tokens = tokens.filter { it != SEP }.toMutableList()

    var sequel: Int? = null
    if (strip) {
        val n = tokens.size
        val last = tokens.lastOrNull()
        when {
            n >= 2 && last != null && sMarker(last) != null -> {
                sequel = sMarker(last)
                tokens = tokens.subList(0, n - 1).toMutableList()
            }

            n >= 3 && tokens[n - 2] in sequelKeywords && last != null && plainNumber(last) != null -> {
                sequel = plainNumber(last)
                tokens = tokens.subList(0, n - 2).toMutableList()
            }

            n >= 3 && last == "season" && ordinalNumber(tokens[n - 2]) != null -> {
                sequel = ordinalNumber(tokens[n - 2])
                tokens = tokens.subList(0, n - 2).toMutableList()
            }

            n >= 3 && last == "season" && tokens[n - 2] == "final" -> {
                sequel = 90
                tokens = tokens.subList(0, n - 2).toMutableList()
            }

            n >= 2 && last != null && last in romanSequels -> {
                sequel = romanSequels[last]
                tokens = tokens.subList(0, n - 1).toMutableList()
            }
        }
    }

    if (strip && tokens.size >= 3 && (tokens.first() == "the" || tokens.first() == "a" || tokens.first() == "an")) {
        tokens = tokens.subList(1, tokens.size).toMutableList()
    }

    if (tokens.isEmpty()) return NormalizedTitle.Empty
    val key = tokens.joinToString(" ")
    var core = tokens.filter { it !in stopWords }
    if (core.isEmpty()) core = tokens.toList()
    val numbers = ArrayList<Long>()
    for (i in tokens.indices) {
        val token = tokens[i]
        if (!isDigits(token)) continue
        if (i == tokens.size - 1 && tokens.size >= 3 && token == "1") continue
        numbers += token.toLongOrNull() ?: token.take(18).toLong()
    }
    numbers.sort()
    return NormalizedTitle(
        key = key,
        compact = core.joinToString(""),
        core = core,
        sequel = sequel,
        numbers = numbers,
        editions = editions,
        novelTag = novelTag,
        year = year,
        script = dominantScript(key),
    )
}
