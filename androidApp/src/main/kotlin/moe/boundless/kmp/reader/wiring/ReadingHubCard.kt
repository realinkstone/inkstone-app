package moe.boundless.kmp.reader.wiring

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import moe.boundless.kmp.R
import moe.boundless.kmp.settings.SectionCard
import moe.boundless.kmp.ui.tag

/** Opens the Text to Speech page, provided by the More tab for the hub's Reading group. */
internal val LocalOpenTextToSpeech: ProvidableCompositionLocal<() -> Unit> = staticCompositionLocalOf { {} }

/** Opens the Google Drive backup page, provided by the More tab. */
internal val LocalOpenDriveBackup: ProvidableCompositionLocal<() -> Unit> = staticCompositionLocalOf { {} }

/**
 * What the Reading row of the More hub does when it is tapped. The tab body provides it, because the hub's route is not the
 * wiring's to change; outside a tab body (a preview, a test) it does nothing.
 */
internal val LocalOpenReadingSettings: ProvidableCompositionLocal<() -> Unit> = staticCompositionLocalOf { {} }

/** The Reading group of the More hub, with its one row: it opens the Reading settings page on Comics. */
@Composable
internal fun ReadingHubCard() {
    val open = LocalOpenReadingSettings.current
    SectionCard(title = stringResource(R.string.reader_wiring_group)) {
        ListItem(
            modifier = Modifier.tag(ReaderWiringTags.MORE_READING).clickable(role = Role.Button, onClick = open),
            leadingContent = { Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null) },
            headlineContent = { Text(stringResource(R.string.reader_wiring_row)) },
            supportingContent = {
                Text(
                    stringResource(R.string.reader_wiring_row_summary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}
