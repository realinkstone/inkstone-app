package moe.boundless.kmp.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.boundless.core.preferences.AppLanguagePreferences
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.languages.DEVICE_LANGUAGE_ID
import moe.boundless.ui.app.settings.languages.LanguagesScreen
import moe.boundless.ui.app.settings.languages.appLanguageOptions
import org.koin.compose.koinInject

/** Languages: the app redraws in the chosen one at once. */
@Composable
internal fun LanguageRoute(onBack: () -> Unit) {
    val preferences = koinInject<AppLanguagePreferences>()
    val scope = rememberCoroutineScope()
    val stored by preferences.language.collectAsStateWithLifecycle(null)
    MintPage { padding, animate ->
        LanguagesScreen(
            appLanguageOptions(),
            stored ?: DEVICE_LANGUAGE_ID,
            { id -> scope.launch { preferences.setLanguage(id.takeUnless { it == DEVICE_LANGUAGE_ID }) } },
            onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}
