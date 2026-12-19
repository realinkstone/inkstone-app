package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import moe.boundless.core.model.design.GlassKind
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the dialog shell. */
internal object PanelDialogs {
    /** The widest a dialog grows, so it stays a card on a tablet and a fold. */
    const val MAX_WIDTH_DP = 440

    /** The space between a dialog and the screen edges. */
    const val EDGE_DP = 24

    /** The padding inside a dialog. */
    const val PADDING_DP = 24

    const val TITLE_GAP_DP = 12
    const val ACTIONS_GAP_DP = 20
    const val ACTION_SPACING_DP = 8
}

/**
 * The look of a dialog without its window: the title, the message and the actions on the card color in Normal and on painted
 * sheet glass in Liquid Glass, with the radius of a sheet. Split from [PanelAlertDialog] so it can be previewed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PanelDialogShell(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit = {},
    dismissButton: (@Composable () -> Unit)? = null,
    hasActions: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val spec =
        remember(theme) {
            if (theme.isGlass) {
                SurfaceRecipes.glass(
                    theme.look,
                    GlassKind.Sheet,
                    PanelRadius.Card,
                )
            } else {
                SurfaceRecipes.card(theme.look, PanelRadius.Card)
            }
        }
    val shape = theme.shapes.of(PanelRadius.Card)
    val body: @Composable () -> Unit = {
        Column(
            modifier =
                modifier
                    .fillMaxWidth()
                    .panelSurface(spec)
                    .clip(shape)
                    .padding(PanelDialogs.PADDING_DP.dp),
        ) {
            if (title != null) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                        Box(Modifier.semantics(mergeDescendants = true) { heading() }) { title() }
                    }
                }
                Spacer(Modifier.height(PanelDialogs.TITLE_GAP_DP.dp))
            }
            if (text != null) {
                Box(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                    }
                }
            }
            if (hasActions) {
                Spacer(Modifier.height(PanelDialogs.ACTIONS_GAP_DP.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PanelDialogs.ACTION_SPACING_DP.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(PanelDialogs.ACTION_SPACING_DP.dp),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
    if (theme.isGlass) {
        CompositionLocalProvider(LocalGlassPlacement provides GlassPlacement.Surface, content = body)
    } else {
        body()
    }
}

/**
 * A dialog in the app's own look, in place of Material's `AlertDialog` with the same slots: the card color in Normal and painted
 * glass in Liquid Glass, the panel type, the accent on its buttons, and the usual scrim. Every question the app asks goes through
 * it, so a dialog never shows stock Material against the theme around it.
 */
@Composable
internal fun PanelAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
    /** False for a dialog that only shows work going on, with nothing to press; it then ends at its message. */
    hasActions: Boolean = true,
) {
    if (LocalAppLocked.current) return
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnBackPress = properties.dismissOnBackPress,
                dismissOnClickOutside = properties.dismissOnClickOutside,
                securePolicy = properties.securePolicy,
                usePlatformDefaultWidth = false,
            ),
    ) {
        Column(modifier = Modifier.padding(horizontal = PanelDialogs.EDGE_DP.dp).widthIn(max = PanelDialogs.MAX_WIDTH_DP.dp)) {
            PanelDialogShell(
                modifier = modifier,
                title = title,
                text = text,
                confirmButton = confirmButton,
                dismissButton = dismissButton,
                hasActions = hasActions,
            )
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelDialogPreview() =
    PreviewLooks {
        PanelDialogShell(
            title = { Text("Download language packs?") },
            text = { Text("Translating Japanese to English needs the Japanese and English packs, about 30 MB each.") },
            confirmButton = { TextButton(onClick = {}) { Text("Download") } },
            dismissButton = { TextButton(onClick = {}) { Text("Not now") } },
        )
    }
