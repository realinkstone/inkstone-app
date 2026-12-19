package moe.boundless.ui.app.settings.pages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.tts.CharacterVoice
import moe.boundless.core.model.tts.Dynamics
import moe.boundless.core.model.tts.SkipRules
import moe.boundless.core.model.tts.TtsSettings
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.feature.settings.tts.PackRow
import moe.boundless.feature.settings.tts.PauseKind
import moe.boundless.feature.settings.tts.SkipKind
import moe.boundless.feature.settings.tts.TtsEvent
import moe.boundless.feature.settings.tts.TtsUiState
import moe.boundless.feature.settings.tts.VoiceRow
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TtsScreenTest {
    private val amy = VoiceRow("Piper:amy", "Amy", "en", "", builtIn = false, engine = "Piper", selected = false, previewing = false)
    private val pack =
        PackRow(
            "p1",
            "Piper English",
            "Piper voices",
            5_000_000,
            installed = false,
            downloading = false,
            progress = 0.0,
            error = null,
            voiceCount = 3,
            engine = "Piper",
        )
    private val loaded = TtsUiState(isLoaded = true, voices = listOf(amy), voicesLoaded = true, packs = listOf(pack))

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.show(
        state: TtsUiState,
        sent: Sent<TtsEvent>,
        onBack: () -> Unit = {},
    ) = mint { TtsScreen(state, sent.send, onBack, { "L$it" }, animate = false) }

    private fun ComposeUiTest.openTab(name: String) {
        onNodeWithText(name, ignoreCase = true).performClick()
    }

    @Test
    fun `a page still loading shows no tabs`() =
        runComposeUiTest {
            show(TtsUiState(), Sent())
            onNodeWithTag("tts_screen").assertIsDisplayed()
            onNodeWithText("Voices", ignoreCase = true).assertDoesNotExist()
            onNodeWithTag("tts_auto_advance").assertDoesNotExist()
        }

    @Test
    fun `speed moves by a step`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            tap("tts_speed_more")
            tap("tts_speed_less")
            val speeds = sent.all.filterIsInstance<TtsEvent.SetSpeed>().map { it.value }
            assertEquals(2, speeds.size)
            assertTrue(kotlin.math.abs(speeds[0] - 1.05) < 1e-9)
            assertTrue(kotlin.math.abs(speeds[1] - 0.95) < 1e-9)
        }

    @Test
    fun `a pause moves by fifty milliseconds`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            tap("tts_pause_comma_more")
            tap("tts_pause_dash_less")
            assertEquals(listOf<TtsEvent>(TtsEvent.SetPause(PauseKind.Comma, 230), TtsEvent.SetPause(PauseKind.Dash, 210)), sent.all)
        }

    @Test
    fun `a pause at zero cannot go lower`() =
        runComposeUiTest {
            val state =
                loaded.copy(
                    settings =
                        TtsSettings(
                            pauses =
                                moe.boundless.core.model.tts
                                    .PauseSettings(commaMs = 0),
                        ),
                )
            show(state, Sent())
            onNodeWithTag("tts_pause_comma_less").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `skip switches send the opposite and auto advance too`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            tap("tts_skip_authornotes")
            tap("tts_skip_headings")
            tap("tts_auto_advance")
            assertEquals(
                listOf<TtsEvent>(
                    TtsEvent.SetSkip(SkipKind.AuthorNotes, false),
                    TtsEvent.SetSkip(SkipKind.Headings, true),
                    TtsEvent.SetAutoAdvance(false),
                ),
                sent.all,
            )
        }

    @Test
    fun `the sample plays and stops`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            onNodeWithText("Play a sample", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<TtsEvent>(TtsEvent.Sample), sent.all)
        }

    @Test
    fun `a sample under way offers stop`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded.copy(sampling = true), sent)
            onNodeWithText("Stop", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<TtsEvent>(TtsEvent.StopSound), sent.all)
        }

    @Test
    fun `narration and dialogue pick a voice`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            onNodeWithText("Default", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("Amy", ignoreCase = true).performClick()
            onNodeWithText("Same as narration", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("Amy", ignoreCase = true).performClick()
            assertEquals(listOf<TtsEvent>(TtsEvent.SetNarration("Piper:amy"), TtsEvent.SetDialogue("Piper:amy")), sent.all)
        }

    @Test
    fun `leaving the page stops any sound`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            var shown by mutableStateOf(true)
            mint { if (shown) TtsScreen(loaded, sent.send, {}, { it }, animate = false) }
            shown = false
            waitForIdle()
            assertTrue(TtsEvent.StopSound in sent.all)
        }

    @Test
    fun `the voices tab still loading shows no groups`() =
        runComposeUiTest {
            show(loaded.copy(voicesLoaded = false), Sent())
            openTab("Voices")
            onNodeWithTag("tts_group_Piper").assertDoesNotExist()
        }

    @Test
    fun `a voice set not installed downloads on a tap`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            openTab("Voices")
            onNodeWithText("3 voices", substring = true, ignoreCase = true).assertIsDisplayed()
            tap("tts_group_Piper")
            assertEquals(listOf<TtsEvent>(TtsEvent.DownloadPack("p1")), sent.all)
        }

    @Test
    fun `a set being downloaded sends nothing`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded.copy(packs = listOf(pack.copy(downloading = true, progress = 0.5))), sent)
            openTab("Voices")
            onNodeWithText("Downloading 50%", substring = true, ignoreCase = true).assertIsDisplayed()
            tap("tts_group_Piper")
            assertEquals(emptyList(), sent.all)
        }

    private val installed = loaded.copy(packs = listOf(pack.copy(installed = true)))

    @Test
    fun `an installed set opens and a voice is used`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(installed, sent)
            openTab("Voices")
            tap("tts_group_Piper")
            onNodeWithText("Amy", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("L" + "en", ignoreCase = true).assertIsDisplayed()
            tap("tts_voice_Piper:amy")
            assertEquals(listOf<TtsEvent>(TtsEvent.SetNarration("Piper:amy")), sent.all)
        }

    @Test
    fun `a voice is heard and stopped`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(installed, sent)
            openTab("Voices")
            tap("tts_group_Piper")
            onNodeWithText("Hear", ignoreCase = true).performClick()
            assertEquals(listOf<TtsEvent>(TtsEvent.Preview("Piper:amy")), sent.all)
        }

    @Test
    fun `the installed pack can be removed`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(installed, sent)
            openTab("Voices")
            tap("tts_group_Piper")
            onNodeWithText("Remove", ignoreCase = true).performClick()
            assertEquals(listOf<TtsEvent>(TtsEvent.RemovePack("p1")), sent.all)
        }

    @Test
    fun `back inside a voice set closes the set before the page`() =
        runComposeUiTest {
            var backs = 0
            show(installed, Sent(), onBack = { backs++ })
            openTab("Voices")
            tap("tts_group_Piper")
            tapBack()
            assertEquals(0, backs)
            onNodeWithTag("tts_group_Piper").assertIsDisplayed()
            tapBack()
            assertEquals(1, backs)
        }

    @Test
    fun `customisation steppers and dynamics send their events`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            openTab("Customisation")
            tap("tts_room_more")
            tap("tts_pace_more")
            onNodeWithText("Strong", ignoreCase = true).performScrollTo().performClick()
            val depth = sent.all.filterIsInstance<TtsEvent.SetDepth>()
            assertEquals(emptyList(), depth)
            assertEquals(listOf<TtsEvent>(TtsEvent.SetRoom(5), TtsEvent.SetPace(1), TtsEvent.SetDynamics(Dynamics.Strong)), sent.all)
        }

    @Test
    fun `depth moves by half a semitone`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            openTab("Customisation")
            tap("tts_depth_more")
            assertEquals(listOf<TtsEvent>(TtsEvent.SetDepth(0.5)), sent.all)
        }

    @Test
    fun `vocal sounds sends the opposite`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            openTab("Customisation")
            tap("tts_vocal_sounds")
            assertEquals(listOf<TtsEvent>(TtsEvent.SetVocalSounds(false)), sent.all)
        }

    @Test
    fun `a character is added from the field and removed`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            val state = loaded.copy(settings = TtsSettings(characters = listOf(CharacterVoice("Lu", VoiceId("Piper", "amy")))))
            show(state, sent)
            openTab("Customisation")
            onAllNodes(hasSetTextAction())[0].performScrollTo().performTextInput("Tingjie")
            onAllNodesWithText("Add", ignoreCase = true)[0].performScrollTo().performClick()
            onNodeWithText("Remove", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<TtsEvent>(TtsEvent.AddCharacter("Tingjie"), TtsEvent.RemoveCharacter("Lu")), sent.all)
        }

    @Test
    fun `typing a word asks for a suggestion`() =
        runComposeUiTest {
            val sent = Sent<TtsEvent>()
            show(loaded, sent)
            openTab("Customisation")
            onAllNodes(hasSetTextAction())[1].performScrollTo().performTextInput("Duge")
            assertTrue(TtsEvent.Suggest("Duge") in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            show(loaded, Sent(), onBack = { backs++ })
            tapBack()
            assertEquals(1, backs)
        }
}
