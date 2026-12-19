package moe.boundless.kmp.settings.permissions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.permissions.PermissionsEvent
import moe.boundless.feature.settings.permissions.PermissionsViewModel
import moe.boundless.kmp.permissions.AndroidPermissionsPlatform
import moe.boundless.kmp.reminders.AndroidNotificationsPlatform
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.PermissionsScreen
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * The Permissions page over the shared Mint [PermissionsScreen]. It reads again whenever the app comes back to the front, so a
 * switch the reader just changed in the system settings shows at once.
 */
@Composable
fun PermissionsRoute(
    onBack: () -> Unit,
    onOpenDownloadsFolder: () -> Unit,
) {
    val viewModel = koinViewModel<PermissionsViewModel>()
    val platform = koinInject<AndroidPermissionsPlatform>()
    val notifications = koinInject<AndroidNotificationsPlatform>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (PermissionsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { platform.onPermissionResult() }
    SideEffect { platform.requestLauncher = { permission -> launcher.launch(permission) } }
    DisposableEffect(platform) { onDispose { platform.requestLauncher = null } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onEvent(PermissionsEvent.Resumed) }
    MintPage { padding, animate ->
        PermissionsScreen(
            state,
            onEvent,
            onOpenDownloadsFolder,
            onBack,
            contentPadding = padding,
            animate = animate,
            onOpenGuide = notifications::openBackgroundGuide,
        )
    }
}
