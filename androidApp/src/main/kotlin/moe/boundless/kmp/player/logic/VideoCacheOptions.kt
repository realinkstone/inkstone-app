package moe.boundless.kmp.player.logic

private const val MEGABYTE = 1024L * 1024L
private const val GIGABYTE = 1024L * MEGABYTE

/** How much video the disk cache may keep. [stored] is what the preferences hold. */
internal enum class VideoCacheSize(
    val stored: String,
    val bytes: Long,
) {
    Off("off", 0L),
    Mb512("512mb", 512L * MEGABYTE),
    Gb1("1gb", GIGABYTE),
    Gb2("2gb", 2L * GIGABYTE),
    Gb5("5gb", 5L * GIGABYTE),
    ;

    /** Whether anything is cached at all. */
    val enabled: Boolean get() = bytes > 0L

    companion object {
        val Default = Gb1

        /** The size stored as [value]; the default for nothing stored or a value this build does not know. */
        fun fromStored(value: String?): VideoCacheSize = entries.firstOrNull { it.stored == value } ?: Default
    }
}

/** The numbers DefaultLoadControl is built with: how much the player keeps loaded in front of the playhead. */
internal data class BufferPlan(
    val minMs: Int,
    val maxMs: Int,
    val forPlaybackMs: Int,
    val forPlaybackAfterRebufferMs: Int,
)

/** How far ahead of the playhead the player loads. [stored] is what the preferences hold. */
internal enum class BufferAhead(
    val stored: String,
    val seconds: Int,
) {
    Seconds30("30s", 30),
    Minute1("1m", 60),
    Minutes2("2m", 120),
    Minutes5("5m", 300),
    ;

    val millis: Int get() = seconds * MS_PER_SECOND

    /**
     * The load control's numbers: the player keeps [millis] loaded, and starts after the same short waits as Media3's own defaults (2.5
     * seconds first, 5 after a stall). Memory still bounds the buffer: Media3's byte target stays on, so a very high bit rate holds less.
     */
    val plan: BufferPlan get() = BufferPlan(millis, millis, START_MS, RESTART_MS)

    companion object {
        val Default = Minute1
        private const val MS_PER_SECOND = 1000
        private const val START_MS = 2_500
        private const val RESTART_MS = 5_000

        fun fromStored(value: String?): BufferAhead = entries.firstOrNull { it.stored == value } ?: Default
    }
}
