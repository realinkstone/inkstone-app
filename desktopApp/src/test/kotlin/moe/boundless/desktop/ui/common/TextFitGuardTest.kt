package moe.boundless.desktop.ui.common

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Key text is never cut without a sign: a Text that sets TextOverflow.Clip, or holds itself to one line without an ellipsis, loses
 * the end of a word ("Library" became "Librar"). The sources are scanned for it, and so is the scan itself.
 */
class TextFitGuardTest {
    @Test
    fun `no text in the app is cut silently`() {
        val root = File("src/main/kotlin/moe/boundless/desktop")
        assertTrue(root.isDirectory, "the test runs in the desktopApp folder, found ${root.absolutePath}")
        val found =
            root
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .flatMap { file ->
                    TextFitScan.violations(file.readText()).map { "${file.relativeTo(root).invariantSeparatorsPath}:${it.line} ${it.what}" }
                }.toList()
        assertEquals(
            emptyList(),
            found,
            "use FitLabel, or maxLines with TextOverflow.Ellipsis, or mark a counter with // text-fit: ok and the reason",
        )
    }

    @Test
    fun `a clipped text is found`() {
        val source = "Text(\"Library\", overflow = TextOverflow.Clip)"
        assertEquals(listOf("TextOverflow.Clip"), TextFitScan.violations(source).map { it.what })
    }

    @Test
    fun `a one line text without an ellipsis is found, over several lines too`() {
        val source =
            """
            Text(
                label,
                style = style,
                maxLines = 1,
            )
            """.trimIndent()
        assertEquals(listOf(Pair(4, "maxLines = 1")), TextFitScan.violations(source).map { it.line to it.what })
        assertEquals(1, TextFitScan.violations("Text(label, softWrap = false)").size)
        assertEquals(1, TextFitScan.violations("BasicText(label, maxLines = 1)").size)
    }

    @Test
    fun `an ellipsis, the fit label, a marker and other calls pass`() {
        val passes =
            listOf(
                "Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)",
                "Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)",
                "FitLabel(label, style = style)",
                "Text(count, maxLines = 1) // text-fit: ok a counter",
                "Text(\n    count,\n    maxLines = 1, // text-fit: ok a counter\n)",
                "BasicTextField(value, onValueChange, maxLines = 1)",
                "MetaText(line, maxLines = 1)",
                "Text(label, maxLines = 2)",
            )
        for (source in passes) assertEquals(emptyList(), TextFitScan.violations(source), source)
    }

    @Test
    fun `a marker needs a reason`() {
        assertEquals(1, TextFitScan.violations("Text(label, maxLines = 1) // text-fit: ok").size)
    }

    @Test
    fun `comments and strings are not code`() {
        val passes =
            listOf(
                "// Text(label, maxLines = 1)",
                "/* Text(label, maxLines = 1) */",
                "val note = \"Text(label, maxLines = 1)\"",
                "val tricky = \"(\"\nText(label, maxLines = 1, overflow = TextOverflow.Ellipsis)",
            )
        for (source in passes) assertEquals(emptyList(), TextFitScan.violations(source), source)
    }
}
