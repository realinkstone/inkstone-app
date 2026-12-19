package moe.boundless.kmp.player.logic

/** Where an episode starts when the viewer has watched part of it. */
internal object ResumePolicy {
    /** An episode watched to within this many seconds of the end starts again from the beginning. */
    const val FINISHED_MARGIN_SECONDS = 30.0

    /** Below this the position is not worth resuming. */
    const val MIN_RESUME_SECONDS = 1.0

    fun resumeAt(
        position: Double,
        duration: Double,
    ): Double {
        if (!position.isFinite() || position < MIN_RESUME_SECONDS) return 0.0
        if (duration > 0.0 && position >= duration - FINISHED_MARGIN_SECONDS) return 0.0
        return position
    }

    /** How much of an episode is watched, 0 to 1. */
    fun watched(
        position: Double,
        duration: Double,
    ): Float = if (duration > 0.0) (position / duration).coerceIn(0.0, 1.0).toFloat() else 0f
}
