package moe.boundless.data.tts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.tts.ListenTiming
import moe.boundless.core.model.tts.PronouncedText
import moe.boundless.core.model.tts.PronunciationEngine
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.SegmentKind
import moe.boundless.core.model.tts.ShapingDsp
import moe.boundless.core.model.tts.SleepState
import moe.boundless.core.model.tts.SleepTimer
import moe.boundless.core.model.tts.SleepTimers
import moe.boundless.core.model.tts.SpeechSegment
import moe.boundless.core.model.tts.TtsSettings
import moe.boundless.core.model.tts.VoiceId

/** What a chapter needs to be read aloud: its pieces, how to say them, and the pronunciation entries that apply to its title. */
public data class ListenChapter(
    val segments: List<SpeechSegment>,
    val settings: TtsSettings,
    /** Already selected for the title (see `PronunciationEngine.select`). */
    val pronunciation: List<PronunciationEntry> = emptyList(),
)

/** Where listening is. */
public enum class ListenStatus {
    /** Nothing is playing and nothing was started. */
    Idle,

    /** Waiting for the first sentence to be made. */
    Buffering,

    Playing,

    /** Stopped by the reader, or by the sleep timer ([ListenState.sleepStopped]); play goes on from [ListenState.index]. */
    Paused,

    /** The last sentence has been said. */
    Finished,

    /** An engine failed; [ListenState.error] says why. */
    Error,
}

/** What the controller shows. */
public data class ListenState(
    val status: ListenStatus = ListenStatus.Idle,
    /** The sentence playing, or the one play will start with. */
    val index: Int = 0,
    val count: Int = 0,
    /** 0 to 1; below 1 while the sleep timer fades the voice out. */
    val volume: Float = 1f,
    /** The engine cannot keep up with playing, so there will be gaps between sentences. */
    val tooSlow: Boolean = false,
    val sleepStopped: Boolean = false,
    val error: String? = null,
)

/**
 * Reads a chapter aloud one sentence at a time. A neural engine makes the next sentences while the current one plays (as many ahead as
 * its measured speed needs), each sentence is respelled by the pronunciation dictionary and shaped by the voice shaping, and the voice
 * pauses by the kind of break. Pause, skip and seek work at sentence granularity: play after a pause goes on from the start of the
 * sentence that was playing. A system voice cannot give its sound back, so it speaks directly with no sentences made ahead.
 */
