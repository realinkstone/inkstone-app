package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.feature.settings.notifications.NotificationPermissionState
import moe.boundless.feature.settings.notifications.NotificationsEvent
import moe.boundless.feature.settings.notifications.NotificationsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.notifications_device
import moe.boundless.ui.app.resources.notifications_device_settings
import moe.boundless.ui.app.resources.notifications_guide
import moe.boundless.ui.app.resources.notifications_guide_summary
import moe.boundless.ui.app.resources.notifications_open
import moe.boundless.ui.app.resources.notifications_permission_allowed
import moe.boundless.ui.app.resources.notifications_permission_denied
import moe.boundless.ui.app.resources.notifications_permission_unknown
import moe.boundless.ui.app.resources.notifications_push
import moe.boundless.ui.app.resources.notifications_push_note
import moe.boundless.ui.app.resources.notifications_status
import moe.boundless.ui.app.resources.notifications_status_available
import moe.boundless.ui.app.resources.notifications_status_unavailable
import moe.boundless.ui.app.resources.notifications_status_unavailable_body
import moe.boundless.ui.app.resources.notifications_streak
import moe.boundless.ui.app.resources.notifications_streak_label
import moe.boundless.ui.app.resources.notifications_streak_note
import moe.boundless.ui.app.resources.notifications_title
import moe.boundless.ui.app.resources.notifications_weekly
import moe.boundless.ui.app.resources.notifications_weekly_label
import moe.boundless.ui.app.resources.notifications_weekly_note
import moe.boundless.ui.app.resources.notifications_weekly_progress
import moe.boundless.ui.app.resources.notifications_weekly_target
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.app.settings.MintStepperRow
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import org.jetbrains.compose.resources.stringResource

/** The Notifications page in Mint: the system's permission and the reminders. [showPush] is false where there is no push channel. */
@Composable
public fun NotificationsScreen(
    state: NotificationsUiState,
    onEvent: (NotificationsEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    showPush: Boolean = true,
) {
    // The desktop has no push channel and shows no reminders.
    val desktop = LocalMintDesktop.current
    Box(modifier.fillMaxSize().testTag("notifications_list")) {
        MintSettingsPage(stringResource(Res.string.notifications_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            if (showPush && !desktop) {
                MintSection(stringResource(Res.string.notifications_status))
                MintLineRow(
                    stringResource(
                        if (state.pushAvailable) Res.string.notifications_status_available else Res.string.notifications_status_unavailable,
                    ),
                    Modifier.testTag("notifications_status"),
                    note = if (state.pushAvailable) null else stringResource(Res.string.notifications_status_unavailable_body),
                )
            }
            MintSection(stringResource(Res.string.notifications_device))
            MintLineRow(
                stringResource(Res.string.notifications_device_settings),
                note = permissionText(state.permission),
            ) {
                MintTextAction(stringResource(Res.string.notifications_open), {
                    onEvent(NotificationsEvent.OpenSystemSettings)
                }, Modifier.testTag("notifications_device_settings"))
            }
            if (state.hasBackgroundGuide) {
                MintLineRow(
                    stringResource(Res.string.notifications_guide),
                    note = stringResource(Res.string.notifications_guide_summary),
                ) {
                    MintTextAction(stringResource(Res.string.notifications_open), {
                        onEvent(NotificationsEvent.OpenBackgroundGuide)
                    }, Modifier.testTag("notifications_guide"))
                }
            }
            if (showPush && !desktop) {
                MintSection(stringResource(Res.string.notifications_push))
                MintToggleRow(
                    stringResource(Res.string.notifications_push),
                    state.pushEnabled,
                    { if (state.pushAvailable && !state.busy) onEvent(NotificationsEvent.SetPush(it)) },
                    Modifier.testTag("notifications_push"),
                )
                MintBody(stringResource(Res.string.notifications_push_note), color = MintColors.Dim)
            }
            if (!desktop) {
                MintSection(stringResource(Res.string.notifications_streak))
                MintToggleRow(
                    stringResource(Res.string.notifications_streak_label),
                    state.streakEnabled,
                    { if (!state.busy) onEvent(NotificationsEvent.SetStreak(it)) },
                    Modifier.testTag("notifications_streak"),
                )
                MintBody(stringResource(Res.string.notifications_streak_note), color = MintColors.Dim)
                MintSection(stringResource(Res.string.notifications_weekly))
                MintToggleRow(
                    stringResource(Res.string.notifications_weekly_label),
                    state.weeklyGoalEnabled,
                    { if (!state.busy) onEvent(NotificationsEvent.SetWeeklyGoal(it)) },
                    Modifier.testTag("notifications_weekly"),
                )
                MintStepperRow(
                    stringResource(Res.string.notifications_weekly_target),
                    state.chaptersPerWeek,
                    1..50,
                    { onEvent(NotificationsEvent.SetChaptersPerWeek(it)) },
                    note = stringResource(Res.string.notifications_weekly_progress, state.completedThisWeek),
                    tag = "notifications_target",
                )
                MintBody(stringResource(Res.string.notifications_weekly_note), color = MintColors.Dim)
            }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(NotificationsEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

@Composable
private fun permissionText(state: NotificationPermissionState): String =
    stringResource(
        when (state) {
            NotificationPermissionState.Allowed -> Res.string.notifications_permission_allowed
            NotificationPermissionState.Denied -> Res.string.notifications_permission_denied
            NotificationPermissionState.Unknown -> Res.string.notifications_permission_unknown
        },
    )
