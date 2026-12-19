package moe.boundless.core.model.backup

/** A UTC wall clock reading, worked out by hand so this module needs no date library. */
internal data class CivilTime(
    val year: Long,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val millisecond: Int,
) {
    companion object {
        const val MILLIS_PER_DAY: Long = 86_400_000L
        private const val DAYS_PER_ERA: Long = 146_097L
        private const val DAYS_TO_1970: Long = 719_468L
        private const val YEARS_PER_ERA: Long = 400L
        private const val FOUR_DIGITS_MAX: Long = 9_999L

        /** The reading at [epochMillis]. Works over the whole range of a Long, before 1970 included. */
        fun of(epochMillis: Long): CivilTime {
            val days = epochMillis.floorDiv(MILLIS_PER_DAY)
            val millisOfDay = epochMillis.mod(MILLIS_PER_DAY).toInt()
            val z = days + DAYS_TO_1970
            val era = z.floorDiv(DAYS_PER_ERA)
            val dayOfEra = z - era * DAYS_PER_ERA
            val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
            val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val shiftedMonth = (5 * dayOfYear + 2) / 153
            val day = (dayOfYear - (153 * shiftedMonth + 2) / 5 + 1).toInt()
            val month = (if (shiftedMonth < 10) shiftedMonth + 3 else shiftedMonth - 9).toInt()
            val year = yearOfEra + era * YEARS_PER_ERA + if (month <= 2) 1 else 0
            return CivilTime(
                year = year,
                month = month,
                day = day,
                hour = millisOfDay / 3_600_000,
                minute = millisOfDay / 60_000 % 60,
                second = millisOfDay / 1_000 % 60,
                millisecond = millisOfDay % 1_000,
            )
        }

        /** Days from 1970-01-01 to the given date in the proleptic Gregorian calendar. [month] is 1 to 12. */
        fun daysFromCivil(
            year: Long,
            month: Int,
            day: Int,
        ): Long {
            val y = if (month <= 2) year - 1 else year
            val era = y.floorDiv(YEARS_PER_ERA)
            val yearOfEra = y - era * YEARS_PER_ERA
            val shiftedMonth = if (month > 2) month - 3 else month + 9
            val dayOfYear = (153 * shiftedMonth + 2) / 5 + day - 1
            val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
            return era * DAYS_PER_ERA + dayOfEra - DAYS_TO_1970
        }

        /** The number of days of [month] (1 to 12) in [year]. */
        fun daysInMonth(
            year: Long,
            month: Int,
        ): Int =
            when (month) {
                2 -> if (isLeap(year)) 29 else 28
                4, 6, 9, 11 -> 30
                else -> 31
            }

        /** The year as Dart's `toIso8601String` prints it: four digits, or a sign and six outside the range -9999 to 9999. */
        fun yearText(year: Long): String {
            val magnitude = if (year < 0) -year else year
            return if (magnitude <= FOUR_DIGITS_MAX) {
                (if (year < 0) "-" else "") + magnitude.toString().padStart(4, '0')
            } else {
                (if (year < 0) "-" else "+") + magnitude.toString().padStart(6, '0')
            }
        }

        fun pad2(value: Int): String = value.toString().padStart(2, '0')

        fun pad3(value: Int): String = value.toString().padStart(3, '0')

        private fun isLeap(year: Long): Boolean = year % 4 == 0L && (year % 100 != 0L || year % 400 == 0L)
    }
}
