package moe.boundless.ui.mint

import androidx.compose.runtime.Composable
import java.util.Locale

private val deviceLocale: Locale = Locale.getDefault()

@Composable
public actual fun holdProcessLanguage(code: String?): Any {
    val wanted = code?.let(Locale::forLanguageTag) ?: deviceLocale
    if (Locale.getDefault() != wanted) Locale.setDefault(wanted)
    return Unit
}
