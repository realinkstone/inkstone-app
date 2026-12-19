package moe.boundless.desktop.ui.textreplace

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.data.FakePicker
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.nav.RoutePage
import moe.boundless.desktop.ui.shot
import moe.boundless.desktop.ui.sources.PagesWorld
import moe.boundless.desktop.ui.sources.runInWorld
import moe.boundless.desktop.ui.sources.showInWorld
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Text Replacement page over the real graph: the state holder, the rules store and the runner the novel reader reads its text
 * through are the app's, so a rule made on the page is the rule the reader applies to a chapter.
 */
@OptIn(ExperimentalTestApi::class)
class TextReplaceFlowTest {
    private fun ComposeUiTest.untilShown(
        text: String,
        timeoutMillis: Long = TIMEOUT,
    ) = waitUntil(timeoutMillis = timeoutMillis) {
        onAllNodes(hasText(text, substring = true, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun PagesWorld.document(): TextReplaceDocument = runBlocking { koin.get<TextReplaceRules>().document.first() }

    private fun PagesWorld.chapter(text: String): String = runBlocking { koin.get<TextReplaceRunner>().content(text, "alpha", "manga-1") }

    private fun PagesWorld.add(
        pattern: String,
        replacement: String = "",
    ) = runBlocking {
        koin.get<TextReplaceRules>().update { checkNotNull(it.add(TextReplaceRule(it.newId(1), pattern, replacement), now = 1)) }
    }

    @Test
    fun `a rule made on the page is applied to a chapter text and a switch turns it off again`() =
        runInWorld { world, window ->
            showInWorld(world, window) { RoutePage(Route.TextReplacement) }
            untilShown("No rules yet")
            val raw = "Intro\nVisit sketchy-site.example for more\nThe end"
            assertEquals(raw, world.chapter(raw), "without rules the text is the source's")

            onNodeWithTag("textreplace_add").performClick()
            onNodeWithTag("textreplace_pattern").performTextInput("^Visit .*\\n")
            onNodeWithTag("textreplace_save").performClick()
            waitUntil(timeoutMillis = TIMEOUT) { world.document().rules.size == 1 }

            val rule = world.document().rules.single()
            assertEquals("^Visit .*\\n", rule.pattern)
            assertEquals("Intro\nThe end", world.chapter(raw))
            shot("text-replace-world")

            onNodeWithTag("textreplace_switch_${rule.id}").performClick()
            waitUntil(timeoutMillis = TIMEOUT) {
                !world
                    .document()
                    .rules
                    .single()
                    .enabled
            }
            assertEquals(raw, world.chapter(raw))
        }

    @Test
    fun `the rules are exported to a file and imported again after they were all deleted`() =
        runInWorld { world, window ->
            world.add("Bob", "Robert")
            world.add("ad line")
            val folder = Files.createTempDirectory("boundless-rules")
            val file = folder.resolve("rules.json")
            val picker = FakePicker(save = file)
            showInWorld(world, window) { CompositionLocalProvider(LocalFilePicker provides picker) { RoutePage(Route.TextReplacement) } }
            untilShown("Bob")

            onNodeWithText("Export rules").performClick()
            waitUntil(timeoutMillis = TIMEOUT) { Files.exists(file) }
            assertTrue(Files.readString(file).contains("boundless-text-replace-rules"))
            waitUntil(timeoutMillis = TIMEOUT) { "The rules were exported." in window.notices }

            onNodeWithText("Delete all").performClick()
            onAllNodesWithText("Delete all").onLast().performClick()
            untilShown("No rules yet")
            assertTrue(world.document().rules.isEmpty())

            picker.files = listOf(file)
            onNodeWithText("Import rules").performClick()
            untilShown("Bob")
            assertEquals(listOf("Bob", "ad line"), world.document().ordered.map { it.pattern })
            assertTrue(window.notices.any { it.startsWith("Imported 2 rules") })
        }

    @Test
    fun `a file that is not a rules file is refused with a notice`() =
        runInWorld { world, window ->
            val junk = Files.createTempFile("boundless-junk", ".json").also { Files.writeString(it, "{\"hello\": 1}") }
            val picker = FakePicker(files = listOf(junk))
            showInWorld(world, window) { CompositionLocalProvider(LocalFilePicker provides picker) { RoutePage(Route.TextReplacement) } }
            untilShown("No rules yet")

            onNodeWithText("Import rules").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.notices.isNotEmpty() }
            assertTrue(world.document().rules.isEmpty())
        }

    @Test
    fun `a rule deleted from the page is gone from the store`() =
        runInWorld { world, window ->
            world.add("Bob", "Robert")
            showInWorld(world, window) { RoutePage(Route.TextReplacement) }
            untilShown("Bob")
            val id =
                world
                    .document()
                    .rules
                    .single()
                    .id

            onNodeWithTag("textreplace_rule_$id").performClick()
            onNodeWithTag("textreplace_delete").performScrollTo().performClick()
            onAllNodesWithText("Delete").onLast().performClick()

            waitUntil(timeoutMillis = TIMEOUT) { world.document().rules.isEmpty() }
            untilShown("No rules yet")
        }

    private companion object {
        const val TIMEOUT = 15_000L
    }
}
