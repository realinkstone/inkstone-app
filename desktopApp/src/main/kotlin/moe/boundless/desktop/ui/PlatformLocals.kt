package moe.boundless.desktop.ui

import androidx.compose.runtime.staticCompositionLocalOf
import moe.boundless.desktop.platform.OpenedFiles
import moe.boundless.desktop.platform.WindowCommands

/** What the pages can ask of the window itself: bring it forward, or end the app. */
internal val LocalWindowCommands = staticCompositionLocalOf { WindowCommands() }

/** The files Explorer opened with the app, waiting for the page that imports them. */
internal val LocalOpenedFiles = staticCompositionLocalOf { OpenedFiles() }
