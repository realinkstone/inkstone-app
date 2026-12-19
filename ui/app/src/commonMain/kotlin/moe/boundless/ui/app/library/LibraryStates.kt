package moe.boundless.ui.app.library

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryHealth
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_health_dismiss
import moe.boundless.ui.app.resources.library_health_find
import moe.boundless.ui.app.resources.library_health_message
import moe.boundless.ui.app.resources.library_health_migrate
import moe.boundless.ui.app.resources.library_loading
import moe.boundless.ui.app.resources.library_loading_more
import moe.boundless.ui.app.resources.library_retry
import moe.boundless.ui.app.resources.library_unknown_error
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.SweepStrip
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val SKELETON_ROWS = 3
private const val PULSE_MS = 900
private const val PULSE_LOW = 0.45f
private val StripHeight = 2.dp

/**
 * The covers of a library that is on its way, as quiet tiles on the page's own surface, so the screen is never blank (design section
 * 13). They breathe slowly while [animate] is on. The columns come from the same rule as the grid, so the real covers land where the
 * tiles were.
 */
@Composable
internal fun LibraryLoading(
    density: LibraryGridDensity,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(Res.string.library_loading)
    val pulse =
        if (animate) {
            rememberInfiniteTransition()
                .animateFloat(
                    initialValue = 1f,
                    targetValue = PULSE_LOW,
                    animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = MintMotion.Ease), RepeatMode.Reverse),
                ).value
        } else {
            1f
        }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .testTag(LibraryTags.LOADING)
            .semantics { contentDescription = description },
    ) {
        val columns =
            remember(maxWidth, density) {
                val available = (maxWidth - MintMetrics.Gutter * 2).value.toDouble()
                val widest = LibraryDensityRules.maxTileWidthDp(density, maxWidth.value.toDouble())
                AdaptiveGrid.columnCount(available, widest, GridRecipes.GAP_ACROSS_DP.toDouble())
            }
        Column(
            Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 12.dp).graphicsLayer { alpha = pulse },
            verticalArrangement = Arrangement.spacedBy(GridRecipes.GAP_DOWN_DP.dp),
        ) {
            repeat(SKELETON_ROWS) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GridRecipes.GAP_ACROSS_DP.dp)) {
                    repeat(columns) { SkeletonTile(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SkeletonTile(modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(GridRecipes.COVER_ASPECT)
                .clip(CoverShape)
                .background(MintColors.Surface),
        )
        Box(Modifier.fillMaxWidth(0.8f).height(10.dp).background(MintColors.Surface))
        Box(Modifier.fillMaxWidth(0.4f).height(8.dp).background(MintColors.Surface))
    }
}

/** The first page failed and nothing is kept: the words as the source gave them, and Retry. */
@Composable
internal fun LibraryFailed(
    error: ScreenError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = MintMetrics.Gutter)
            .testTag(LibraryTags.FAILED),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        BasicText(error.message.ifBlank { stringResource(Res.string.library_unknown_error) }, style = MintType.body(fonts))
        MintButton(stringResource(Res.string.library_retry), onRetry, Modifier.testTag(LibraryTags.FAILED_RETRY))
    }
}

/**
 * The empty state of [reason]: a heavy headline, the note under it, and the actions [EmptyRules] gives it. [search] is quoted back when
 * it is what matched nothing. [onAction] gets the one the reader chose.
 */
