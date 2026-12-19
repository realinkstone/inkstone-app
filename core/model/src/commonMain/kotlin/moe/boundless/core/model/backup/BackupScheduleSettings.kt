package moe.boundless.core.model.backup

/** The Automatic Backup settings (the Flutter `BackupScheduleStore`, same names and defaults). */
public data class BackupScheduleSettings(
    val enabled: Boolean = false,
    val intervalHours: Int = DEFAULT_INTERVAL_HOURS,
    /** How many snapshots to keep. 0 keeps all of them. */
    val keepCount: Int = DEFAULT_KEEP_COUNT,
    /** Whether a snapshot is written before a restore. */
    val safetySnapshot: Boolean = true,
    /** When the last automatic backup finished, or null when none ever did. */
    val lastAtEpochMillis: Long? = null,
) {
    /** The values to offer for the interval. A stored value outside the offered list stays selectable. */
    public fun intervalChoices(): List<Int> =
        if (intervalHours <= 0 || intervalHours in OFFERED_INTERVAL_HOURS) {
            OFFERED_INTERVAL_HOURS
        } else {
            (OFFERED_INTERVAL_HOURS + intervalHours).sorted()
        }

    /** The values to offer for the number of snapshots kept, [UNLIMITED] last. A stored value outside the list stays selectable. */
    public fun keepChoices(): List<Int> =
        if (keepCount <= UNLIMITED || keepCount in OFFERED_KEEP_COUNTS) {
            OFFERED_KEEP_COUNTS
        } else {
            (OFFERED_KEEP_COUNTS.filter { it != UNLIMITED } + keepCount).sorted() + UNLIMITED
        }

    /** The defaults and the lists a settings page offers. */
    public companion object {
        /** Daily, as in the Flutter app. */
        public const val DEFAULT_INTERVAL_HOURS: Int = 24

        /** Five snapshots, as in the Flutter app. */
        public const val DEFAULT_KEEP_COUNT: Int = 5

        /** The keep count that prunes nothing. */
        public const val UNLIMITED: Int = 0

        /** Six hours, twelve, a day, two days, three days, a week and thirty days. */
        public val OFFERED_INTERVAL_HOURS: List<Int> = listOf(6, 12, 24, 48, 72, 168, 720)

        /** 3, 5, 10, 20 and 30, then [UNLIMITED]. */
        public val OFFERED_KEEP_COUNTS: List<Int> = listOf(3, 5, 10, 20, 30, UNLIMITED)
    }
}
