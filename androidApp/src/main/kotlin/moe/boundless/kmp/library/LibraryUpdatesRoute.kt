package moe.boundless.kmp.library

import android.text.format.DateUtils
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.library.LibraryUpdatesViewModel
import moe.boundless.kmp.library.updatespage.rememberNotificationAccess
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.library.LibraryUpdatesScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * The Library Updates page, pushed over the shell: connects the shared [LibraryUpdatesViewModel] to the shared Mint
 * [LibraryUpdatesScreen]. Turning Auto-Check on asks for the notification permission once, through [rememberNotificationAccess]
 * (Android 13 and later); a refusal leaves the checks on and the page says that notifications are off.
 */
@Composable
fun LibraryUpdatesRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<LibraryUpdatesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val access = rememberNotificationAccess()
    val context = LocalContext.current
    val onEvent: (LibraryUpdatesEvent) -> Unit =
        remember(viewModel, access) {
            { event ->
                viewModel.onEvent(event)
                if (event is LibraryUpdatesEvent.SetAutoCheck && event.enabled) access.askOnce()
            }
        }
    MintHost {
        LibraryUpdatesScreen(
            state = state,
            notificationsOn = access.canPost,
            onEvent = onEvent,
            onBack = onBack,
            onOpenSystemSettings = access.openSettings,
            stamp = { millis ->
                DateUtils.formatDateTime(
                    context,
                    millis,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
                )
            },
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = !rememberReduceMotion(),
        )
    }
}
