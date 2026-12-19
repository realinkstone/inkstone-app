package moe.boundless.ui.mint

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** How often [fittedRowSize] shrinks a size whose row still overflows, since each pass leaves only rounding behind. */
private const val FIT_PASSES = 8

/**
 * The font size at which a row of letters, drawn one by one, runs the width [width] and no further, never above [largest].
 * [rowWidth] is what the row measures at a size: each letter rounds up to whole pixels and loses the kerning a whole line has, so the
 * row is wider than the same words measured as one string, by about 4 percent in capitals. The size shrinks in proportion to the
 * overflow until the measured row fits.
 */
internal fun fittedRowSize(
    width: Float,
    largest: Float,
    rowWidth: (Float) -> Float,
): Float {
    var size = largest
    repeat(FIT_PASSES) {
        val actual = rowWidth(size)
        if (actual <= width || actual <= 0f) return size
        size *= width / actual
    }
    return size
}

/**
 * A headline in heavy wide capitals, sized so its one line runs the full width it is given and no further (never above [largest]).
 * When [animate], its letters flip up from below one after another, as the Mint pages do; pass false under reduced motion. Read aloud
 * as one heading.
 */
@Composable
public fun FittedHeadline(
    text: String,
    modifier: Modifier = Modifier,
    largest: TextUnit = 120.sp,
    animate: Boolean = true,
) {
    val style = MintType.display(LocalMintFonts.current)
    val measurer = rememberTextMeasurer()
    val shown = text.mintCaps()
    BoxWithConstraints(
        modifier.clearAndSetSemantics {
            contentDescription = text
            heading()
        },
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val size =
            remember(shown, style, widthPx, largest) {
                fittedRowSize(widthPx, largest.value) { candidate ->
                    val letters = style.copy(fontSize = candidate.sp)
                    shown
                        .sumOf { letter ->
                            measurer.measure(letter.toString(), letters, maxLines = 1, constraints = Constraints()).size.width
                        }.toFloat()
                }
            }.sp
        val accent = LocalMintAccent.current
        val metal = remember(accent) { mintMetalBrush(accent) }
        val letterStyle = if (metal != null) style.copy(fontSize = size, brush = metal) else style.copy(fontSize = size)
        Row {
            shown.forEachIndexed { index, letter ->
                val progress = remember(shown) { Animatable(if (animate) 0f else 1f) }
                LaunchedEffect(shown, animate) {
                    if (!animate) {
                        progress.snapTo(1f)
                        return@LaunchedEffect
                    }
                    delay(index * MintMotion.LETTER_STAGGER_MS.toLong())
                    progress.animateTo(1f, tween(MintMotion.LETTER_MS, easing = MintMotion.Ease))
                }
                BasicText(
                    letter.toString(),
                    style = letterStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier =
                        Modifier.graphicsLayer {
                            val left = 1f - progress.value
                            translationY = this.size.height * 1.05f * left
                            rotationX = -82f * left
                            alpha = if (progress.value > 0f) 1f else 0f
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        },
                )
            }
        }
    }
}
