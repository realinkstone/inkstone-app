package moe.boundless.desktop.ui.data

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.platform.FilePicker
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import java.nio.file.Path

/** A window of a given size around a pushed page, with the theme, a navigator and a back stack, so a page draws as it does in the app. */
@Composable
internal fun PageWindow(
    width: Dp = 1100.dp,
    height: Dp = 760.dp,
    navigator: Navigator = remember { Navigator() },
    notices: (String) -> Unit = {},
    picker: FilePicker = FakePicker(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalNavigator provides navigator,
        LocalBackStack provides remember { BackStack() },
        LocalFilePicker provides picker,
    ) {
        Themed(notices = notices) { Box(Modifier.size(width, height)) { content() } }
    }
}

/** A file dialog that answers what a test says and remembers what it was asked. */
internal class FakePicker(
    var files: List<Path> = emptyList(),
    var folder: Path? = null,
    var save: Path? = null,
) : FilePicker {
    val asked = mutableListOf<String>()

    override suspend fun openFiles(
        title: String,
        extensions: List<String>,
    ): List<Path> {
        asked += "files:$title"
        return files
    }

    override suspend fun openFolder(title: String): Path? {
        asked += "folder:$title"
        return folder
    }

    override suspend fun saveFile(
        title: String,
        suggestedName: String,
    ): Path? {
        asked += "save:$suggestedName"
        return save
    }
}
