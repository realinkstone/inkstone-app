package moe.boundless.kmp.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.shell.MintLaunchTabs

/**
 * The launch ledger over the app: the gold R and the reader's [tabs], lit in turn until [ready]. [animate] is the saved Launch Animation
 * choice, null until read; off, or under [reduceMotion], the ledger stands still and fades once the app is there. [content] is composed
 * from the first frame, so its state is kept. It plays once per launch.
 */
@Composable
internal fun BootSplash(
    ready: Boolean,
    tabs: List<AppTab>,
    animate: Boolean?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var done by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxSize()) {
        content()
        if (!done) {
            MintHost {
                MintLaunchTabs(
                    tabs = if (ready) tabs else emptyList(),
                    ready = ready && animate != null,
                    animate = animate != false && !reduceMotion,
                    product = "Reader",
                    onDone = { done = true },
                )
            }
        }
    }
}
