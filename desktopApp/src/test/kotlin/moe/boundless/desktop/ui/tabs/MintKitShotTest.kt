package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shot
import moe.boundless.ui.mint.CoverTag
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintCheck
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintPlayMark
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintRing
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTheme
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoTabs
import kotlin.test.Test

/** The Mint pieces the Library needs, drawn at phone size into `build/ui-shots`, for a person to look at. */
@OptIn(ExperimentalTestApi::class)
class MintKitShotTest {
    @Test
    fun `the kit at phone size`() =
        runComposeUiTest {
            setContent {
                MintTheme {
                    var text by remember { mutableStateOf("Frieren") }
                    Column(
                        Modifier.size(402.dp, 880.dp).background(MintColors.Page).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MonoTabs(
                            listOf("All 128", "Reading 40", "Planned 12", "Completed 76", "Dropped 3"),
                            "Reading 40",
                            { it },
                            {},
                            scrollable = true,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MintTextAction("Search", {})
                            MintTextAction("Filter", {}, dot = true)
                            MintTextAction("Sort", {}, tone = MintTone.Dim)
                            MintTextAction("Done", {}, tone = MintTone.Accent)
                            MintTextAction("Off", {}, enabled = false)
                        }
                        MintOptionRow("Title", chosen = false, onChoose = {})
                        MintOptionRow("Last read", chosen = true, onChoose = {}, trailing = "Desc")
                        MintCheckRow("Ongoing", checked = true, onChange = {}, trailing = "12")
                        MintCheckRow("Completed", checked = false, onChange = {}, trailing = "40")
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            MintCheck(picked = true)
                            MintCheck(picked = false)
                            MintRing(0.42f, label = "42%")
                            MintPlayMark()
                            Box(Modifier.size(104.dp, 156.dp).background(MintColors.Surface)) {
                                CoverTag("+3", Modifier.align(Alignment.TopStart).padding(6.dp), accent = true)
                                CoverTag("12", Modifier.align(Alignment.TopEnd).padding(6.dp))
                                CoverTag("Ongoing", Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 10.dp))
                                MintProgressBar(0.4f, Modifier.align(Alignment.BottomCenter), overCover = true)
                            }
                        }
                        MintProgressBar(0.6f)
                        MintTextField(value = "", onValueChange = {}, label = "Search", placeholder = "Search your library")
                        MintTextField(value = text, onValueChange = { text = it }, label = "Title")
                    }
                }
            }
            waitForIdle()
            shot("mint-kit")
            onAllNodes(hasSetTextAction())[1].requestFocus()
            waitForIdle()
            shot("mint-kit-focus")
        }

    @Test
    fun `a sheet at phone size`() =
        runSkikoComposeUiTest(Size(402f, 760f)) {
            setContent { MintTheme { Behind { SortSheet() } } }
            waitForIdle()
            shot("mint-kit-sheet-phone")
        }

    @Test
    fun `a tall sheet at phone size keeps its header and scrolls`() =
        runSkikoComposeUiTest(Size(402f, 760f)) {
            setContent {
                MintTheme {
                    Behind {
                        MintSheet(onDismiss = {}, title = "Filters", doneLabel = "Done", animate = false) {
                            repeat(
                                16,
                            ) { MintCheckRow("Source number ${it + 1}", checked = it % 3 == 0, onChange = {}, trailing = "${it + 2}") }
                        }
                    }
                }
            }
            waitForIdle()
            shot("mint-kit-sheet-tall")
        }

    @Test
    fun `a sheet on a wide window`() =
        runComposeUiTest {
            setContent { MintTheme { Behind { SortSheet() } } }
            waitForIdle()
            shot("mint-kit-sheet-wide")
        }

    @Test
    fun `a dialog at phone size`() =
        runSkikoComposeUiTest(Size(402f, 760f)) {
            setContent { MintTheme { Behind { RemoveDialog() } } }
            waitForIdle()
            shot("mint-kit-dialog-phone")
        }

    @Test
    fun `a dialog on a wide window`() =
        runComposeUiTest {
            setContent { MintTheme { Behind { RemoveDialog() } } }
            waitForIdle()
            shot("mint-kit-dialog-wide")
        }
}

/** The page a sheet or a dialog sits over, so the dim shows. */
@Composable
private fun Behind(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(MintColors.Page)) {
        BasicText("Library", style = MintType.title(LocalMintFonts.current), modifier = Modifier.padding(18.dp))
        Column(Modifier.padding(top = 80.dp, start = 18.dp, end = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(6) { Box(Modifier.fillMaxWidth().height(64.dp).background(MintColors.Surface)) }
        }
        content()
    }
}

@Composable
private fun SortSheet() {
    MintSheet(onDismiss = {}, title = "Sort and display", doneLabel = "Done", animate = false) {
        MintOptionRow("Title", chosen = false, onChoose = {})
        MintOptionRow("Date added", chosen = false, onChoose = {})
        MintOptionRow("Last read", chosen = true, onChoose = {}, trailing = "Desc")
        MintCheckRow("Descending order", checked = true, onChange = {})
    }
}

@Composable
private fun RemoveDialog() {
    MintDialog(
        title = "Remove 3 titles from your library?",
        onDismiss = {},
        message = "These titles leave your library and every category they are on.",
        animate = false,
        actions = {
            MintTextAction("Cancel", {}, tone = MintTone.Dim)
            MintTextAction("Remove", {})
        },
    )
}
