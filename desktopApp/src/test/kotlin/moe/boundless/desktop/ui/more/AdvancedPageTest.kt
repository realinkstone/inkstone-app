package moe.boundless.desktop.ui.more

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.resilience.RenderPreference
import moe.boundless.desktop.resilience.RenderSetting
import moe.boundless.desktop.resilience.RenderSettingStore
import moe.boundless.desktop.resilience.Resilience
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import java.nio.file.Files
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AdvancedPageTest {
    private fun session(): Pair<DesktopPaths, RenderSettingStore> {
        val paths = DesktopPaths(Files.createTempDirectory("advanced"))
        // A property set of its own, so the run of this test does not tell the Skiko of the test JVM what to draw with.
        Resilience.begin(emptyList(), paths, env = emptyMap(), properties = Properties(), queryMachine = false)
        return paths to RenderSettingStore(paths.dataDirectory.resolve(Resilience.SETTING_FILE))
    }

    @androidx.compose.runtime.Composable
    private fun page(notices: (String) -> Unit = {}) {
        Themed(notices = notices) { CompositionLocalProvider(LocalNavigator provides Navigator()) { AdvancedScreen() } }
    }

    @Test
    fun `choosing compatibility mode and then automatic is kept in the setting file and said in a notice`() =
        runComposeUiTest {
            val (_, store) = session()
            val notices = mutableListOf<String>()
            setContent { page(notices = { notices += it }) }

            onNodeWithText("Always compatibility mode").assertIsDisplayed()
            onNodeWithText("Always compatibility mode").performClick()
            assertEquals(RenderSetting(RenderPreference.Compatibility, afterCrash = false), store.read())

            onNodeWithText("Automatic").performClick()
            assertEquals(RenderSetting(RenderPreference.Automatic, afterCrash = false), store.read())
            assertEquals(listOf(AdvancedText.SAVED, AdvancedText.SAVED), notices)
        }

    @Test
    fun `choosing automatic clears the fallback that a crash turned on`() =
        runComposeUiTest {
            val (_, store) = session()
            store.write(RenderSetting(RenderPreference.Automatic, afterCrash = true))
            setContent { page() }

            onNodeWithText("Automatic").performClick()

            assertEquals(RenderSetting(RenderPreference.Automatic, afterCrash = false), store.read())
        }

    @Test
    fun `the diagnostics the Copy row puts on the clipboard are the report and the journal tail`() {
        session()
        val text = Resilience.clipboardText(assertNotNull(Resilience.current))

        assertTrue(text.startsWith("Reader startup diagnostics"), text)
        assertTrue("Error journal, last" in text)
    }
}
