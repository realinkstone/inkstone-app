package moe.boundless.ui.app.settings.background

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.feature.library.background.BackgroundEvent
import moe.boundless.feature.library.background.BackgroundUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class BackgroundScreenTest {
    private val blurred = BackgroundUiState(isLoaded = true, style = BackgroundStyle.Blurred, source = ArtworkSource.LastRead)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { BackgroundScreen(BackgroundUiState(), {}, {}, animate = false) }
            onNodeWithTag(BackgroundTags.SCREEN).assertIsDisplayed()
            word("App background").assertDoesNotExist()
            onNodeWithTag(BackgroundTags.RESTORE).assertDoesNotExist()
        }

    @Test
    fun `each style sends its choice`() =
        runComposeUiTest {
            val sent = Sent<BackgroundEvent>()
            mint { BackgroundScreen(blurred, sent.send, {}, animate = false) }
            tap("Standard")
            tap("Blurred artwork")
            tap("Artwork gallery")
            assertSent(BackgroundStyle.entries.map { BackgroundEvent.SetStyle(it) }, sent.all)
        }

    @Test
    fun `the style in force is marked`() =
        runComposeUiTest {
            mint { BackgroundScreen(blurred, {}, {}, animate = false) }
            word("Blurred artwork").assertIsSelected()
        }

    @Test
    fun `standard shows its note and no artwork controls`() =
        runComposeUiTest {
            mint { BackgroundScreen(blurred.copy(style = BackgroundStyle.Standard), {}, {}, animate = false) }
            word("The plain page, with nothing behind the glass.").assertExists()
            word("Artwork source").assertDoesNotExist()
            word("Image opacity").assertDoesNotExist()
            onNodeWithTag(BackgroundTags.RESTORE).assertExists()
        }

    @Test
    fun `an artwork style shows the source and the three sliders`() =
        runComposeUiTest {
            mint { BackgroundScreen(blurred.copy(opacity = 40, overlay = 55, blur = 20), {}, {}, animate = false) }
            word("Artwork source").assertExists()
            word("Image opacity").performScrollTo().assertExists()
            word("40%").assertExists()
            word("Overlay strength").assertExists()
            word("55%").assertExists()
            word("Image blur").assertExists()
            word("20").assertExists()
        }

    @Test
    fun `each artwork source sends its choice`() =
        runComposeUiTest {
            val sent = Sent<BackgroundEvent>()
            mint { BackgroundScreen(blurred, sent.send, {}, animate = false) }
            tap("Last read")
            tap("Latest added")
            tap("Latest updated")
            assertSent(ArtworkSource.entries.map { BackgroundEvent.SetSource(it) }, sent.all)
        }

    @Test
    fun `no artwork says so`() =
        runComposeUiTest {
            mint { BackgroundScreen(blurred, {}, {}, animate = false) }
            word("Save or read a title and its cover shows here.").assertExists()
        }

    @Test
    fun `restore defaults sends restore`() =
        runComposeUiTest {
            val sent = Sent<BackgroundEvent>()
            mint { BackgroundScreen(blurred, sent.send, {}, animate = false) }
            onNodeWithTag(BackgroundTags.RESTORE).performScrollTo().performClick()
            assertSent(listOf<BackgroundEvent>(BackgroundEvent.RestoreDefaults), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { BackgroundScreen(blurred, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
