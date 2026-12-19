package moe.boundless.kmp.navigation

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Guards where the shell hosts what must outlive a pushed page (design 12.4). The `NavHost` composes only the front destination,
 * so an effect or a holder asked for inside the tab scaffold is gone while a title's page covers the tabs, and a link, a shortcut or
 * a notification tap would wait for the reader to back out. A mapping test cannot see an effect that sits in the wrong place and this
 * module has no Compose test runner, so this reads the sources, as a Gradle unit test runs in the module directory.
 */
class ShellHostingTest {
    private val dir = File("src/main/kotlin/moe/boundless/kmp/navigation")

    // The code of a file without its comments, so a sentence that names a type does not count as a use of it.
    private fun code(name: String): String {
        val text = File(dir, name).readText()
        return text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("(?m)//.*$"), "")
    }

    private val appShell by lazy { code("AppShell.kt") }
    private val tabsScaffold by lazy { code("TabsScaffold.kt") }

    // What must work whatever is in front, so it lives above the NavHost.
    private val aboveTheHost =
        listOf(
            "ShellRequestEffect(",
            "koinViewModel<ShellViewModel>",
            "ShortcutPublisher",
            "WindowResized",
            "ReduceMotionChanged",
        )

    /** The text between the braces of the block that follows [marker], braces matched. */
    private fun blockAfter(
        text: String,
        marker: String,
    ): String {
        val start = text.indexOf(marker)
        assertTrue(start >= 0, "no $marker in the file")
        val open = text.indexOf('{', start)
        var depth = 0
        for (index in open until text.length) {
            when (text[index]) {
                '{' -> {
                    depth += 1
                }

                '}' -> {
                    depth -= 1
                    if (depth == 0) return text.substring(open + 1, index)
                }
            }
        }
        error("the block after $marker is not closed")
    }

    @Test
    fun `everything that must outlive a pushed page is in AppShell`() {
        for (token in aboveTheHost) {
            assertTrue(appShell.contains(token), "AppShell.kt lacks $token")
        }
    }

    @Test
    fun `none of it is in the tab scaffold`() {
        for (token in aboveTheHost) {
            assertFalse(tabsScaffold.contains(token), "TabsScaffold.kt holds $token, which is gone while a page covers the tabs")
        }
    }

    @Test
    fun `none of it is in the other files the tab scaffold composes`() {
        for (name in listOf("SuiteScaffold.kt", "TabBodies.kt", "SidebarSheet.kt", "SummonGestures.kt", "ContinueReadingButton.kt")) {
            val text = code(name)
            for (token in aboveTheHost) {
                assertFalse(text.contains(token), "$name holds $token")
            }
        }
    }

    @Test
    fun `the back handler is in the tab scaffold and not in AppShell`() {
        assertTrue(tabsScaffold.contains("BackHandler("))
        assertFalse(appShell.contains("BackHandler("), "a handler above the NavHost would stay on while a page covers the tabs")
    }

    @Test
    fun `the tab destination of AppShell names none of the hosted pieces`() {
        val destination = blockAfter(appShell, "composable<TabsDest>")

        assertTrue(destination.contains("TabsScaffold("), "the destination should draw the scaffold")
        for (token in aboveTheHost) {
            assertFalse(destination.contains(token), "composable<TabsDest> names $token")
        }
    }

    @Test
    fun `the shell holder is asked for without a parameter`() {
        assertTrue(appShell.contains("koinViewModel<ShellViewModel>()"))
    }

    @Test
    fun `the NavHost starts at the tab scaffold`() {
        assertTrue(appShell.contains("startDestination = TabsDest"))
        assertEquals(1, Regex("startDestination").findAll(appShell).count())
    }

    @Test
    fun `the request effect is performed by the performer and not by the scaffold`() {
        val effect = code("ShellRequestEffect.kt")

        assertTrue(effect.contains("performer::perform"))
        assertFalse(tabsScaffold.contains("ShellRequestPerformer"))
    }

    @Test
    fun `the activity never reads the layout and asks Koin for nothing but the mailboxes, the scanner and the language choice`() {
        val activity = File("src/main/kotlin/moe/boundless/kmp/MainActivity.kt").readText()

        assertEquals(4, Regex("by inject\\(\\)").findAll(activity).count())
        assertTrue(activity.contains("AppLinkRequests"))
        assertTrue(activity.contains("TabSwitchRequests"))
        assertTrue(activity.contains("FolderScanner"))
        assertTrue(activity.contains("AppLanguagePreferences"))
        assertFalse(activity.contains("NavLayout"))
        assertFalse(activity.contains("ShellTabs"))
        assertFalse(activity.contains("koinViewModel"))
    }
}
