package moe.boundless.kmp.settings.tracking

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.tracking.screen.TrackingEvent
import moe.boundless.feature.tracking.screen.TrackingViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.TrackingScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Tracking page over the shared Mint [TrackingScreen]: which trackers are connected, and signing in and out. */
@Composable
fun TrackingRoute(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenLibrary: (TrackerId) -> Unit,
) {
    val viewModel = koinViewModel<TrackingViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    MintPage { padding, animate ->
        TrackingScreen(
            state,
            viewModel::onEvent,
            openUrl = { url ->
                if (!openInBrowser(context, url)) {
                    Toast.makeText(context, R.string.tracking_no_browser, Toast.LENGTH_LONG).show()
                    viewModel.onEvent(TrackingEvent.CancelConnecting)
                }
            },
            openAccount = onOpenAccount,
            openLibrary = onOpenLibrary,
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}

/** Opens [url] in the browser. False when no browser is installed. */
internal fun openInBrowser(
    context: Context,
    url: String,
): Boolean =
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

/**
 * Opens [url] in a browser app, never in this one: the selector finds the app the system browses with, so a page of boundless.moe
 * that this app answers as a link cannot come straight back to it. Any app that views the address is the fallback.
 */
internal fun openInBrowserApp(
    context: Context,
    url: String,
): Boolean {
    val view =
        Intent(Intent.ACTION_VIEW, url.toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply { selector = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER) }
    return try {
        context.startActivity(view)
        true
    } catch (e: ActivityNotFoundException) {
        openInBrowser(context, url)
    }
}
