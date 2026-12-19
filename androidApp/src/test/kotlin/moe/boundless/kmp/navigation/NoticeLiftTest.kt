package moe.boundless.kmp.navigation

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Guards that a tab page's notices ride above the floating bar. A snackbar left in a page's scaffold sits under the capsule, where
 * only its edges show. This module has no Compose test runner, so this reads the sources.
 */
class NoticeLiftTest {
    private val root = File("src/main/kotlin/moe/boundless/kmp")

    // The code of a file without its comments, so a sentence that names a type does not count as a use of it.
    private fun code(path: String): String {
        val text = File(root, path).readText()
        return text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("(?m)//.*$"), "")
    }

    // The pages the bar covers while they are a tab.
    private val tabPages =
        listOf(
            "tabs/UpcomingRoute.kt",
        )

    @Test
    fun `every page under the bar draws its notices through MessageHost`() {
        for (page in tabPages) {
            val text = code(page)

            // A shared Mint page draws its own toast inside padding that clears the bar.
            val mint = text.contains("MintHost") && text.contains("clearingTabBar(")
            assertTrue(text.contains("MessageHost(") || mint, "$page has no MessageHost and no Mint padding over the bar")
            assertFalse(Regex("\\bSnackbarHost\\(").containsMatchIn(text), "$page draws a bare SnackbarHost that the bar would cover")
        }
    }

    @Test
    fun `MessageHost rides the lift and the floating layout gives it`() {
        val layout = code("navigation/SuiteScaffold.kt")

        assertTrue(code("ui/components/MessageHost.kt").contains("LocalNoticeLift.current"))
        assertTrue(layout.contains("LocalNoticeLift provides"))
        assertTrue(layout.contains("LocalTabBarClearance provides"))
    }

    @Test
    fun `the Continue button sits on the same gap the lift clears`() {
        assertTrue(code("navigation/SuiteScaffold.kt").contains("TabBarMetrics.CONTINUE_GAP_DP"))
    }
}
