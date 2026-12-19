package moe.boundless.kmp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.panel.GradientButton
import moe.boundless.kmp.ui.panel.SecondaryTextButton
import moe.boundless.kmp.ui.panel.SettingsIconMark
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.min

/** A button under a state: what it says and what it does. The caller supplies the words from its resources. */
@Immutable
internal class StateAction(
    val label: String,
    val onClick: () -> Unit,
)

/** Which of the two state recipes a [StateLayout] draws. */
internal enum class StateKind {
    /** Nothing here yet: an icon tile, a title, a body and a gradient button. */
    Empty,

    /** Something failed: a bare muted icon, a title, a message and a secondary text button. */
    Error,
}

/** The numbers of the shared empty and error states (`empty_state.dart`, `error_state.dart`). Pure, so a test pins them. */
internal object StateLayouts {
    /** A window whose shorter side is this wide or wider gets the tablet block. */
    const val TABLET_SHORTEST_DP = 600

    /** The icon tile on a phone and on a tablet. */
    const val TILE_DP = 64
    const val TABLET_TILE_DP = 80

    /** The glyph inside the tile on a phone and on a tablet. */
    const val GLYPH_DP = 28
    const val TABLET_GLYPH_DP = 34

    /** The space either side of the copy. */
    const val SIDE_PADDING_DP = 32

    /** The copy of a tablet runs at most this wide. */
    const val TABLET_MAX_WIDTH_DP = 480

    /** The gap from the tile to the title, from the title to the body, and from the body to the button. */
    const val TILE_GAP_DP = 22
    const val TITLE_GAP_DP = 10
    const val ACTION_GAP_DP = 26

    /** The gap from the button to a quieter second button under it. */
    const val SECONDARY_GAP_DP = 8

    /** The press area either side of the quiet second action's words. */
    const val QUIET_ACTION_PAD_DP = 16

    /** The bare icon of an error. */
    const val ERROR_ICON_DP = 32

    /** An error title, in sp. */
    const val ERROR_TITLE_SP = 16f

    /** The gap from the error icon to its title, from the title to the message and from the message to Retry. */
    const val ERROR_ICON_GAP_DP = 12
    const val ERROR_TITLE_GAP_DP = 6
    const val ERROR_ACTION_GAP_DP = 16

    /** The space above and below the copy: the side padding for an error, 24 for an empty state that may sit in a small sheet. */
    fun verticalPaddingDp(error: Boolean): Int = if (error) SIDE_PADDING_DP else EMPTY_VERTICAL_PADDING_DP

    /** The vertical padding of an empty state. */
    const val EMPTY_VERTICAL_PADDING_DP = 24

    /** Whether a window [widthDp] by [heightDp] is a tablet: its shorter side is at least [TABLET_SHORTEST_DP]. */
    fun isTablet(
        widthDp: Int,
        heightDp: Int,
    ): Boolean = min(widthDp, heightDp) >= TABLET_SHORTEST_DP

    /** The side of the icon tile. */
    fun tileDp(tablet: Boolean): Int = if (tablet) TABLET_TILE_DP else TILE_DP

    /** The glyph in the tile. */
    fun glyphDp(tablet: Boolean): Int = if (tablet) TABLET_GLYPH_DP else GLYPH_DP

    /** The widest the copy gets: capped on a tablet, unspecified (as wide as the window allows) on a phone. */
    fun maxWidthDp(tablet: Boolean): Dp = if (tablet) TABLET_MAX_WIDTH_DP.dp else Dp.Unspecified
}

/**
 * The shared body of a screen state that has nothing to list, centred in whatever space the caller gives it (give it
 * `Modifier.fillMaxSize()` for a whole screen). [StateKind.Empty] is the empty recipe of design 7.1: a 64 dp icon tile (80 dp on
 * a tablet; the etched mark in Liquid Glass), the title, the body and the gradient button. [StateKind.Error] is the quieter error
 * recipe: a 32 dp muted icon, the title at 16, the message at 12.5 and Retry as a secondary text button. The copy reads as one
 * item to a screen reader.
 */