@Composable
internal fun LibraryEmpty(
    reason: LibraryEmptyReason,
    search: String,
    onAction: (EmptyAction) -> Unit,
    modifier: Modifier = Modifier,
    canBrowse: Boolean = true,
) {
    val fonts = LocalMintFonts.current
    val spec = EmptyRules.of(reason, search)
    val title = if (spec.text == null) stringResource(spec.titleRes) else stringResource(spec.titleRes, spec.text)
    val note = spec.noteRes?.let { stringResource(it) }
    val actionLabel = spec.actionRes?.let { stringResource(it) }
    val secondaryLabel = spec.secondaryRes?.let { stringResource(it) }
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = MintMetrics.Gutter)
            .testTag(LibraryTags.EMPTY),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        BasicText(
            title.mintCaps(),
            Modifier.widthIn(max = 560.dp).semantics { heading() },
            style = MintType.display(fonts).copy(fontSize = 34.sp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 5,
        )
        if (note != null) BasicText(note, Modifier.widthIn(max = 560.dp), style = MintType.body(fonts))
        val action = spec.action?.takeIf { canBrowse || it != EmptyAction.Browse }
        if (action != null && actionLabel != null) {
            MintButton(actionLabel, { onAction(action) }, Modifier.testTag(LibraryTags.EMPTY_ACTION))
        }
        val secondary = spec.secondary
        if (secondary != null && secondaryLabel != null) {
            MintTextAction(secondaryLabel, { onAction(secondary) }, Modifier.testTag(LibraryTags.EMPTY_SECONDARY), tone = MintTone.Dim)
        }
    }
}

/** The last item of the list: the next page on its way, or the failure of one with Retry, below the cards that were kept. */
@Composable
internal fun LibraryFooterContent(
    footer: LibraryFooter,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Box(modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        when (footer) {
            LibraryFooter.None -> {}

            LibraryFooter.Loading -> {
                MonoLabel(stringResource(Res.string.library_loading_more))
            }

            is LibraryFooter.Failed -> {
                Row(
                    Modifier.testTag(LibraryTags.FOOTER_ERROR),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BasicText(
                        footer.error.message.ifBlank { stringResource(Res.string.library_unknown_error) },
                        Modifier.weight(1f, fill = false),
                        style = MintType.body(fonts).copy(fontSize = 13.sp, lineHeight = 18.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MintTextAction(stringResource(Res.string.library_retry), onRetry, Modifier.testTag(LibraryTags.FOOTER_RETRY))
                }
            }
        }
    }
}

/**
 * The nudge for titles whose source is not installed: how many, and Find, Migrate and Dismiss. A hairline frame on the page, quiet. It
 * stays away until the set of missing sources changes.
 */
@Composable
internal fun LibraryHealthBanner(
    health: LibraryHealth,
    onFind: () -> Unit,
    onMigrate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = MintMetrics.Gutter, vertical = 8.dp)
            .border(MintMetrics.Hairline, MintColors.Line, shape)
            .padding(start = 14.dp, top = 12.dp, end = 8.dp, bottom = 2.dp)
            .testTag(LibraryTags.HEALTH_BANNER),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(
            pluralStringResource(Res.plurals.library_health_message, health.titleCount, health.titleCount),
            Modifier.padding(end = 6.dp),
            style = MintType.body(fonts).copy(fontSize = 14.sp, lineHeight = 20.sp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MintTextAction(stringResource(Res.string.library_health_find), onFind, Modifier.testTag(LibraryTags.HEALTH_FIND))
            MintTextAction(stringResource(Res.string.library_health_migrate), onMigrate, Modifier.testTag(LibraryTags.HEALTH_MIGRATE))
            Box(Modifier.weight(1f))
            MintTextAction(
                stringResource(Res.string.library_health_dismiss),
                onDismiss,
                Modifier.testTag(LibraryTags.HEALTH_DISMISS),
                tone = MintTone.Dim,
            )
        }
    }
}

/**
 * The thin strip under the bar that shows a bulk action's progress: the accent along a hairline, filled to the share done, or a
 * segment sliding across when the total is not known. It keeps its height when there is none, so nothing jumps.
 */
@Composable
internal fun BulkProgressStrip(
    bulk: LibraryBulkProgress?,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(StripHeight)) {
        if (bulk == null) return@Box
        val fraction = BulkProgressRules.fractionOf(bulk)
        val strip = Modifier.fillMaxWidth().testTag(LibraryTags.BULK_PROGRESS)
        if (fraction != null) {
            MintProgressBar(fraction, strip, height = StripHeight)
        } else {
            SweepStrip(animate, strip)
        }
    }
}
