package moe.boundless.desktop.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.ui.mint.MintNavStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import moe.boundless.ui.app.library.LibraryScreen as MintLibraryScreen

@OptIn(ExperimentalTestApi::class)
class SidebarTest {
    @Test
    fun `the build lists only the tabs it draws, in the readers order`() {
        assertEquals(
            listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.More),
            DesktopTabs.visible(AppTab.Stock),
        )
        assertEquals(
            listOf(AppTab.Browse, AppTab.More, AppTab.Library),
            DesktopTabs.visible(listOf(AppTab.Browse, AppTab.More, AppTab.Library)),
        )
        assertEquals(
            listOf(AppTab.Search, AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community, AppTab.Library),
            DesktopTabs.visible(listOf(AppTab.Search, AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community, AppTab.Library)),
        )
    }

    @Test
    fun `every tab has a page of its own`() {
        for (tab in AppTab.entries) assertEquals(tab, DesktopTabs.pageOf(tab))
    }

    @Test
    fun `the tab in front is marked selected and a click on another asks for it`() =
        runComposeUiTest {
            val chosen = mutableListOf<AppTab>()
            setContent { Themed { Sidebar(listOf(AppTab.Library, AppTab.More), AppTab.Library) { chosen.add(it) } } }

            onNode(
                hasText("Library") and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected),
            ).assertIsSelected()
            onNode(
                hasText("More") and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected),
            ).assertIsNotSelected()

            onNodeWithText("More").performClick()

            assertEquals(listOf(AppTab.More), chosen)
            onNodeWithText("Version", substring = true).assertIsDisplayed()
        }

    @Test
    fun `every sidebar look draws each tab and marks only the one in front`() {
        for (style in MintNavStyle.entries) {
            runComposeUiTest {
                val chosen = mutableListOf<AppTab>()
                val tabs = listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.More)
                setContent {
                    Themed {
                        Box(Modifier.size(260.dp, 640.dp)) {
                            Sidebar(tabs, AppTab.Browse, badges = mapOf(AppTab.Library to 4), style = style) { chosen.add(it) }
                        }
                    }
                }
                val marked = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
                onAllNodes(marked).assertCountEquals(tabs.size)
                onAllNodes(marked and isSelected()).assertCountEquals(1)
                onAllNodes(marked)[3].performClick()
                assertEquals(listOf(AppTab.More), chosen, "$style")
                shot("sidebar-${style.name.lowercase()}")
            }
        }
    }

    @Test
    fun `the whole window`() =
        runComposeUiTest {
            setContent {
                Themed {
                    Row(Modifier.fillMaxSize()) {
                        Sidebar(listOf(AppTab.Library, AppTab.More), AppTab.Library) {}
                        androidx.compose.foundation.layout
                            .Box(Modifier.fillMaxHeight())
                        MintHost {
                            MintLibraryScreen(
                                state = LibraryUiState(phase = LibraryPhase.Ready),
                                onEvent = {},
                                onOpenBrowse = null,
                                onOpenLocalFiles = {},
                                modifier = Modifier.weight(1f),
                                pullToRefresh = false,
                                keyboard = true,
                            )
                        }
                    }
                }
            }
            shot("window")
        }
}
