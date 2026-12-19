package moe.boundless.core.model.export

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.downloads.ExportOrder
import moe.boundless.core.model.text.NaturalSort
import kotlin.math.min

/** File names, chapter numbers and the reading order an export uses (the Flutter `export_markup.dart`). */
public object ExportNames {
    private val illegalChars = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val windowsReserved = setOf("CON", "PRN", "AUX", "NUL") + (1..9).flatMap { listOf("COM$it", "LPT$it") }
    private val whitespace = Regex("""\s+""")
    private val edgeDotsOrSpaces = Regex("""^[.\s]+|[.\s]+$""")
    private val keywordNumber = Regex("""\b(?:chapter|chap|ch|episode|ep)(?![a-z])\.?\s*#?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val volume = Regex("""\bvol""", RegexOption.IGNORE_CASE)
    private val volumeNumber = Regex("""\bvol(?:ume|\.)?\s*#?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val anyNumber = Regex("""\d+(?:\.\d+)?""")

    /** A file or folder name safe on iOS, Android, macOS and Windows, cut to [maxLength] characters and to the bytes a file system allows. */
    public fun sanitizeFileName(
        raw: String,
        maxLength: Int = DEFAULT_NAME_LENGTH,
    ): String {
        var name =
            raw
                .replace(illegalChars, " ")
                .replace(whitespace, " ")
                .replace(edgeDotsOrSpaces, "")
        val runes = codePoints(name)
        val maxBytes = maxLength * 3 / 2
        var keep = min(runes.size, maxLength)
        var bytes = 0
        for (i in 0 until keep) {
            bytes += utf8Length(runes[i])
            if (bytes > maxBytes) {
                keep = i
                break
            }
        }
        if (keep < runes.size) name = runes.take(keep).joinToString("") { codePointString(it) }.replace(edgeDotsOrSpaces, "")
        name = name.ifEmpty { "Untitled" }
        // Windows refuses these as a file name, with any extension.
        return if (name.substringBefore('.').trimEnd().uppercase() in windowsReserved) "_$name" else name
    }

    /** "[base].[extension]", numbered ("Name (2).cbz") when [used] already holds it in any case. The name is added to [used]. */
    public fun uniqueFileName(
        base: String,
        extension: String,
        used: MutableSet<String>,
    ): String {
        var candidate = "$base.$extension"
        var n = 2
        while (!used.add(candidate.lowercase())) {
            candidate = "$base ($n).$extension"
            n++
        }
        return candidate
    }

    /** The chapter number in a label like "Ch. 12.5", or null. A label that only names a volume says nothing. */
    public fun chapterNumberFromLabel(label: String): Double? {
        keywordNumber.find(label)?.let { return it.groupValues[1].toDouble() }
        if (volume.containsMatchIn(label)) return null
        return anyNumber.find(label)?.value?.toDouble()
    }

    /** 12.0 as "12" and 12.5 as "12.5". */
    public fun formatChapterNumber(value: Double): String =
        if (value ==
            value.toLong().toDouble()
        ) {
            value.toLong().toString()
        } else {
            value.toString()
        }

    /** The volume number in a label like "Vol. 2 Ch. 5", or null. */
    public fun volumeFromLabel(label: String): Double? =
        volumeNumber
            .find(label)
            ?.groupValues
            ?.get(1)
            ?.toDouble()

    /**
     * [items] ascending by the source's chapter number from [numberOf], else the number in the label, else the label in natural order.
     * A numbered item comes before an unnumbered one, and equal items keep their order. When every item names a volume and there is more
     * than one, the volume comes first, so a series whose numbers start again with each volume still reads from its first page.
     */
    public fun <T> sortInReadingOrder(
        items: List<T>,
        labelOf: (T) -> String,
        numberOf: ((T) -> Double?)? = null,
    ): List<T> {
        val keyed =
            items.mapIndexed { index, item ->
                val label = labelOf(item)
                Keyed(index, numberOf?.invoke(item) ?: chapterNumberFromLabel(label), volumeFromLabel(label), label, item)
            }
        val volumes = keyed.map { it.volume }
        val byVolume = volumes.all { it != null } && volumes.toSet().size > 1
        return keyed
            .sortedWith { a, b ->
                val av = a.volume
                val bv = b.volume
                val an = a.number
                val bn = b.number
                when {
                    byVolume && av != null && bv != null && av != bv -> av.compareTo(bv)
                    an != null && bn != null && an != bn -> an.compareTo(bn)
                    an != null && bn == null -> -1
                    an == null && bn != null -> 1
                    else -> NaturalSort.compare(a.label, b.label).let { if (it != 0) it else a.index.compareTo(b.index) }
                }
            }.map { it.item }
    }

    /**
     * A source's chapters the way the reader and the series page order them: by number ascending, ties in the source's order, so the
     * first chapter is first however the source lists them (most list the newest first). When every chapter names a numeric volume
     * and there is more than one, the volume comes first.
     */
    public fun inReadingOrder(chapters: List<SourceChapter>): List<SourceChapter> {
        val volumes = chapters.map { it.volume?.let(::volumeOf) }
        val byVolume = volumes.all { it != null } && volumes.toSet().size > 1
        return chapters.indices
            .sortedWith(
                compareBy<Int> { if (byVolume) volumes[it] else 0.0 }.thenBy { chapters[it].number }.thenBy { it },
            ).map { chapters[it] }
    }

    private fun volumeOf(text: String): Double? = anyNumber.find(text)?.value?.toDouble()

    /**
     * [items] (saved chapters, which keep a label and no number) in reading order, using the source's own chapter list for what the
     * label cannot say. A chapter the source lists goes by the source's number, then its release time, then its place in the list, so
     * a book of titled chapters still reads from the first; one the source no longer lists goes by the number in its label and then
     * its label, after the listed chapters of the same number. When the source numbers every chapter alike its numbers are ignored
     * and the labels speak. Never plain text order.
     */
    public fun <T> sortByChapterList(
        items: List<T>,
        idOf: (T) -> String,
        labelOf: (T) -> String,
        source: List<SourceChapter>,
    ): List<T> {
        val listed = source.withIndex().associateBy({ it.value.id }, { it })
        val informative = source.mapTo(HashSet()) { it.number }.size > 1
        val keyed =
            items.mapIndexed { index, item ->
                val label = labelOf(item)
                val hit = listed[idOf(item)]
                val number = if (informative) hit?.value?.number ?: chapterNumberFromLabel(label) else chapterNumberFromLabel(label)
                val volume = volumeFromLabel(label) ?: hit?.value?.volume?.let(::volumeOf)
                DownloadKey(
                    index,
                    volume,
                    number,
                    hit != null,
                    hit?.value?.timeEpochMillis ?: Long.MAX_VALUE,
                    hit?.index ?: Int.MAX_VALUE,
                    label,
                    item,
                )
            }
        val volumes = keyed.map { it.volume }
        val byVolume = volumes.all { it != null } && volumes.toSet().size > 1
        return keyed
            .sortedWith { a, b ->
                var order = if (byVolume) (a.volume ?: 0.0).compareTo(b.volume ?: 0.0) else 0
                if (order == 0) order = (if (a.number == null) 1 else 0).compareTo(if (b.number == null) 1 else 0)
                if (order == 0) order = (a.number ?: 0.0).compareTo(b.number ?: 0.0)
                if (order == 0) order = (if (a.listed) 0 else 1).compareTo(if (b.listed) 0 else 1)
                if (order == 0) order = a.time.compareTo(b.time)
                if (order == 0) order = a.place.compareTo(b.place)
                if (order == 0) order = NaturalSort.compare(a.label, b.label)
                if (order == 0) order = a.index.compareTo(b.index)
                order
            }.map { it.item }
    }

    /**
     * [readingOrder] (chapter number order) put in [order]. Release date is oldest first by the source's times; a chapter with no time
     * keeps the place reading order gave it, among its dated neighbours. Source order is the source's own list, oldest first (a list
     * that runs newest first is turned round, as told by its numbers and else its times); a chapter the source does not list goes last.
     * With no [source] there is nothing to go by and [readingOrder] stays.
     */
    public fun <T> arranged(
        readingOrder: List<T>,
        order: ExportOrder,
        source: List<SourceChapter>?,
        idOf: (T) -> String,
    ): List<T> {
        if (source.isNullOrEmpty() || order == ExportOrder.ChapterNumber) return readingOrder
        if (order == ExportOrder.ReleaseDate) {
            val times = source.associate { it.id to it.timeEpochMillis }
            return byReleaseDate(readingOrder) { times[idOf(it)] }
        }
        val rank = oldestFirst(source).withIndex().associate { it.value.id to it.index }
        return readingOrder.withIndex().sortedBy { rank[idOf(it.value)] ?: (Int.MAX_VALUE - readingOrder.size + it.index) }.map { it.value }
    }

    /** [ordered] with its dated items sorted by time within the places dated items hold, so an undated one does not move. Stable. */
    public fun <T> byReleaseDate(
        ordered: List<T>,
        timeOf: (T) -> Long?,
    ): List<T> {
        val slots = ordered.indices.filter { timeOf(ordered[it]) != null }
        val dated = slots.map { ordered[it] }.sortedBy { timeOf(it) }
        val out = ordered.toMutableList()
        for ((i, slot) in slots.withIndex()) out[slot] = dated[i]
        return out
    }

    /** A source's [list] oldest first: turned round when its numbers fall from the first to the last, else when its times do. */
    public fun oldestFirst(list: List<SourceChapter>): List<SourceChapter> {
        if (list.size < 2) return list
        val numbers = list.first().number to list.last().number
        if (numbers.first != numbers.second) return if (numbers.first > numbers.second) list.reversed() else list
        val first = list.firstNotNullOfOrNull { it.timeEpochMillis }
        val last = list.lastNotNullOfOrNull { it.timeEpochMillis }
        return if (first != null && last != null && first > last) list.reversed() else list
    }

    private fun <T, R : Any> List<T>.lastNotNullOfOrNull(transform: (T) -> R?): R? = asReversed().firstNotNullOfOrNull(transform)

    /** [value] padded for a file name so names sort in reading order: 2 as "0002", 12.5 as "0012.5". */
    public fun paddedNumber(
        value: Double,
        width: Int = NUMBER_WIDTH,
    ): String {
        val text = formatChapterNumber(value)
        val whole = text.substringBefore('.')
        return whole.padStart(width, '0') + text.substring(whole.length)
    }

    /**
     * The numbers that name the files of a file for each chapter: the chapters' own numbers when each is above the one before,
     * else their place from 1, so the names still sort in the order the chapters are in. [numbers] are in that order.
     */
    public fun fileNumbers(numbers: List<Double?>): List<Double> {
        val usable = numbers.all { it != null && it >= 0.0 } && numbers.zipWithNext().all { (a, b) -> a!! < b!! }
        return if (usable) numbers.map { it!! } else numbers.indices.map { (it + 1).toDouble() }
    }

    /** Whether [languageTag] (such as "ar" or "he-IL") is written from right to left. */
    public fun isRightToLeftLanguage(languageTag: String): Boolean = languageTag.substringBefore('-').lowercase() in rightToLeftLanguages

    /** [text] percent encoded as `encodeURIComponent` does, so a source or title id can sit inside an identifier. */
    public fun percentEncode(text: String): String {
        val out = StringBuilder()
        for (byte in text.encodeToByteArray()) {
            val b = byte.toInt() and 0xFF
            val c = b.toChar()
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in UNRESERVED) {
                out.append(c)
            } else {
                out.append('%').append(HEX[b shr 4]).append(HEX[b and 0xF])
            }
        }
        return out.toString()
    }

