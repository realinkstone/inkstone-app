package moe.boundless.desktop.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import moe.boundless.desktop.platform.AwtFilePicker
import moe.boundless.desktop.platform.FilePicker

/** The file dialogs of the window. The system's, unless a test puts a fake in its place. */
internal val LocalFilePicker = staticCompositionLocalOf<FilePicker> { AwtFilePicker }
