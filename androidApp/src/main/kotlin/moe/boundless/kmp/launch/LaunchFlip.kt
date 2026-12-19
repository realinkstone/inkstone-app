package moe.boundless.kmp.launch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.preferences.AppearancePreferences
import org.koin.mp.KoinPlatform

/** The saved Launch Animation choice, or null until the store has been read. */
@Composable
internal fun rememberLaunchFlip(): State<Boolean?> {
    val koin = remember { KoinPlatform.getKoin() }
    val flow =
        remember(koin) {
            koin
                .get<AppearancePreferences>()
                .settings
                .map<_, Boolean?> { it.launchFlip }
                .distinctUntilChanged()
        }
    return flow.collectAsStateWithLifecycle(initialValue = null)
}
