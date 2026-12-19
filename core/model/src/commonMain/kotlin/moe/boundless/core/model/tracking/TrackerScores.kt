package moe.boundless.core.model.tracking

import kotlin.math.roundToInt

/** How one tracker's native score snaps and reads, in that tracker's own scale. 0, or anything under [min], is "no score". */
public data class TrackerScoreFormat(
    val tracker: TrackerId,
    val min: Int,
    val max: Int,
    val step: Int = 1,
) {
    private val firstValue: Int
        get() {
            val lowest = if (min < step) step else min
            return ((lowest + step - 1) / step) * step
        }

    /** Every pickable score, lowest first, never including "no score". */
    public val values: List<Int> get() = generateSequence(firstValue) { it + step }.takeWhile { it <= max }.toList()

    /** The nearest pickable score. */
    public fun snap(value: Int): Int {
        val clamped = value.coerceIn(firstValue, max)
        return ((clamped.toDouble() / step).roundToInt() * step).coerceIn(firstValue, max)
    }

    /** How many scores are too many for a row of chips, so the editor asks for a typed number instead. */
    public val typedEntry: Boolean get() = values.size > MAX_CHIP_SCORES

    /** What one typed point is worth in the tracker's own scale: 2 where the tracker counts half points, the step for MangaBaka. */
    private val unit: Int
        get() =
            when {
                tracker == TrackerId.Kitsu || tracker == TrackerId.Hardcover -> 2
                tracker == TrackerId.MangaBaka && step > 1 -> step
                else -> 1
            }

    /** The top of the typed scale, as it reads after the slash: "100", or "10" for Kitsu. */
    public val entryScale: String get() = (max / unit).toString()

    /** [value] as a person types it, without the scale: "84", "7.5", or "" for no score. */
    public fun entryText(value: Int?): String {
        if (value == null || value <= 0 || value < min) return ""
        val typed = snap(value).toDouble() / unit
        return if (typed == typed.toInt().toDouble()) typed.toInt().toString() else typed.toString()
    }

    /**
     * What a person typed, in the tracker's own scale and held to a pickable score. Blank and 0 or less give 0, "no score". Anything
     * that is not a number gives null, so the caller keeps what it had. A comma counts as the decimal point.
     */
    public fun parse(text: String): Int? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        val typed = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        if (typed.isNaN() || typed.isInfinite()) return null
        if (typed <= 0.0) return 0
        return snap((typed * unit).roundToInt())
    }

    /** "84/100", "8/10", "3/4", "7.5/10", Hardcover's "4.5/5", or null for no score. */
    public fun label(value: Int?): String? {
        if (value == null || value <= 0 || value < min) return null
        val v = snap(value)
        if (tracker == TrackerId.Kitsu) {
            val tenths = v / 2.0
            return (if (tenths == tenths.toInt().toDouble()) tenths.toInt().toString() else tenths.toString()) + "/10"
        }
        if (tracker == TrackerId.Hardcover) {
            val stars = v / 2.0
            return (if (stars == stars.toInt().toDouble()) stars.toInt().toString() else stars.toString()) + "/5"
        }
        if (tracker != TrackerId.MangaBaka) return "$v/$max"
        return when (step) {
            10 -> "${v / 10}/10"
            20 -> "★ ${v / 20}/5"
            25 -> "${v / 25}/4"
            else -> "$v/100"
        }
    }

    public companion object {
        private const val MAX_CHIP_SCORES = 12

        /** The format of [tracker]. [step] only applies to MangaBaka, whose users pick a 0 to 100 granularity. */
        public fun of(
            tracker: TrackerId,
            step: Int? = null,
        ): TrackerScoreFormat =
            TrackerScoreFormat(
                tracker,
                tracker.scoreMin,
                tracker.scoreMax,
                if (tracker ==
                    TrackerId.MangaBaka
                ) {
                    step ?: 1
                } else {
                    1
                },
            )
    }
}

/** Brings a score from a tracker's own scale to the 0 to 10 float the Library badge and a search result use, or null for no score. */
public fun normalizeTrackerScore(
    score: Int?,
    tracker: TrackerId,
): Double? {
    if (score == null) return null
    if (tracker.scoreMax <= 0) return null
    // By the top of the scale, so Kitsu's 10 (5 out of 10) reads 5.0; its lowest rating is 2, which is 1 out of 10.
    return score.toDouble() / tracker.scoreMax * 10.0
}
