package moe.boundless.core.model.translation

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Turns the recognizer's lines into speech bubbles: lines that sit together become one bubble, the way a reader sees them, so a sentence
 * the recognizer cut into three lines is translated as one sentence (the Flutter `groupIntoBubbles`).
 */
public object BubbleGrouper {
    /** The smallest letters worth translating, as a fraction of the page width. */
    private const val MIN_GLYPH_FRACTION = 0.006
    private const val SIZE_RATIO_LIMIT = 2.0
    private const val GAP_LIMIT = 0.9
    private const val OVERLAP_SHARE = 0.15
    private const val COLUMN_SHARE = 0.6
    private const val ROW_SHARE = 0.5
    private const val MIN_LETTER_SHARE = 0.5

    private class Entry(
        val line: RecognizedLine,
        val block: Int,
        val source: RecognizedBlock,
    )

    /** The bubbles of [result] in reading order. [rtl] is manga order: rows read right to left, and a column of vertical text too. */
    public fun group(
        result: RecognitionResult,
        rtl: Boolean = false,
    ): List<Bubble> {
        val lines = ArrayList<Entry>()
        for ((b, block) in result.blocks.withIndex()) {
            for (line in block.lines) {
                if (hasLetters(line.text)) lines.add(Entry(line, b, block))
            }
        }
        if (lines.isEmpty()) return emptyList()

        val parent = IntArray(lines.size) { it }

        fun find(start: Int): Int {
            var i = start
            while (parent[i] != i) {
                parent[i] = parent[parent[i]]
                i = parent[i]
            }
            return i
        }
        for (i in lines.indices) {
            for (j in i + 1 until lines.size) {
                if (lines[i].block == lines[j].block || belong(lines[i], lines[j])) {
                    val ra = find(i)
                    val rb = find(j)
                    if (ra != rb) parent[rb] = ra
                }
            }
        }
        val groups = LinkedHashMap<Int, MutableList<Entry>>()
        for (i in lines.indices) groups.getOrPut(find(i)) { ArrayList() }.add(lines[i])

        val bubbles = groups.values.mapNotNull { toBubble(it, result) }
        return inReadingOrder(bubbles, rtl)
    }

    private fun hasLetters(text: String): Boolean = TextScripts.codePoints(text).any(::isLetter)

    private fun isLetter(r: Int): Boolean =
        when (r) {
            in 0x30..0x39, in 0x41..0x5A, in 0x61..0x7A -> true

            in 0xC0..0x24F -> true

            // Greek, Cyrillic, Hebrew, Arabic, Indic, Thai and the other alphabets.
            in 0x370..0x1FFF -> true

            // Kana, CJK ideographs, Hangul.
            in 0x3040..0x30FF, in 0x3400..0x9FFF, in 0xAC00..0xD7AF, in 0xFF66..0xFF9F -> true

            else -> false
        }

    // Whether two lines read as part of one bubble: the same orientation and about the same size, close along their stacking direction and
    // overlapping across it.
    private fun belong(
        a: Entry,
        b: Entry,
    ): Boolean {
        val x = a.line
        val y = b.line
        if (x.vertical != y.vertical) return false
        val sizeRatio = x.glyphSize / max(1.0, y.glyphSize)
        if (sizeRatio > SIZE_RATIO_LIMIT || sizeRatio < 1 / SIZE_RATIO_LIMIT) return false
        val size = max(x.glyphSize, y.glyphSize)
        return if (x.vertical) {
            val gap = gap(x.rect.left, x.rect.right, y.rect.left, y.rect.right)
            val overlap = overlap(x.rect.top, x.rect.bottom, y.rect.top, y.rect.bottom)
            gap <= size * GAP_LIMIT && overlap >= min(x.rect.height, y.rect.height) * OVERLAP_SHARE
        } else {
            val gap = gap(x.rect.top, x.rect.bottom, y.rect.top, y.rect.bottom)
            val overlap = overlap(x.rect.left, x.rect.right, y.rect.left, y.rect.right)
            gap <= size * GAP_LIMIT && overlap >= min(x.rect.width, y.rect.width) * OVERLAP_SHARE
        }
    }

    private fun gap(
        aLow: Double,
        aHigh: Double,
        bLow: Double,
        bHigh: Double,
    ): Double = max(0.0, max(aLow, bLow) - min(aHigh, bHigh))

    private fun overlap(
        aLow: Double,
        aHigh: Double,
        bLow: Double,
        bHigh: Double,
    ): Double = max(0.0, min(aHigh, bHigh) - max(aLow, bLow))

