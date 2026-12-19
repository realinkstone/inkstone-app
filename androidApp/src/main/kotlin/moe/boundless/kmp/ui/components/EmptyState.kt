package moe.boundless.kmp.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks

/**
 * A screen or a list with nothing in it, and what the reader can do about it, in the empty state recipe of design 7.1: an icon
 * tile, a title, a body and a gradient button. [body] and [action] are optional.
 */
@Composable
internal fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    action: StateAction? = null,
    secondaryAction: StateAction? = null,
) {
    StateLayout(
        icon = icon,
        title = title,
        body = body,
        action = action,
        secondaryAction = secondaryAction,
        actionTag = CommonTags.EMPTY_ACTION,
        modifier = modifier.tag(CommonTags.EMPTY_STATE),
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun EmptyStatePreview() =
    PreviewLooks {
        EmptyState(
            icon = Icons.Outlined.Inbox,
            title = "No sources installed",
            body = "Add a repository below to install your first source.",
            action = StateAction("Add a repository") {},
            modifier = Modifier.fillMaxWidth().height(360.dp),
        )
    }
