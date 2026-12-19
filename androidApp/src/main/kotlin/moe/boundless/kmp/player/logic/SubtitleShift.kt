package moe.boundless.kmp.player.logic

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

/**
 * Moves every cue of a subtitle file in time: positive later, negative earlier, 0 as it is. A source sends the number when its own
 * measuring says the file is off the video. Pure text in and out, whatever the format (WebVTT and SubRip by their `-->` lines, SSA and
 * ASS by the Start and End columns of their Dialogue lines), so the player reads the result like any other file.
 */
internal object SubtitleShift {
    private val CUE_TIME = Regex("""(?:(\d{1,3}):)?(\d{1,2}):(\d{2})([.,])(\d{1,3})""")
    private val SRT_TIME = Regex("""(?:(\d{1,3}):)?(\d{1,2}):(\d{2})(?:[.,](\d{1,3}))?""")
    private val ASS_TIME = Regex("""^(\d+):(\d{2}):(\d{2})\.(\d{2})$""")
    private const val MS_PER_SECOND = 1_000L
    private const val MS_PER_MINUTE = 60_000L
    private const val MS_PER_HOUR = 3_600_000L
    private const val CENTISECOND_MS = 10.0

    fun apply(
        text: String,
        offsetMs: Int,
    ): String =
        when {
            offsetMs == 0 -> text
            text.contains("[Events]", ignoreCase = true) && !text.contains("-->") -> shiftAss(text, offsetMs)
            else -> shiftCues(text, offsetMs)
        }

    /**
     * A SubRip file with every time line in the one form Media3's reader takes, `hh:mm:ss,mmm`, moved by [offsetMs]. That reader
     * skips a line with a period, a one digit hour or two digits of fraction (`0:01:58.78 --> 0:02:00.90`), and the file then lists
     * as a track with no cue. A file already in that form comes out the same.
     */
    fun subRip(
        text: String,
        offsetMs: Int,
    ): String =
        text.split('\n').joinToString("\n") { line ->
            if (!line.contains("-->")) {
                line
            } else {
                SRT_TIME.replace(line) { match ->
                    val (hours, minutes, seconds, fraction) = match.destructured
                    val total =
                        (hours.toLongOrNull() ?: 0L) * MS_PER_HOUR + minutes.toLong() * MS_PER_MINUTE +
                            seconds.toLong() * MS_PER_SECOND + fraction.padEnd(3, '0').toLong() + offsetMs
                    clock(total.coerceAtLeast(0L), ",", withHours = true)
                }
            }
        }

    private fun shiftCues(
        text: String,
        offsetMs: Int,
    ): String =
        text.split('\n').joinToString("\n") { line ->
            if (!line.contains("-->")) {
                line
            } else {
                CUE_TIME.replace(line) { match ->
                    val (hours, minutes, seconds, separator, fraction) = match.destructured
                    val total =
                        (hours.toLongOrNull() ?: 0L) * MS_PER_HOUR + minutes.toLong() * MS_PER_MINUTE +
                            seconds.toLong() * MS_PER_SECOND + fraction.padEnd(3, '0').toLong() + offsetMs
                    clock(total.coerceAtLeast(0L), separator, withHours = hours.isNotEmpty())
                }
            }
        }

    private fun clock(
        millis: Long,
        separator: String,
        withHours: Boolean,
    ): String {
        val hours = millis / MS_PER_HOUR
        val minutes = millis / MS_PER_MINUTE % 60
        val seconds = millis / MS_PER_SECOND % 60
        val rest = millis % MS_PER_SECOND
        val tail = "%02d:%02d%s%03d".format(minutes, seconds, separator, rest)
        return if (withHours || hours > 0) "%02d:%s".format(hours, tail) else tail
    }

    private fun shiftAss(
        text: String,
        offsetMs: Int,
    ): String {
        var inEvents = false
        var columns = 0
        var start = -1
        var end = -1
        return text.split('\n').joinToString("\n") { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("[") -> {
                    inEvents = trimmed.equals("[Events]", ignoreCase = true)
                    line
                }

                !inEvents -> {
                    line
                }

                trimmed.startsWith("Format:", ignoreCase = true) -> {
                    val names = trimmed.substringAfter(':').split(',').map { it.trim().lowercase() }
                    columns = names.size
                    start = names.indexOf("start")
                    end = names.indexOf("end")
                    line
                }

                columns > 0 && start >= 0 && end >= 0 && (trimmed.startsWith("Dialogue:") || trimmed.startsWith("Comment:")) -> {
                    val head = line.substringBefore(':') + ":"
                    val fields = line.substringAfter(':').split(',', limit = columns).toMutableList()
                    if (fields.size == columns) {
                        fields[start] = assTime(fields[start], offsetMs)
                        fields[end] = assTime(fields[end], offsetMs)
                    }
                    head + fields.joinToString(",")
                }

                else -> {
                    line
                }
            }
        }
    }

    private fun assTime(
        field: String,
        offsetMs: Int,
    ): String {
        val padding = field.takeWhile { it == ' ' }
        val match = ASS_TIME.matchEntire(field.trim()) ?: return field
        val (hours, minutes, seconds, centis) = match.destructured
        val total =
            hours.toLong() * MS_PER_HOUR + minutes.toLong() * MS_PER_MINUTE + seconds.toLong() * MS_PER_SECOND +
                (centis.toLong() * CENTISECOND_MS).roundToLong() + offsetMs
        val rounded = (total.coerceAtLeast(0L) / CENTISECOND_MS).roundToLong()
        val h = rounded / 360_000
        val m = rounded / 6_000 % 60
        val s = rounded / 100 % 60
        val c = rounded % 100
        return padding + "%d:%02d:%02d.%02d".format(h, m, s, c)
    }
}

/** The offsets a source sent, by subtitle address, for the reader of a file to look up when it opens that address. */
internal object SubtitleOffsets {
    private val byUrl = ConcurrentHashMap<String, Int>()

    fun set(
        url: String,
        offsetMs: Int,
    ) {
        if (offsetMs == 0) byUrl.remove(url) else byUrl[url] = offsetMs
    }

    fun of(url: String): Int = byUrl[url] ?: 0
}

/** The addresses of the subtitle files read as SubRip, for the reader of a file to look up: it puts their time lines in order first. */
internal object SubtitleKinds {
    private val subRip = ConcurrentHashMap.newKeySet<String>()

    fun set(
        url: String,
        isSubRip: Boolean,
    ) {
        if (isSubRip) subRip.add(url) else subRip.remove(url)
    }

    fun isSubRip(url: String): Boolean = url in subRip
}
