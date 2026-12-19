package moe.boundless.kmp.settings.notifications

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.notifications.NotificationsEvent
import moe.boundless.feature.settings.notifications.NotificationsViewModel
import moe.boundless.kmp.reminders.AndroidNotificationsPlatform
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.NotificationsScreen
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The Notifications page over the shared Mint [NotificationsScreen]; turning a reminder on asks for the system permission first. */
@Composable
fun NotificationsRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<NotificationsViewModel>()
    val platform = koinInject<AndroidNotificationsPlatform>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (NotificationsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { platform.onPermissionResult() }
    SideEffect { platform.requestLauncher = { permission -> launcher.launch(permission) } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onEvent(NotificationsEvent.Resumed) }
    MintPage { padding, animate -> NotificationsScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
