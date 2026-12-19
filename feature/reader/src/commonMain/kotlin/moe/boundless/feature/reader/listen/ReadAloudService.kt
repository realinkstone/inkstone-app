package moe.boundless.feature.reader.listen

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.model.tts.PronunciationEngine
import moe.boundless.core.model.tts.SegmentKind
import moe.boundless.core.model.tts.SentenceSplitter
import moe.boundless.core.model.tts.SpeechSegment
import moe.boundless.core.model.tts.SpeechTextPrep
import moe.boundless.core.preferences.reader.PronunciationDictionary
import moe.boundless.core.preferences.reader.TtsSettingsStore
import moe.boundless.data.tts.ListenChapter
import moe.boundless.data.tts.ListenController
import moe.boundless.data.tts.ListenEngines
import moe.boundless.data.tts.ListenState
import kotlin.time.Clock

/**
 * Reads the open novel chapter aloud with the voice, shaping, pauses and skip rules the reader chose. One controller lives as long as the
 * app, so the sound goes on while the reader is open and stops when it is closed.
 */
internal class ReadAloudService(
    private val store: TtsSettingsStore,
    private val dictionary: PronunciationDictionary,
    private val engines: ListenEngines,
    private val playground: moe.boundless.data.tts.VoicePlayground = moe.boundless.data.tts.NoVoicePlayground,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val controller =
        ListenController(
            engineFor = engines::engineFor,
            player = engines.player,
            scope = scope,
            clockMs = { Clock.System.now().toEpochMilliseconds() },
        )

    init {
        // A change made on the settings page while a chapter is playing takes effect from the next sentence.
        scope.launch { store.settings.collect { controller.updateSettings(it) } }
    }

    /** Where a spoken sentence sits in the chapter as drawn. */
    data class Place(
        val paragraph: Int,
        val start: Int,
        val end: Int,
    )

    private var places: List<Place> = emptyList()

    /** The place of sentence [index], or null. */
    fun placeOf(index: Int): Place? = places.getOrNull(index)

    /** The reader's settings, for the pieces that follow them (the auto scroll button). */
    val settings get() = store.settings

    suspend fun update(change: (moe.boundless.core.model.tts.TtsSettings) -> moe.boundless.core.model.tts.TtsSettings) =
        store.update(change)

    val state: StateFlow<ListenState> get() = controller.state

    /** The voices worth offering in a quick menu: installed ones, the reader's language first, at most [limit]. */
    suspend fun voiceChoices(limit: Int = 16): List<moe.boundless.data.tts.VoiceInfo> =
        runCatching { playground.voices() }.getOrDefault(emptyList()).filter { it.installed }.take(limit)

    /** True when this platform has an engine to read with. */
    val available: Boolean get() = engines.engineFor(null) != null

    /** Loads [paragraphs] and starts reading at the paragraph [fraction] of the way through the chapter. */
    suspend fun start(
        paragraphs: List<String>,
        fraction: Double,
        sourceId: String?,
        titleKey: String?,
    ) {
        val settings = store.settings.first()
        val located = ArrayList<Pair<SpeechSegment, Place>>()
        for ((index, original) in paragraphs.withIndex()) {
            val cleaned = SpeechTextPrep.skip(original, settings.skip)
            if (cleaned.isBlank()) continue
            var cursor = 0
            for (segment in SentenceSplitter.split(cleaned, settings.characters.map { it.name })) {
                // The sentence is found in the paragraph as it is drawn; a respelled or trimmed one is marked by its whole paragraph.
                val at = original.indexOf(segment.text.trim(), cursor)
                val place =
                    if (at >= 0 && segment.text.isNotBlank()) {
                        cursor = at + segment.text.trim().length
                        Place(index, at, cursor)
                    } else {
                        Place(index, 0, original.length)
                    }
                located += segment to place
            }
        }
        val kept = if (settings.skip.headings) located.filter { it.first.kind != SegmentKind.Heading } else located
        var segments: List<SpeechSegment> = kept.map { it.first }
        places = kept.map { it.second }
        val own = PronunciationEngine.select(dictionary.entries.first(), sourceId, titleKey)
        // The reader's own words go first, so a word they respelled wins over the built in sounds.
        val entries = if (settings.vocalSounds) own + moe.boundless.core.model.tts.VocalSounds.entries else own
        val from = (segments.size * fraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, maxOf(0, segments.size - 1))
        controller.load(ListenChapter(segments, settings, entries), from)
        controller.play()
    }

    /** Whether the reader asked to go on to the next chapter by itself. */
    suspend fun autoAdvance(): Boolean = store.settings.first().autoAdvance

    fun sleep(timer: moe.boundless.core.model.tts.SleepTimer) = controller.setSleepTimer(timer)

    fun resume() = controller.play()

    fun pause() = controller.pause()

    fun stop() = controller.stop()

    fun skip(delta: Int) = controller.skip(delta)

    fun skipParagraph(delta: Int) = controller.skipParagraph(delta)
}
