package moe.boundless.desktop.ui.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.RoundButton
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.ScrollEdges
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.roundToInt

/** The numbers of the condensing header, so the page and a test agree on them. */
internal object HeaderFold {
    /** The scroll, in dp, over which the large title folds into the toolbar. */
    const val FOLD_DP = 56f

    /** The size the title has when it is folded, as a share of the large one. */
    const val FOLDED_SCALE = 0.8f

    /** How far the large title has folded for a content scrolled [offsetPx] under the top edge: 0 open, 1 folded. */
    fun progress(
        offsetPx: Float,
        foldPx: Float,
    ): Float = if (foldPx <= 0f) 1f else (offsetPx / foldPx).coerceIn(0f, 1f)

    /** The size of the title at [progress]: large at the top, [FOLDED_SCALE] of it once the content has scrolled away. */
    fun titleScale(progress: Float): Float = 1f - (1f - FOLDED_SCALE) * progress

    /** The share of the line under the title that is still seen at [progress]: it is gone before the fold ends. */
    fun lineAlpha(progress: Float): Float = (1f - progress * 1.6f).coerceIn(0f, 1f)
}

/**
 * The top of a pushed page: the back button, the large title with its line under it, and the actions. As the content under it scrolls
 * the title shrinks into the toolbar and the line under it folds away, so a long page gets its height back. The fold follows [edges]
 * and is read only while laying out and drawing, so scrolling moves it without recomposing the page.
 */
@Composable
internal fun PushedHeader(
    title: String,
    subtitle: String?,
    edges: ScrollEdges,
    onBack: () -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = MaterialTheme.panel.typography
    val foldPx = with(LocalDensity.current) { HeaderFold.FOLD_DP.dp.toPx() }
    val progress = { HeaderFold.progress(edges.offset, foldPx) }
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RoundButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
        Column(Modifier.weight(1f)) {
            FitLabel(
                title,
                Modifier
                    .graphicsLayer {
                        val scale = HeaderFold.titleScale(progress())
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }.semantics { heading() },
                style = type.style(TextRole.H1),
            )

            if (subtitle != null) {
                Layout(
                    content = { Text(subtitle, style = type.style(TextRole.Meta), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = HeaderFold.lineAlpha(progress()) },
                ) { measurables, constraints ->
                    val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val height = (placeable.height * (1f - progress())).roundToInt()
                    layout(constraints.maxWidth, height) { placeable.place(0, 0) }
                }
            }
        }
        actions()
    }
}
