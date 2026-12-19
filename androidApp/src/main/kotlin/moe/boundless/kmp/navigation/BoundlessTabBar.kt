package moe.boundless.kmp.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.kmp.ui.panel.FloatingCapsule
import moe.boundless.kmp.ui.panel.FloatingCapsules
import moe.boundless.kmp.ui.panel.LensTabFace
import moe.boundless.kmp.ui.panel.panelSurface
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.max
import kotlin.math.min

/** The metrics of the floating bar: one glass capsule, a part of it per tab, and a lens that glides under the tab in front. */
internal object TabBarMetrics {
    /** The widest a tab grows. */
    const val SLOT_MAX_DP = 76f

    /** Under this a tab keeps its icon and drops its word. */
    const val LABELS_MIN_SLOT_DP = 56f

    /** The space kept either side of the capsule. */
    const val SIDE_MARGIN_DP = 16f

    /**
     * The inset of the lens from the sides of its tab and from the top and bottom of the capsule: one gap all round, so the lens
     * under an end tab runs concentric with the capsule's end.
     */
    const val LENS_INSET_X_DP = 6f
    const val LENS_INSET_Y_DP = 6f

    const val ICON_DP = 24
    const val LABEL_GAP_DP = 2
    const val LABEL_SP = 11f
    const val SPRING_STIFFNESS = 380f
    const val SPRING_DAMPING = 0.82f

    val barHeight = 64.dp
    val bottomGap = 10.dp

    /** Everything the bar takes above the system inset: the capsule and the gap under it. */
    val footprint: Dp = barHeight + bottomGap

    /** The air between a notice and the bar or the Continue button it rides over. */
    const val NOTICE_GAP_DP = 8f

    /** The air between the bar and the Continue button above it. */
    const val CONTINUE_GAP_DP = 10f

    /**
     * How far a page's snackbar rides above the seat its scaffold gives it, which already clears the system inset. [barLiftDp] is the
     * free edge above the bar (the inset itself while the bar is away) and [continueDp] the height of the Continue button, or zero.
     */
    fun noticeLiftDp(
        barLiftDp: Float,
        insetDp: Float,
        continueDp: Float,
    ): Float {
        val overBar = max(0f, barLiftDp - insetDp)
        val overButton = if (continueDp > 0f) CONTINUE_GAP_DP + continueDp else 0f
        return overBar + overButton + NOTICE_GAP_DP
    }

    /** The width of one tab in a window [availableDp] wide with [count] tabs. */
    fun slotDp(
        availableDp: Float,
        count: Int,
    ): Float = min(SLOT_MAX_DP, max(0f, availableDp - 2f * SIDE_MARGIN_DP) / max(1, count))

    /** Whether a tab [slotDp] wide has room for its word. */
    fun showsLabels(slotDp: Float): Boolean = slotDp >= LABELS_MIN_SLOT_DP

    /** The lens' distance from the start edge when it sits at [position] (a tab index, fractional while it glides), in pixels. */
    fun lensOffsetPx(
        position: Float,
        slotPx: Float,
        insetPx: Float,
        rtl: Boolean,
    ): Float = (position * slotPx + insetPx) * (if (rtl) -1f else 1f)
}

/**
 * How far a tab's scrolling content must keep clear at the bottom for the floating bar: the bar's footprint plus the system inset
 * under it. Zero where there is no bar over the content, so a page reads it with no condition.
 */
internal val LocalTabBarClearance = compositionLocalOf { 0.dp }

/**
 * How far a page's snackbar must ride above its seat to clear the floating bar and the Continue button. Read while placing, so the
 * bar sliding away takes the notice down with it. Zero where no bar covers the page.
 */
internal val LocalNoticeLift = compositionLocalOf<() -> Dp> { { 0.dp } }

/**
 * The floating tab bar: one glass capsule with an icon and a word per tab, and a lens of the accent that a spring carries under the
 * tab in front. Nothing else moves, so a switch is the lens gliding and the colors following it. A press and hold asks for the
 * sidebar where [onSummon] is given. [reduceMotion] jumps instead of gliding.
 */
