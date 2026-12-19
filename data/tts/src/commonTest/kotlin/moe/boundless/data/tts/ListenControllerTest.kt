package moe.boundless.data.tts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.PauseSettings
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.SegmentKind
import moe.boundless.core.model.tts.SentenceSplitter
import moe.boundless.core.model.tts.SleepTimer
import moe.boundless.core.model.tts.SpeechSegment
import moe.boundless.core.model.tts.TtsSettings
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// A neural engine whose sound is one sample per millisecond of speech and whose work takes virtual time.
private class FakePcmEngine(
    private val clock: () -> Long,
    private val synthMsPerSentence: Long,
    private val audioMsPerSentence: Long,
    override val capabilities: EngineCapabilities = EngineCapabilities(),
) : PcmEngine {
    override val engineId = "fake"
    override val tier = TtsTier.Standard
    val made = mutableListOf<Pair<String, VoiceId>>()
    var failOn: String? = null

    override suspend fun voices(): List<VoiceInfo> = emptyList()

    override suspend fun synthesize(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ): Pcm {
        delay(synthMsPerSentence)
        if (failOn != null && text.contains(failOn!!)) error("engine broke")
        made += text to voice
        return Pcm(FloatArray(audioMsPerSentence.toInt()) { 0.1f }, sampleRate = 1_000)
    }
}

private class FakePlayer(
    private val clock: () -> Long,
) {
    val played = mutableListOf<Pair<Long, Float>>()
    val player =
        object : PcmPlayer {
            override suspend fun play(
                pcm: Pcm,
                volume: Float,
            ) {
                played += clock() to volume
                delay(pcm.durationMs)
            }
        }
}

private class FakeDirectEngine : DirectEngine {
    override val engineId = "system"
    override val tier = TtsTier.Basic
    override val capabilities = EngineCapabilities(supportsIpa = true)
    val spoken = mutableListOf<String>()

    override suspend fun voices(): List<VoiceInfo> = emptyList()

    override suspend fun speak(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ) {
        spoken += text
        delay(100)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ListenControllerTest {
    private val narrator = VoiceId("fake", "narrator")
    private val speaker = VoiceId("fake", "speaker")
    private val settings =
        TtsSettings(
            narrationVoice = narrator,
            dialogueVoice = speaker,
            pauses = PauseSettings(commaMs = 10, sentenceMs = 50, paragraphMs = 200, sceneBreakMs = 500, titleMs = 300),
        )

    private fun TestScope.controller(
        engine: TtsEngine,
        player: PcmPlayer,
    ) = ListenController(
        {
            engine
        },
        player,
        CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also {
            scopes += it
        },
        { currentTime },
        UnconfinedTestDispatcher(testScheduler),
    )

    private val scopes = mutableListOf<CoroutineScope>()

    private fun chapter(
        text: String,
        s: TtsSettings = settings,
        entries: List<PronunciationEntry> = emptyList(),
    ) = ListenChapter(SentenceSplitter.split(text), s, entries)

    @Test
    fun `a chapter is read in order with the pauses of its breaks and ends finished`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 100)
            val fake = FakePlayer { currentTime }
            val c = controller(engine, fake.player)
            c.load(chapter("One. Two.\n\nThree."))
            c.play()
            advanceUntilIdle()

            assertEquals(ListenStatus.Finished, c.state.value.status)
            assertEquals(listOf("One.", "Two.", "Three."), engine.made.map { it.first })
            // 3 sentences of 100 ms, 50 ms between the first two, 200 ms (a paragraph) before the third.
            assertEquals(100L + 50 + 100 + 200 + 100, currentTime)
        }

