package moe.boundless.ui.app.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.ui.mint.LocalMintDesktop
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppearanceScreenTest {
    private val loaded = AppearanceUiState(isLoaded = true)

    @Test
    fun `the page draws its sections in order`() =
        runComposeUiTest {
            mint { AppearanceScreen(loaded, {}, {}, animate = false) }
            onNodeWithTag(AppearanceTags.SCREEN).assertIsDisplayed()
            word("Accent").assertExists()
            word("Tab bar").assertExists()
            word("Text size").assertExists()
            word("Motion").performScrollTo().assertExists()
            word("Browse").performScrollTo().assertExists()
        }

    @Test
    fun `picking an accent sends its id`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(AppearanceTags.accent("ember")).performScrollTo().performClick()
            assertSent(listOf<AppearanceEvent>(AppearanceEvent.SetAccent("ember")), sent.all)
        }

    @Test
    fun `the silver swatch sends the stored monochrome id`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(AppearanceTags.accent("mono")).performScrollTo().performClick()
            assertSent(listOf<AppearanceEvent>(AppearanceEvent.SetAccent("monochrome")), sent.all)
        }

    @Test
    fun `the accent in force is named under the row`() =
        runComposeUiTest {
            mint { AppearanceScreen(loaded, {}, {}, animate = false) }
            // The default accent is Inkstone's seal red.
            word("Seal").assertExists()
            onNodeWithTag(AppearanceTags.accent("boundless")).assertIsSelected()
        }

    @Test
    fun `a text size between two steps marks the nearest`() =
        runComposeUiTest {
            val state = loaded.copy(settings = AppearanceSettings(uiTextScale = 1.2))
            mint { AppearanceScreen(state, {}, {}, animate = false) }
            word("Large").performScrollTo().assertIsSelected()
        }

    @Test
    fun `each text size sends its scale`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded, sent.send, {}, animate = false) }
            for (name in listOf("Small", "Default", "Large", "Larger")) tap(name)
            assertSent(listOf(0.9, 1.0, 1.15, 1.3).map { AppearanceEvent.SetTextScale(it) }, sent.all)
        }

    @Test
    fun `each motion switch sends the opposite of its value`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded, sent.send, {}, animate = false) }
            tap("Launch animation")
            tap("Reduce effects")
            assertSent(listOf(AppearanceEvent.SetLaunchFlip(false), AppearanceEvent.SetReduceEffects(true)), sent.all)
        }

    @Test
    fun `a switch reads the value of the state`() =
        runComposeUiTest {
            val state = loaded.copy(settings = AppearanceSettings(reduceVisualEffects = true, launchFlip = false))
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(state, sent.send, {}, animate = false) }
            tap("Reduce effects")
            tap("Launch animation")
            assertSent(listOf(AppearanceEvent.SetReduceEffects(false), AppearanceEvent.SetLaunchFlip(true)), sent.all)
        }

    @Test
    fun `the desktop page has no text size and no launch animation`() =
        runComposeUiTest {
            mint {
                CompositionLocalProvider(LocalMintDesktop provides true) { AppearanceScreen(loaded, {}, {}, animate = false) }
            }
            word("Text size").assertDoesNotExist()
            word("Launch animation").assertDoesNotExist()
            word("Reduce effects").assertExists()
        }

    @Test
    fun `browse start options send their choice`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded, sent.send, {}, animate = false) }
            tap("Automatic")
            tap("All Sources")
            tap("Sources")
            assertSent(BrowseStart.entries.map { AppearanceEvent.SetBrowseStart(it) }, sent.all)
        }

    @Test
    fun `the all sources page switch sends its flip`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded, sent.send, {}, animate = false) }
            tap("All Sources page")
            assertSent(listOf<AppearanceEvent>(AppearanceEvent.SetShowAllSources(false)), sent.all)
        }

    @Test
    fun `the tab bar tiles send their style and the glass tile the stock one`() =
        runComposeUiTest {
            val sent = Sent<AppearanceEvent>()
            mint { AppearanceScreen(loaded.copy(navBarStyle = NavBarStyle.Ledger), sent.send, {}, animate = false) }
            onNodeWithContentDescription("Glass").performScrollTo().performClick()
            onNodeWithContentDescription("Capsule").performScrollTo().performClick()
            assertSent(
                listOf(AppearanceEvent.SetNavBarStyle(NavBarStyle.Glass), AppearanceEvent.SetNavBarStyle(NavBarStyle.Capsule)),
                sent.all,
            )
        }

    @Test
    fun `a platform without a swappable bar hides the tab bar section`() =
        runComposeUiTest {
            mint { AppearanceScreen(loaded, {}, {}, offersNavBar = false, animate = false) }
            word("Tab bar").assertDoesNotExist()
            word("Text size").assertExists()
        }

    @Test
    fun `links appear under More and fire`() =
        runComposeUiTest {
            var opened = 0
            val link = MintSettingsLink("App icon", "Pick the home screen icon", "link_icon") { opened++ }
            mint { AppearanceScreen(loaded, {}, {}, links = listOf(link), animate = false) }
            word("More").performScrollTo().assertExists()
            onNodeWithTag("link_icon").performScrollTo().performClick()
            assertEquals(1, opened)
        }

    @Test
    fun `no links leaves no More section`() =
        runComposeUiTest {
            mint { AppearanceScreen(loaded, {}, {}, animate = false) }
            word("More").assertDoesNotExist()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { AppearanceScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
