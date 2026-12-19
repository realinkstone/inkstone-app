package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.feature.security.safety.SafetySourceRow
import moe.boundless.feature.security.safety.SourceSafetyEvent
import moe.boundless.feature.security.safety.SourceSafetyUiState
import moe.boundless.feature.security.safety.SurfaceRow
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SourceSafetyScreenTest {
    private val levels = listOf(SafetyHideLevel.Off, SafetyHideLevel.Restricted, SafetyHideLevel.MatureAndRestricted)
    private val loaded =
        SourceSafetyUiState(
            isLoaded = true,
            surfaces = listOf(SurfaceRow(SafetySurface.DiscordPresence, SafetyHideLevel.Off, levels)),
        )

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { SourceSafetyScreen(SourceSafetyUiState(), {}, {}, animate = false) }
            onNodeWithTag("safety_list").assertIsDisplayed()
            onNodeWithTag("safety_hide_mature").assertDoesNotExist()
            onNodeWithTag("safety_incognito").assertDoesNotExist()
        }

    @Test
    fun `a surface sends the level picked`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            mint { SourceSafetyScreen(loaded, sent.send, {}, animate = false) }
            val surface = hasAnyAncestor(hasTestTag("safety_surface_discordPresence"))
            onNode(hasText("Mature", ignoreCase = true) and surface).performScrollTo().performClick()
            onNode(hasText("Unrestricted", ignoreCase = true) and surface).performScrollTo().performClick()
            assertEquals(
                listOf<SourceSafetyEvent>(
                    SourceSafetyEvent.SetLevel(SafetySurface.DiscordPresence, SafetyHideLevel.MatureAndRestricted),
                    SourceSafetyEvent.SetLevel(SafetySurface.DiscordPresence, SafetyHideLevel.Restricted),
                ),
                sent.all,
            )
        }

    @Test
    fun `an unlocked account words the level as mature and up`() =
        runComposeUiTest {
            mint { SourceSafetyScreen(loaded.copy(unrestrictedUnlocked = true), {}, {}, animate = false) }
            onNodeWithText("Mature and up", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `hide mature sends and the unrestricted row shows only when unlocked and not hiding mature`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            mint { SourceSafetyScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag("safety_hide_restricted").assertDoesNotExist()
            tap("safety_hide_mature")
            assertEquals(listOf<SourceSafetyEvent>(SourceSafetyEvent.SetHideMature(true)), sent.all)
        }

    @Test
    fun `hide unrestricted sends when unlocked`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            mint { SourceSafetyScreen(loaded.copy(unrestrictedUnlocked = true), sent.send, {}, animate = false) }
            tap("safety_hide_restricted")
            assertEquals(listOf<SourceSafetyEvent>(SourceSafetyEvent.SetHideRestricted(true)), sent.all)
        }

    @Test
    fun `hiding mature takes the unrestricted row away`() =
        runComposeUiTest {
            mint { SourceSafetyScreen(loaded.copy(unrestrictedUnlocked = true, hideMature = true), {}, {}, animate = false) }
            onNodeWithTag("safety_hide_restricted").assertDoesNotExist()
        }

    @Test
    fun `the sources row counts and opens the sheet`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            mint { SourceSafetyScreen(loaded.copy(hiddenSourceCount = 2), sent.send, {}, animate = false) }
            onNodeWithText("2 sources chosen", ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap("safety_hide_sources")
            assertEquals(listOf<SourceSafetyEvent>(SourceSafetyEvent.OpenSources), sent.all)
        }

    @Test
    fun `no chosen source reads none chosen`() =
        runComposeUiTest {
            mint { SourceSafetyScreen(loaded, {}, {}, animate = false) }
            onNodeWithText("None chosen", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `the sources sheet lists each source and toggles it`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            val state =
                loaded.copy(
                    sourcesShown = true,
                    sources = listOf(SafetySourceRow("a", "Alpha", false, "Mature"), SafetySourceRow("b", "Beta", true, null)),
                )
            mint { SourceSafetyScreen(state, sent.send, {}, animate = false) }
            onNodeWithText("Alpha", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("safety_source_a").performClick()
            onNodeWithTag("safety_source_b").performClick()
            onNodeWithText("Done", ignoreCase = true).performClick()
            assertEquals(
                listOf(
                    SourceSafetyEvent.SetSourceHidden("a", true),
                    SourceSafetyEvent.SetSourceHidden("b", false),
                    SourceSafetyEvent.CloseSources,
                ),
                sent.all,
            )
        }

    @Test
    fun `an empty sources sheet says so`() =
        runComposeUiTest {
            mint { SourceSafetyScreen(loaded.copy(sourcesShown = true), {}, {}, animate = false) }
            onNodeWithText("No sources are installed.", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `incognito switches send their values`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            mint { SourceSafetyScreen(loaded, sent.send, {}, animate = false) }
            tap("safety_incognito")
            tap("safety_keep_at_launch")
            tap("safety_pause_trackers")
            assertEquals(
                listOf(
                    SourceSafetyEvent.SetIncognito(true),
                    SourceSafetyEvent.SetKeepIncognitoAtLaunch(true),
                    SourceSafetyEvent.SetPauseTrackers(true),
                ),
                sent.all,
            )
        }

    @Test
    fun `the incognito rule sends the pick`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            mint { SourceSafetyScreen(loaded, sent.send, {}, animate = false) }
            val rule = hasAnyAncestor(hasTestTag("safety_rule"))
            onNode(hasText("Ask", ignoreCase = true) and rule).performScrollTo().performClick()
            onNode(hasText("Always", ignoreCase = true) and rule).performScrollTo().performClick()
            assertEquals(
                listOf<SourceSafetyEvent>(SourceSafetyEvent.SetRule(IncognitoRule.Ask), SourceSafetyEvent.SetRule(IncognitoRule.Always)),
                sent.all,
            )
        }

    @Test
    fun `one level leaves out the applies to choice`() =
        runComposeUiTest {
            mint { SourceSafetyScreen(loaded, {}, {}, animate = false) }
            onNodeWithText("Applies to", ignoreCase = true).assertDoesNotExist()
        }

    @Test
    fun `both levels offer the applies to choice`() =
        runComposeUiTest {
            val sent = Sent<SourceSafetyEvent>()
            val state =
                loaded.copy(
                    unrestrictedUnlocked = true,
                    incognitoMinOptions = listOf(TitleSafety.Mature, TitleSafety.Restricted),
                    incognitoMinLevel = TitleSafety.Mature,
                )
            mint { SourceSafetyScreen(state, sent.send, {}, animate = false) }
            onNodeWithText("Applies to", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNode(
                hasText("Unrestricted", ignoreCase = true) and !hasAnyAncestor(hasTestTag("safety_surface_discordPresence")),
            ).performScrollTo().performClick()
            assertEquals(listOf<SourceSafetyEvent>(SourceSafetyEvent.SetMinLevel(TitleSafety.Restricted)), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { SourceSafetyScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
