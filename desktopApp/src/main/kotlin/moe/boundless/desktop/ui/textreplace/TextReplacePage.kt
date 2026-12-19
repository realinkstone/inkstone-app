package moe.boundless.desktop.ui.textreplace

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.preferences.reader.TextReplaceJson
import moe.boundless.desktop.platform.FilePicker
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.textreplace.TextReplaceEvent
import moe.boundless.feature.settings.textreplace.TextReplaceViewModel
import java.nio.file.Files
import java.nio.file.Path
import moe.boundless.ui.app.settings.pages.TextReplaceScreen as MintTextReplaceScreen

/**
 * The Text Replacement page, reached from the Novels reading settings, the settings search and the reader's quick settings: the
 * shared Mint screen. Exporting and importing go through the file dialogs of the system.
 */
@Composable
internal fun TextReplaceScreen() {
    val holder = rememberHolder<TextReplaceViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: TextReplaceEvent -> holder.onEvent(event) } }
    val currentSend by rememberUpdatedState(send)
    val picker = LocalFilePicker.current
    val notices = LocalNotices.current
    val scope = rememberCoroutineScope()
    SettingsMintPage { padding, animate, onBack ->
        MintTextReplaceScreen(
            state,
            send,
            onShare = { name, text ->
                scope.launch {
                    val target = picker.saveFile(TextReplaceText.SAVE_TITLE, name) ?: return@launch
                    val named = target.resolveSibling(ReplaceRules.withExtension(target.fileName.toString()))
                    val saved = withContext(Dispatchers.IO) { runCatching { Files.writeString(named, text) }.isSuccess }
                    if (saved) notices(TextReplaceText.EXPORTED)
                }
            },
            onImport = { scope.launch { readRules(picker)?.let { currentSend(it) } } },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}

// The event that hands a chosen rules file to the holder, or null when the reader closed the dialog.
private suspend fun readRules(picker: FilePicker): TextReplaceEvent? {
    val path: Path = picker.openFiles(TextReplaceText.OPEN_TITLE, listOf("json")).firstOrNull() ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            if (Files.size(path) > TextReplaceJson.MAX_IMPORT_BYTES) {
                TextReplaceEvent.ImportFailed(tooLarge = true)
            } else {
                // Windows editors write a byte order mark, which is not part of the file.
                TextReplaceEvent.Import(Files.readString(path).removePrefix(""))
            }
        }.getOrDefault(TextReplaceEvent.ImportFailed())
    }
}
