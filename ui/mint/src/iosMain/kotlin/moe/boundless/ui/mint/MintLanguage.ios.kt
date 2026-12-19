package moe.boundless.ui.mint

import androidx.compose.runtime.Composable
import platform.Foundation.NSUserDefaults

// The Swift side writes the same list when it applies a choice; writing it here keeps a Compose only choice whole.
@Composable
public actual fun holdProcessLanguage(code: String?): Any {
    val defaults = NSUserDefaults.standardUserDefaults
    val now = (defaults.arrayForKey(KEY)?.firstOrNull() as? String)
    if (code == null) {
        if (now != null) defaults.removeObjectForKey(KEY)
    } else if (now != code) {
        defaults.setObject(listOf(code), KEY)
    }
    return Unit
}

private const val KEY = "AppleLanguages"
