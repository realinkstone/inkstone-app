package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import moe.boundless.feature.downloads.folder.DownloadsFolderEvent
import moe.boundless.feature.downloads.folder.DownloadsFolderUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.downloadsfolder_app_storage
import moe.boundless.ui.app.resources.downloadsfolder_choose
import moe.boundless.ui.app.resources.downloadsfolder_choose_note
import moe.boundless.ui.app.resources.downloadsfolder_fell_back
import moe.boundless.ui.app.resources.downloadsfolder_in_use
import moe.boundless.ui.app.resources.downloadsfolder_move
import moe.boundless.ui.app.resources.downloadsfolder_move_note
import moe.boundless.ui.app.resources.downloadsfolder_moving
import moe.boundless.ui.app.resources.downloadsfolder_title
import moe.boundless.ui.app.resources.downloadsfolder_use_app
import moe.boundless.ui.app.resources.downloadsfolder_use_app_note
import moe.boundless.ui.app.resources.downloadsfolder_your_folder
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** A folder the platform offers by path (Android's app folder and each storage volume), with its words. */
public class DownloadsVolume(
    public val path: String,
    public val title: String,
    public val note: String,
)

/**
 * The Download location page in Mint: where saved chapters are kept, and the way to move them to a folder the platform lets the app
 * reach. [onChooseFolder] opens the platform's folder picker; [onUseAppStorage] tells it the move back to the app's folder began.
 */
@Composable
public fun DownloadsFolderScreen(
    state: DownloadsFolderUiState,
    onEvent: (DownloadsFolderEvent) -> Unit,
    onChooseFolder: () -> Unit,
    onUseAppStorage: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    volumes: List<DownloadsVolume> = emptyList(),
    volumesNote: String? = null,
) {
    val moving = state.moving
    Box(modifier.fillMaxSize().testTag("downloadsfolder_screen")) {
        MintSettingsPage(stringResource(Res.string.downloadsfolder_title), onBack, Modifier, contentPadding, animate) {
            MintSection(stringResource(Res.string.downloadsfolder_in_use))
            MintLineRow(
                stringResource(if (state.isDefault) Res.string.downloadsfolder_app_storage else Res.string.downloadsfolder_your_folder),
                note = state.current,
            )
            if (state.fellBack) MintBody(stringResource(Res.string.downloadsfolder_fell_back), color = MintColors.Dim)
            MintSection(stringResource(Res.string.downloadsfolder_move))
            if (volumes.isNotEmpty()) {
                Volumes(volumes, state, onEvent)
                if (volumesNote != null) MintBody(volumesNote, color = MintColors.Dim)
            } else {
                if (moving == null) {
                    MintActionRow(
                        stringResource(Res.string.downloadsfolder_choose),
                        onChooseFolder,
                        Modifier.testTag("downloadsfolder_choose"),
                        note = stringResource(Res.string.downloadsfolder_choose_note),
                    )
                } else {
                    MintLineRow(
                        stringResource(Res.string.downloadsfolder_moving, (moving * 100).toInt()),
                        note = stringResource(Res.string.downloadsfolder_choose_note),
                    ) { MintSpinner() }
                }
                if (!state.isDefault) {
                    MintActionRow(
                        stringResource(Res.string.downloadsfolder_use_app),
                        {
                            onUseAppStorage()
                            onEvent(DownloadsFolderEvent.UseDefault)
                        },
                        Modifier.testTag("downloadsfolder_use_app"),
                        enabled = moving == null,
                        note = stringResource(Res.string.downloadsfolder_use_app_note),
                    )
                }
            }
            if (volumes.isEmpty()) MintBody(stringResource(Res.string.downloadsfolder_move_note), color = MintColors.Dim)
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { onEvent(DownloadsFolderEvent.DismissMessage) },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

@Composable
private fun Volumes(
    volumes: List<DownloadsVolume>,
    state: DownloadsFolderUiState,
    onEvent: (DownloadsFolderEvent) -> Unit,
) {
    val moving = state.moving
    for (volume in volumes) {
        val here = volume.path == state.current
        if (here) {
            MintLineRow(
                volume.title,
                Modifier.testTag("downloadsfolder_volume_here"),
                note = volume.note,
            ) { MonoLabel(stringResource(Res.string.downloadsfolder_in_use)) }
        } else {
            MintActionRow(
                volume.title,
                { onEvent(DownloadsFolderEvent.Choose(volume.path)) },
                Modifier.testTag("downloadsfolder_volume"),
                enabled = moving == null,
                note = volume.note,
            )
        }
    }
    if (moving != null) MintLineRow(stringResource(Res.string.downloadsfolder_moving, (moving * 100).toInt())) { MintSpinner() }
}
