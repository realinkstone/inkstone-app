package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.SkipKind
import moe.boundless.kmp.player.model.SkipRange

/** The stretch the time line is in: the opening, the ending, a recap, or the Nth part between the skip spans. */
internal sealed interface ChapterLabel {
    data object Opening : ChapterLabel

    data object Ending : ChapterLabel

    data object Recap : ChapterLabel

    data class Part(
        val number: Int,
    ) : ChapterLabel

    companion object {
        /** The label at [time], or null when the episode has no skip spans and so no chapters. */
        fun at(
            ranges: List<SkipRange>,
            time: Double,
        ): ChapterLabel? {
            if (ranges.isEmpty()) return null
            val inside = ranges.firstOrNull { it.contains(time) }
            if (inside != null) {
                return when (inside.kind) {
                    SkipKind.Intro -> Opening
                    SkipKind.Recap -> Recap
                    SkipKind.Outro, SkipKind.Jump -> Ending
                }
            }
            return Part(ranges.count { it.end <= time } + 1)
        }
    }
}

/** Positions of the ticks on the seek line: both edges of every skip range, as fractions of [duration]. */
internal object ChapterTicks {
    fun fractions(
        ranges: List<SkipRange>,
        duration: Double,
    ): List<Float> {
        if (duration <= 0.0) return emptyList()
        return ranges
            .flatMap { listOf(it.start, it.end) }
            .filter { it > 0.0 && it < duration }
            .map { (it / duration).toFloat() }
            .distinct()
    }

    /**
     * The parts of the line between the [ticks] (fractions, in any order): one part for the whole line when there is none. A tick too
     * near an end to leave a part worth drawing is dropped. The Mac's and the iPhone's time lines cut the same way.
     */
    fun segments(ticks: List<Float>): List<ClosedFloatingPointRange<Float>> {
        val cuts = ticks.filter { it > EDGE && it < 1f - EDGE }.distinct().sorted()
        val edges = listOf(0f) + cuts + listOf(1f)
        return edges.zipWithNext { from, to -> from..to }
    }

    /** How much of the part [segment] lies before [fraction], 0 to 1: how full its played or buffered fill is. */
    fun share(
        fraction: Float,
        segment: ClosedFloatingPointRange<Float>,
    ): Float {
        val span = segment.endInclusive - segment.start
        return if (span <= 0f) 0f else ((fraction - segment.start) / span).coerceIn(0f, 1f)
    }

    /** The part [fraction] is in: the last one for the very end of the line. */
    fun segmentAt(
        fraction: Float,
        segments: List<ClosedFloatingPointRange<Float>>,
    ): Int = segments.indexOfFirst { fraction < it.endInclusive }.takeIf { it >= 0 } ?: segments.lastIndex

    private const val EDGE = 0.005f
}
