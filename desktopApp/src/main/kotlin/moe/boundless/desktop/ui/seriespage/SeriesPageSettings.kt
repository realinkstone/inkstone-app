package moe.boundless.desktop.ui.seriespage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.series.SeriesPageEvent
import moe.boundless.feature.settings.series.SeriesPageViewModel
import moe.boundless.ui.app.settings.series.SeriesPageScreen as MintSeriesPageScreen

/** The Series Page settings: the shared Mint screen. */
@Composable
internal fun SeriesPageSettingsScreen() {
    val holder = rememberHolder<SeriesPageViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SeriesPageEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintSeriesPageScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
