package moe.boundless.kmp.settings.downloads

import android.content.Context
import android.os.Environment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.downloads.folder.DownloadsFolderEvent
import moe.boundless.feature.downloads.folder.DownloadsFolderViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.DownloadsFolderScreen
import moe.boundless.ui.app.settings.pages.DownloadsVolume
import org.koin.compose.viewmodel.koinViewModel
import java.io.File

/** Opens the Download Location page, provided by the Downloads page's route. */
internal val LocalOpenDownloadsFolder: ProvidableCompositionLocal<() -> Unit> = staticCompositionLocalOf { {} }

/** One place a saved chapter can be kept: the app's own folder, or a folder of this app on the phone's storage or a card. */
private class FolderChoice(
    val path: String,
    val labelRes: Int,
    val labelArg: Int?,
    val noteRes: Int,
    val card: Boolean,
)

/**
 * The folders this app may write to without asking: its own folder, and the folder Android keeps for it on each storage volume (the
 * phone's shared storage and any card or drive). Android hands out other folders only as addresses that are not paths, which the
 * downloads cannot use.
 */
private fun choicesOf(context: Context): List<FolderChoice> {
    val own = File(context.filesDir, "downloads").absolutePath
    val list = mutableListOf(FolderChoice(own, R.string.downloads_folder_app, null, R.string.downloads_folder_app_note, card = false))
    var cards = 0
    context.getExternalFilesDirs(null).filterNotNull().forEachIndexed { index, dir ->
        val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(index > 0)
        val path = File(dir, "downloads").absolutePath
        if (removable) {
            cards += 1
            list += FolderChoice(path, R.string.downloads_folder_card, cards, R.string.downloads_folder_volume_note, card = true)
        } else {
            list += FolderChoice(path, R.string.downloads_folder_phone, null, R.string.downloads_folder_volume_note, card = false)
        }
    }
    return list
}

/** The Download Location page over the shared Mint [DownloadsFolderScreen]: the folders this app may write to, by path. */
@Composable
fun DownloadsFolderRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<DownloadsFolderViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (DownloadsFolderEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val context = LocalContext.current
    val choices = remember(context) { choicesOf(context) }
    val volumes =
        choices.map { choice ->
            DownloadsVolume(
                choice.path,
                if (choice.labelArg != null) stringResource(choice.labelRes, choice.labelArg) else stringResource(choice.labelRes),
                stringResource(choice.noteRes),
            )
        }
    val footer = stringResource(R.string.downloads_folder_footer)
    MintPage { padding, animate ->
        DownloadsFolderScreen(
            state,
            onEvent,
            onChooseFolder = {},
            onUseAppStorage = {},
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
            volumes = volumes,
            volumesNote = footer,
        )
    }
}
