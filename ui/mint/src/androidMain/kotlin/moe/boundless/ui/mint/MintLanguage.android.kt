package moe.boundless.ui.mint

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

private val deviceLocale: Locale = Locale.getDefault()

// A configuration change can put the system's locale back as the default; reading the configuration redoes the choice after one.
@Composable
public actual fun holdProcessLanguage(code: String?): Any {
    val configuration = LocalConfiguration.current
    val wanted = code?.let(Locale::forLanguageTag) ?: configuration.locales[0] ?: deviceLocale
    if (Locale.getDefault() != wanted) Locale.setDefault(wanted)
    return configuration
}
