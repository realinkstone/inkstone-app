package moe.boundless.data.backup.format

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.backup.FlutterTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Reads the times of a Flutter file. Text without a zone is the reader's local time, which [FlutterTime] leaves to the
 * caller; here [zone] resolves it, and [clock] is the "now" a missing time falls back to as it does in Dart.
 */
internal class LocalTime(
    private val zone: TimeZone,
    private val clock: Clock,
) {
    /** Epoch milliseconds of [text], or null when it is null or cannot be read. */
    fun parse(text: String?): Long? = text?.let { FlutterTime.parse(it, ::offsetOfWall)?.epochMillis }

    fun now(): Long = clock.now().toEpochMilliseconds()

    // The zone's offset at the instant whose local reading is [wall] (given as if it were UTC).
    private fun offsetOfWall(wall: Long): Long =
        try {
            val reading = Instant.fromEpochMilliseconds(wall).toLocalDateTime(TimeZone.UTC)
            wall - reading.toInstant(zone).toEpochMilliseconds()
        } catch (e: IllegalArgumentException) {
            0L
        } catch (e: ArithmeticException) {
            0L
        }
}
