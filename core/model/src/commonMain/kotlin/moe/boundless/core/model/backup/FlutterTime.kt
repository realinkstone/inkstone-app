package moe.boundless.core.model.backup

/** A time read from a backup file: [epochMillis], and whether the text named its zone ([hadZone]) or was read as local. */
public data class ParsedTime(
    val epochMillis: Long,
    val hadZone: Boolean,
)

/**
 * The times of a Flutter backup file. Dart writes `toIso8601String()`: `2026-02-10T18:45:30.250Z` for a UTC value and the
 * same without the `Z` for a local one, with three or six fractional digits. This reads those shapes and writes UTC.
 */
public object FlutterTime {
    private const val MAX_MILLIS: Long = 8_640_000_000_000_000L
    private const val MILLIS_PER_MINUTE: Long = 60_000L
    private const val MILLIS_PER_SECOND: Long = 1_000L
    private const val MINUTES_PER_HOUR: Int = 60
    private const val SECONDS_PER_MINUTE: Long = 60L
    private const val FRACTION_DIGITS: Int = 3

    /**
     * Reads [text], or returns null for text it cannot read. The form is `yyyy-MM-dd`, then optionally `T` or a space, `HH`,
     * `:mm`, `:ss` and a fraction of one or more digits (only the first three count, the rest are cut as Dart does), then
     * optionally `Z`, `+hh:mm`, `+hhmm` or `+hh`. A date that does not exist, such as February 30, is null. Text with no zone
     * is the reader's local time: [localOffset] gets the reading as if it were UTC and returns the zone's offset from UTC in
     * milliseconds at that moment, and is a parameter so this module stays free of a clock and a time zone database.
     */
    public fun parse(
        text: String,
        localOffset: (epochMillisAsIfUtc: Long) -> Long,
    ): ParsedTime? {
        val cursor = Cursor(text)
        val negative = cursor.accept('-')
        if (!negative) cursor.accept('+')
        val yearDigits = cursor.digitRun()
        if (yearDigits.length !in 4..6) return null
        val year = if (negative) -yearDigits.toLong() else yearDigits.toLong()
        if (!cursor.accept('-')) return null
        val month = cursor.digits(2) ?: return null
        if (!cursor.accept('-')) return null
        val day = cursor.digits(2) ?: return null
        if (month !in 1..12 || day !in 1..CivilTime.daysInMonth(year, month)) return null

        var hour = 0
        var minute = 0
        var second = 0
        var millis = 0
        var zoneOffsetMinutes: Int? = null
        var utc = false
        if (!cursor.done) {
            if (!cursor.accept('T') && !cursor.accept(' ')) return null
            hour = cursor.digits(2) ?: return null
            if (cursor.accept(':')) {
                minute = cursor.digits(2) ?: return null
                if (cursor.accept(':')) {
                    second = cursor.digits(2) ?: return null
                    if (cursor.accept('.') || cursor.accept(',')) {
                        val fraction = cursor.digitRun()
                        if (fraction.isEmpty()) return null
                        millis = fraction.take(FRACTION_DIGITS).padEnd(FRACTION_DIGITS, '0').toInt()
                    }
                }
            }
            if (hour > 23 || minute > 59 || second > 59) return null
            cursor.skipSpaceBeforeZone()
            when {
                cursor.accept('Z') || cursor.accept('z') -> {
                    utc = true
                }

                cursor.peek() == '+' || cursor.peek() == '-' -> {
                    val sign = if (cursor.peek() == '-') -1 else 1
                    cursor.accept(if (sign < 0) '-' else '+')
                    val offsetHour = cursor.digits(2) ?: return null
                    val offsetMinute =
                        when {
                            cursor.accept(':') -> cursor.digits(2) ?: return null
                            cursor.peekIsDigit() -> cursor.digits(2) ?: return null
                            else -> 0
                        }
                    if (offsetHour > 23 || offsetMinute > 59) return null
                    zoneOffsetMinutes = sign * (offsetHour * MINUTES_PER_HOUR + offsetMinute)
                }
            }
            if (!cursor.done) return null
        }

        val timeOfDay = ((hour * MINUTES_PER_HOUR + minute) * SECONDS_PER_MINUTE + second) * MILLIS_PER_SECOND + millis
        val wall = CivilTime.daysFromCivil(year, month, day) * CivilTime.MILLIS_PER_DAY + timeOfDay
        val epoch =
            when {
                utc -> wall
                zoneOffsetMinutes != null -> wall - zoneOffsetMinutes * MILLIS_PER_MINUTE
                else -> wall - localOffset(wall)
            }
        if (epoch > MAX_MILLIS || epoch < -MAX_MILLIS) return null
        return ParsedTime(epochMillis = epoch, hadZone = utc || zoneOffsetMinutes != null)
    }

    /** [epochMillis] as UTC with milliseconds and a `Z`: `2026-02-10T18:45:30.250Z`. */
    public fun format(epochMillis: Long): String {
        val time = CivilTime.of(epochMillis)
        return "${CivilTime.yearText(time.year)}-${CivilTime.pad2(time.month)}-${CivilTime.pad2(time.day)}" +
            "T${CivilTime.pad2(time.hour)}:${CivilTime.pad2(time.minute)}:${CivilTime.pad2(time.second)}" +
            ".${CivilTime.pad3(time.millisecond)}Z"
    }

    private class Cursor(
        private val text: String,
    ) {
        private var position = 0

        val done: Boolean get() = position >= text.length

        fun peek(): Char? = text.getOrNull(position)

        fun peekIsDigit(): Boolean = peek()?.let { it in '0'..'9' } == true

        fun accept(expected: Char): Boolean {
            if (peek() != expected) return false
            position++
            return true
        }

        /** Exactly [count] digits as a number, or null (and no move) when the text there is something else. */
        fun digits(count: Int): Int? {
            if (position + count > text.length) return null
            var value = 0
            for (offset in 0 until count) {
                val char = text[position + offset]
                if (char !in '0'..'9') return null
                value = value * 10 + (char - '0')
            }
            position += count
            return value
        }

        fun digitRun(): String {
            val start = position
            while (peekIsDigit()) position++
            return text.substring(start, position)
        }

        /** Dart allows one space before the zone. A space with no zone after it stays, so the text is refused. */
        fun skipSpaceBeforeZone() {
            if (peek() != ' ') return
            val next = text.getOrNull(position + 1)
            if (next == 'Z' || next == 'z' || next == '+' || next == '-') position++
        }
    }
}
