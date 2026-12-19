package moe.boundless.desktop.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.kmp.ui.panel.GlassPane
import moe.boundless.kmp.ui.theme.panel

/** One line of the shortcut sheet: the keys and what they do. */
internal data class ShortcutLine(
    val keys: String,
    val does: String,
)

/** The shortcuts of the window, in groups. One list, so the sheet, the tooltips and a test read the same words. */
internal object ShortcutList {
    const val SIDEBAR_KEYS = "Ctrl+B"
    const val SEARCH_KEYS = "Ctrl+K"
    const val SHEET_KEYS = "Ctrl+/"

    val groups: List<Pair<String, List<ShortcutLine>>> =
        listOf(
            "Move around" to
                listOf(
                    ShortcutLine("Ctrl+1 to Ctrl+5", "Go to the first to the fifth tab"),
                    ShortcutLine("Ctrl+B", "Fold or open the sidebar"),
                    ShortcutLine("Alt+Left, Esc", "Back, one page"),
                    ShortcutLine("Alt+Right", "Forward, the page Back left"),
                    ShortcutLine("Mouse back and forward", "Back and forward, as in a browser"),
                ),
            "Find" to
                listOf(
                    ShortcutLine("Ctrl+K", "Search the settings"),
                    ShortcutLine("Ctrl+F", "Search this page"),
                    ShortcutLine("F5, Ctrl+R", "Look for new chapters or reload"),
                ),
            "Window" to
                listOf(
                    ShortcutLine("F11", "Full screen"),
                    ShortcutLine("Ctrl+/, F1", "This list"),
                    ShortcutLine("Ctrl+PgUp, Ctrl+PgDn", "The page before or after, where a tab has pages"),
                ),
        )

    /** The tooltip of [label] with its keys, the way the rest of the window writes them. */
    fun tip(
        label: String,
        keys: String,
    ): String = "$label ($keys)"
}

/**
 * The list of shortcuts over the window, in a pane of glass that scales in over a scrim that fades. A click outside it, Esc and the same keys that
 * opened it close it. Under Reduce Motion neither moves.
 */
@Composable
internal fun ShortcutSheet(onDismiss: () -> Unit) {
    val theme = MaterialTheme.panel
    val reduce = LocalReduceMotion.current
    BackHandler { onDismiss() }
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) progress.animateTo(1f, tween(SHEET_MS, easing = Motion.Standard)) }
    Box(
        Modifier
            .fillMaxSize()
            // Only the scrim fades, by its own color: the glass pane inside never sits under an alpha layer, it scales in.
            .background(Color.Black.copy(alpha = SCRIM * progress.value))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassPane(
            Modifier
                .padding(24.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 560.dp)
                .graphicsLayer {
                    val scale = 0.96f + 0.04f * progress.value
                    scaleX = scale
                    scaleY = scale
                }.border(1.dp, theme.border.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                // A click on the pane itself is not a click outside it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .semantics { contentDescription = "Keyboard shortcuts" },
            padding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Keyboard shortcuts", Modifier.semantics { heading() }, style = theme.typography.style(TextRole.H1))
                for ((group, lines) in ShortcutList.groups) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(group.uppercase(), style = theme.typography.style(TextRole.Caps))
                        for (line in lines) ShortcutRow(line)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutRow(line: ShortcutLine) {
    val theme = MaterialTheme.panel
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(line.does, Modifier.weight(1f), style = theme.typography.style(TextRole.Body))
        FitLabel(
            line.keys,
            Modifier
                .background(theme.text.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            style = theme.typography.style(TextRole.CardMeta).copy(color = theme.text),
        )
    }
}

private const val SHEET_MS = 200
private const val SCRIM = 0.32f
