package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.feature.settings.permissions.PermissionAction
import moe.boundless.feature.settings.permissions.PermissionId
import moe.boundless.feature.settings.permissions.PermissionItem
import moe.boundless.feature.settings.permissions.PermissionRules
import moe.boundless.feature.settings.permissions.PermissionStatus
import moe.boundless.feature.settings.permissions.PermissionTone
import moe.boundless.feature.settings.permissions.PermissionsEvent
import moe.boundless.feature.settings.permissions.PermissionsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.notifications_guide
import moe.boundless.ui.app.resources.notifications_guide_summary
import moe.boundless.ui.app.resources.notifications_open
import moe.boundless.ui.app.resources.permissions_action_allow
import moe.boundless.ui.app.resources.permissions_action_choose_folder
import moe.boundless.ui.app.resources.permissions_action_open_settings
import moe.boundless.ui.app.resources.permissions_body_background
import moe.boundless.ui.app.resources.permissions_body_biometrics
import moe.boundless.ui.app.resources.permissions_body_camera
import moe.boundless.ui.app.resources.permissions_body_downloadfolder
import moe.boundless.ui.app.resources.permissions_body_icloud
import moe.boundless.ui.app.resources.permissions_body_installupdates
import moe.boundless.ui.app.resources.permissions_body_liveupdates
import moe.boundless.ui.app.resources.permissions_body_mobiledata
import moe.boundless.ui.app.resources.permissions_body_notifications
import moe.boundless.ui.app.resources.permissions_body_photos
import moe.boundless.ui.app.resources.permissions_name_background
import moe.boundless.ui.app.resources.permissions_name_biometrics
import moe.boundless.ui.app.resources.permissions_name_camera
import moe.boundless.ui.app.resources.permissions_name_downloadfolder
import moe.boundless.ui.app.resources.permissions_name_icloud
import moe.boundless.ui.app.resources.permissions_name_installupdates
import moe.boundless.ui.app.resources.permissions_name_liveupdates
import moe.boundless.ui.app.resources.permissions_name_mobiledata
import moe.boundless.ui.app.resources.permissions_name_notifications
import moe.boundless.ui.app.resources.permissions_name_photos
import moe.boundless.ui.app.resources.permissions_status_allowed
import moe.boundless.ui.app.resources.permissions_status_cant_open
import moe.boundless.ui.app.resources.permissions_status_limited
import moe.boundless.ui.app.resources.permissions_status_not_asked
import moe.boundless.ui.app.resources.permissions_status_not_ready
import moe.boundless.ui.app.resources.permissions_status_not_set_up
import moe.boundless.ui.app.resources.permissions_status_not_signed_in
import moe.boundless.ui.app.resources.permissions_status_off
import moe.boundless.ui.app.resources.permissions_status_on
import moe.boundless.ui.app.resources.permissions_status_ready
import moe.boundless.ui.app.resources.permissions_status_restricted
import moe.boundless.ui.app.resources.permissions_status_signed_in
import moe.boundless.ui.app.resources.permissions_summary_attention
import moe.boundless.ui.app.resources.permissions_summary_set
import moe.boundless.ui.app.resources.permissions_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The Permissions page in Mint: each thing the app uses, what it is for, its state, and the one button that fixes it. */
@Composable
public fun PermissionsScreen(
    state: PermissionsUiState,
    onEvent: (PermissionsEvent) -> Unit,
    onChooseFolder: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    onOpenGuide: (() -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().testTag("permissions_list")) {
        MintSettingsPage(stringResource(Res.string.permissions_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintLineRow(
                if (state.attention == 0) {
                    stringResource(Res.string.permissions_summary_set)
                } else {
                    stringResource(Res.string.permissions_summary_attention, state.attention)
                },
                Modifier.testTag("permissions_summary"),
            )
            for (item in state.items) {
                PermissionBlock(item, state.busy, onEvent, onChooseFolder)
            }
            if (onOpenGuide != null) {
                MintLineRow(
                    stringResource(Res.string.notifications_guide),
                    Modifier.testTag("permissions_guide"),
                    note = stringResource(Res.string.notifications_guide_summary),
                ) {
                    MintTextAction(stringResource(Res.string.notifications_open), onOpenGuide)
                }
            }
        }
    }
}

@Composable
private fun PermissionBlock(
    item: PermissionItem,
    busy: Boolean,
    onEvent: (PermissionsEvent) -> Unit,
    onChooseFolder: () -> Unit,
) {
    val name = item.id.name.lowercase()
    Box(Modifier.fillMaxWidth().testTag("permissions_row_$name")) {
        Column {
            MintLineRow(stringResource(titleOf(item.id)))
            MintBody(stringResource(bodyOf(item.id)), color = MintColors.Dim)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MonoLabel(stringResource(statusOf(item.id, item.status)), color = toneColor(PermissionRules.tone(item.status)))
                val action = actionOf(item.action)
                if (action != null) {
                    MintTextAction(
                        stringResource(action),
                        {
                            when (item.action) {
                                PermissionAction.Allow -> onEvent(PermissionsEvent.Request(item.id))
                                PermissionAction.OpenSettings -> onEvent(PermissionsEvent.OpenSettings(item.id))
                                PermissionAction.ChooseFolder -> onChooseFolder()
                                PermissionAction.NoAction -> Unit
                            }
                        },
                        Modifier.testTag("permissions_action_$name"),
                        enabled = !busy,
                    )
                }
            }
        }
    }
}

