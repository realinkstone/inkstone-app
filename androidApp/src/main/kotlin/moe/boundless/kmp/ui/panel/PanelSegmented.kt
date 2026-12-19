package moe.boundless.kmp.ui.panel

import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** One option of a [PanelSegmented] row. */
@Immutable
internal data class SegmentedOption<T>(
    /** What selecting the option sets. */
    val value: T,
    /** What the segment says, and what a screen reader reads. */
    val label: String,
    /** A glyph shown before the label, or null for text only. */
    val icon: ImageVector? = null,
)

/** The geometry and numbers of the segmented control. Pure, so a test pins the selection math. */
internal object SegmentedGeometry {
    /** The padding between the track edge and the segments. */
    const val TRACK_PADDING_DP = 3f

    /** The inset of the segments in Normal: the 3 padding plus the 1 border of the track. */
    const val FLAT_INSET_DP = 4f

    /** The size of a segment's glyph. */
    const val ICON_DP = 16

    /** The smallest touch target of a segment. */
    const val TARGET_DP = 48

    /** The slide of the thumb in Liquid Glass. */
    const val SLIDE_MS_GLASS = 320

    /** The slide of the thumb in Normal. */
    const val SLIDE_MS_FLAT = 200

    /** The label size in Liquid Glass. */
    const val GLASS_LABEL_SP = 12.5f

    /** The letter spacing of a Liquid Glass label, in sp. */
    const val GLASS_LABEL_TRACKING_SP = 0.1f

    /** The weight of an idle label and of a Normal label. */
    const val LABEL_WEIGHT = 600

    /** The weight of the selected label in Liquid Glass. */
    const val SELECTED_GLASS_WEIGHT = 700

    /** The alpha of an idle label's ink in Liquid Glass. */
    const val GLASS_IDLE_INK_ALPHA = 0.7f

    /** The alpha of the dark halo behind a light selected label in Liquid Glass. */
    const val HALO_ALPHA = 0.3f

    /** The blur of that halo. */
    const val HALO_BLUR = 4f

    /** The space between the track edge and the segments: the padding, and in Normal the border as well. */
    fun insetDp(material: SurfaceMaterial): Float = if (material == SurfaceMaterial.Flat) FLAT_INSET_DP else TRACK_PADDING_DP

    /** The width of one segment in a track [trackWidth] wide, with [padding] either side. */
    fun cellWidth(
        trackWidth: Float,
        padding: Float,
        count: Int,
    ): Float = if (count <= 0) 0f else max0(trackWidth - 2f * padding) / count

    /** The left edge of the thumb when it sits at [position] (a segment index, fractional while it slides). */
    fun thumbLeft(
        trackWidth: Float,
        padding: Float,
        count: Int,
        position: Float,
    ): Float = padding + cellWidth(trackWidth, padding, count) * position

    /**
     * The corner radius of the thumb in dp: the pill radius in Normal, and in Liquid Glass the track's radius less the padding, so the
     * thumb sits concentric in the track. A segment is at least 48 dp tall, so the glass radii are the tile's, which makes both a pill;
     * the button's radius left the thumb a rounded block in a track of a different curve.
     */
    fun thumbRadiusDp(liquidGlass: Boolean): Float =
        if (liquidGlass) (PanelRadius.Tile.radiusDp(true) - TRACK_PADDING_DP).toFloat() else PanelRadius.Pill.radiusDp(false).toFloat()

    /** The index of [value] in [values], or -1 when none is selected. */
    fun <T> indexOf(
        values: List<T>,
        value: T,
    ): Int = values.indexOf(value)

    /** The slide duration of a look. */
    fun slideMillis(liquidGlass: Boolean): Int = if (liquidGlass) SLIDE_MS_GLASS else SLIDE_MS_FLAT

    /** The thumb in [look] for [accent]: the selection gradient, rim and shadow in Liquid Glass, the accent gradient in Normal. */
    fun thumbSpec(
        look: ResolvedLook,
        accent: AccentPalette,
    ): PanelSurfaceSpec =
        if (look.isGlass) {
            SurfaceRecipes.selection(thumbRadiusDp(true), accent)
        } else {
            SurfaceRecipes.accentGradient(look, PanelRadius.Pill, accent)
        }

    /** The spec of the track in [look] where it sits: etched on glass, a neutral glass fill over the page, a bordered card in Normal. */
    fun trackSpec(
        look: ResolvedLook,
        material: SurfaceMaterial,
    ): PanelSurfaceSpec =
        when (material) {
            SurfaceMaterial.Flat -> SurfaceRecipes.flat(look, PanelRadius.Button)
            SurfaceMaterial.Etched -> SurfaceRecipes.etched(look, PanelRadius.Tile, PanelSurfaces.ETCHED_TRACK_FILL_ALPHA)
            SurfaceMaterial.Glass -> GlassFills.spec(look, PanelRadius.Tile, neutral = true)
        }

    private fun max0(value: Float): Float = if (value < 0f) 0f else value
}

