package moe.boundless.ui.app.settings.panorama

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.feature.settings.panorama.CoverPanoramaEvent
import moe.boundless.feature.settings.panorama.CoverPanoramaUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.flip
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CoverPanoramaScreenTest {
    private fun on(
        motion: Boolean = true,
        look: PanoramaLook = PanoramaLook.Smooth,
        speed: PanoramaSpeed = PanoramaSpeed.Normal,
    ) = CoverPanoramaUiState(isLoaded = true, settings = CoverPanoramaSettings(enabled = true, look = look, motion = motion, speed = speed))

    private val off = CoverPanoramaUiState(isLoaded = true)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { CoverPanoramaScreen(CoverPanoramaUiState(), {}, {}, animate = false) }
            onNodeWithTag(CoverPanoramaTags.SCREEN).assertIsDisplayed()
            word("Cover background").assertDoesNotExist()
        }

    @Test
    fun `off shows the standard note and a prompt and no options`() =
        runComposeUiTest {
            mint { CoverPanoramaScreen(off, {}, {}, animate = false) }
            word("Standard").assertIsSelected()
            word("Series pages keep their usual cover look.").assertExists()
            word("Turn on Panorama to choose a look and motion.").assertExists()
            word("Look").assertDoesNotExist()
            word("Moving cover").assertDoesNotExist()
        }

    @Test
    fun `the two backgrounds send their choice`() =
        runComposeUiTest {
            val sent = Sent<CoverPanoramaEvent>()
            mint { CoverPanoramaScreen(off, sent.send, {}, animate = false) }
            tap("Panorama")
            tap("Standard")
            assertSent(listOf(CoverPanoramaEvent.SetEnabled(true), CoverPanoramaEvent.SetEnabled(false)), sent.all)
        }

    @Test
    fun `on shows the look with the note of the look in force`() =
        runComposeUiTest {
            mint { CoverPanoramaScreen(on(look = PanoramaLook.Hazy), {}, {}, animate = false) }
            word("Hazy").assertIsSelected()
            word("A heavy blur that reads as a wash of the cover", substring = true).assertExists()
        }

    @Test
    fun `each look sends its choice`() =
        runComposeUiTest {
            val sent = Sent<CoverPanoramaEvent>()
            mint { CoverPanoramaScreen(on(), sent.send, {}, animate = false) }
            for (name in listOf("Crisp", "Smooth", "Hazy")) tap(name)
            assertSent(PanoramaLook.entries.map { CoverPanoramaEvent.SetLook(it) }, sent.all)
        }

    @Test
    fun `reduced motion pauses the switch and hides the speed`() =
        runComposeUiTest {
            val sent = Sent<CoverPanoramaEvent>()
            mint { CoverPanoramaScreen(on(), sent.send, {}, animate = false) }
            word("Paused because reduced motion is on. Your choice is kept.").assertExists()
            flip("Moving cover")
            assertTrue(sent.all.isEmpty())
            word("Speed").assertDoesNotExist()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { CoverPanoramaScreen(off, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
