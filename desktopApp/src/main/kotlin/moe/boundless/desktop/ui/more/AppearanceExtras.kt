package moe.boundless.desktop.ui.more

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MonoLabel

/** The Browse layout choice, which only this app shows here. */
@Composable
internal fun ColumnScope.AppearanceExtras(
    state: AppearanceUiState,
    send: (AppearanceEvent) -> Unit,
) {
    val layout = state.settings.browseLayout
    MintSection(AppearanceText.INTERFACE)
    MonoLabel(AppearanceText.BROWSE_LAYOUT, Modifier.padding(top = 14.dp, bottom = 4.dp), MintColors.Body)
    MintChoices(BrowseLayout.entries, layout, { it.label() }, { send(AppearanceEvent.SetBrowseLayout(it)) })
    MintBody(layout.note(), Modifier.padding(top = 6.dp), color = MintColors.Dim)
}

private fun BrowseLayout.label(): String =
    when (this) {
        BrowseLayout.Sectioned -> AppearanceText.LAYOUT_LIST
        BrowseLayout.TopBar -> AppearanceText.LAYOUT_TOP_BAR
    }

private fun BrowseLayout.note(): String =
    when (this) {
        BrowseLayout.Sectioned -> AppearanceText.LAYOUT_LIST_NOTE
        BrowseLayout.TopBar -> AppearanceText.LAYOUT_TOP_BAR_NOTE
    }
