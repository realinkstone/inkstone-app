package moe.boundless.kmp.settings

import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.ui.panel.PanelSurfaceSpec
import moe.boundless.kmp.ui.panel.SegmentLabels
import moe.boundless.kmp.ui.panel.SegmentedGeometry
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SurfacePainter
import moe.boundless.kmp.ui.panel.currentSurfaceMaterial
import moe.boundless.kmp.ui.panel.panelSurface
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** One segment of a [SettingsSegmented] control: what choosing it sets, what it says, and the tag and spoken name it keeps. */
@Immutable
internal data class SettingsSegment<T>(
    /** What selecting the segment sets. */
    val value: T,
    /** What the segment says. */
    val label: String,
    /** The test tag of the segment, or null for none. */
    val tag: String? = null,
    /** What a screen reader says for the segment instead of its label, or null for the label. */
    val description: String? = null,
)

/** The numbers of the settings segmented control that are not in the kit. Pure, so a test pins them. */
internal object SettingsSegmenteds {
    /** A disabled control fades to this. */
    const val DISABLED_ALPHA = 0.5f
}

/**
 * The kit's segmented control with the two things a settings page needs and `PanelSegmented` does not give: a test tag and a
 * spoken name on each segment, and a disabled state. It draws the same track, thumb and labels from the kit's own geometry, so
 * the two cannot look different. A disabled control fades and ignores taps; use it inside a group, where the track is etched,
 * because a fade must not sit over glass. Each segment is a radio button of at least 48 dp and the row is a selectable group.
 */
@Composable
internal fun <T> SettingsSegmented(
    segments: List<SettingsSegment<T>>,
    value: T,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val palette = theme.look.accent
    val material = currentSurfaceMaterial()
    val selected = segments.indexOfFirst { it.value == value }
    val position =
        animateFloatAsState(
            targetValue = selected.toFloat(),
            animationSpec = tween(SegmentedGeometry.slideMillis(theme.isGlass), easing = EaseOutCubic),
            label = "settingsSegmentedThumb",
        )
    val trackSpec = remember(theme, material) { SegmentedGeometry.trackSpec(theme.look, material) }
    val thumbSpec = remember(theme, palette) { SegmentedGeometry.thumbSpec(theme.look, palette) }
    val labels = remember(theme, palette) { SegmentLabels.of(theme, palette) }
    val inset = SegmentedGeometry.insetDp(material)
    val thumb = remember(thumbSpec, segments.size, position, inset) { SegmentThumb(thumbSpec, segments.size, position, inset) }
    val cellShape = theme.shapes.pill
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (enabled) Modifier else Modifier.alpha(SettingsSegmenteds.DISABLED_ALPHA))
                .selectableGroup()
                .panelSurface(trackSpec)
                .drawWithCache(thumb)
                .padding(inset.dp),
    ) {
        segments.forEachIndexed { index, segment ->
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = SegmentedGeometry.TARGET_DP.dp)
                        .clip(cellShape)
                        .then(if (segment.tag != null) Modifier.tag(segment.tag) else Modifier)
                        .selectable(
                            selected = index == selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onChange(segment.value) },
                        ).then(
                            if (segment.description != null) {
                                Modifier.semantics { contentDescription = segment.description }
                            } else {
                                Modifier
                            },
                        ).padding(horizontal = Dimens.spaceXs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = segment.label,
                    style = if (index == selected) labels.selected else labels.idle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// A function object with value equality; the position is read in the draw phase only, so a slide redraws and never rebuilds.
private data class SegmentThumb(
    val spec: PanelSurfaceSpec,
    val count: Int,
    val position: State<Float>,
    val insetDp: Float,
) : (CacheDrawScope) -> DrawResult {
    override fun invoke(scope: CacheDrawScope): DrawResult = scope.buildThumb(this)
}

private fun CacheDrawScope.buildThumb(block: SegmentThumb): DrawResult {
    val pad = block.insetDp * density
    val cell = SegmentedGeometry.cellWidth(size.width, pad, block.count)
    val thumbHeight = size.height - 2f * pad
    val painter = if (cell > 0f && thumbHeight > 0f) SurfacePainter(block.spec, cell, thumbHeight, density) else null
    return onDrawBehind {
        val position = block.position.value
        if (painter != null && position >= 0f) {
            translate(left = SegmentedGeometry.thumbLeft(size.width, pad, block.count, position), top = pad) {
                painter.drawBehind(this)
                painter.drawFront(this)
            }
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingsSegmentedPreview() =
    PreviewLooks {
        Column(Modifier.padding(24.dp)) {
            SettingsSegmented(
                segments = listOf(SettingsSegment(0, "Comics"), SettingsSegment(1, "Novels")),
                value = 0,
                onChange = {},
            )
            SettingsGroup(modifier = Modifier.padding(top = 16.dp)) {
                Box(Modifier.padding(16.dp)) {
                    SettingsSegmented(
                        segments = listOf(SettingsSegment(0, "Show"), SettingsSegment(1, "Blur"), SettingsSegment(2, "Hide")),
                        value = 1,
                        onChange = {},
                        enabled = false,
                    )
                }
            }
        }
    }
