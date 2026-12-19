package moe.boundless.data.sources.http

import kotlin.time.Instant

private val shortWeekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val longWeekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L
private const val SECONDS_PER_DAY = 86_400L
private const val LAST_YEAR = 9_999

private enum class DateFormat {
    /** `Sun, 06 Nov 1994 08:49:37 GMT` */
    Rfc1123,

    /** `Sunday, 06-Nov-94 08:49:37 GMT` */
    Rfc850,

    /** `Sun Nov  6 08:49:37 1994` */
    Asctime,
}

/**
 * Reads an HTTP date in any of its three formats (RFC 1123, RFC 850 and asctime), as `HttpDate.parse` in the Flutter
 * client did, or null for anything else. A two digit year is read as written, as Dart did: it does not guess a century.
 * The time is always UTC. Used for a `Retry-After` that names a moment and not a number of seconds.
 */
internal fun parseHttpDate(text: String): Instant? = DateReader(text).read()

private class DateReader(
    private val text: String,
) {
    private var index = 0

    fun read(): Instant? {
        val format = readWeekday() ?: return null
        val day: Int?
        val month: Int?
        val year: Int?
        val hours: Int?
        val minutes: Int?
        val seconds: Int?
        if (format == DateFormat.Asctime) {
            month = readMonth(' ')
            if (month != null && text.getOrNull(index) == ' ') index += 1
            day = readNumber(" ")
            hours = readNumber(":")
            minutes = readNumber(":")
            seconds = readNumber(" ")
            year = readNumber("")
        } else {
            if (!expect(" ")) return null
            val dateSeparator = if (format == DateFormat.Rfc1123) " " else "-"
            day = readNumber(dateSeparator)
            month = readMonth(dateSeparator.single())
            year = readNumber(" ")
            hours = readNumber(":")
            minutes = readNumber(":")
            seconds = readNumber(" ")
            if (!expect("GMT")) return null
        }
        if (index != text.length) return null
        return toInstant(year, month, day, hours, minutes, seconds)
    }

    private fun readWeekday(): DateFormat? {
        val comma = text.indexOf(',', index)
        val end = if (comma >= 0) comma else text.indexOf(' ', index)
        if (end < 0) return null
        val token = text.substring(index, end)
        index = end + 1
        return when {
            comma < 0 -> DateFormat.Asctime.takeIf { token in shortWeekdays }
            token in shortWeekdays -> DateFormat.Rfc1123
            token in longWeekdays -> DateFormat.Rfc850
            else -> null
        }
    }

    private fun expect(expected: String): Boolean {
        if (!text.startsWith(expected, index)) return false
        index += expected.length
        return true
    }

    /** A three letter month name up to [separator], as its number from 0. */
    private fun readMonth(separator: Char): Int? {
        val end = text.indexOf(separator, index)
        if (end - index != MONTH_LENGTH) return null
        val month = monthNames.indexOf(text.substring(index, end))
        index = end + 1
        return month.takeIf { it >= 0 }
    }

    /** The number before [separator], or to the end of the text when it is empty. */
    private fun readNumber(separator: String): Int? {
        val end = if (separator.isEmpty()) text.length else text.indexOf(separator, index)
        if (end < index) return null
        val value = text.substring(index, end).toIntOrNull() ?: return null
        index = end + separator.length
        return value
    }

    private fun toInstant(
        year: Int?,
        month: Int?,
        day: Int?,
        hours: Int?,
        minutes: Int?,
        seconds: Int?,
    ): Instant? {
        if (year == null || month == null || day == null || hours == null || minutes == null || seconds == null) return null
        if (year !in 0..LAST_YEAR || day !in 1..LAST_DAY || hours !in 0..LAST_HOUR) return null
        if (minutes !in 0..LAST_MINUTE || seconds !in 0..LAST_SECOND) return null
        val epochDay = daysFromCivil(year, month + 1, day)
        val epochSeconds = epochDay * SECONDS_PER_DAY + hours * SECONDS_PER_HOUR + minutes * SECONDS_PER_MINUTE + seconds
        return Instant.fromEpochSeconds(epochSeconds)
    }
}

private const val MONTH_LENGTH = 3
private const val LAST_DAY = 31
private const val LAST_HOUR = 23
private const val LAST_MINUTE = 59
private const val LAST_SECOND = 60

/** Days since 1970-01-01 of a date in the proleptic Gregorian calendar (Howard Hinnant's algorithm). */
private fun daysFromCivil(
    year: Int,
    month: Int,
    day: Int,
): Long {
    val shiftedYear = (if (month <= 2) year - 1 else year).toLong()
    val era = (if (shiftedYear >= 0) shiftedYear else shiftedYear - 399) / 400
    val yearOfEra = shiftedYear - era * 400
    val shiftedMonth = if (month > 2) month - 3 else month + 9
    val dayOfYear = (153 * shiftedMonth + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era * 146_097 + dayOfEra - 719_468
}
