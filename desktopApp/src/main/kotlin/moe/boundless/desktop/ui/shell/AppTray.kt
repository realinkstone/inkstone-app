package moe.boundless.desktop.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import kotlinx.coroutines.launch
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.desktop.platform.DownloadPresence
import moe.boundless.desktop.platform.WindowCommands
import moe.boundless.desktop.ui.common.Tr

/** The sentence a check for updates ends with, for the tray notification. */
internal fun updateCheckText(result: UpdateCheckResult): String =
    when (result.status) {
        AppUpdateStatus.Available -> "Version ${result.update?.version.orEmpty()} is available. Download it from the Inkstone website."
        AppUpdateStatus.UpToDate -> "You have the newest version."
        AppUpdateStatus.Failed -> "The check did not finish. Try again later."
    }

/** The tooltip of the tray icon. */
internal fun trayTooltip(presence: DownloadPresence): String =
    when {
        presence.chapters > 1 -> "Inkstone: downloading ${presence.chapters} chapters"
        presence.chapters == 1 -> "Inkstone: downloading 1 chapter"
        else -> "Inkstone"
    }

/**
 * The icon in the notification area while chapters download or the window waits in the tray: a click shows the window, and the menu
 * offers Show, Check for updates and Quit. A shell without a tray shows nothing.
 */
@Composable
internal fun ApplicationScope.AppTray(
    presence: DownloadPresence,
    icon: Painter,
    commands: WindowCommands,
    checkForUpdates: suspend () -> UpdateCheckResult,
) {
    if (!isTraySupported) return
    val state = rememberTrayState()
    val scope = rememberCoroutineScope()
    Tray(
        icon = icon,
        state = state,
        tooltip = trayTooltip(presence),
        onAction = commands::showWindow,
        menu = {
            Item(Tr.t("Show Inkstone"), onClick = commands::showWindow)
            Item(Tr.t("Check for updates"), onClick = {
                scope.launch { state.sendNotification(Notification("Inkstone", updateCheckText(checkForUpdates()))) }
            })
            Separator()
            Item(Tr.t("Quit"), onClick = commands::quitApp)
        },
    )
}
