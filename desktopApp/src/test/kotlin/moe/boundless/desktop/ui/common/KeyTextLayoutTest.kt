package moe.boundless.desktop.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import moe.boundless.desktop.ui.AccentButton
import moe.boundless.desktop.ui.TextAction
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.browse.BrowseText
import moe.boundless.desktop.ui.browse.BrowseViewSetting
import moe.boundless.desktop.ui.browse.ViewModeBar
import moe.boundless.kmp.ui.panel.FilterPill
import moe.boundless.kmp.ui.panel.PanelSegmented
import moe.boundless.kmp.ui.panel.SegmentedOption
import moe.boundless.kmp.ui.panel.SettingsRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val LARGEST_TEXT = 1.3f
private const val NARROWEST_PAGE = 320
private const val LONG_GERMAN = "Bibliotheksaktualisierung"

/**
 * The key text of the app at the narrowest widths with the largest text size and long words: a label is whole, a little smaller, or
 * ends in an ellipsis. It is never cut hard, so "Library" never reads "Librar".
 */
@OptIn(ExperimentalTestApi::class)
class KeyTextLayoutTest {
    private fun ComposeUiTest.show(
        width: Dp,
        scale: Float = LARGEST_TEXT,
        content: @Composable () -> Unit,
    ) {
        setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                Themed { Box(Modifier.width(width)) { content() } }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.layouts(text: String): List<TextLayoutResult> =
        onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val found = mutableListOf<TextLayoutResult>()
            node.config
                .getOrNull(SemanticsActions.GetTextLayoutResult)
                ?.action
                ?.invoke(found)
            found
        }

    /** A text that overflows its room must say so with an ellipsis; one that clips is the bug. */
    private fun assertNoHardCut(
        what: String,
        results: List<TextLayoutResult>,
    ) {
        assertTrue(results.isNotEmpty(), "no text layout found for $what")
        for (result in results) {
            if (!result.hasVisualOverflow) continue
            assertEquals(TextOverflow.Ellipsis, result.layoutInput.overflow, "$what overflows and is cut hard")
        }
    }

    private fun fitAt(
        label: String,
        width: Dp,
    ): Triple<TextLayoutResult, Dp, Boolean> {
        var out: Triple<TextLayoutResult, Dp, Boolean>? = null
        runComposeUiTest {
            show(width, scale = 1f) { FitLabel(label) }
            val result = layouts(label).single()
            out = Triple(result, onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot().width, result.hasVisualOverflow)
        }
        return out!!
    }

    @Test
    fun `a label with room is whole and at full size`() {
        val (wide, natural, cut) = fitAt("Library", 400.dp)
        assertFalse(wide.hasVisualOverflow)
        assertFalse(cut)
        assertTrue(natural > 0.dp)
    }

    @Test
    fun `a label a little too wide gets smaller and keeps every letter`() {
        val (wide, natural, _) = fitAt("Library", 400.dp)
        val (tight, width, cut) = fitAt("Library", natural * 0.93f)
        assertFalse(cut, "no ellipsis while the floor size still fits")
        assertFalse(tight.hasVisualOverflow)
        assertTrue(tight.layoutInput.style.fontSize < wide.layoutInput.style.fontSize, "the label must shrink")
        assertTrue(width <= natural * 0.93f + 0.5.dp, "and fit the room, was $width of ${natural * 0.93f}")
    }

    @Test
    fun `a label with far too little room ends in an ellipsis at the floor size, never cut hard`() {
        val (wide, natural, _) = fitAt("Library", 400.dp)
        val (tight, _, cut) = fitAt("Library", natural * 0.5f)
        assertTrue(cut, "the label must be ellipsized")
        assertEquals(TextOverflow.Ellipsis, tight.layoutInput.overflow)
        val floor = wide.layoutInput.style.fontSize.value * FitText.FLOOR
        assertEquals(floor, tight.layoutInput.style.fontSize.value, 0.01f)
    }