private fun toneColor(tone: PermissionTone): Color =
    when (tone) {
        PermissionTone.Good -> MintColors.Bone
        PermissionTone.Caution -> MintColors.Gold
        PermissionTone.Bad -> MintColors.ErrorInk
        PermissionTone.Neutral -> MintColors.Dim
    }

private fun titleOf(id: PermissionId): StringResource =
    when (id) {
        PermissionId.Notifications -> Res.string.permissions_name_notifications
        PermissionId.LiveUpdates -> Res.string.permissions_name_liveupdates
        PermissionId.Background -> Res.string.permissions_name_background
        PermissionId.InstallUpdates -> Res.string.permissions_name_installupdates
        PermissionId.MobileData -> Res.string.permissions_name_mobiledata
        PermissionId.DownloadFolder -> Res.string.permissions_name_downloadfolder
        PermissionId.ICloud -> Res.string.permissions_name_icloud
        PermissionId.Biometrics -> Res.string.permissions_name_biometrics
        PermissionId.Photos -> Res.string.permissions_name_photos
        PermissionId.Camera -> Res.string.permissions_name_camera
    }

private fun bodyOf(id: PermissionId): StringResource =
    when (id) {
        PermissionId.Notifications -> Res.string.permissions_body_notifications
        PermissionId.LiveUpdates -> Res.string.permissions_body_liveupdates
        PermissionId.Background -> Res.string.permissions_body_background
        PermissionId.InstallUpdates -> Res.string.permissions_body_installupdates
        PermissionId.MobileData -> Res.string.permissions_body_mobiledata
        PermissionId.DownloadFolder -> Res.string.permissions_body_downloadfolder
        PermissionId.ICloud -> Res.string.permissions_body_icloud
        PermissionId.Biometrics -> Res.string.permissions_body_biometrics
        PermissionId.Photos -> Res.string.permissions_body_photos
        PermissionId.Camera -> Res.string.permissions_body_camera
    }

private fun statusOf(
    id: PermissionId,
    status: PermissionStatus,
): StringResource =
    when (status) {
        PermissionStatus.Granted -> {
            when (id) {
                PermissionId.LiveUpdates, PermissionId.Background, PermissionId.MobileData -> Res.string.permissions_status_on
                PermissionId.Biometrics, PermissionId.DownloadFolder -> Res.string.permissions_status_ready
                PermissionId.ICloud -> Res.string.permissions_status_signed_in
                else -> Res.string.permissions_status_allowed
            }
        }

        PermissionStatus.NotAsked -> {
            Res.string.permissions_status_not_asked
        }

        PermissionStatus.Denied -> {
            Res.string.permissions_status_off
        }

        PermissionStatus.Limited -> {
            Res.string.permissions_status_limited
        }

        PermissionStatus.Restricted -> {
            Res.string.permissions_status_restricted
        }

        PermissionStatus.NotReady -> {
            when (id) {
                PermissionId.Biometrics -> Res.string.permissions_status_not_set_up
                PermissionId.DownloadFolder -> Res.string.permissions_status_cant_open
                PermissionId.ICloud -> Res.string.permissions_status_not_signed_in
                else -> Res.string.permissions_status_not_ready
            }
        }
    }

private fun actionOf(action: PermissionAction): StringResource? =
    when (action) {
        PermissionAction.Allow -> Res.string.permissions_action_allow
        PermissionAction.OpenSettings -> Res.string.permissions_action_open_settings
        PermissionAction.ChooseFolder -> Res.string.permissions_action_choose_folder
        PermissionAction.NoAction -> null
    }
