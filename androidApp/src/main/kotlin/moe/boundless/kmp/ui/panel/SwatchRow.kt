package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the swatch row (`settings_swatch_row.dart`). Pure, so a test pins them. */
internal object SwatchRows {
    /** The swatch in Normal. */
    const val FLAT_SWATCH_DP = 36

    /** The swatch in Liquid Glass. */
    const val GLASS_SWATCH_DP = 44

    /** The width of a swatch and its label in Normal. */
    const val FLAT_SLOT_DP = 58

    /** The width of a swatch and its label in Liquid Glass. */
    const val GLASS_SLOT_DP = 62

    /** The gap between slots across in Normal. */
    const val FLAT_SPACING_DP = 18

    /** The gap between slots across in Liquid Glass. */
    const val GLASS_SPACING_DP = 14

    /** The gap between rows of slots in Normal. */
    const val FLAT_RUN_DP = 12

    /** The gap between rows of slots in Liquid Glass. */
    const val GLASS_RUN_DP = 14

    /** The gap between the swatch and its label. */
    const val LABEL_GAP_DP = 6

    /** The label size. */
    const val LABEL_SP = 11.5f

    /** The weight of the chosen label in Liquid Glass. */
    const val GLASS_CHOSEN_WEIGHT = 700

    /** The border of a Normal swatch: 2 dp when chosen, else 1 dp. */
    fun flatBorderDp(chosen: Boolean): Float = if (chosen) 2f else 1f

    /** The ring around a chosen Liquid Glass swatch. */
    const val GLASS_RING_DP = 1.5f

    /** The space between that ring and the swatch. */
    const val GLASS_RING_GAP_DP = 3.5f

    /** The corner radius of the ring. */
    const val GLASS_RING_RADIUS_DP = 15

    /** The corner radius of a Liquid Glass swatch. */
    const val GLASS_SWATCH_RADIUS_DP = 12

    /** The alpha of the hairline around a Liquid Glass swatch. */
    const val GLASS_HAIRLINE_ALPHA = 0.18

    /** The check on a Normal swatch. */
    const val FLAT_CHECK_DP = 14

    /** The check on a Liquid Glass swatch. */
    const val GLASS_CHECK_DP = 16

    /** The Liquid Glass swatch is a circle: 40 dp inside a 48 dp slot with the 4 dp ring gap (`_Ring` in the Flutter screen). */
    const val GLASS_CIRCLE_DP = 40
    const val GLASS_RING_SIZE_DP = 48
    const val GLASS_CIRCLE_RING_GAP_DP = 4

    /** The Liquid Glass grid (`_EvenGrid`): as many slots of at least 52 dp as fit, 8 dp apart, 16 dp between rows. */
    const val GLASS_SLOT_TARGET_DP = 52
    const val GLASS_GRID_GAP_DP = 8
    const val GLASS_GRID_RUN_DP = 16

    /** The check on a circle swatch. */
    const val GLASS_CIRCLE_CHECK_DP = 17

    /** The gap between a Liquid Glass swatch and its label. */
    const val GLASS_LABEL_GAP_DP = 7

    /** How many glass slots fit [widthDp], and how wide each is (whole dp, as the Flutter grid floors it). */
    fun glassColumns(widthDp: Float): Int = maxOf(1, ((widthDp + GLASS_GRID_GAP_DP) / (GLASS_SLOT_TARGET_DP + GLASS_GRID_GAP_DP)).toInt())

    fun glassSlotDp(
        widthDp: Float,
        columns: Int,
    ): Int = ((widthDp - GLASS_GRID_GAP_DP * (columns - 1)) / columns).toInt()

    /** The swatch side. */
    fun swatchDp(liquidGlass: Boolean): Int = if (liquidGlass) GLASS_SWATCH_DP else FLAT_SWATCH_DP

    /** The slot width. */
    fun slotDp(liquidGlass: Boolean): Int = if (liquidGlass) GLASS_SLOT_DP else FLAT_SLOT_DP

    /** The gap across. */
    fun spacingDp(liquidGlass: Boolean): Int = if (liquidGlass) GLASS_SPACING_DP else FLAT_SPACING_DP

    /** The gap down. */
    fun runDp(liquidGlass: Boolean): Int = if (liquidGlass) GLASS_RUN_DP else FLAT_RUN_DP

    /** The check on a swatch of [background]: black on a light swatch, white on a dark one. */
    fun checkInk(background: Int): Int = if (Argb.luminance(background) > 0.5) Argb.BLACK else Argb.WHITE
}