// A function object with value equality; the position is read in the draw phase only, so a slide redraws and never rebuilds.
private data class ThumbBlock(
    val spec: PanelSurfaceSpec,
    val count: Int,
    val position: State<Float>,
    val insetDp: Float,
) : (CacheDrawScope) -> DrawResult {
    override fun invoke(scope: CacheDrawScope): DrawResult = scope.buildThumb(this)
}

private fun CacheDrawScope.buildThumb(block: ThumbBlock): DrawResult {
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

/**
 * A tap to select segmented row: a bordered track, equal segments and the selected one carried by a thumb of the accent gradient
 * that slides to it. In Liquid Glass the thumb is the selection tint with a 0.5 rim and a tint shadow, and the track is a
 * neutral glass fill, or etched when it sits on a glass surface. Each segment is a radio button of at least 48 dp, and the row
 * is a selectable group. Colors come from [accent], which is the look's accent when null.
 */
@Composable
internal fun <T> PanelSegmented(
    options: List<SegmentedOption<T>>,
    value: T,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    accent: AccentPalette? = null,
) {
    val theme = MaterialTheme.panel
    val palette = accent ?: theme.look.accent
    val material = currentSurfaceMaterial()
    val selected = options.indexOfFirst { it.value == value }
    val position =
        animateFloatAsState(
            targetValue = selected.toFloat(),
            animationSpec = tween(SegmentedGeometry.slideMillis(theme.isGlass), easing = EaseOutCubic),
            label = "segmentedThumb",
        )
    val trackSpec = remember(theme, material) { SegmentedGeometry.trackSpec(theme.look, material) }
    val thumbSpec = remember(theme, palette) { SegmentedGeometry.thumbSpec(theme.look, palette) }
    val labels = remember(theme, palette) { SegmentLabels.of(theme, palette) }
    val inset = SegmentedGeometry.insetDp(material)
    val thumbBlock = remember(thumbSpec, options.size, position, inset) { ThumbBlock(thumbSpec, options.size, position, inset) }
    val cellShape = theme.shapes.pill
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectableGroup()
                .panelSurface(trackSpec)
                .drawWithCache(thumbBlock)
                .padding(inset.dp),
    ) {
        options.forEachIndexed { index, option ->
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = SegmentedGeometry.TARGET_DP.dp)
                        .clip(cellShape)
                        .selectable(selected = index == selected, role = Role.RadioButton, onClick = { onChange(option.value) })
                        .padding(horizontal = Dimens.spaceXs),
                contentAlignment = Alignment.Center,
            ) {
                val style = if (index == selected) labels.selected else labels.idle
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.spaceXs)) {
                    option.icon?.let {
                        Icon(
                            it,
                            contentDescription = null,
                            tint = style.color,
                            modifier = Modifier.size(SegmentedGeometry.ICON_DP.dp),
                        )
                    }
                    Text(text = option.label, style = style, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The two label styles of a segmented control in one look. */
@Immutable
internal class SegmentLabels(
    /** The selected label. */
    val selected: TextStyle,
    /** An idle label. */
    val idle: TextStyle,
) {
    /** Building them. */
    companion object {
        /** The labels of [theme] for a thumb of [accent]: caps role at semibold, bigger and tighter in Liquid Glass. */
        fun of(
            theme: PanelTheme,
            accent: AccentPalette,
        ): SegmentLabels {
            val base = theme.typography.style(TextRole.Caps).copy(letterSpacing = 0.sp)
            val onAccent = Color(GlassFills.selectionInk(theme.look, accent))
            if (!theme.isGlass) {
                val weight = FontWeight(SegmentedGeometry.LABEL_WEIGHT)
                return SegmentLabels(
                    selected = base.copy(fontWeight = weight, color = onAccent),
                    idle = base.copy(fontWeight = weight, color = theme.textMuted),
                )
            }
            val glass =
                base.copy(
                    fontSize = SegmentedGeometry.GLASS_LABEL_SP.sp,
                    letterSpacing = SegmentedGeometry.GLASS_LABEL_TRACKING_SP.sp,
                )
            val halo =
                if (Argb.luminance(onAccent.toArgb()) > 0.5) {
                    Shadow(Color.Black.copy(alpha = SegmentedGeometry.HALO_ALPHA), blurRadius = SegmentedGeometry.HALO_BLUR)
                } else {
                    null
                }
            return SegmentLabels(
                selected = glass.copy(fontWeight = FontWeight(SegmentedGeometry.SELECTED_GLASS_WEIGHT), color = onAccent, shadow = halo),
                idle =
                    glass.copy(
                        fontWeight = FontWeight(SegmentedGeometry.LABEL_WEIGHT),
                        color = theme.text.copy(alpha = SegmentedGeometry.GLASS_IDLE_INK_ALPHA),
                    ),
            )
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelSegmentedPreview() =
    PreviewLooks {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            PanelSegmented(
                options = listOf(SegmentedOption(0, "Show"), SegmentedOption(1, "Blur"), SegmentedOption(2, "Hide")),
                value = 1,
                onChange = {},
            )
            GlassSurface {
                PanelSegmented(
                    options = listOf(SegmentedOption(0, "Dark"), SegmentedOption(1, "Light")),
                    value = 0,
                    onChange = {},
                )
            }
        }
    }