@Composable
internal fun BoundlessTabBar(
    tabs: List<AppTab>,
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    onSummon: (() -> Unit)?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val index = tabs.indexOf(selected).coerceAtLeast(0)
    val position = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index, reduceMotion) {
        if (reduceMotion) {
            position.snapTo(index.toFloat())
        } else {
            position.animateTo(
                index.toFloat(),
                spring(dampingRatio = TabBarMetrics.SPRING_DAMPING, stiffness = TabBarMetrics.SPRING_STIFFNESS),
            )
        }
    }
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().height(TabBarMetrics.footprint),
        contentAlignment = Alignment.TopCenter,
    ) {
        val slotDp = TabBarMetrics.slotDp(maxWidth.value, tabs.size)
        val slot = slotDp.dp
        val labels = TabBarMetrics.showsLabels(slotDp)
        val ink = remember(theme) { Color(FloatingCapsules.lensInk(theme.look)) }
        val labelStyle = remember(theme) { labelStyle(theme.typography.family) }
        FloatingCapsule(heightDp = TabBarMetrics.barHeight.value, modifier = Modifier.width(slot * tabs.size)) {
            Lens(theme = theme, slot = slot, position = { position.value })
            Row(modifier = Modifier.fillMaxHeight().selectableGroup()) {
                for (tab in tabs) {
                    TabSlot(
                        tab = tab,
                        selected = tab == selected,
                        width = slot,
                        labelShown = labels,
                        selectedInk = ink,
                        labelStyle = labelStyle,
                        onSelect = onSelect,
                        onSummon = onSummon,
                    )
                }
            }
        }
    }
}

// The accent lens under the tab in front. Its place is read while drawing, so a glide redraws one layer and never recomposes.
@Composable
private fun Lens(
    theme: PanelTheme,
    slot: Dp,
    position: () -> Float,
) {
    val lensHeight = TabBarMetrics.barHeight.value - 2f * TabBarMetrics.LENS_INSET_Y_DP
    val spec = remember(theme, lensHeight) { FloatingCapsules.lens(theme.look, lensHeight) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val slotPx = with(density) { slot.toPx() }
    val insetPx = with(density) { TabBarMetrics.LENS_INSET_X_DP.dp.toPx() }
    Box(
        modifier =
            Modifier
                .offset(y = TabBarMetrics.LENS_INSET_Y_DP.dp)
                .width(slot - (2f * TabBarMetrics.LENS_INSET_X_DP).dp)
                .height(lensHeight.dp)
                .graphicsLayer { translationX = TabBarMetrics.lensOffsetPx(position(), slotPx, insetPx, rtl) }
                .panelSurface(spec),
    )
}

// One tab. The whole tab takes the touch; only the press ripple is cut to the shape of the lens.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabSlot(
    tab: AppTab,
    selected: Boolean,
    width: Dp,
    labelShown: Boolean,
    selectedInk: Color,
    labelStyle: TextStyle,
    onSelect: (AppTab) -> Unit,
    onSummon: (() -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    val label = stringResource(tab.labelRes())
    val presses = remember { MutableInteractionSource() }
    Box(
        modifier =
            Modifier
                .width(width)
                .fillMaxHeight()
                .tag(tab.testTag)
                .semantics(mergeDescendants = true) {
                    role = Role.Tab
                    this.selected = selected
                    contentDescription = label
                }.combinedClickable(
                    interactionSource = presses,
                    indication = null,
                    onClick = { onSelect(tab) },
                    onLongClick =
                        onSummon?.let { summon ->
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                summon()
                            }
                        },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .matchParentSize()
                .padding(horizontal = TabBarMetrics.LENS_INSET_X_DP.dp, vertical = TabBarMetrics.LENS_INSET_Y_DP.dp)
                .clip(CircleShape)
                .indication(presses, LocalIndication.current),
        )
        LensTabFace(
            icon = tab.icon(selected),
            label = label,
            selected = selected,
            selectedInk = selectedInk,
            showLabel = labelShown,
            iconSize = TabBarMetrics.ICON_DP.dp,
            labelStyle = labelStyle,
            labelGap = TabBarMetrics.LABEL_GAP_DP.dp,
        )
    }
}

private fun labelStyle(family: FontFamily) =
    TextStyle(
        fontFamily = family,
        fontSize = TabBarMetrics.LABEL_SP.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    )

/** These paddings with the floating bar's clearance added under the content, for a tab's scroller. */
@Composable
internal fun PaddingValues.clearingTabBar(): PaddingValues {
    val clearance = LocalTabBarClearance.current
    val direction = LocalLayoutDirection.current
    return remember(this, clearance, direction) {
        PaddingValues(
            start = calculateStartPadding(direction),
            top = calculateTopPadding(),
            end = calculateEndPadding(direction),
            bottom = calculateBottomPadding() + clearance,
        )
    }
}