    private fun toBubble(
        group: List<Entry>,
        page: RecognitionResult,
    ): Bubble? {
        val vertical = group.count { it.line.vertical } * 2 > group.size
        val ordered =
            insertionSorted(group) { a, b ->
                if (vertical) {
                    val column =
                        b.line.rect.centerX
                            .compareTo(a.line.rect.centerX)
                    if (column != 0 && abs(a.line.rect.centerX - b.line.rect.centerX) > a.line.glyphSize * COLUMN_SHARE) {
                        column
                    } else {
                        a.line.rect.top
                            .compareTo(b.line.rect.top)
                    }
                } else {
                    val row =
                        a.line.rect.centerY
                            .compareTo(b.line.rect.centerY)
                    if (abs(a.line.rect.centerY - b.line.rect.centerY) > a.line.glyphSize * ROW_SHARE) {
                        row
                    } else {
                        a.line.rect.left
                            .compareTo(b.line.rect.left)
                    }
                }
            }
        val text = joinLines(ordered.map { it.line.text.trim() }, page.script.noSpaces)
        val rect = ordered.map { it.line.rect }.reduce { a, b -> a.union(b) }
        val codes = TextScripts.codePoints(text)
        val letters = codes.count(::isLetter)
        val visible = codes.count { it != 0x20 }
        val minLetters = if (page.script == OcrScript.Latin) 2 else 1
        if (letters < minLetters || visible == 0 || letters.toDouble() / visible < MIN_LETTER_SHARE) return null
        val glyph = ordered.sumOf { it.line.glyphSize } / ordered.size
        if (glyph / page.width < MIN_GLYPH_FRACTION) return null
        val w = page.width.toDouble()
        val h = page.height.toDouble()
        var room: TextRect? = null
        for (e in group) {
            val r = e.source.room ?: continue
            room = room?.union(r) ?: r
        }
        room = room?.union(rect)
        return Bubble(
            text = text,
            rect = fractions(rect, w, h),
            glyphSize = glyph / w,
            vertical = vertical,
            background = ordered.first().source.background,
            flat = group.all { it.source.flat },
            room = room?.let { fractions(it, w, h) },
        )
    }

    private fun fractions(
        rect: TextRect,
        w: Double,
        h: Double,
    ): TextRect =
        TextRect(
            (rect.left / w).coerceIn(0.0, 1.0),
            (rect.top / h).coerceIn(0.0, 1.0),
            (rect.right / w).coerceIn(0.0, 1.0),
            (rect.bottom / h).coerceIn(0.0, 1.0),
        )

    // The comparator above is not a strict order (a column and a row test can disagree), which a library sort may refuse, so the few lines of
    // a bubble are put in order by insertion.
    private fun <T> insertionSorted(
        items: List<T>,
        compare: (T, T) -> Int,
    ): List<T> {
        val out = ArrayList<T>(items.size)
        for (item in items) {
            var at = out.size
            while (at > 0 && compare(out[at - 1], item) > 0) at--
            out.add(at, item)
        }
        return out
    }

    private val whitespace = Regex("\\s+")
    private val lowerEnd = Regex("[a-zà-ÿ]$")
    private val lowerStart = Regex("^[a-zà-ÿ]")

    // Lines into one string: a space between Latin lines, nothing between CJK ones, and a word the line broke with a hyphen put back together.
    private fun joinLines(
        lines: List<String>,
        noSpaces: Boolean,
    ): String {
        var out = ""
        for (raw in lines) {
            val line = raw.replace(whitespace, if (noSpaces) "" else " ")
            if (line.isEmpty()) continue
            out =
                when {
                    out.isEmpty() -> {
                        line
                    }

                    noSpaces -> {
                        out + line
                    }

                    out.endsWith(
                        "-",
                    ) && out.length > 1 && lowerEnd.containsMatchIn(out.dropLast(1)) && lowerStart.containsMatchIn(line) -> {
                        out.dropLast(1) + line
                    }

                    else -> {
                        "$out $line"
                    }
                }
        }
        return out.trim()
    }

    // Rows top to bottom; inside a row left to right, or right to left for manga.
    private fun inReadingOrder(
        bubbles: List<Bubble>,
        rtl: Boolean,
    ): List<Bubble> {
        val sorted = bubbles.sortedBy { it.rect.top }
        val out = ArrayList<Bubble>(sorted.size)
        var i = 0
        while (i < sorted.size) {
            val row = arrayListOf(sorted[i])
            var bottom = sorted[i].rect.bottom
            var j = i + 1
            while (j < sorted.size && sorted[j].rect.top < bottom) {
                row.add(sorted[j])
                bottom = max(bottom, sorted[j].rect.bottom)
                j++
            }
            out.addAll(if (rtl) row.sortedByDescending { it.rect.centerX } else row.sortedBy { it.rect.centerX })
            i = j
        }
        return out
    }
}