public class ListenController(
    private val engineFor: (VoiceId?) -> TtsEngine?,
    private val player: PcmPlayer,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long,
    private val shapingDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val mutable = MutableStateFlow(ListenState())

    /** The state now and after every change. */
    public val state: StateFlow<ListenState> = mutable.asStateFlow()

    private var chapter = ListenChapter(emptyList(), TtsSettings())
    private var job: Job? = null
    private var sleep: SleepTimer = SleepTimer.Off
    private var realtimeFactor = DEFAULT_REALTIME

    /** Loads [chapter] to start at [startIndex], stopping whatever was playing. */
    public fun load(
        chapter: ListenChapter,
        startIndex: Int = 0,
    ) {
        stopJob()
        this.chapter = chapter
        mutable.value = ListenState(ListenStatus.Idle, startIndex.coerceIn(0, maxOf(0, chapter.segments.size - 1)), chapter.segments.size)
    }

    /** Starts or resumes from the current sentence; from the top after the chapter finished. */
    public fun play() {
        if (job?.isActive == true || chapter.segments.isEmpty()) return
        val now = mutable.value
        start(if (now.status == ListenStatus.Finished) 0 else now.index)
    }

    /** Stops where it is; [play] goes on from the sentence that was playing. */
    public fun pause() {
        if (job?.isActive != true) return
        stopJob()
        mutable.update { it.copy(status = ListenStatus.Paused) }
    }

    /** Stops and goes back to the start. */
    public fun stop() {
        stopJob()
        mutable.update { it.copy(status = ListenStatus.Idle, index = 0, sleepStopped = false) }
    }

    /** Moves [delta] sentences (negative is back), keeping playing if it was. */
    public fun skip(delta: Int) {
        seekTo(mutable.value.index + delta)
    }

    /** Moves to the start of the paragraph [delta] paragraphs away (negative is back). */
    public fun skipParagraph(delta: Int) {
        val starts = paragraphStarts()
        if (starts.isEmpty()) return
        val current = mutable.value.index
        val at = starts.indexOfLast { it <= current }.coerceAtLeast(0)
        // Back from the middle of a paragraph first goes to its own start.
        val target =
            if (delta < 0 && starts[at] < current) at + delta + 1 else at + delta
        seekTo(starts[target.coerceIn(0, starts.lastIndex)])
    }

    /** Moves to sentence [index], keeping playing if it was. */
    public fun seekTo(index: Int) {
        val last = chapter.segments.lastIndex
        if (last < 0) return
        val target = index.coerceIn(0, last)
        val playing = job?.isActive == true
        stopJob()
        mutable.update {
            val status =
                when {
                    playing -> ListenStatus.Buffering
                    it.status == ListenStatus.Paused -> ListenStatus.Paused
                    else -> ListenStatus.Idle
                }
            it.copy(index = target, status = status)
        }
        if (playing) start(target)
    }

    /** Sets the sleep timer. It is checked after each sentence. */
    public fun setSleepTimer(timer: SleepTimer) {
        sleep = timer
        mutable.update { it.copy(sleepStopped = false) }
    }

    /** Uses new [settings] from the current sentence on. */
    public fun updateSettings(settings: TtsSettings) {
        val playing = job?.isActive == true
        stopJob()
        chapter = chapter.copy(settings = settings)
        if (playing) start(mutable.value.index)
    }

    private fun paragraphStarts(): List<Int> {
        val out = ArrayList<Int>()
        for (i in chapter.segments.indices) if (i == 0 || chapter.segments[i - 1].endsParagraph) out += i
        return out
    }

    private fun stopJob() {
        job?.cancel()
        job = null
    }

    private fun start(from: Int) {
        mutable.update { it.copy(status = ListenStatus.Buffering, index = from, error = null, sleepStopped = false, volume = 1f) }
        job =
            scope.launch {
                try {
                    run(from)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (
                    @Suppress("TooGenericExceptionCaught") failure: Exception,
                ) {
                    mutable.update { it.copy(status = ListenStatus.Error, error = failure.message ?: "Speech failed") }
                }
            }
    }

    // What one sentence turned into: sound to play, text for a system voice to speak, or just a pause.
    private class Prepared(
        val index: Int,
        val pcm: Pcm? = null,
        val direct: DirectSpeech? = null,
    )

    private class DirectSpeech(
        val engine: DirectEngine,
        val voice: VoiceId,
        val text: PronouncedText,
        val speed: Double,
    )

    private suspend fun run(from: Int) =
        coroutineScope {
            val segments = chapter.segments
            val settings = chapter.settings
            val queue = Channel<Prepared>(Channel.UNLIMITED)
            val ahead = MutableStateFlow(0)

            val producer =
                launch {
                    for (i in from until segments.size) {
                        ahead.first { it < ListenTiming.prefetchDepth(realtimeFactor) }
                        val made = prepare(i)
                        ahead.update { it + 1 }
                        queue.send(made)
                    }
                }

            var volume = 1f
            for (i in from until segments.size) {
                val prepared = queue.receive()
                ahead.update { it - 1 }
                mutable.update { it.copy(status = ListenStatus.Playing, index = i, volume = volume) }
                prepared.pcm?.let { player.play(it, volume) }
                prepared.direct?.let { it.engine.speak(it.text.text, it.voice, it.speed, it.text.spans) }
                val segment = segments[i]
                val last = i == segments.lastIndex
                when (val sleepState = SleepTimers.state(sleep, clockMs(), chapterEnded = last, paragraphEnded = segment.endsParagraph)) {
                    SleepState.Stop -> {
                        producer.cancel()
                        mutable.update {
                            it.copy(
                                status = ListenStatus.Paused,
                                index = if (last) i else i + 1,
                                sleepStopped = true,
                                volume = 1f,
                            )
                        }
                        return@coroutineScope
                    }

                    is SleepState.Fading -> {
                        volume = sleepState.volume
                    }

                    SleepState.Continue -> {
                        volume = 1f
                    }
                }
                if (!last) delay(ListenTiming.pauseAfter(segment, settings.pauses).toLong())
            }
            producer.cancel()
            mutable.update { it.copy(status = ListenStatus.Finished, volume = 1f) }
        }

    // Makes sentence [i]: respells it, finds the voice for what it is, and either makes the sound and shapes it or readies the text.
    private suspend fun prepare(i: Int): Prepared {
        val segment = chapter.segments[i]
        if (segment.kind == SegmentKind.SceneBreak || segment.text.isBlank()) return Prepared(i)
        val settings = chapter.settings
        val named = segment.speaker?.let { who -> settings.characters.firstOrNull { it.name.equals(who, ignoreCase = true) }?.voice }
        val chosen =
            when {
                segment.kind != SegmentKind.Dialogue -> settings.narrationVoice
                else -> named ?: settings.dialogueVoice ?: settings.narrationVoice
            }
        val voice = chosen ?: error("No voice is chosen for this text")
        val engine = engineFor(voice) ?: error("The voice ${voice.key} is not available")
        val shaping = settings.shaping.clamped()
        val speed = shaping.speed * ListenTiming.paceFactor(shaping.paceVariancePercent, i)
        val said =
            PronunciationEngine.apply(
                moe.boundless.core.model.tts.SpeechTextPrep
                    .normalize(segment.text),
                chapter.pronunciation,
                engine.capabilities,
            )
        return when (engine) {
            is PcmEngine -> {
                val started = clockMs()
                val pcm = engine.synthesize(said.text, voice, speed, said.spans)
                val took = (clockMs() - started).coerceAtLeast(1L)
                if (pcm.durationMs > 0) {
                    // A running average, so one slow sentence does not move how far ahead it works.
                    realtimeFactor = realtimeFactor * 0.6 + (pcm.durationMs.toDouble() / took) * 0.4
                    mutable.update { it.copy(tooSlow = ListenTiming.isTooSlow(realtimeFactor)) }
                }
                val shapedSamples =
                    withContext(shapingDispatcher) {
                        ShapingDsp.shape(pcm.samples, pcm.sampleRate, shaping.copy(speed = speed), applySpeed = !engine.supportsNativeSpeed)
                    }
                Prepared(i, pcm = Pcm(shapedSamples, pcm.sampleRate))
            }

            is DirectEngine -> {
                Prepared(i, direct = DirectSpeech(engine, voice, said, speed))
            }

            else -> {
                error("Unknown engine kind")
            }
        }
    }

    private companion object {
        // Until a sentence has been timed, work two sentences ahead.
        const val DEFAULT_REALTIME = 2.0
    }
}
