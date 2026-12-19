package moe.boundless.ui.app.settings.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.shell.mintPairedItems
import moe.boundless.ui.mint.MintBarItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The bar items of double tap pairs: a host always carries its dot, and shows its partner while the partner is in front. */
@OptIn(ExperimentalTestApi::class)
class MintPairedItemsTest {
    private val bar = listOf(AppTab.Library, AppTab.Browse, AppTab.More)
    private val pairs = mapOf(AppTab.Library to AppTab.Updates)

    private fun androidx.compose.ui.test.ComposeUiTest.items(front: AppTab): List<MintBarItem> {
        var made = emptyList<MintBarItem>()
        mint { made = mintPairedItems(bar, front, pairs) }
        return made
    }

    @Test
    fun `a host has its dot with its own name while the partner is closed`() =
        runComposeUiTest {
            val items = items(AppTab.Library)

            assertTrue(items.first { it.key == "library" }.dot)
            assertEquals("Library", items.first { it.key == "library" }.label)
        }

    @Test
    fun `a host keeps its dot and shows the partner name while the partner is open`() =
        runComposeUiTest {
            val items = items(AppTab.Updates)

            assertTrue(items.first { it.key == "library" }.dot)
            assertEquals("Updates", items.first { it.key == "library" }.label)
        }

    @Test
    fun `a tab with no partner has no dot`() =
        runComposeUiTest {
            assertFalse(items(AppTab.Browse).first { it.key == "browse" }.dot)
        }
}
