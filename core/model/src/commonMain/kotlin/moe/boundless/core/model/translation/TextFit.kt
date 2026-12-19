package moe.boundless.core.model.translation

import kotlin.math.max

/** What the platform measures for the fit: text in the font and weight the overlay draws it in. */
public interface TextMetrics {
    /** The height of [text] wrapped to [width] at font size [size], words kept whole where a space allows. */
    public fun heightOf(
        text: String,
        size: Double,
        width: Double,
    ): Double

    /** The width of [piece] on one line at [size]. */
    public fun widthOf(
        piece: String,
        size: Double,
    ): Double
}

/** Where a translation ended up: its font size, the box it was laid out in, and whether it had to be cut short. */
public data class FittedText(
    val size: Double,
    val boxWidth: Double,
    val boxHeight: Double,
    /** No word is split across two lines. */
    val wordsWhole: Boolean,
    /** Even the smallest size did not fit, so the end is cut off. */
    val truncated: Boolean,
)

/** Fits translated text into a bubble (the Flutter `text_fit.dart`), over a platform's [TextMetrics]. */
public object TextFit {
    private const val HALF_POINT = 0.5
    private const val STEPS = 10
    private const val WORD_SLACK = 0.5

    /**
     * The largest font size, from [maxSize] down to [minSize], at which [text] fits a [boxWidth] by [boxHeight] box when wrapped to its
     * width, keeping every word whole. Null when even [minSize] overflows. Text a word cannot be kept whole in at [minSize] is fitted with
     * its words allowed to break, as a last resort.
     */
    public fun fontSize(
        text: String,
        boxWidth: Double,
        boxHeight: Double,
        metrics: TextMetrics,
        maxSize: Double,
        minSize: Double = 7.0,
    ): Double? {
        val words = WordMeasure.of(text, metrics)
        return fit(text, boxWidth, boxHeight, metrics, maxSize, minSize, words)
            ?: if (words == null) null else fit(text, boxWidth, boxHeight, metrics, maxSize, minSize, null)
    }

    /**
     * Fits [text] into the preferred box, growing the box toward [maxBoxWidth] by [maxBoxHeight] when the text would otherwise have to be
     * small, and never splitting a word across lines or cutting the sentence short when there is any way to avoid it.
     *
     * It tries, in order: the preferred box at [comfortSize] or larger; a box grown a step at a time until the text reaches [comfortSize];
     * the biggest size the largest box allows with every word whole; the same down to [minSize]; and only then words allowed to break, then
     * a cut end.
     */
    @Suppress("LongParameterList")
    public fun solve(
        text: String,
        boxWidth: Double,
        boxHeight: Double,
        maxBoxWidth: Double,
        maxBoxHeight: Double,
        metrics: TextMetrics,
        maxSize: Double,
        comfortSize: Double,
        minSize: Double = 6.0,
    ): FittedText {
        // Null when the text has no words to keep whole (Japanese, Chinese).
        val measure = WordMeasure.of(text, metrics)
        val widestW = max(boxWidth, maxBoxWidth)
        val widestH = max(boxHeight, maxBoxHeight)

        fun sizeIn(
            w: Double,
            h: Double,
            words: WordMeasure?,
        ): Double? = fit(text, w, h, metrics, maxSize, minSize, words)

        // Most of the time the preferred box is fine.
        val first = sizeIn(boxWidth, boxHeight, measure)
        if (first != null && first >= comfortSize) return FittedText(first, boxWidth, boxHeight, wordsWhole = true, truncated = false)

        // Otherwise grow the box a step at a time and stop once the text is comfortable; the smallest box that gets there looks the most
        // like the original bubble.
        var bestW = boxWidth
        var bestH = boxHeight
        var bestSize = first ?: 0.0
        var haveBest = first != null
        for (step in 1..STEPS) {
            val t = step.toDouble() / STEPS
            val w = boxWidth + (widestW - boxWidth) * t
            val h = boxHeight + (widestH - boxHeight) * t
            val size = sizeIn(w, h, measure) ?: continue
            if (size >= comfortSize) return FittedText(size, w, h, wordsWhole = true, truncated = false)
            if (size > bestSize) {
                bestSize = size
                bestW = w
                bestH = h
                haveBest = true
            }
        }
        if (haveBest) return FittedText(bestSize, bestW, bestH, wordsWhole = true, truncated = false)

        // A word is wider than the widest box at the smallest size: let words break rather than drop the translation, and cut the end only
        // if that still overflows.
        val loose = if (measure == null) null else sizeIn(widestW, widestH, null)
        if (loose != null) return FittedText(loose, widestW, widestH, wordsWhole = false, truncated = false)
        return FittedText(minSize, widestW, widestH, wordsWhole = measure == null, truncated = true)
    }

