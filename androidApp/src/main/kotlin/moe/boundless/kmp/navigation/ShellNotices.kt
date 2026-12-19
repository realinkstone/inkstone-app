package moe.boundless.kmp.navigation

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.feature.shell.ShellNotice
import moe.boundless.feature.shell.ShellNoticeKind
import moe.boundless.kmp.R

/** How long "Press back again to exit" stays: the length of the window the holder gives the second press. */
internal const val EXIT_NOTICE_MILLIS: Long = 2_000L

/**
 * Shows the shell's notices as snackbars of the tab scaffold, because only the tabs raise them. [onShown] takes a notice at once, so
 * a recomposition or a return from a pushed page never shows it twice, and the snackbar runs in a scope that taking it does not cancel.
 */
@Composable
internal fun ShellNoticeEffect(
    notice: ShellNotice?,
    hostState: SnackbarHostState,
    onShown: (Long) -> Unit,
    onOpenNavigationSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pressBackAgain = stringResource(R.string.nav_press_back_again)
    val sidebarHidden = stringResource(R.string.nav_sidebar_hidden)
    val settingsAction = stringResource(R.string.nav_sidebar_hidden_action)
    val currentShown by rememberUpdatedState(onShown)
    val currentOpen by rememberUpdatedState(onOpenNavigationSettings)
    LaunchedEffect(notice?.id) {
        val shown = notice ?: return@LaunchedEffect
        currentShown(shown.id)
        when (shown.kind) {
            ShellNoticeKind.PressBackAgainToExit -> {
                scope.launch { showExitQuestion(hostState, pressBackAgain) }
            }

            ShellNoticeKind.SidebarHidden -> {
                scope.launch {
                    if (showSidebarHidden(hostState, sidebarHidden, settingsAction)) currentOpen()
                }
            }
        }
    }
}

/**
 * Asks the exit question and takes it away when the second press window ends. A notice on screen is hidden first, as the Flutter
 * shell does, so two never queue.
 */
internal suspend fun showExitQuestion(
    hostState: SnackbarHostState,
    message: String,
) {
    hostState.currentSnackbarData?.dismiss()
    coroutineScope {
        val timer =
            launch {
                delay(EXIT_NOTICE_MILLIS)
                hostState.dismissIfShowing(message)
            }
        hostState.showSnackbar(message, duration = SnackbarDuration.Indefinite)
        timer.cancel()
    }
}

/** Tells the reader the sidebar is hidden, with a way to the Navigation page. True when they took it. */
internal suspend fun showSidebarHidden(
    hostState: SnackbarHostState,
    message: String,
    actionLabel: String,
): Boolean {
    hostState.currentSnackbarData?.dismiss()
    val result = hostState.showSnackbar(message, actionLabel = actionLabel, duration = SnackbarDuration.Short)
    return result == SnackbarResult.ActionPerformed
}

/** Dismisses the snackbar on screen only when it says [message], so a timer never takes away a later notice. */
internal fun SnackbarHostState.dismissIfShowing(message: String) {
    currentSnackbarData?.takeIf { it.visuals.message == message }?.dismiss()
}
