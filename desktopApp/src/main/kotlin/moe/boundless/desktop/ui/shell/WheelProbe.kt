package moe.boundless.desktop.ui.shell

import androidx.compose.runtime.withFrameNanos
import moe.boundless.desktop.ui.common.EdgeBlurStats
import java.io.File
import kotlin.math.roundToInt

/**
 * A measuring aid, off unless `BOUNDLESS_PERF` names a file: while the wheel is in use it records how long each frame took and
 * appends one line of numbers to that file when the scrolling stops.
 */
internal class WheelProbe private constructor(
    private val sink: File,
    private val label: String,
) {
    private var lastWheel = 0L

    /** The wheel moved just now. */
    fun wheel() {
        lastWheel = System.nanoTime()
    }

    suspend fun run() {
        val samples = ArrayList<Float>()
        var previous = 0L
        while (true) {
            val now = withFrameNanos { it }
            val busy = lastWheel != 0L && System.nanoTime() - lastWheel < TAIL_NANOS
            if (busy) {
                if (previous != 0L) samples += (now - previous) / NANOS_PER_MILLI
                previous = now
            } else {
                if (samples.size >= MIN_SAMPLES) report(samples)
                samples.clear()
                previous = 0L
            }
        }
    }

    private fun report(samples: List<Float>) {
        val sorted = samples.sorted()

        fun at(q: Double) = sorted[((sorted.size - 1) * q).roundToInt()]
        val line =
            "$label frames=${sorted.size} avg=${"%.1f".format(sorted.average())}ms p50=${"%.1f".format(at(0.5))} " +
                "p95=${"%.1f".format(at(0.95))} p99=${"%.1f".format(at(0.99))} max=${"%.1f".format(sorted.last())} " +
                "over20=${sorted.count { it > SLOW_MS }} over33=${sorted.count { it > JANK_MS }}" +
                (EdgeBlurStats.takeSummary()?.let { " | $it" } ?: "")
        runCatching { sink.appendText(line + "\n") }
    }

    companion object {
        private const val TAIL_NANOS = 450_000_000L
        private const val NANOS_PER_MILLI = 1_000_000f
        private const val MIN_SAMPLES = 12
        private const val SLOW_MS = 20f
        private const val JANK_MS = 33f

        /** The probe the environment asks for, or null. */
        fun create(): WheelProbe? {
            val path = System.getenv("BOUNDLESS_PERF")?.takeIf { it.isNotBlank() } ?: return null
            return WheelProbe(File(path), System.getenv("BOUNDLESS_PERF_LABEL").orEmpty().ifBlank { "run" })
        }
    }
}