    @Test
    fun `a label draws its text`() =
        runComposeUiTest {
            setContent {
                Box(Modifier.size(120.dp, 40.dp).background(Color.Black)) {
                    FitLabel("Library", color = Color.White, style = TextStyle(fontSize = 20.sp))
                }
            }
            waitForIdle()
            val image = onRoot().captureToImage().toPixelMap()
            var lit = 0
            for (x in 0 until image.width) for (y in 0 until image.height) if (image[x, y].red > 0.5f) lit++
            assertTrue(lit > 20, "the label drew only $lit light pixels")
        }

    @Test
    fun `a cut label offers its full text in a tooltip`() =
        runComposeUiTest {
            show(30.dp, scale = 1f) { FitLabel("Library") }
            onNodeWithText("Library", useUnmergedTree = true).performMouseInput { moveTo(center) }
            mainClock.advanceTimeBy(2_000)
            waitForIdle()
            val shown = onAllNodesWithText("Library", useUnmergedTree = true).fetchSemanticsNodes().size
            assertTrue(shown >= 2, "the tooltip with the full text must show beside the cut label, found $shown")
        }

    @Test
    fun `the full text stays in the accessibility tree when the label is cut`() =

        runComposeUiTest {
            show(30.dp, scale = LARGEST_TEXT) { FitLabel("Library") }
            onNodeWithText("Library", useUnmergedTree = true).assertExists()
            assertTrue(layouts("Library").single().hasVisualOverflow)
        }

    @Test
    fun `a tab or pill button with a long word is never cut hard`() =
        runComposeUiTest {
            show(150.dp) { FilterPill(LONG_GERMAN, selected = true, onClick = {}) }
            assertNoHardCut("pill", layouts(LONG_GERMAN))
        }

    @Test
    fun `a segmented control at the narrowest page width is never cut hard`() =
        runComposeUiTest {
            val labels = listOf("Bibliothek", "Aktualisierungen", "Verlauf")
            show(NARROWEST_PAGE.dp) {
                PanelSegmented(labels.mapIndexed { index, label -> SegmentedOption(index, label) }, 0, {})
            }
            for (label in labels) assertNoHardCut(label, layouts(label))
        }

    @Test
    fun `a settings row keeps its whole label and its hint beside a value`() =
        runComposeUiTest {
            val label = "Automatische $LONG_GERMAN beim Start"
            val hint = "Die $LONG_GERMAN läuft im Hintergrund, solange das Fenster offen ist"
            show(NARROWEST_PAGE.dp) {
                SettingsRow(label = label, subtitle = hint, onClick = {}, trailing = { Text("Alle 12 Stunden") })
            }
            for (text in listOf(label, hint)) {
                val results = layouts(text)
                assertNoHardCut(text, results)
                assertTrue(results.none { it.hasVisualOverflow }, "the row text wraps, it is not cut: $text")
            }
        }

    @Test
    fun `the buttons at the foot of a dialog are never cut hard`() =
        runComposeUiTest {
            show(300.dp) {
                DialogActions {
                    TextAction("Abbrechen", {})
                    AccentButton("Bibliothek aktualisieren", {})
                }
            }
            assertNoHardCut("cancel", layouts("Abbrechen"))
            assertNoHardCut("main button", layouts("Bibliothek aktualisieren"))
        }

    @Test
    fun `a row of chips is never cut hard`() =
        runComposeUiTest {
            val labels = listOf("Antworten", "Melden", LONG_GERMAN)
            show(240.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (label in labels) ChipButton(label, onClick = {})
                }
            }
            for (label in labels) assertNoHardCut(label, layouts(label))
        }

    @Test
    fun `the display capsule of a catalog keeps its title count`() =
        runComposeUiTest {
            val count = BrowseText.titleCount(12_345)
            show(300.dp) { ViewModeBar(BrowseViewSetting(), 12_345, { _, _ -> }) }
            assertNoHardCut(count, layouts(count))
        }
}
