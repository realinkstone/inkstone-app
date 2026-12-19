package moe.boundless.kmp.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.shell.ContinueButton
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.panel

private val ButtonMaxWidth = 240.dp
private val ButtonCorner = 16.dp
private val PlaySize = 26.dp

/**
 * The small elevated button over the Library that opens the title read last (design 12.3): a play icon, the title and the chapter it
 * stopped at. A tap sends the holder `ContinueReading`. Screen readers get one sentence, "Continue reading TITLE, CHAPTER", instead
 * of the two lines it draws.
 */
@Composable
internal fun ContinueReadingButton(
    button: ContinueButton,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.nav_continue_reading, button.title, button.chapterLabel)
    val theme = MaterialTheme.panel
    val ink = theme.accent.onAccent
    Surface(
        onClick = onClick,
        modifier = modifier.tag(NavigationTags.CONTINUE_BUTTON).semantics { contentDescription = description },
        shape = RoundedCornerShape(ButtonCorner),
        color = Color.Transparent,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .background(theme.accent.brush, RoundedCornerShape(ButtonCorner))
                    .widthIn(max = ButtonMaxWidth)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(PlaySize),
                tint = ink,
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = button.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = button.chapterLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    color = ink.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
