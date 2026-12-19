package moe.boundless.desktop.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import moe.boundless.desktop.platform.ClipboardWriter
import moe.boundless.desktop.platform.SystemClipboard

/** Where copied text goes. The system clipboard, unless a test puts a recorder in its place. */
internal val LocalClipboardWriter = staticCompositionLocalOf<ClipboardWriter> { SystemClipboard }
