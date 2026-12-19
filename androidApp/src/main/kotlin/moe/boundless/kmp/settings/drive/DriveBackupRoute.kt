package moe.boundless.kmp.settings.drive

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.backup.drive.DriveBackupEvent
import moe.boundless.feature.backup.drive.DriveBackupViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.DriveBackupScreen
import org.koin.compose.viewmodel.koinViewModel

private const val TIME_FLAGS = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH

/** The Google Drive backup page over the shared Mint [DriveBackupScreen]: sign in with the reader's own Google account, back up, restore. */
@Composable
fun DriveBackupRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<DriveBackupViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (DriveBackupEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val context = LocalContext.current
    MintPage { padding, animate ->
        DriveBackupScreen(
            state,
            onEvent,
            formatTime = { text -> text.toLongOrNull()?.let { DateUtils.formatDateTime(context, it, TIME_FLAGS) }.orEmpty() },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}