    @Suppress("LongParameterList")
    private fun fit(
        text: String,
        boxWidth: Double,
        boxHeight: Double,
        metrics: TextMetrics,
        maxSize: Double,
        minSize: Double,
        measure: WordMeasure?,
    ): Double? {
        if (boxWidth <= 0 || boxHeight <= 0 || text.isEmpty()) return null

        fun fits(size: Double): Boolean {
            if (measure != null && !measure.fits(size, boxWidth)) return false
            return metrics.heightOf(text, size, boxWidth) <= boxHeight
        }
        var high = max(maxSize, minSize)
        if (fits(high)) return high
        if (!fits(minSize)) return null
        var low = minSize
        // Half a point is finer than anyone can see.
        while (high - low > HALF_POINT) {
            val mid = (low + high) / 2
            if (fits(mid)) low = mid else high = mid
        }
        return low
    }

    /** The widest words of a text, so "does every word fit this width" is a few small measures instead of laying the whole text out. */
    private class WordMeasure(
        val widest: List<String>,
        val metrics: TextMetrics,
    ) {
        /** Whether every kept word fits [width] at [size], measured as it will really be drawn at that size. */
        fun fits(
            size: Double,
            width: Double,
        ): Boolean = widest.none { metrics.widthOf(it, size) > width - WORD_SLACK }

        companion object {
            private const val REFERENCE = 100.0
            private const val LONGEST_KEPT_WORD = 28
            private const val KEPT = 4
            private const val BREAK_CHARS = "-‐‑–—/"

            /**
             * Measures the unbreakable pieces of [text]: its words, split again after hyphens and slashes, which a line may break at. Null
             * when there are no words to keep whole: text with no spaces in a script that breaks between any two characters (Japanese,
             * Chinese, Thai).
             */
            fun of(
                text: String,
                metrics: TextMetrics,
            ): WordMeasure? {
                if (text.none { it.isWhitespace() } && breaksAnywhere(text)) return null
                val pieces = LinkedHashSet<String>()
                for (word in text.split(Regex("\\s+"))) {
                    if (word.isEmpty()) continue
                    for (piece in splitAfterBreaks(word)) {
                        // A web address or the like is never going to fit whole.
                        if (piece.isNotEmpty() && TextScripts.codePoints(piece).size <= LONGEST_KEPT_WORD) pieces.add(piece)
                    }
                }
                if (pieces.isEmpty()) return null
                // Which pieces are widest does not change with the size, so rank them once at a reference size and keep the top few.
                val ranked = pieces.map { it to metrics.widthOf(it, REFERENCE) }.sortedByDescending { it.second }
                return WordMeasure(ranked.take(KEPT).map { it.first }, metrics)
            }

            private fun splitAfterBreaks(word: String): List<String> {
                val out = ArrayList<String>()
                var start = 0
                for (i in word.indices) {
                    if (word[i] in BREAK_CHARS && i + 1 < word.length) {
                        out.add(word.substring(start, i + 1))
                        start = i + 1
                    }
                }
                out.add(word.substring(start))
                return out
            }

            private fun breaksAnywhere(text: String): Boolean =
                TextScripts.codePoints(text).any { c ->
                    (c in TextScripts.KANA) || (c in TextScripts.HAN) || (c in 0x0E00..0x0E7F) || (c in 0xFF66..0xFF9F)
                }
        }
    }
}
