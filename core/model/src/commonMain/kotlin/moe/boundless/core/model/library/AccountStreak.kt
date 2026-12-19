package moe.boundless.core.model.library

/**
 * The streak the account holds on boundless.moe: the server counts it over every device the reader reads on. [lastReadEpochDay] is the
 * day it last counted, as days since 1970-01-01.
 */
public data class AccountStreak(
    val current: Int,
    val longest: Int,
    val lastReadEpochDay: Int?,
)

/** Which streak the reader sees when this device and the account each have one. Pure, so it is tested alone. */
public object StreakMerge {
    /**
     * The current streak. The account's run counts every device, so it replaces this device's shorter one. It is still alive on the
     * day after its last day, and a reading made today that the account has not counted yet adds one. A run the account has let end
     * is not kept: this device's own count stands.
     */
    public fun current(
        local: Int,
        readToday: Boolean,
        account: AccountStreak?,
        today: Int,
    ): Int {
        val last = account?.lastReadEpochDay ?: return local
        val gap = today - last
        val counted =
            when {
                gap <= 0 -> account.current
                gap == 1 -> account.current + if (readToday) 1 else 0
                else -> 0
            }
        return maxOf(local, counted)
    }

    /** The longest run, whichever side saw it. */
    public fun longest(
        local: Int,
        account: AccountStreak?,
    ): Int = maxOf(local, account?.longest ?: 0)
}
