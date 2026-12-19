package app.inkstone.ui.app.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.settings.network.security.SiteVerifier
import org.koin.compose.koinInject

// A site behind a security check (Cloudflare and the like) is first tried in the hidden browser. When that is not enough, the
// person passes the check once in a visible window, and the page asks again. Inkstone never answers a check for them.

/** The site whose check stopped this request, or null for any other failure. */
internal fun ScreenError?.checkOrigin(): String? = this?.challengeOrigin?.takeIf { kind == ErrorKind.Challenge }

/** The site's name for the words around the button. */
internal fun siteName(origin: String): String = origin.substringAfter("://").substringBefore('/').removePrefix("www.")

internal const val PASS_CHECK = "Pass the check"

internal fun checkWords(origin: String): String =
    "${siteName(origin)} wants to be sure you are a person. Pass its check once in the window that opens, and this loads again."

/** Opens the site's window for its check, then calls [onCleared] when it cleared. Null when [origin] is null. */
@Composable
internal fun rememberPassCheck(
    origin: String?,
    onCleared: () -> Unit,
): (() -> Unit)? {
    if (origin == null) return null
    val verifier = koinInject<SiteVerifier>()
    val scope = rememberCoroutineScope()
    var busy by remember(origin) { mutableStateOf(false) }
    return {
        if (!busy) {
            busy = true
            scope.launch {
                val cleared = runCatching { verifier.verify(origin) }.getOrDefault(false)
                busy = false
                if (cleared) onCleared()
            }
        }
    }
}
