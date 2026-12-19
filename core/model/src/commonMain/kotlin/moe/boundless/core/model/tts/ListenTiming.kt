package moe.boundless.core.model.tts

import kotlin.math.sin

/** The timing rules of listening: how long to stop, how far ahead to make speech, how the sleep timer ends, and the pace drift. */
public object ListenTiming {
    /** How long to stop after [segment], from [pauses]; a comma ending the piece adds the comma pause instead of the sentence one. */
    private fun endsWithEllipsis(text: String): Boolean = text.trimEnd().let { it.endsWith("...") || it.endsWith("\u2026") }

    public fun pauseAfter(
        segment: SpeechSegment,
        pauses: PauseSettings,
    ): Int {
        val p = pauses.clamped()
        return when {
            segment.kind == SegmentKind.SceneBreak -> p.sceneBreakMs
            segment.kind == SegmentKind.Heading -> p.titleMs
            segment.endsParagraph -> if (endsWithEllipsis(segment.text)) maxOf(p.paragraphMs, p.ellipsisMs) else p.paragraphMs
            endsWithEllipsis(segment.text) -> p.ellipsisMs
            segment.text.endsWith("\u2014") || segment.text.endsWith("\u2013") -> p.dashMs
            segment.text.endsWith(",") || segment.text.endsWith(";") || segment.text.endsWith(":") -> p.commaMs
            else -> p.sentenceMs
        }
    }

    /**
     * How many sentences to make ahead of the one playing, from how fast the engine runs ([realtimeFactor] is seconds of speech
     * made per second of work). A fast engine needs one ahead; one at or under real time needs the most, and is reported as too
     * slow by [isTooSlow].
     */
    public fun prefetchDepth(realtimeFactor: Double): Int =
        when {
            realtimeFactor >= 4.0 -> 1
            realtimeFactor >= 2.0 -> 2
            realtimeFactor >= 1.2 -> 3
            else -> 4
        }

    /** True when an engine cannot keep up with playing, so a gap between sentences would be heard. */
    public fun isTooSlow(realtimeFactor: Double): Boolean = realtimeFactor < 1.0

    /** The speed multiplier for sentence [index]: 1 with no variance, else a steady wobble of at most 8 percent times [percent]. */
    public fun paceFactor(
        percent: Int,
        index: Int,
    ): Double {
        if (percent <= 0) return 1.0
        val wobble = sin(index * 12.9898) * 0.5 + sin(index * 4.1414) * 0.5
        return 1.0 + wobble * 0.08 * (percent.coerceIn(0, 100) / 100.0)
    }
}

/** When the sleep timer wants the voice to stop. */
public sealed interface SleepTimer {
    /** No timer. */
    public data object Off : SleepTimer

    /** Stop after [minutes] from [startedAtMs]. */
    public data class After(
        val minutes: Int,
        val startedAtMs: Long,
    ) : SleepTimer

    /** Stop when the chapter ends. */
    public data object EndOfChapter : SleepTimer

    /** Stop when the paragraph being read ends. */
    public data object EndOfParagraph : SleepTimer
}

/** What the sleep timer says to do now. */
public sealed interface SleepState {
    /** Keep reading. */
    public data object Continue : SleepState

    /** Lower the volume: [volume] goes from 1 to 0 over the last seconds, then it stops. */
    public data class Fading(
        val volume: Float,
    ) : SleepState

    /** Stop now. */
    public data object Stop : SleepState
}

/** Works out what a [SleepTimer] asks for. */
public object SleepTimers {
    /** The seconds a timer fades out over before it stops. */
    public const val FADE_SECONDS: Int = 20

    /**
     * What [timer] wants at [nowMs]. [chapterEnded] and [paragraphEnded] say whether the voice has just finished the chapter or
     * the paragraph, the moments the two end-of timers stop at.
     */
    public fun state(
        timer: SleepTimer,
        nowMs: Long,
        chapterEnded: Boolean,
        paragraphEnded: Boolean,
    ): SleepState =
        when (timer) {
            SleepTimer.Off -> {
                SleepState.Continue
            }

            SleepTimer.EndOfChapter -> {
                if (chapterEnded) SleepState.Stop else SleepState.Continue
            }

            SleepTimer.EndOfParagraph -> {
                if (paragraphEnded) SleepState.Stop else SleepState.Continue
            }

            is SleepTimer.After -> {
                val total = timer.minutes.coerceAtLeast(0) * 60_000L
                val left = timer.startedAtMs + total - nowMs
                val fade = FADE_SECONDS * 1_000L
                when {
                    left <= 0L -> SleepState.Stop
                    left < fade && total > fade -> SleepState.Fading(left.toFloat() / fade)
                    else -> SleepState.Continue
                }
            }
        }
}
