package moe.boundless.desktop.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.common.EdgeBlurPolicy
import moe.boundless.desktop.ui.common.LocalEdgeBlur
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The count on the Library row and the tab list of the sidebar: the name keeps its width, the count takes what is left and shrinks
 * before the name is ever cut, and no blur sits over a tab, which is a button.
 */
@OptIn(ExperimentalTestApi::class)
class SidebarBadgeTest {
    private val tabs = listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.More)

    private fun look(textScale: Double) =
        LookResolver.resolve(
            AppearanceSettings(mode = AppearanceMode.Dark, finish = ChromeFinish.Glass, uiTextScale = textScale),
            LookEnvironment(platform = LookPlatform.Windows),
        )

    private fun ComposeUiTest.show(
        count: Int,
        textScale: Double = 1.0,
        width: Dp = SidebarMetrics.MIN_OPEN,
        height: Dp = 700.dp,
        compact: Boolean = false,
    ) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Themed(look = look(textScale)) {
                    Box(Modifier.size(width + 40.dp, height)) {
                        Sidebar(tabs, AppTab.Library, compact = compact, openWidth = width, badges = mapOf(AppTab.Library to count)) {}
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.nameOfLibrary(): TextLayoutResult {
        val node = onNodeWithText("Library", useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private val aCount =
        SemanticsMatcher("a count on the Library row") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("sidebar.badge") == true
        }

    private fun ComposeUiTest.assertNameWhole(label: String) {
        val name = nameOfLibrary()
        assertEquals(1, name.lineCount, "$label: the name stays on one line")
        assertFalse(name.isLineEllipsized(0), "$label: the name is not cut")
        assertFalse(name.didOverflowWidth, "$label: the name does not overflow its room")
        assertEquals("Library", name.layoutInput.text.text)
        onAllNodes(aCount, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `at the narrowest sidebar the name of Library stays whole with a two or a three digit count`() {
        for (count in listOf(42, 123)) {
            for (scale in listOf(1.0, 1.3)) {
                runComposeUiTest {
                    show(count, textScale = scale)
                    assertNameWhole("count $count at text size $scale")
                }
            }
        }
    }

    @Test
    fun `the name stays whole at every width the reader can drag the sidebar to`() {
        for (width in listOf(196.dp, 210.dp, 220.dp, 260.dp, 340.dp)) {
            runComposeUiTest {
                show(count = 123, textScale = 1.3, width = width)
                assertNameWhole("width $width")
            }
        }
    }

    @Test
    fun `the whole pill shows where there is room for it`() =
        runComposeUiTest {
            show(count = 42, width = 340.dp)
            onNodeWithText("Library", useUnmergedTree = true).assertIsDisplayed()
            onAllNodes(
                SemanticsMatcher("the whole pill") { it.config.getOrNull(SemanticsProperties.TestTag) == SidebarTags.badge(BadgeFit.Pill) },
                useUnmergedTree = true,
            ).assertCountEquals(1)
        }

    @Test
    fun `on the rail the count rides the corner of the icon and not the row`() =
        runComposeUiTest {
            show(count = 42, compact = true)
            onAllNodes(
                SemanticsMatcher("the corner") { it.config.getOrNull(SemanticsProperties.TestTag) == SidebarTags.CORNER },
                useUnmergedTree = true,
            ).assertCountEquals(1)
            onAllNodes(
                SemanticsMatcher("one in the row") {
                    it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("sidebar.badge.") == true &&
                        it.config.getOrNull(SemanticsProperties.TestTag) != SidebarTags.CORNER
                },
                useUnmergedTree = true,
            ).assertCountEquals(0)
        }

    @Test
    fun `every tab shows when the window has room for them and none is blurred`() =
        runComposeUiTest {
            show(count = 0, height = 440.dp)
            for (name in listOf("Library", "Browse", "Search", "History", "More")) {
                onNodeWithText(name).assertIsDisplayed()
            }
        }

    @Test
    fun `the sidebar never asks for a blur or a fade`() =
        runComposeUiTest {
            var asked = 0
            val policy = EdgeBlurPolicy(store = null, drawsOnProcessor = false, supported = { true.also { asked++ } })
            setContent {
                CompositionLocalProvider(LocalEdgeBlur provides policy, LocalDensity provides Density(1f)) {
                    Themed {
                        Box(Modifier.size(300.dp, 360.dp)) {
                            Sidebar(tabs, AppTab.Library, badges = mapOf(AppTab.Library to 12)) {}
                        }
                    }
                }
            }
            waitForIdle()
            assertEquals(0, asked, "no soft edge is built for the tab list: a tab is a button")
        }

    @Test
    fun `the count gives way in steps and the name is cut only when it does not fit alone`() {
        val room = TabRowFit.room(rowDp = 140f, iconDp = 22f)
        assertEquals(106f, room)
        assertEquals(BadgeFit.Pill, TabRowFit.pick(room, labelDp = 52f, textDp = 15f))
        // A wider name or wider digits: the pill gives way to the narrow pill, then to the dot.
        assertEquals(BadgeFit.Compact, TabRowFit.pick(room, labelDp = 60f, textDp = 29f))
        assertEquals(BadgeFit.Dot, TabRowFit.pick(room, labelDp = 68f, textDp = 29f))
        // Where not even a dot fits beside the name the count rides the corner and the name keeps all the room.
        assertEquals(BadgeFit.Corner, TabRowFit.pick(room, labelDp = 90f, textDp = 15f))
        assertEquals(BadgeFit.Corner, TabRowFit.pick(room, labelDp = 140f, textDp = 15f))
        assertEquals(BadgeFit.Corner, TabRowFit.pick(roomDp = -10f, labelDp = 52f, textDp = 15f))
    }

    @Test
    fun `a single digit never makes the pill narrower than it is tall`() {
        assertEquals(TabRowFit.PILL_HEIGHT_DP, TabRowFit.width(BadgeFit.Compact, textDp = 8f))
        assertEquals(TabRowFit.PILL_HEIGHT_DP, TabRowFit.width(BadgeFit.Pill, textDp = 3f))
        assertEquals(20f, TabRowFit.width(BadgeFit.Pill, textDp = 8f))
        assertEquals(19f, TabRowFit.width(BadgeFit.Compact, textDp = 15f))
    }

    @Test
    fun `a fit is chosen the moment it fits`() {
        val text = 15f
        val label = 40f
        val pill = label + TabRowFit.GAP_DP + TabRowFit.width(BadgeFit.Pill, text)
        assertEquals(BadgeFit.Pill, TabRowFit.pick(pill, label, text))
        assertEquals(BadgeFit.Compact, TabRowFit.pick(pill - 0.5f, label, text))
        val compact = label + TabRowFit.GAP_DP + TabRowFit.width(BadgeFit.Compact, text)
        assertEquals(BadgeFit.Compact, TabRowFit.pick(compact, label, text))
        assertEquals(BadgeFit.Dot, TabRowFit.pick(compact - 0.5f, label, text))
        val dot = label + TabRowFit.GAP_DP + TabRowFit.DOT_DP
        assertEquals(BadgeFit.Dot, TabRowFit.pick(dot, label, text))
        assertEquals(BadgeFit.Corner, TabRowFit.pick(dot - 0.5f, label, text))
        assertTrue(TabRowFit.width(BadgeFit.Pill, text) > TabRowFit.width(BadgeFit.Compact, text))
        assertTrue(TabRowFit.width(BadgeFit.Compact, text) > TabRowFit.width(BadgeFit.Dot, text))
        assertEquals(0f, TabRowFit.width(BadgeFit.Corner, text))
    }
}