/**
 * A wrapped set of color swatches with a label under each and a check on the chosen one: the accent grid of the Appearance page and
 * every closed set of colors in the reader settings. Liquid Glass swatches are larger and the chosen one floats inside a ring. The
 * set is a selectable group; each swatch is a radio button that a screen reader hears by its label. Wrap it in a card yourself.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> SwatchRow(
    options: List<T>,
    value: T,
    colorOf: (T) -> Color,
    labelOf: (T) -> String,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    gradientOf: (T) -> List<Color> = { emptyList() },
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val labelStyle =
        remember(theme) {
            val base = theme.typography.style(TextRole.RowSubtitle)
            base.copy(
                fontSize = SwatchRows.LABEL_SP.sp,
                lineHeight = (SwatchRows.LABEL_SP * (if (glass) 1.3f else 1.5f)).sp,
            )
        }
    val hairline = remember(theme) { Color(theme.look.surface.glassInk(SwatchRows.GLASS_HAIRLINE_ALPHA)) }
    if (glass) {
        BoxWithConstraints(modifier = modifier.selectableGroup()) {
            val columns = SwatchRows.glassColumns(maxWidth.value)
            val slot = SwatchRows.glassSlotDp(maxWidth.value, columns).dp
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(SwatchRows.GLASS_GRID_GAP_DP.dp),
                verticalArrangement = Arrangement.spacedBy(SwatchRows.GLASS_GRID_RUN_DP.dp),
            ) {
                for (option in options) {
                    val chosen = option == value
                    SwatchSlot(
                        width = slot,
                        chosen = chosen,
                        onClick = { onChange(option) },
                        label = labelOf(option),
                        labelStyle = labelStyle,
                        theme = theme,
                        labelGap = SwatchRows.GLASS_LABEL_GAP_DP.dp,
                    ) {
                        CircleSwatch(colorOf(option), gradientOf(option), chosen, theme.text, hairline)
                    }
                }
            }
        }
        return
    }
    FlowRow(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(SwatchRows.spacingDp(glass).dp),
        verticalArrangement = Arrangement.spacedBy(SwatchRows.runDp(glass).dp),
    ) {
        for (option in options) {
            val chosen = option == value
            val color = colorOf(option)
            SwatchSlot(
                width = SwatchRows.slotDp(glass).dp,
                chosen = chosen,
                onClick = { onChange(option) },
                label = labelOf(option),
                labelStyle = labelStyle,
                theme = theme,
                labelGap = SwatchRows.LABEL_GAP_DP.dp,
            ) {
                FlatSwatch(color, chosen, if (chosen) theme.text else theme.border, theme.shapes.tile)
            }
        }
    }
}

// One selectable slot: the swatch, then its label. A screen reader hears a radio button named by the label.
@Composable
private fun SwatchSlot(
    width: Dp,
    chosen: Boolean,
    onClick: () -> Unit,
    label: String,
    labelStyle: TextStyle,
    theme: PanelTheme,
    labelGap: Dp,
    swatch: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.width(width).selectable(selected = chosen, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        swatch()
        Spacer(Modifier.height(labelGap))
        Text(
            text = label,
            style =
                labelStyle.copy(
                    color = if (chosen) theme.text else theme.textMuted,
                    fontWeight = if (theme.isGlass && chosen) FontWeight(SwatchRows.GLASS_CHOSEN_WEIGHT) else labelStyle.fontWeight,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

// The Flutter circle: a 48 dp ring slot, the chosen one inside a hairline ring, the disc painted with the accent's real gradient.
@Composable
private fun CircleSwatch(
    color: Color,
    stops: List<Color>,
    chosen: Boolean,
    ringColor: Color,
    hairline: Color,
) {
    val brush = remember(stops, color) { if (stops.size >= 2) Brush.linearGradient(stops) else SolidColor(color) }
    Box(
        modifier =
            Modifier
                .size(SwatchRows.GLASS_RING_SIZE_DP.dp)
                .then(if (chosen) Modifier.border(SwatchRows.GLASS_RING_DP.dp, ringColor, CircleShape) else Modifier)
                .padding(SwatchRows.GLASS_CIRCLE_RING_GAP_DP.dp)
                .background(brush, CircleShape)
                .border(1.dp, hairline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (chosen) Check(stops.lastOrNull() ?: color, SwatchRows.GLASS_CIRCLE_CHECK_DP.dp)
    }
}

@Composable
private fun FlatSwatch(
    color: Color,
    chosen: Boolean,
    borderColor: Color,
    shape: RoundedCornerShape,
) {
    Box(
        modifier =
            Modifier
                .size(SwatchRows.FLAT_SWATCH_DP.dp)
                .background(color, shape)
                .border(SwatchRows.flatBorderDp(chosen).dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (chosen) Check(color, SwatchRows.FLAT_CHECK_DP.dp)
    }
}

@Composable
private fun Check(
    background: Color,
    size: Dp,
) {
    Icon(
        imageVector = Icons.Filled.Check,
        contentDescription = null,
        tint = Color(SwatchRows.checkInk(background.toArgb())),
        modifier = Modifier.size(size),
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SwatchRowPreview() =
    PreviewLooks {
        val colors = remember { listOf(Color(0xFF4B3AED), Color(0xFFE8732A), Color(0xFFE6E6EB), Color(0xFFE0447B), Color(0xFF12A37E)) }
        val names = remember { listOf("Default", "Nova", "Mono", "Blossom", "Mint") }
        SwatchRow(
            options = remember { listOf(0, 1, 2, 3, 4) },
            value = 1,
            colorOf = { colors[it] },
            labelOf = { names[it] },
            onChange = {},
            modifier = Modifier.padding(24.dp),
        )
    }
