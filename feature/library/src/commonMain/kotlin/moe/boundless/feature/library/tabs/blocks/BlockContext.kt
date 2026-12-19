package moe.boundless.feature.library.tabs.blocks

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.feature.library.tabs.ReadingDays
import kotlin.time.Instant

/** What the blocks work from: the chapters read, the titles of the library, and the clock of the device. */
public class BlockContext(
    public val reads: List<ReadEvent>,
    public val titles: List<BlockTitle>,
    public val zone: TimeZone,
    public val now: Long,
) {
    internal val titleByKey: Map<String, BlockTitle> by lazy { titles.associateBy { it.key } }

    /** The day a time falls on, counted from 1970 on the clock of the device. */
    public fun dayOf(at: Long): Int = ReadingDays.dayOf(at, zone)

    /** The hour of the day a time falls on, 0 to 23. */
    public fun hourOf(at: Long): Int = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone).hour

    public val today: Int by lazy { dayOf(now) }
}
