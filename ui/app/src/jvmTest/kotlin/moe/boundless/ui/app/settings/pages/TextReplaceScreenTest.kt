package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.feature.settings.textreplace.ReplaceExport
import moe.boundless.feature.settings.textreplace.ReplacePreview
import moe.boundless.feature.settings.textreplace.ReplaceSource
import moe.boundless.feature.settings.textreplace.TextReplaceEvent
import moe.boundless.feature.settings.textreplace.TextReplaceGroup
import moe.boundless.feature.settings.textreplace.TextReplaceUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TextReplaceScreenTest {
    private val ads = TextReplaceRule(id = "r1", pattern = "ads", name = "", group = "Cleanup")
    private val swap = TextReplaceRule(id = "r2", pattern = "foo", replacement = "bar", group = "Cleanup", isRegex = false)
    private val loaded =
        TextReplaceUiState(
            isLoaded = true,
            groups = listOf(TextReplaceGroup("Cleanup", listOf(ads, swap))),
            total = 2,
            on = 2,
            sources = listOf(ReplaceSource("local", "Local Files")),
        )

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.show(
        state: TextReplaceUiState,
        sent: Sent<TextReplaceEvent>,
        onShare: (String, String) -> Unit = { _, _ -> },
        onImport: () -> Unit = {},
    ) = mint { TextReplaceScreen(state, sent.send, onShare, onImport, {}, animate = false) }

    private fun Sent<TextReplaceEvent>.saved() = all.filterIsInstance<TextReplaceEvent.Save>().map { it.rule }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(TextReplaceUiState(), Sent())
            onNodeWithTag("textreplace_list").assertIsDisplayed()
            onNodeWithTag("textreplace_add").assertDoesNotExist()
        }

    @Test
    fun `no rules shows the empty state and only add and import`() =
        runComposeUiTest {
            show(loaded.copy(groups = emptyList(), total = 0, on = 0), Sent())
            onNodeWithText("No rules yet", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("Enable all", ignoreCase = true).assertDoesNotExist()
            onNodeWithText("Export rules", ignoreCase = true).assertDoesNotExist()
            onNodeWithText("Delete all", ignoreCase = true).assertDoesNotExist()
            onNodeWithText("Import rules", ignoreCase = true).assertExists()
        }

    @Test
    fun `rules show under their group with what they do`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("Cleanup", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("Removes", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("Replaces", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `a rule switch sends the opposite`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded.copy(groups = listOf(TextReplaceGroup("Cleanup", listOf(ads, swap.copy(enabled = false))))), sent)
            tap("textreplace_switch_r1")
            tap("textreplace_switch_r2")
            assertEquals(
                listOf<TextReplaceEvent>(TextReplaceEvent.SetEnabled("r1", false), TextReplaceEvent.SetEnabled("r2", true)),
                sent.all,
            )
        }

    @Test
    fun `enable all and disable all and export send their events`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            onNodeWithText("Enable all", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("Disable all", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("Export rules", ignoreCase = true).performScrollTo().performClick()
            assertEquals(
                listOf<TextReplaceEvent>(TextReplaceEvent.EnableAll, TextReplaceEvent.DisableAll, TextReplaceEvent.Export),
                sent.all,
            )
        }

    @Test
    fun `import calls the platform`() =
        runComposeUiTest {
            var imports = 0
            show(loaded, Sent(), onImport = { imports++ })
            onNodeWithText("Import rules", ignoreCase = true).performScrollTo().performClick()
            assertEquals(1, imports)
        }

    @Test
    fun `an exported file is handed over once and reported handled`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            val shared = mutableListOf<Pair<String, String>>()
            show(loaded.copy(file = ReplaceExport(3, "rules.json", "[]")), sent, onShare = { n, t -> shared += n to t })
            waitForIdle()
            assertEquals(listOf("rules.json" to "[]"), shared)
            assertEquals(listOf<TextReplaceEvent>(TextReplaceEvent.ExportHandled(3, true)), sent.all)
        }

    @Test
    fun `delete all asks first and then sends`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            onNode(hasText("Delete all", ignoreCase = true)).performScrollTo().performClick()
            assertEquals(emptyList(), sent.all)
            onNodeWithText("Delete all rules?", ignoreCase = true).assertIsDisplayed()
            onNode(hasText("Delete all", ignoreCase = true) and !hasAnyAncestor(hasTestTag("textreplace_list"))).performClick()
            assertEquals(listOf<TextReplaceEvent>(TextReplaceEvent.DeleteAll), sent.all)
        }

    @Test
    fun `add rule opens an empty editor that cannot save`() =
        runComposeUiTest {
            show(loaded, Sent())
            tap("textreplace_add")
            onNodeWithText("New rule", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("textreplace_save").assertIsNotEnabled()
        }

    @Test
    fun `a typed rule is saved with its defaults`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_add")
            onNodeWithTag("textreplace_pattern").performTextInput("foo")
            onNodeWithTag("textreplace_replacement").performTextInput("bar")
            onNodeWithTag("textreplace_save").performClick()
            val expected =
                TextReplaceRule(
                    id = "",
                    pattern = "foo",
                    replacement = "bar",
                    name = "",
                    group = "",
                    isRegex = true,
                    applyToContent = true,
                    applyToTitle = false,
                    enabled = true,
                    order = 0,
                    includeSources = emptyList(),
                    excludeSources = emptyList(),
                    failing = false,
                    updatedAt = 0,
                )
            assertEquals(listOf(expected), sent.saved())
        }

    @Test
    fun `an invalid pattern shows why and cannot save`() =
        runComposeUiTest {
            show(loaded, Sent())
            tap("textreplace_add")
            onNodeWithTag("textreplace_pattern").performTextInput("(")
            onNodeWithTag("textreplace_problem").assertIsDisplayed()
            onNodeWithTag("textreplace_save").assertIsNotEnabled()
        }

    @Test
    fun `the editor asks for a preview of the sample`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_add")
            onNodeWithTag("textreplace_pattern").performTextInput("a")
            waitForIdle()
            assertTrue(sent.all.any { it is TextReplaceEvent.Preview && it.rule.pattern == "a" })
        }

    @Test
    fun `a ready preview shows its text`() =
        runComposeUiTest {
            show(loaded.copy(preview = ReplacePreview(text = "Chapter 1 cleaned", ready = true)), Sent())
            tap("textreplace_add")
            onNodeWithTag("textreplace_preview").performScrollTo().assertIsDisplayed()
            onNodeWithText("Chapter 1 cleaned", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `a rule that takes too long cannot save`() =
        runComposeUiTest {
            show(loaded.copy(preview = ReplacePreview(timedOut = true)), Sent())
            tap("textreplace_rule_r1")
            onNodeWithText("This pattern takes too long to run. Simplify it.", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("textreplace_save").assertIsNotEnabled()
        }

    @Test
    fun `tapping a rule opens it and saving sends the same rule`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_rule_r2")
            onNodeWithText("Edit rule", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("textreplace_save").performClick()
            assertEquals(listOf(swap), sent.saved())
        }

    @Test
    fun `an open rule moves later and the first has no earlier`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_rule_r1")
            onNodeWithText("Run earlier", ignoreCase = true).assertDoesNotExist()
            onNodeWithText("Run later", ignoreCase = true).performScrollTo().performClick()
            assertTrue(TextReplaceEvent.Move("r1", false) in sent.all)
        }

    @Test
    fun `the last rule moves earlier`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_rule_r2")
            onNodeWithText("Run later", ignoreCase = true).assertDoesNotExist()
            onNodeWithText("Run earlier", ignoreCase = true).performScrollTo().performClick()
            assertTrue(TextReplaceEvent.Move("r2", true) in sent.all)
        }

    @Test
    fun `deleting a rule asks first and then sends`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_rule_r1")
            onNodeWithTag("textreplace_delete").performScrollTo().performClick()
            onNodeWithText("Delete rule?", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Delete", ignoreCase = true).performClick()
            assertTrue(TextReplaceEvent.Delete("r1") in sent.all)
        }

    @Test
    fun `the source picker keeps what is ticked`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded, sent)
            tap("textreplace_rule_r1")
            onNodeWithTag("textreplace_include").performScrollTo().performClick()
            onNodeWithTag("textreplace_source_local").performClick()
            onNodeWithTag("textreplace_sources_done").performClick()
            onNodeWithTag("textreplace_save").performClick()
            assertEquals(listOf(ads.copy(includeSources = listOf("local"))), sent.saved())
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<TextReplaceEvent>()
            show(loaded.copy(message = UserMessage(5, "Imported 2 rules")), sent)
            onNodeWithText("Imported 2 rules", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Imported 2 rules", ignoreCase = true).performClick()
            assertTrue(TextReplaceEvent.MessageShown(5) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { TextReplaceScreen(loaded, {}, { _, _ -> }, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
