package moe.boundless.core.model.backup

/** How often the backup goes to Google Drive by itself. [minutes] is null for every time the app opens. */
public enum class DriveBackupEvery(
    public val minutes: Int?,
) {
    AppOpen(null),
    HalfHour(30),
    Hour(60),
    SixHours(360),
    TwelveHours(720),
    Day(1440),
    Week(10080),
    ;

    /** The name the choice is stored under. */
    public val storedName: String get() = name

    public companion object {
        public fun ofStoredName(name: String?): DriveBackupEvery = entries.firstOrNull { it.name == name } ?: Day
    }
}

/** Automatic backup to Google Drive: whether it is on, how often, and when it last went. Device local, never in a backup. */
public data class DriveAutoBackupSettings(
    val enabled: Boolean = false,
    val every: DriveBackupEvery = DriveBackupEvery.Day,
    val lastAtEpochMillis: Long? = null,
) {
    /**
     * Whether a backup is due at [nowEpochMillis]. [opening] is true when the app has just come to the front. Every app open goes on
     * each opening, but not twice within [OPEN_GAP_MILLIS] (pulling a system sheet down brings the app to the front too). The others go
     * once their time has passed since the last one, or when the last one is dated in the future (a clock that moved back), or never ran.
     */
    public fun isDue(
        nowEpochMillis: Long,
        opening: Boolean,
    ): Boolean {
        if (!enabled) return false
        val last = lastAtEpochMillis ?: return true
        val age = nowEpochMillis - last
        if (age < 0) return true
        val minutes = every.minutes ?: return opening && age >= OPEN_GAP_MILLIS
        return age >= minutes * MILLIS_PER_MINUTE
    }

    public companion object {
        /** Two openings closer than this make one backup. */
        public const val OPEN_GAP_MILLIS: Long = 5 * 60_000L
        private const val MILLIS_PER_MINUTE: Long = 60_000L
    }
}