    private const val UNRESERVED = "-_.!~*'()"
    private const val HEX = "0123456789ABCDEF"

    private val rightToLeftLanguages = setOf("ar", "he", "iw", "fa", "ur", "ps", "sd", "ug", "yi", "ji", "dv", "ckb", "syr", "ks")

    private class DownloadKey<T>(
        val index: Int,
        val volume: Double?,
        val number: Double?,
        val listed: Boolean,
        val time: Long,
        val place: Int,
        val label: String,
        val item: T,
    )

    private class Keyed<T>(
        val index: Int,
        val number: Double?,
        val volume: Double?,
        val label: String,
        val item: T,
    )

    private fun codePoints(text: String): List<Int> {
        val result = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val high = text[i]
            if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                result +=
                    ((high.code - HIGH_SURROGATE_BASE) shl SURROGATE_SHIFT) + (text[i + 1].code - LOW_SURROGATE_BASE) + SUPPLEMENTARY_BASE
                i += 2
            } else {
                result += high.code
                i++
            }
        }
        return result
    }

    private fun codePointString(codePoint: Int): String =
        if (codePoint < SUPPLEMENTARY_BASE) {
            codePoint.toChar().toString()
        } else {
            val offset = codePoint - SUPPLEMENTARY_BASE
            charArrayOf(
                (HIGH_SURROGATE_BASE + (offset shr SURROGATE_SHIFT)).toChar(),
                (LOW_SURROGATE_BASE + (offset and LOW_MASK)).toChar(),
            ).concatToString()
        }

    private fun utf8Length(codePoint: Int): Int =
        when {
            codePoint < ONE_BYTE_LIMIT -> 1
            codePoint < TWO_BYTE_LIMIT -> 2
            codePoint < SUPPLEMENTARY_BASE -> 3
            else -> 4
        }

    private const val DEFAULT_NAME_LENGTH = 100
    private const val NUMBER_WIDTH = 4
    private const val HIGH_SURROGATE_BASE = 0xD800
    private const val LOW_SURROGATE_BASE = 0xDC00
    private const val SUPPLEMENTARY_BASE = 0x10000
    private const val SURROGATE_SHIFT = 10
    private const val LOW_MASK = 0x3FF
    private const val ONE_BYTE_LIMIT = 0x80
    private const val TWO_BYTE_LIMIT = 0x800
}
