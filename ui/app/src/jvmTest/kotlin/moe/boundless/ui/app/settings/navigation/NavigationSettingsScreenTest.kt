package moe.boundless.ui.app.settings.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.feature.shell.NavigationSettingsEvent
import moe.boundless.feature.shell.NavigationSettingsUiState
import moe.boundless.feature.shell.PairRow
import moe.boundless.feature.shell.TabReplacement
import moe.boundless.feature.shell.TabRow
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
class NavigationSettingsScreenTest {
    private val rows =
        listOf(
            TabRow(AppTab.Library, hidden = false, locked = true),
            TabRow(AppTab.Browse, hidden = false, locked = false),
            TabRow(AppTab.Search, hidden = true, locked = false),
            TabRow(AppTab.More, hidden = false, locked = true),
        )
    private val loaded = NavigationSettingsUiState(isLoaded = true, rows = rows)

    private fun platform(
        hideBar: Boolean = false,
        continueButton: Boolean = false,
        compactBar: Boolean = false,
        sidebarChoice: Boolean = false,
        compact: Boolean = false,
        looks: List<NavigationChoice> = emptyList(),
        look: String = "",
    ) = NavigationPlatform(hideBar, continueButton, compactBar, sidebarChoice, compact, looks, look)

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        state: NavigationSettingsUiState = loaded,
        events: Sent<NavigationSettingsEvent> = Sent(),
        platform: NavigationPlatform = platform(),
        onBack: (() -> Unit)? = {},
        onCompact: (Boolean) -> Unit = {},
        onLook: (String) -> Unit = {},
    ) = mint { NavigationSettingsScreen(state, events.send, onBack, platform, onCompact, onLook, animate = false) }

    private fun androidx.compose.ui.test.ComposeUiTest.inRow(
        tab: AppTab,
        description: String,
    ): SemanticsNodeInteraction = onNode(hasContentDescription(description) and hasAnyAncestor(hasTestTag(NavigationSettingsTags.tab(tab))))

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(NavigationSettingsUiState())
            onNodeWithTag(NavigationSettingsTags.SCREEN).assertIsDisplayed()
            word("Tabs").assertDoesNotExist()
            onNodeWithTag(NavigationSettingsTags.tab(AppTab.Library)).assertDoesNotExist()
        }

    @Test
    fun `the tabs are listed in the order of the state`() =
        runComposeUiTest {
            show()
            val tops =
                rows.map { onNodeWithTag(NavigationSettingsTags.tab(it.tab)).fetchSemanticsNode().boundsInRoot.top }
            assertEquals(tops.sorted(), tops)
        }

    @Test
    fun `locked tabs say always shown and have no switch`() =
        runComposeUiTest {
            show()
            onAllNodesWithText("Always shown").assertCountEquals(2)
            onNode(isToggleable() and hasAnyAncestor(hasTestTag(NavigationSettingsTags.tab(AppTab.Library)))).assertDoesNotExist()
            onNode(isToggleable() and hasAnyAncestor(hasTestTag(NavigationSettingsTags.tab(AppTab.Browse)))).assertExists()
        }

    @Test
    fun `the first tab cannot move up and the last cannot move down`() =
        runComposeUiTest {
            show()
            inRow(AppTab.Library, "Move up").assertIsNotEnabled()
            inRow(AppTab.Library, "Move down").assertIsEnabled()
            inRow(AppTab.More, "Move down").assertIsNotEnabled()
            inRow(AppTab.More, "Move up").assertIsEnabled()
        }

    @Test
    fun `the arrows send their tab`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(events = sent)
            inRow(AppTab.Browse, "Move up").performClick()
            inRow(AppTab.Browse, "Move down").performClick()
            assertSent(
                listOf(NavigationSettingsEvent.MoveTabUp(AppTab.Browse), NavigationSettingsEvent.MoveTabDown(AppTab.Browse)),
                sent.all,
            )
        }

    @Test
    fun `a tab switch sends the hide flip for a shown and a hidden tab`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(events = sent)
            onNode(isToggleable() and hasAnyAncestor(hasTestTag(NavigationSettingsTags.tab(AppTab.Browse)))).performClick()
            onNode(isToggleable() and hasAnyAncestor(hasTestTag(NavigationSettingsTags.tab(AppTab.Search)))).performClick()
            assertSent(
                listOf(
                    NavigationSettingsEvent.SetTabHidden(AppTab.Browse, true),
                    NavigationSettingsEvent.SetTabHidden(AppTab.Search, false),
                ),
                sent.all,
            )
        }

    @Test
    fun `a tab the full bar left out says so`() =
        runComposeUiTest {
            show(loaded.copy(rows = listOf(TabRow(AppTab.Library, false, true), TabRow(AppTab.Stats, false, false, leftOut = true))))
            word("Not shown because the bar is full").assertExists()
        }

    @Test
    fun `a bar with pairs says the extra tabs are double tap partners`() =
        runComposeUiTest {
            show(
                loaded.copy(
                    barSize = 5,
                    rows = listOf(TabRow(AppTab.Library, false, true), TabRow(AppTab.Stats, false, false, leftOut = true)),
                ),
            )
            word("A double tap partner").assertExists()
        }

    @Test
    fun `the footer names the capacity or the bar size`() =
        runComposeUiTest {
            show(loaded.copy(barSize = 5))
            onNodeWithText("draws 5 tabs", substring = true).assertExists()
        }

    @Test
    fun `the footer names the capacity`() =
        runComposeUiTest {
            show(loaded.copy(capacity = 4))
            onNodeWithText("holds 4 tabs", substring = true).assertExists()
        }

    @Test
    fun `restore shows only for a custom bar`() =
        runComposeUiTest {
            show()
            onNodeWithTag(NavigationSettingsTags.RESTORE).assertDoesNotExist()
        }

    @Test
    fun `restore default tabs sends its event`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(loaded.copy(isCustom = true), sent)
            onNodeWithTag(NavigationSettingsTags.RESTORE).performScrollTo().performClick()
            assertSent(listOf<NavigationSettingsEvent>(NavigationSettingsEvent.RestoreDefaultTabs), sent.all)
        }

    @Test
    fun `a platform with no offers shows no bar section`() =
        runComposeUiTest {
            show()
            onNodeWithTag(NavigationSettingsTags.HIDE_BAR).assertDoesNotExist()
            onNodeWithTag(NavigationSettingsTags.CONTINUE).assertDoesNotExist()
            word("Sidebar").assertDoesNotExist()
        }

    @Test
    fun `hide bar on scroll sends its flip`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(events = sent, platform = platform(hideBar = true))
            onNodeWithTag(NavigationSettingsTags.HIDE_BAR).performScrollTo().performClick()
            assertSent(listOf<NavigationSettingsEvent>(NavigationSettingsEvent.SetHideBarOnScroll(true)), sent.all)
        }

    @Test
    fun `the continue button switch sends its flip`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(loaded.copy(continueButton = true), sent, platform(continueButton = true))
            onNodeWithTag(NavigationSettingsTags.CONTINUE).performScrollTo().performClick()
            assertSent(listOf<NavigationSettingsEvent>(NavigationSettingsEvent.SetContinueButton(false)), sent.all)
        }

    @Test
    fun `the compact bar switch reports to the platform and hides the hide row`() =
        runComposeUiTest {
            val compact = mutableListOf<Boolean>()
            show(platform = platform(hideBar = true, compactBar = true), onCompact = { compact += it })
            onNodeWithTag(NavigationSettingsTags.HIDE_BAR).assertExists()
            flip("Compact tab bar")
            assertEquals(listOf(true), compact)
            onNodeWithTag(NavigationSettingsTags.HIDE_BAR).assertDoesNotExist()
        }

    @Test
    fun `each sidebar choice sends its preference`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(events = sent, platform = platform(sidebarChoice = true))
            tap("Automatic")
            tap("Always")
            tap("Never")
            assertSent(SidebarPreference.entries.map { NavigationSettingsEvent.SetSidebarPreference(it) }, sent.all)
        }

    @Test
    fun `a sidebar look is marked and reports its id`() =
        runComposeUiTest {
            val looks = mutableListOf<String>()
            val offered = listOf(NavigationChoice("glass", "Glass rail", "Floats"), NavigationChoice("flat", "Flat rail", null))
            show(platform = platform(looks = offered, look = "glass"), onLook = { looks += it })
            word("Sidebar style").performScrollTo().assertExists()
            word("Floats").assertExists()
            tap("Flat rail")
            assertSent(listOf("flat"), looks)
        }

    @Test
    fun `a waiting replacement asks which tab to give up`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            val waiting = TabReplacement(AppTab.Stats, listOf(AppTab.Browse, AppTab.Search))
            show(loaded.copy(replacement = waiting), sent)
            word("Replace a tab with Stats").assertExists()
            onNodeWithTag("navigation_replace_${AppTab.Search.storedName}").performClick()
            assertSent(listOf<NavigationSettingsEvent>(NavigationSettingsEvent.ReplaceTab(AppTab.Stats, AppTab.Search)), sent.all)
        }

    @Test
    fun `cancelling a replacement sends cancel`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(loaded.copy(replacement = TabReplacement(AppTab.Stats, listOf(AppTab.Browse))), sent)
            word("Cancel").performClick()
            assertTrue(NavigationSettingsEvent.CancelReplacement in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            show(onBack = { backs++ })
            tapBack()
            assertEquals(1, backs)
        }

    private val everyChoice = listOf(AppTab.Updates, AppTab.Stats)
    private val paired =
        loaded.copy(
            barSize = 5,
            pairRows =
                listOf(
                    PairRow(AppTab.Library, AppTab.Updates, everyChoice),
                    PairRow(AppTab.Browse, null, everyChoice),
                ),
        )

    @Test
    fun `a bar with no pairs shows no double tap section`() =
        runComposeUiTest {
            show(loaded.copy(barSize = 5))
            word("Double tap").assertDoesNotExist()
        }

    @Test
    fun `each bar tab is listed with its partner or none`() =
        runComposeUiTest {
            show(paired)
            onNodeWithTag(NavigationSettingsTags.pair(AppTab.Library)).performScrollTo().assertIsDisplayed()
            onNodeWithText("Double tap opens Updates").assertExists()
            onNodeWithText("No double tap").assertExists()
        }

    @Test
    fun `choosing a partner sends it and closes the choice`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(paired, sent)
            onNodeWithTag(NavigationSettingsTags.pair(AppTab.Library)).performScrollTo().performClick()
            onNodeWithTag(NavigationSettingsTags.pairChoice(AppTab.Stats)).performClick()
            assertSent(listOf<NavigationSettingsEvent>(NavigationSettingsEvent.SetPair(AppTab.Library, AppTab.Stats)), sent.all)
            onNodeWithTag(NavigationSettingsTags.pairChoice(AppTab.Stats)).assertDoesNotExist()
        }

    @Test
    fun `choosing none sends no partner`() =
        runComposeUiTest {
            val sent = Sent<NavigationSettingsEvent>()
            show(paired, sent)
            onNodeWithTag(NavigationSettingsTags.pair(AppTab.Library)).performScrollTo().performClick()
            onNodeWithTag(NavigationSettingsTags.pairChoice(null)).performClick()
            assertSent(listOf<NavigationSettingsEvent>(NavigationSettingsEvent.SetPair(AppTab.Library, null)), sent.all)
        }

    @Test
    fun `the choice offers the left out tabs and none`() =
        runComposeUiTest {
            show(paired)
            onNodeWithTag(NavigationSettingsTags.pair(AppTab.Browse)).performScrollTo().performClick()
            onNodeWithTag(NavigationSettingsTags.pairChoice(AppTab.Updates)).assertExists()
            onNodeWithTag(NavigationSettingsTags.pairChoice(AppTab.Stats)).assertExists()
            onNodeWithTag(NavigationSettingsTags.pairChoice(null)).assertExists()
            onNodeWithTag(NavigationSettingsTags.pairChoice(AppTab.Community)).assertDoesNotExist()
        }
}
