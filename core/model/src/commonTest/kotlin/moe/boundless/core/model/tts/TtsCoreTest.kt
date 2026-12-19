package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TtsCoreTest {
    @Test
    fun `a voice key round trips and a bad one is none`() {
        val voice = VoiceId("kokoro", "bm_george")
        assertEquals(voice, VoiceId.parse(voice.key))
        assertNull(VoiceId.parse("nocolon"))
        assertNull(VoiceId.parse(":x"))
        assertNull(VoiceId.parse("x:"))
        assertNull(VoiceId.parse(null))
    }

    @Test
    fun `shaping is held to its ranges and neutral means no dsp`() {
        val wild =
            VoiceShaping(
                depthSemitones = -40.0,
                warmthDb = 99.0,
                presenceDb = -99.0,
                brightnessDb = 50.0,
                roomPercent = 500,
                speed = 9.0,
                paceVariancePercent = -3,
            )
        val c = wild.clamped()
        assertEquals(-6.0, c.depthSemitones)
        assertEquals(9.0, c.warmthDb)
        assertEquals(-4.0, c.presenceDb)
        assertEquals(6.0, c.brightnessDb)
        assertEquals(100, c.roomPercent)
        assertEquals(3.0, c.speed)
        assertEquals(0, c.paceVariancePercent)
        assertTrue(VoiceShaping().isNeutral)
        assertTrue(VoiceShaping(speed = 1.5).isNeutral)
        assertFalse(VoiceShaping(warmthDb = 1.0).isNeutral)
    }

    @Test
    fun `every built in preset has a unique id and the gravitas ones are deeper in order`() {
        val ids = ShapingPresets.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val depths =
            listOf(ShapingPresets.Natural, ShapingPresets.GravitasSubtle, ShapingPresets.GravitasDeep, ShapingPresets.GravitasEpic)
                .map { it.shaping.depthSemitones }
        assertEquals(depths.sortedDescending(), depths)
    }

    @Test
    fun `pauses are held to zero to two seconds`() {
        val p = PauseSettings(commaMs = -5, sentenceMs = 9_999).clamped()
        assertEquals(0, p.commaMs)
        assertEquals(2_000, p.sentenceMs)
    }

    // The splitter

    @Test
    fun `a paragraph splits into sentences and abbreviations do not end one`() {
        val pieces = SentenceSplitter.split("Dr. Smith met J. R. R. Tolkien at 5 p.m. today. It was cold! Was it? Yes...")
        assertEquals(
            listOf("Dr. Smith met J. R. R. Tolkien at 5 p.m. today.", "It was cold!", "Was it?", "Yes..."),
            pieces.map { it.text },
        )
        assertTrue(pieces.last().endsParagraph)
        assertFalse(pieces.first().endsParagraph)
    }

    @Test
    fun `quotes become dialogue and the attribution stays narration without quote marks`() {
        val pieces = SentenceSplitter.split("\"You should not be out here,\" a voice said behind her. \"I know,\" she whispered.")
        assertEquals(
            listOf(
                "You should not be out here," to SegmentKind.Dialogue,
                "a voice said behind her." to SegmentKind.Narration,
                "I know," to SegmentKind.Dialogue,
                "she whispered." to SegmentKind.Narration,
            ),
            pieces.map { it.text to it.kind },
        )
    }

    @Test
    fun `curly and corner quotes are dialogue too`() {
        val pieces = SentenceSplitter.split("He said, “Run.” She said, 「Wait.」")
        assertEquals(
            listOf(SegmentKind.Narration, SegmentKind.Dialogue, SegmentKind.Narration, SegmentKind.Dialogue),
            pieces.map { it.kind },
        )
    }

    @Test
    fun `a first line that names a chapter is a heading and a line of stars is a scene break`() {
        val pieces = SentenceSplitter.split("Chapter 12: The Rain\n\nIt fell.\n\n* * *\n\nThen it stopped.")
        assertEquals(
            listOf(SegmentKind.Heading, SegmentKind.Narration, SegmentKind.SceneBreak, SegmentKind.Narration),
            pieces.map { it.kind },
        )
        assertTrue(pieces.all { it.endsParagraph })
    }

    @Test
    fun `a chapter word later in the text is not a heading`() {
        val pieces = SentenceSplitter.split("It began.\n\nChapter two began later.")
        assertTrue(pieces.none { it.kind == SegmentKind.Heading })
    }

    @Test
    fun `an unclosed quote is still said`() {
        val pieces = SentenceSplitter.split("She said \"I will never")
        assertEquals("I will never", pieces.last().text)
        assertEquals(SegmentKind.Dialogue, pieces.last().kind)
    }

    // The text rules

    @Test
    fun `author and translator notes links and brackets are skipped by their switches`() {
        val text =
            "A/N: thanks for reading!\nThe door opened [creak] and *sigh* she left. " +
                "Read at https://example.com/x now.\nT/N: this is a joke."
        val all = SpeechTextPrep.skip(text, SkipRules(authorNotes = true, links = true, brackets = true))
        assertEquals("The door opened  and  she left. Read at  now.", all)
        val notesOnly = SpeechTextPrep.skip(text, SkipRules(authorNotes = true, links = false, brackets = false))
        assertTrue(notesOnly.contains("https://example.com/x"))
        assertTrue(notesOnly.contains("[creak]"))
        assertFalse(notesOnly.contains("thanks for reading"))
        assertFalse(notesOnly.contains("this is a joke"))
    }

    @Test
    fun `a custom pattern drops its match and a broken one is ignored`() {
        val out =
            SpeechTextPrep.skip(
                "Support us on Patreon. The end.",
                SkipRules(authorNotes = false, links = false, custom = listOf("support us on \\w+\\.", "(")),
            )
        assertEquals("The end.", out.trim())
    }

    // Timing

    @Test
    fun `pauses follow the kind of break`() {
        val p = PauseSettings(commaMs = 100, sentenceMs = 300, paragraphMs = 600, sceneBreakMs = 1_000, titleMs = 800)
        assertEquals(1_000, ListenTiming.pauseAfter(SpeechSegment("", SegmentKind.SceneBreak), p))
        assertEquals(800, ListenTiming.pauseAfter(SpeechSegment("Chapter 1", SegmentKind.Heading), p))
        assertEquals(600, ListenTiming.pauseAfter(SpeechSegment("The end.", SegmentKind.Narration, endsParagraph = true), p))
        assertEquals(100, ListenTiming.pauseAfter(SpeechSegment("I know,", SegmentKind.Dialogue), p))
        assertEquals(300, ListenTiming.pauseAfter(SpeechSegment("It fell.", SegmentKind.Narration), p))
    }

    @Test
    fun `a slower engine is made further ahead and a very slow one is reported`() {
        assertEquals(1, ListenTiming.prefetchDepth(9.0))
        assertEquals(2, ListenTiming.prefetchDepth(2.5))
        assertEquals(3, ListenTiming.prefetchDepth(1.4))
        assertEquals(4, ListenTiming.prefetchDepth(0.6))
        assertTrue(ListenTiming.isTooSlow(0.6))
        assertFalse(ListenTiming.isTooSlow(1.4))
    }

    @Test
    fun `pace variance is none at zero and stays within eight percent`() {
        assertEquals(1.0, ListenTiming.paceFactor(0, 5))
        for (i in 0 until 200) {
            val f = ListenTiming.paceFactor(100, i)
            assertTrue(f in 0.92..1.08, "factor $f at $i")
        }
    }

    @Test
    fun `the sleep timer fades in the last seconds and stops at the end`() {
        val timer = SleepTimer.After(minutes = 1, startedAtMs = 0L)
        assertEquals(SleepState.Continue, SleepTimers.state(timer, 10_000L, false, false))
        val fading = SleepTimers.state(timer, 50_000L, false, false) as SleepState.Fading
        assertTrue(fading.volume in 0.4f..0.6f)
        assertEquals(SleepState.Stop, SleepTimers.state(timer, 60_000L, false, false))
        assertEquals(SleepState.Continue, SleepTimers.state(SleepTimer.EndOfChapter, 0L, false, true))
        assertEquals(SleepState.Stop, SleepTimers.state(SleepTimer.EndOfChapter, 0L, true, false))
        assertEquals(SleepState.Stop, SleepTimers.state(SleepTimer.EndOfParagraph, 0L, false, true))
        assertEquals(SleepState.Continue, SleepTimers.state(SleepTimer.Off, 0L, true, true))
    }
}