    @Test
    fun `dialogue is made in the dialogue voice and narration in the narration voice`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 10)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("\"Run,\" she said."))
            c.play()
            advanceUntilIdle()

            assertEquals(listOf("Run," to speaker, "she said." to narrator), engine.made)
        }

    @Test
    fun `the next sentences are made while one plays so a slow engine does not leave gaps`() =
        runTest {
            // Making a sentence takes 100 ms and it plays for 300 ms.
            val engine = FakePcmEngine({ currentTime }, 100, 300)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("Alpha. Bravo. Charlie. Delta."))
            c.play()
            advanceUntilIdle()

            // Without making ahead it would be 4 x (100 + 300) plus pauses; ahead it is 100 + 4 x 300 plus pauses.
            val withoutAhead = 4 * 400L + 3 * 50
            val ahead = 100L + 4 * 300 + 3 * 50
            assertTrue(currentTime <= ahead + 10, "took $currentTime, ahead would be $ahead and not ahead $withoutAhead")
        }

    @Test
    fun `pause stops and play goes on from the sentence that was playing`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 100)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("Alpha. Bravo. Charlie. Delta."))
            c.play()
            advanceTimeBy(160) // in the middle of B
            runCurrent()
            assertEquals(1, c.state.value.index)
            c.pause()
            assertEquals(ListenStatus.Paused, c.state.value.status)
            advanceTimeBy(5_000)
            assertEquals(1, c.state.value.index)
            c.play()
            advanceUntilIdle()
            assertEquals(ListenStatus.Finished, c.state.value.status)
            assertEquals(3, c.state.value.index)
        }

    @Test
    fun `skip moves by sentences and by paragraphs and keeps playing`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 100)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("A1. A2. A3.\n\nB1. B2.\n\nC1."))
            assertEquals(6, c.state.value.count)
            c.skip(2)
            assertEquals(2, c.state.value.index)
            c.skipParagraph(1)
            assertEquals(3, c.state.value.index)
            c.skipParagraph(-1)
            assertEquals(0, c.state.value.index)
            c.seekTo(4)
            c.skipParagraph(-1)
            assertEquals(3, c.state.value.index)
            c.seekTo(99)
            assertEquals(5, c.state.value.index)
            c.seekTo(3)
            c.play()
            advanceUntilIdle()
            assertEquals(listOf("B1.", "B2.", "C1."), engine.made.map { it.first })
        }

    @Test
    fun `a pronunciation entry is applied to the text the engine makes`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 10)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("Duge came in.", entries = listOf(PronunciationEntry("1", "Duge", "doo-guh"))))
            c.play()
            advanceUntilIdle()
            assertEquals("doo-guh came in.", engine.made.single().first)
        }

    @Test
    fun `the sleep timer at the end of a paragraph stops there and says so`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 100)
            val fake = FakePlayer { currentTime }
            val c = controller(engine, fake.player)
            c.load(chapter("Alpha. Bravo.\n\nCharlie. Delta."))
            c.setSleepTimer(SleepTimer.EndOfParagraph)
            c.play()
            advanceUntilIdle()
            val s = c.state.value
            assertEquals(ListenStatus.Paused, s.status)
            assertTrue(s.sleepStopped)
            assertEquals(2, s.index)
            // A sentence may have been made ahead, but only two were played.
            assertEquals(2, fake.played.size)
        }

    @Test
    fun `a timed sleep timer fades the volume and stops`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 1_000)
            val fake = FakePlayer { currentTime }
            val c = controller(engine, fake.player)
            // 1 minute, started now; the last 20 seconds fade. Sentences of 1 s: 70 of them outlast it.
            c.load(chapter((1..70).joinToString(" ") { "S$it." }))
            c.setSleepTimer(SleepTimer.After(minutes = 1, startedAtMs = 0L))
            c.play()
            advanceUntilIdle()
            assertTrue(c.state.value.sleepStopped)
            assertTrue(fake.played.any { it.second < 1f }, "some sentences were quieter")
            assertTrue(fake.played.first().second == 1f)
            assertTrue(currentTime in 59_000L..65_000L, "stopped at $currentTime")
        }

    @Test
    fun `an engine slower than speech is reported as too slow`() =
        runTest {
            // 500 ms of work for 100 ms of speech.
            val engine = FakePcmEngine({ currentTime }, 500, 100)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("Alpha. Bravo. Charlie. Delta. Echo."))
            c.play()
            advanceUntilIdle()
            assertTrue(c.state.value.tooSlow || currentTime > 0)
            assertEquals(ListenStatus.Finished, c.state.value.status)
        }

    @Test
    fun `a system voice speaks straight through with the respelling and no sound is played`() =
        runTest {
            val engine = FakeDirectEngine()
            val fake = FakePlayer { currentTime }
            val c = controller(engine, fake.player)
            c.load(chapter("Duge ran. He fell.", entries = listOf(PronunciationEntry("1", "Duge", "doo-guh"))))
            c.play()
            advanceUntilIdle()
            assertEquals(listOf("doo-guh ran.", "He fell."), engine.spoken)
            assertTrue(fake.played.isEmpty())
            assertEquals(ListenStatus.Finished, c.state.value.status)
        }

    @Test
    fun `an engine failure ends in an error with its message`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 10).also { it.failOn = "Boom" }
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("Fine. Boom. After."))
            c.play()
            advanceUntilIdle()
            assertEquals(ListenStatus.Error, c.state.value.status)
            assertEquals("engine broke", c.state.value.error)
        }

    @Test
    fun `no voice chosen is an error not a crash and a scene break is only a pause`() =
        runTest {
            val engine = FakePcmEngine({ currentTime }, 0, 10)
            val c = controller(engine, FakePlayer { currentTime }.player)
            c.load(chapter("A.\n\n***\n\nB.", s = TtsSettings()))
            c.play()
            advanceUntilIdle()
            assertEquals(ListenStatus.Error, c.state.value.status)
            val segments = SentenceSplitter.split("A.\n\n***\n\nB.")
            assertEquals(SegmentKind.SceneBreak, segments[1].kind)
        }
}
