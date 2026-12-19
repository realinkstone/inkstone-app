package moe.boundless.kmp.player.logic

/** What the player is waiting for: the stream is being found, then buffered. */
internal enum class PlayerWait { Finding, Buffering }

/** How long the viewer has waited, in the three steps that change what the mark says. */
internal enum class WaitStage { Quiet, Caption, Slow }

/** The line under the loading mark. */
internal enum class WaitLine { None, Finding, FindingSlow, Buffering, BufferingSlow }

/** The timing and words of the loading mark. Pure, so a test pins them. */
internal object PlayerWaits {
    /** The first moments say nothing: a stall under this is not worth a caption. */
    const val QUIET_MS = 1_200L

    /** From here the wait says it is slow, because a cold server can take a minute and a silent mark looks like a hang. */
    const val SLOW_MS = 12_000L

    /** One turn of the arc, and one breath of the mark under Reduce Motion. */
    const val TURN_MS = 1_100
    const val BREATH_MS = 1_430

    /** The arc covers this share of the ring. */
    const val ARC_SHARE = 0.7f

    /** Under Reduce Motion the mark breathes between these two opacities instead of turning. */
    const val BREATH_LOW = 0.55f
    const val BREATH_HIGH = 0.9f

    fun stage(waitedMs: Long): WaitStage =
        when {
            waitedMs > SLOW_MS -> WaitStage.Slow
            waitedMs > QUIET_MS -> WaitStage.Caption
            else -> WaitStage.Quiet
        }

    fun line(
        wait: PlayerWait,
        stage: WaitStage,
    ): WaitLine =
        when (stage) {
            WaitStage.Quiet -> WaitLine.None
            WaitStage.Caption -> if (wait == PlayerWait.Finding) WaitLine.Finding else WaitLine.Buffering
            WaitStage.Slow -> if (wait == PlayerWait.Finding) WaitLine.FindingSlow else WaitLine.BufferingSlow
        }

    /** The opacity of the still mark at [phase] (0 to 1) of a breath. */
    fun breathAlpha(phase: Float): Float = BREATH_LOW + (BREATH_HIGH - BREATH_LOW) * phase.coerceIn(0f, 1f)

    /** The degrees the arc is turned at [phase] (0 to 1) of a turn, or 0 under Reduce Motion. */
    fun turnDegrees(
        phase: Float,
        reduceMotion: Boolean,
    ): Float = if (reduceMotion) 0f else phase.coerceIn(0f, 1f) * FULL_TURN

    private const val FULL_TURN = 360f
}
