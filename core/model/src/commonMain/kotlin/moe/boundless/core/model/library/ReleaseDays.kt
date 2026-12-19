package moe.boundless.core.model.library

/**
 * The weekdays a title usually comes out on, kept in the one integer a release estimate already stores.
 *
 * A stored code of 0 is no pattern and 1 to 7 is a single weekday (1 Monday to 7 Sunday), as it has always been. A code of 128 or
 * more is two or more days: 128 plus a mask with a bit for each day (bit 0 Monday to bit 6 Sunday). A mask is what the rest of the
 * app reads; the code is only how it is stored.
 */
public object ReleaseDays {
    private const val MULTI: Int = 128
    private const val ALL_DAYS: Int = 127
    private const val WEEKDAYS: Int = 7

    /** The mask of one ISO weekday, 0 for a number that is none. */
    public fun bit(isoDay: Int): Int = if (isoDay in 1..WEEKDAYS) 1 shl (isoDay - 1) else 0

    /** The mask a stored code stands for. */
    public fun maskOf(stored: Int): Int =
        when {
            stored in 1..WEEKDAYS -> bit(stored)
            stored >= MULTI -> (stored - MULTI) and ALL_DAYS
            else -> 0
        }

    /** The code that stores [mask]: a single day keeps its plain weekday number so older rows read the same. */
    public fun encode(mask: Int): Int {
        val days = mask and ALL_DAYS
        val count = days.countOneBits()
        return when {
            count == 0 -> 0
            count == 1 -> days.countTrailingZeroBits() + 1
            else -> MULTI + days
        }
    }

    /** The ISO weekdays in [mask], Monday first. */
    public fun days(mask: Int): List<Int> = (1..WEEKDAYS).filter { mask and bit(it) != 0 }

    /** Names joined the way a reader says them: "Saturday", "Saturday and Sunday", "Monday, Wednesday and Friday". */
    public fun join(names: List<String>): String =
        when (names.size) {
            0 -> ""
            1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
}
