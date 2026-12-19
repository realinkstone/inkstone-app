package moe.boundless.ui.app.browse

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.browse.catalog.CatalogKind
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class KindToggleTest {
    @Test
    fun `All Sources picks a kind and picks it again for both`() =
        runComposeUiTest {
            val sent = Sent<CatalogKind>()
            mint { BrowseBar("Browse", null, kind = CatalogKind.Comics, onKind = sent.send) }
            onNodeWithTag(BrowseTags.kind("Novels")).performClick()
            onNodeWithTag(BrowseTags.kind("Comics")).performClick()
            assertEquals(listOf(CatalogKind.Novels, CatalogKind.All), sent.all)
        }

    @Test
    fun `a source of both kinds switches and never asks for both`() =
        runComposeUiTest {
            val sent = Sent<CatalogKind>()
            mint { BrowseBar("AsuraScans", null, kind = CatalogKind.Comics, onKind = sent.send, kindAllowsAll = false) }
            onNodeWithTag(BrowseTags.kind("Comics")).performClick()
            onNodeWithTag(BrowseTags.kind("Novels")).performClick()
            assertEquals(listOf(CatalogKind.Novels), sent.all)
        }
}
