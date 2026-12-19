package moe.boundless.ui.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.ui.mint.MintLaunch
import org.jetbrains.compose.resources.stringResource

/** The launch ledger over the reader's own [tabs], empty until the shell has read them. See [MintLaunch]. */
@Composable
public fun MintLaunchTabs(
    tabs: List<AppTab>,
    ready: Boolean,
    animate: Boolean,
    product: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = tabs.map { stringResource(it.label()) }
    MintLaunch(rows, ready, animate, product, onDone, modifier)
}
