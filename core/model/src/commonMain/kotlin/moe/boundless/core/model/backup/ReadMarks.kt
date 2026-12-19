package moe.boundless.core.model.backup

import moe.boundless.core.model.SeriesRef
import kotlin.math.roundToLong

/** The key a title has in the `readChapters` and `readNumbers` objects is `extensionId|mangaId`. */
private const val KEY_SEPARATOR: Char = '|'

/** The chapters of one title that a foreign import knows are read. */
public data class ReadMarkGroup(
    val series: SeriesRef,
    val chapterIds: List<String>,
) {
    /** The key form of a title in the file. */
    public companion object {
        /** The `extensionId|mangaId` key of [series]. */
        public fun keyOf(series: SeriesRef): String = "${series.sourceId}$KEY_SEPARATOR${series.mangaId}"

        /**
         * The title behind a file key, or null when the key has no separator or an empty half. The extension id is the part
         * before the first separator, so a manga id may contain one.
         */
        public fun seriesOf(key: String): SeriesRef? {
            val cut = key.indexOf(KEY_SEPARATOR)
            if (cut <= 0 || cut == key.lastIndex) return null
            return SeriesRef(sourceId = key.substring(0, cut), mangaId = key.substring(cut + 1))
        }
    }
}

/**
 * The chapter numbers of one title a Mihon or Paperback import knows are read, which Library Migration needs to mark the
 * same chapters read on a new source. A number is stored in thousandths: `round(n * 1000)`.
 */
public data class ImportedNumbers(
    val series: SeriesRef,
    val numberKeys: List<Long>,
) {
    /** The conversion from a chapter number. */
    public companion object {
        private const val THOUSANDTHS: Double = 1000.0

        /**
         * The key of chapter number [number], or null for a number that is not above zero or not finite (a special or
         * unnumbered chapter). Like Dart, a number below 0.0005 rounds to 0. The key is a Long: some sources number chapters
         * by date, which overflows an Int in thousandths.
         */
        public fun keyOf(number: Double): Long? {
            if (!(number > 0.0) || number.isInfinite()) return null
            val scaled = number * THOUSANDTHS
            return if (scaled >= Long.MAX_VALUE.toDouble()) null else scaled.roundToLong()
        }
    }
}
