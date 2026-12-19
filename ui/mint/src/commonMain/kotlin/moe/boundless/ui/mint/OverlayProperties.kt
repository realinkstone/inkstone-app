package moe.boundless.ui.mint

import androidx.compose.ui.window.DialogProperties

/** Sheets and dialogs: full width, and on iOS over the whole screen so the scrim and the sheet reach the edges. */
internal expect fun overlayProperties(): DialogProperties