@Composable
internal fun StateLayout(
    icon: ImageVector,
    title: String?,
    body: String?,
    action: StateAction?,
    actionTag: String,
    modifier: Modifier = Modifier,
    kind: StateKind = StateKind.Empty,
    secondaryAction: StateAction? = null,
) {
    val theme = MaterialTheme.panel
    val configuration = LocalConfiguration.current
    val tablet = StateLayouts.isTablet(configuration.screenWidthDp, configuration.screenHeightDp)
    val error = kind == StateKind.Error
    val iconGap = if (error) StateLayouts.ERROR_ICON_GAP_DP else StateLayouts.TILE_GAP_DP
    val textGap = if (error) StateLayouts.ERROR_TITLE_GAP_DP else StateLayouts.TITLE_GAP_DP
    val titleStyle =
        remember(theme, error) {
            val base = theme.typography.style(TextRole.Title).copy(color = theme.text)
            if (error) base.copy(fontSize = StateLayouts.ERROR_TITLE_SP.sp, lineHeight = (StateLayouts.ERROR_TITLE_SP * 1.25f).sp) else base
        }
    val bodyStyle =
        remember(theme, error) {
            theme.typography.style(if (error) TextRole.RowSubtitle else TextRole.Body).copy(color = theme.textMuted)
        }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = StateLayouts.maxWidthDp(tablet))
                    .padding(horizontal = StateLayouts.SIDE_PADDING_DP.dp, vertical = StateLayouts.verticalPaddingDp(error).dp)
                    .semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top,
        ) {
            if (error) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(StateLayouts.ERROR_ICON_DP.dp),
                    tint = theme.textMuted,
                )
            } else {
                IconTile(icon = icon, tablet = tablet)
            }
            if (title != null) {
                Spacer(Modifier.height(iconGap.dp))
                Text(text = title, style = titleStyle, textAlign = TextAlign.Center)
            }
            if (body != null) {
                Spacer(Modifier.height((if (title == null) iconGap else textGap).dp))
                Text(text = body, style = bodyStyle, textAlign = TextAlign.Center)
            }
            if (action != null) {
                Spacer(Modifier.height((if (error) StateLayouts.ERROR_ACTION_GAP_DP else StateLayouts.ACTION_GAP_DP).dp))
                if (error) {
                    SecondaryTextButton(label = action.label, onClick = action.onClick, modifier = Modifier.tag(actionTag))
                } else {
                    GradientButton(label = action.label, onClick = action.onClick, modifier = Modifier.tag(actionTag))
                }
            }
            if (secondaryAction != null) {
                Spacer(Modifier.height(StateLayouts.SECONDARY_GAP_DP.dp))
                QuietAction(action = secondaryAction, modifier = Modifier.tag("${actionTag}_secondary"))
            }
        }
    }
}

/** The quieter second way out of an empty state: its words in the row label type with no frame under the gradient button. */
@Composable
private fun QuietAction(
    action: StateAction,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val style = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.text) }
    Box(
        modifier =
            modifier
                .clip(theme.shapes.button)
                .clickable(role = Role.Button, onClick = action.onClick)
                .minimumInteractiveComponentSize()
                .padding(horizontal = StateLayouts.QUIET_ACTION_PAD_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = action.label, style = style, textAlign = TextAlign.Center)
    }
}

/** The tile an empty state opens with: a bordered card-color square in Normal, the etched mark in the accent in Liquid Glass. */
@Composable
private fun IconTile(
    icon: ImageVector,
    tablet: Boolean,
) {
    val theme = MaterialTheme.panel
    val side = StateLayouts.tileDp(tablet).dp
    if (theme.isGlass) {
        SettingsIconMark(icon = icon, color = theme.accent.tint, size = side)
        return
    }
    Box(
        modifier =
            Modifier
                .size(side)
                .background(theme.surfaceSolid, theme.shapes.tile)
                .border(1.dp, theme.border, theme.shapes.tile),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(StateLayouts.glyphDp(tablet).dp),
            tint = theme.textMuted,
        )
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun StateLayoutPreview() =
    PreviewLooks {
        StateLayout(
            icon = Icons.Outlined.Inbox,
            title = "Your library is empty",
            body = "Add a series from Browse and it will show up here.",
            action = StateAction("Browse sources") {},
            actionTag = "preview_action",
            modifier = Modifier.fillMaxWidth().height(360.dp),
        )
    }
