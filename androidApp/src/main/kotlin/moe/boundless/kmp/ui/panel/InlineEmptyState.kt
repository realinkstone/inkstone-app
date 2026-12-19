package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the inline empty state (`InlineEmptyState` in `empty_state.dart`). Pure, so a test pins them. */
internal object InlineEmptyStates {
    /** The space above and below the block. */
    const val VERTICAL_PADDING_DP = 20

    /** The side of the icon. */
    const val ICON_DP = 32

    /** The gap between the icon and the title. */
    const val ICON_GAP_DP = 10

    /** The gap between the title and the body. */
    const val BODY_GAP_DP = 6

    /** The gap between the text and the action. */
    const val ACTION_GAP_DP = 16

    /** The weight of the title, a semibold row label. */
    const val TITLE_WEIGHT = 600
}

/**
 * The small sibling of the full screen empty state, for a "nothing here yet" inside another screen's content, such as a comments
 * card or a sheet's list: a muted icon, a title, an optional [body] and an optional [actionLabel] button. It is not centered in
 * the space it is given and has no tile; it takes the height of its content. The icon is decorative and the text reads as one
 * item to a screen reader.
 */
@Composable
internal fun InlineEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val theme = MaterialTheme.panel
    val titleStyle =
        remember(theme) {
            theme.typography.style(TextRole.RowLabel).copy(color = theme.text, fontWeight = FontWeight(InlineEmptyStates.TITLE_WEIGHT))
        }
    val bodyStyle = remember(theme) { theme.typography.style(TextRole.Meta).copy(color = theme.textMuted) }
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = InlineEmptyStates.VERTICAL_PADDING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = theme.textMuted,
                modifier = Modifier.size(InlineEmptyStates.ICON_DP.dp),
            )
            Spacer(Modifier.height(InlineEmptyStates.ICON_GAP_DP.dp))
            Text(text = title, style = titleStyle, textAlign = TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(InlineEmptyStates.BODY_GAP_DP.dp))
                Text(text = body, style = bodyStyle, textAlign = TextAlign.Center)
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(InlineEmptyStates.ACTION_GAP_DP.dp))
            GradientButton(label = actionLabel, onClick = onAction)
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun InlineEmptyStatePreview() =
    PreviewLooks {
        InlineEmptyState(
            icon = Icons.Outlined.Inbox,
            title = "No comments yet",
            body = "Be the first to say something.",
            actionLabel = "Write a comment",
            onAction = {},
            modifier = Modifier.padding(24.dp),
        )
    }
