package moe.boundless.kmp.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Runs [block] each time the page comes back to the front. The first resume counts only when [loaded]: a holder that survived a
 * tab switch has rows to refresh, a fresh one is still loading.
 */
@Composable
internal fun OnReturn(
    loaded: Boolean = false,
    block: () -> Unit,
) {
    val latest by rememberUpdatedState(block)
    val isLoaded by rememberUpdatedState(loaded)
    val seen = remember { booleanArrayOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (seen[0] || isLoaded) latest()
        seen[0] = true
    }
}
