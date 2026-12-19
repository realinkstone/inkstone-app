package moe.boundless.desktop.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.shell.LocalReduceMotion

/** The room a pushed Mint settings page keeps above and below its list. */
internal val MintPagePadding = PaddingValues(top = 28.dp, bottom = 32.dp)

/** A pushed settings page: the Mint host, the page padding, whether to animate, and a back that pops the page. */
@Composable
internal fun SettingsMintPage(content: @Composable (padding: PaddingValues, animate: Boolean, onBack: () -> Unit) -> Unit) {
    val navigator = LocalNavigator.current
    MintHost { content(MintPagePadding, !LocalReduceMotion.current) { navigator.pop() } }
}
