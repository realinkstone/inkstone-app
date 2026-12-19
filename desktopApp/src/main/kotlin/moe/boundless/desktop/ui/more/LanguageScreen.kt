package moe.boundless.desktop.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import moe.boundless.core.preferences.AppLanguagePreferences
import moe.boundless.desktop.ui.LocalKoinOrNull
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.ui.app.settings.languages.DEVICE_LANGUAGE_ID
import moe.boundless.ui.app.settings.languages.LanguagesScreen
import moe.boundless.ui.app.settings.languages.appLanguageOptions

/** Languages: the window redraws in the chosen one at once. */
@Composable
internal fun LanguageScreen() {
    val preferences = LocalKoinOrNull.current?.getOrNull<AppLanguagePreferences>()
    val scope = rememberCoroutineScope()
    val stored by remember(preferences) { preferences?.language ?: flowOf(null) }.collectAsState(null)
    SettingsMintPage { padding, animate, onBack ->
        LanguagesScreen(
            appLanguageOptions(),
            stored ?: DEVICE_LANGUAGE_ID,
            { id -> scope.launch { preferences?.setLanguage(id.takeUnless { it == DEVICE_LANGUAGE_ID }) } },
            onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}
