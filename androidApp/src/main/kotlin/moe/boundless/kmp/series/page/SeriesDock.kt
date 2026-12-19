package moe.boundless.kmp.series.page

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.panel.FloatingCapsule
import moe.boundless.kmp.ui.panel.FloatingCapsules
import moe.boundless.kmp.ui.panel.LensTabFace
import moe.boundless.kmp.ui.panel.panelSurface
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.max
import kotlin.math.min

/** The three parts of a title's page on a phone, and the two of the wide layout's second pane (Read is Chapters there). */
internal enum class SeriesTab {
    Info,
    Read,
    Comments,
}

/** The numbers of the dock (the Flutter `_SeriesTabDock`, as the Apple dock has them). Pure, so a test pins them. */
internal object SeriesDockMetrics {
    const val HEIGHT_DP = 58f
    const val SEGMENT_MAX_DP = 100f
    const val PAD_DP = 5f

    /** The space kept either side of the capsule in a narrow window. */
    const val SIDE_MARGIN_DP = 16f
    const val ICON_DP = 20
    const val LABEL_SP = 11f
    const val SPRING_DAMPING = 0.72f
    const val SPRING_STIFFNESS = 273f

    /** The width of one part of a dock of [count] parts in a window [availableDp] wide. */
    fun segmentDp(
        availableDp: Float,
        count: Int,
    ): Float = min(SEGMENT_MAX_DP, max(0f, availableDp - 2f * SIDE_MARGIN_DP - 2f * PAD_DP) / max(1, count))

    /** The width of the whole dock. */
    fun widthDp(
        segmentDp: Float,
        count: Int,
    ): Float = segmentDp * count + 2f * PAD_DP

    /** The lens' distance from the start edge when it sits at [position] (a part index, fractional while it glides), in pixels. */
    fun lensOffsetPx(
        position: Float,
        segmentPx: Float,
        padPx: Float,
        rtl: Boolean,
    ): Float = (position * segmentPx + padPx) * (if (rtl) -1f else 1f)
}

/**
 * The tab dock of a title's page (the Flutter `_SeriesTabDock`): one floating glass capsule over the lists, with a lens of the accent
 * under the part in front that a spring carries from one part to the next. There is no second track inside the capsule. The lists keep
 * [DockClearance] free at their end so the last row is never under it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SeriesDock(
    selected: SeriesTab,
    onSelect: (SeriesTab) -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<SeriesTab> = SeriesTab.entries,
) {
    val theme = MaterialTheme.panel
    val info = stringResource(R.string.series_tab_info)
    val read = stringResource(R.string.series_tab_read)
    val comments = stringResource(R.string.series_tab_comments)
    val description = stringResource(R.string.series_tabs_description)
    val index = tabs.indexOf(selected).coerceAtLeast(0)
    val reduceMotion = rememberReduceMotion()
    val position = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index, reduceMotion) {
        if (reduceMotion) {
            position.snapTo(index.toFloat())
        } else {
            position.animateTo(
                index.toFloat(),
                spring(dampingRatio = SeriesDockMetrics.SPRING_DAMPING, stiffness = SeriesDockMetrics.SPRING_STIFFNESS),
            )
        }
    }
    BoxWithConstraints(modifier = modifier) {
        val segmentDp = SeriesDockMetrics.segmentDp(maxWidth.value, tabs.size)
        val segment = segmentDp.dp
        val lensHeight = SeriesDockMetrics.HEIGHT_DP - 2f * SeriesDockMetrics.PAD_DP
        val lens = remember(theme, lensHeight) { FloatingCapsules.lens(theme.look, lensHeight) }
        val ink = remember(theme) { Color(FloatingCapsules.lensInk(theme.look)) }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val density = LocalDensity.current
        val segmentPx = with(density) { segment.toPx() }
        val padPx = with(density) { SeriesDockMetrics.PAD_DP.dp.toPx() }
        FloatingCapsule(
            heightDp = SeriesDockMetrics.HEIGHT_DP,
            modifier =
                Modifier
                    .width(SeriesDockMetrics.widthDp(segmentDp, tabs.size).dp)
                    .tag("series_dock")
                    .semantics { contentDescription = description },
        ) {
            Box(
                modifier =
                    Modifier
                        .offset(y = SeriesDockMetrics.PAD_DP.dp)
                        .width(segment)
                        .height(lensHeight.dp)
                        .graphicsLayer {
                            translationX = SeriesDockMetrics.lensOffsetPx(position.value, segmentPx, padPx, rtl)
                        }.panelSurface(lens),
            )
            Row(modifier = Modifier.fillMaxHeight().padding(horizontal = SeriesDockMetrics.PAD_DP.dp).selectableGroup()) {
                for (tab in tabs) {
                    val label =
                        when (tab) {
                            SeriesTab.Info -> info
                            SeriesTab.Read -> read
                            SeriesTab.Comments -> comments
                        }
                    val presses = remember { MutableInteractionSource() }
                    Box(
                        modifier =
                            Modifier
                                .width(segment)
                                .fillMaxHeight()
                                .tag("series_dock_${tab.name.lowercase()}")
                                .selectable(
                                    selected = tab == selected,
                                    interactionSource = presses,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onSelect(tab) },
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .padding(vertical = SeriesDockMetrics.PAD_DP.dp)
                                .clip(CircleShape)
                                .indication(presses, LocalIndication.current),
                        )
                        LensTabFace(
                            icon = tab.icon(),
                            label = label,
                            selected = tab == selected,
                            selectedInk = ink,
                            showLabel = true,
                            iconSize = SeriesDockMetrics.ICON_DP.dp,
                            labelStyle = dockLabelStyle(MaterialTheme.panel.typography.family),
                            labelGap = 3.dp,
                        )
                    }
                }
            }
        }
    }
}

private fun SeriesTab.icon() =
    when (this) {
        SeriesTab.Info -> Icons.Outlined.Info
        SeriesTab.Read -> Icons.AutoMirrored.Outlined.MenuBook
        SeriesTab.Comments -> Icons.AutoMirrored.Outlined.Chat
    }

private fun dockLabelStyle(family: FontFamily) =
    TextStyle(
        fontFamily = family,
        fontSize = SeriesDockMetrics.LABEL_SP.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    )

/** How much room the end of a list keeps for the floating dock. */
internal val DockClearance = 96.dp

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SeriesDockPreview() = PreviewLooks { SeriesDock(selected = SeriesTab.Read, onSelect = {}, modifier = Modifier.padding(24.dp)) }
