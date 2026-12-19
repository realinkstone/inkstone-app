package moe.boundless.kmp.tabs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.R
import moe.boundless.kmp.library.home.ListRowRecipes
import moe.boundless.kmp.ui.images.CoverGlow
import moe.boundless.kmp.ui.images.CoverImage
import moe.boundless.kmp.ui.panel.GlassTile
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/**
 * Tells a tab's state holder when its screen is on screen and when it is not, so it reads and follows the library only while it is
 * seen. The holder starts stopped; the first start reads it, a stop after that pauses it, and a tab that leaves the composition stops.
 */
@Composable
internal fun ScreenVisibilityEffect(
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val start by rememberUpdatedState(onStart)
    val stop by rememberUpdatedState(onStop)
    LifecycleStartEffect(Unit) {
        start()
        onStopOrDispose { stop() }
    }
}

/** A cover address as the image loader wants it, or null for a title with none. */
internal fun coverRef(
    url: String?,
    sourceId: String,
    headers: Map<String, String>?,
): ImageRef? = url?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) }

/**
 * One title of a list on the Updates, Upcoming and Stats tabs, in the recipe of the Library list: a bordered row in Normal and a
 * painted tile in Liquid Glass, the cover with its glow, the title, the source and a detail line, and whatever [trailing] puts at the
 * end. A tap opens the title and a long press, when [onLongClick] is given, opens its menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabTitleRow(
    title: String,
    source: String,
    cover: ImageRef?,
    pinned: Boolean,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val shape = if (glass) theme.shapes.tile else theme.shapes.card
    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().clip(shape)) {
            CoverGlow(ref = cover, blurred = false, modifier = Modifier.matchParentSize())
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longClickLabel)
                        .padding(ListRowRecipes.paddingDp(glass).dp),
                horizontalArrangement = Arrangement.spacedBy(ListRowRecipes.coverGapDp(glass).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(ListRowRecipes.coverDp(false).dp)
                            .aspectRatio(Dimens.coverAspect)
                            .clip(theme.shapes.cover)
                            .background(theme.surfaceSolid),
                ) {
                    CoverImage(ref = cover, blurred = false, modifier = Modifier.fillMaxSize())
                }
                TitleText(title = title, source = source, pinned = pinned, detail = detail, modifier = Modifier.weight(1f))
                trailing()
            }
        }
    }
    val frame = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    if (glass) {
        GlassTile(modifier = frame, radius = PanelRadius.Tile) { content() }
    } else {
        Box(modifier = frame.clip(shape).background(theme.surfaceSolid).border(Dimens.dividerFlat, theme.border, shape)) { content() }
    }
}

@Composable
private fun TitleText(
    title: String,
    source: String,
    pinned: Boolean,
    detail: String?,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val titleStyle =
        remember(theme) {
            theme.typography.style(TextRole.RowLabel).copy(
                fontSize = ListRowRecipes.titleSp(glass).sp,
                fontWeight = if (glass) FontWeight(ListRowRecipes.TITLE_GLASS_WEIGHT) else FontWeight.Normal,
                letterSpacing = if (glass) ListRowRecipes.TITLE_GLASS_TRACKING_SP.sp else 0.sp,
                color = theme.text,
            )
        }
    val metaStyle = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pinned) {
                Icon(
                    imageVector = Icons.Filled.PushPin,
                    contentDescription = stringResource(R.string.library_pinned),
                    modifier = Modifier.size(ListRowRecipes.PIN_DP.dp),
                    tint = theme.accent.tint,
                )
                Spacer(Modifier.width(Dimens.spaceXs))
            }
            Text(text = title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(text = source, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(text = detail, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small pill at the end of a row: the count of new chapters, or when a title is due. [tone] is the fill, or the accent when null. */
@Composable
internal fun TabChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color? = null,
    emphasized: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val style = remember(theme) { theme.typography.style(TextRole.Badge) }
    val shape = RoundedCornerShape(percent = 50)
    val fill = tone ?: theme.accent.tint
    val box =
        if (emphasized) {
            if (tone == null) modifier.clip(shape).background(theme.accent.brush) else modifier.clip(shape).background(fill)
        } else {
            modifier
                .clip(
                    shape,
                ).background(fill.copy(alpha = CHIP_SOFT_ALPHA))
                .border(Dimens.dividerFlat, fill.copy(alpha = CHIP_RIM_ALPHA), shape)
        }
    Box(modifier = box.padding(horizontal = CHIP_SIDE_DP.dp, vertical = CHIP_TOP_DP.dp), contentAlignment = Alignment.Center) {
        Text(text = text, style = style.copy(color = if (emphasized) theme.accent.onAccent else fill), maxLines = 1)
    }
}

private const val CHIP_SIDE_DP = 9
private const val CHIP_TOP_DP = 4
private const val CHIP_SOFT_ALPHA = 0.14f
private const val CHIP_RIM_ALPHA = 0.4f
