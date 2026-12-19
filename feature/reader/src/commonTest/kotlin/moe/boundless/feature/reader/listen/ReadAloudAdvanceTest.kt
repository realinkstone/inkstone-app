@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.reader.listen

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.TtsSettings
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.core.preferences.reader.PronunciationDictionary
import moe.boundless.core.preferences.reader.TtsSettingsStore
import moe.boundless.data.testing.testManga
import moe.boundless.data.tts.DirectEngine
import moe.boundless.data.tts.ListenEngines
import moe.boundless.data.tts.Pcm
import moe.boundless.data.tts.PcmPlayer
import moe.boundless.data.tts.TtsEngine
import moe.boundless.data.tts.VoiceInfo
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.chapters.SessionRig
import moe.boundless.feature.reader.session.chapters.novelText
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadAloudAdvanceTest {
    private class SpyEngine : DirectEngine {
        override val engineId = "system"
        override val tier = TtsTier.Basic
        override val capabilities = EngineCapabilities()
        val spoken = ArrayList<String>()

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

    private class Engines(
        val engine: SpyEngine,
    ) : ListenEngines {
        override fun engineFor(voice: VoiceId?): TtsEngine = engine

        override val player =
            object : PcmPlayer {
                override suspend fun play(
                    pcm: Pcm,
                    volume: Float,
                ) = Unit
            }
    }

    private class Store(
        initial: TtsSettings,
    ) : TtsSettingsStore {
        private val state = MutableStateFlow(initial)
        override val settings = state

        override suspend fun update(change: (TtsSettings) -> TtsSettings) {
            state.value = change(state.value)
        }
    }

    private class Dictionary : PronunciationDictionary {
        private val state = MutableStateFlow<List<PronunciationEntry>>(emptyList())
        override val entries = state

        override suspend fun update(change: (List<PronunciationEntry>) -> List<PronunciationEntry>) {
            state.value = change(state.value)
        }
    }

    private fun novelTest(
        gate: CompletableDeferred<Unit>? = null,
        block: suspend SessionRig.(SpyEngine) -> Unit,
    ) = runSessionTest(
        details = testManga(MANGA, medium = SourceMedium.Novel),
        configure = {
            pagesHandler = { _, chapter, bypass ->
                if (bypass) gate?.await()
                Outcome.Success(novelText("Text of $chapter."))
            }
        },
    ) {
        val engine = SpyEngine()
        val scope = CoroutineScope(SupervisorJob() + fixture.dispatcher)
        fixture.readAloud =
            ReadAloudService(
                store = Store(TtsSettings(narrationVoice = VoiceId("system", "v"))),
                dictionary = Dictionary(),
                engines = Engines(engine),
                scope = scope,
            )
        try {
            start()
            block(engine)
        } finally {
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        }
    }

    @Test
    fun `a finished chapter steps on and the voice reads the next one from its top`() =
        novelTest { engine ->
            send(ReaderEvent.ToggleReadAloud)
            settle()
            advance(1_000)

            assertEquals(listOf("Text of c2.", "Text of c3."), engine.spoken.take(2))
        }

    @Test
    fun `a step refused while a load runs is asked again when the load ends`() {
        val gate = CompletableDeferred<Unit>()
        novelTest(gate) { engine ->
            send(ReaderEvent.ToggleReadAloud)
            settle()
            onLane { host.steps.reload() }
            advance(500)
            assertEquals(listOf("Text of c2."), engine.spoken)

            gate.complete(Unit)
            settle()
            advance(1_000)

            assertTrue("Text of c3." in engine.spoken, engine.spoken.toString())
        }
    }
}
