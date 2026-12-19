package moe.boundless.kmp.navigation

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Guards that a tap on the bar or a docked sidebar reaches the shell as a tap, so a second quick tap on Library or Updates can check
 * the library. This module has no Compose test runner, so this reads the sources.
 */
class TabTapWiringTest {
    private val root = File("src/main/kotlin/moe/boundless/kmp")

    // The code of a file without its comments, so a sentence that names an event does not count as a use of it.
    private fun code(path: String): String {
        val text = File(root, path).readText()
        return text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("(?m)//.*$"), "")
    }

    @Test
    fun `the callback of the bar and the docked sidebar sends a tap`() {
        val scaffold = code("navigation/TabsScaffold.kt")

        assertTrue(
            Regex("onSelect\\s*=\\s*\\{\\s*tab\\s*->\\s*onEvent\\(ShellEvent\\.TabTapped\\(tab\\)\\)\\s*\\}").containsMatchIn(scaffold),
            "SuiteCallbacks.onSelect must send ShellEvent.TabTapped",
        )
    }

    @Test
    fun `the bar draws no double click handler that would hold back the first tap`() {
        val bar = code("navigation/BoundlessTabBar.kt")

        assertTrue(!bar.contains("onDoubleClick"), "A double click handler makes Compose wait before it reports a single tap")
    }
}
