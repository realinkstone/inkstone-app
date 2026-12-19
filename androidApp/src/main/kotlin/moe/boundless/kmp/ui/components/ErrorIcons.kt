package moe.boundless.kmp.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.ui.graphics.vector.ImageVector
import moe.boundless.core.common.ErrorKind

/** The picture an error of this kind gets: one per kind, so a reader sees at a glance whether it is the network, a site or the app. */
internal fun ErrorKind.icon(): ImageVector =
    when (this) {
        ErrorKind.Input -> Icons.Outlined.ErrorOutline
        ErrorKind.Network -> Icons.Outlined.WifiOff
        ErrorKind.Http -> Icons.Outlined.CloudOff
        ErrorKind.Parse -> Icons.Outlined.BugReport
        ErrorKind.Source -> Icons.Outlined.Extension
        ErrorKind.Blocked -> Icons.Outlined.Block
        ErrorKind.Challenge -> Icons.Outlined.Security
        ErrorKind.NotFound -> Icons.Outlined.SearchOff
        ErrorKind.Storage -> Icons.Outlined.Storage
    }
