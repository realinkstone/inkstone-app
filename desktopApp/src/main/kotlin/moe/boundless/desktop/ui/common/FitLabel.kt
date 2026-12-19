package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

/**
 * The rule for a key text that has one line: the names of tabs, buttons, chips, titles and rows are never cut mid word, and never
 * cut without a sign. A text that does not fit first gets room from its neighbours (that is the layout's job, the label
 * takes what it is given), then a slightly smaller size down to [FLOOR], and only then an ellipsis, with the full text in a tooltip
 * and in the accessibility description. This object is the decision, free of any UI so it can be tested with plain numbers.
 */
internal object FitText {
    /** The smallest share of its size a label shrinks to before it is cut with an ellipsis. */
    const val FLOOR = 0.88f

    /** A hair of room so a text scaled to exactly the free width does not lose its last pixel to rounding. */
    private const val MARGIN = 0.99f

    /** What to do with a label: draw it at [scale] of its size, and cut it with an ellipsis when [cut]. */
    data class Fit(
        val scale: Float,
        val cut: Boolean,
    )

    /** The size and cut for a text [natural] pixels wide in [available] pixels of room, never smaller than [floor]. */
    fun decide(
        natural: Float,
        available: Float,
        floor: Float = FLOOR,
    ): Fit {
        if (natural.isNaN() || available.isNaN() || natural <= 0f || natural <= available) return Fit(1f, false)
        if (available <= 0f) return Fit(floor, true)
        val ratio = available / natural
        return Fit(scale = maxOf(floor, ratio * MARGIN), cut = ratio < floor)
    }

    /** [style] drawn at [scale] of its size: the size, and the line height and tracking that are in sp, scale together. */
    fun scaled(
        style: TextStyle,
        scale: Float,
    ): TextStyle {
        if (scale >= 1f) return style
        val size = if (style.fontSize.isSp) style.fontSize else DEFAULT_SIZE
        return style.copy(
            fontSize = size * scale.toDouble(),
            lineHeight = if (style.lineHeight.isSp) style.lineHeight * scale.toDouble() else style.lineHeight,
            letterSpacing = if (style.letterSpacing.isSp) style.letterSpacing * scale.toDouble() else style.letterSpacing,
        )
    }

    private val DEFAULT_SIZE: TextUnit = 14.sp
}

/**
 * A one line label that keeps all its words. It is [text] in [style] at full size when it fits the room it is given, a little
 * smaller (down to [FitText.FLOOR]) when it does not, and then, only if it still does not fit, ends in an ellipsis with the full
 * text in a tooltip when [tip] is on. The full text is also its accessibility text, cut or not. It never clips: use it instead of
 * a [androidx.compose.material3.Text] with `maxLines = 1` for any word the reader needs to read, and give it room first by
 * letting the neighbouring badge or hint take what is left.
 */
@Composable
internal fun FitLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Unspecified,
    tip: Boolean = true,
    floor: Float = FitText.FLOOR,
) {
    val base = LocalTextStyle.current.merge(style)
    val ink =
        if (color.isSpecified) {
            color
        } else if (base.color.isSpecified) {
            base.color
        } else {
            LocalContentColor.current
        }
    val cut = remember { mutableStateOf(false) }
    val element = FitLabelElement(text, base.merge(TextStyle(color = ink, textAlign = textAlign)), floor, cut)
    if (tip && cut.value) {
        Tip(text, modifier) { Spacer(Modifier.then(element)) }
    } else {
        Spacer(modifier.then(element))
    }
}

private class FitLabelElement(
    val text: String,
    val style: TextStyle,
    val floor: Float,
    val cut: MutableState<Boolean>,
) : ModifierNodeElement<FitLabelNode>() {
    override fun create() = FitLabelNode(text, style, floor, cut)

    override fun update(node: FitLabelNode) = node.update(text, style, floor, cut)

    override fun equals(other: Any?): Boolean =
        other is FitLabelElement && text == other.text && style == other.style && floor == other.floor && cut === other.cut

    override fun hashCode(): Int =
        ((text.hashCode() * HASH + style.hashCode()) * HASH + floor.hashCode()) * HASH + System.identityHashCode(cut)

    override fun InspectorInfo.inspectableProperties() {
        name = "fitLabel"
        properties["text"] = text
    }

    private companion object {
        const val HASH = 31
    }
}

/** Measures the text with the text layout itself, in one pass, and draws what it measured: no second composition to settle a size. */
private class FitLabelNode(
    private var text: String,
    private var style: TextStyle,
    private var floor: Float,
    private var cut: MutableState<Boolean>,
) : Modifier.Node(),
    LayoutModifierNode,
    DrawModifierNode,
    SemanticsModifierNode,
    CompositionLocalConsumerModifierNode {
    private var measurer: TextMeasurer? = null
    private var measuredWith: Any? = null
    private var laidOut: TextLayoutResult? = null

    fun update(
        text: String,
        style: TextStyle,
        floor: Float,
        cut: MutableState<Boolean>,
    ) {
        this.text = text
        this.style = style
        this.floor = floor
        this.cut = cut
        laidOut = null
        invalidateMeasurement()
        invalidateDraw()
        invalidateSemantics()
    }

    private fun measurer(scope: IntrinsicMeasureScope): TextMeasurer {
        val resolver = currentValueOf(LocalFontFamilyResolver)
        val made = measurer
        if (made != null && resolver === measuredWith) return made
        measuredWith = resolver
        return TextMeasurer(resolver, Density(scope.density, scope.fontScale), scope.layoutDirection, MEASURE_CACHE).also { measurer = it }
    }

    private fun natural(scope: IntrinsicMeasureScope): Int =
        measurer(scope)
            .measure(
                text = text,
                style = style,
                softWrap = false,
                maxLines = 1,
                constraints = Constraints(),
                layoutDirection = scope.layoutDirection,
                density = scope,
            ).size.width

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
        val fit = if (room.isInfinite()) FitText.Fit(1f, false) else FitText.decide(natural(this).toFloat(), room, floor)
        val result =
            measurer(this).measure(
                text = text,
                style = FitText.scaled(style, fit.scale),
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                maxLines = 1,
                constraints = constraints,
                layoutDirection = layoutDirection,
                density = this,
            )
        val changed = laidOut?.layoutInput != result.layoutInput || laidOut?.size != result.size
        laidOut = result
        val isCut = fit.cut || result.multiParagraph.didExceedMaxLines

        if (cut.value != isCut) cut.value = isCut
        if (changed) invalidateDraw()
        val width = result.size.width.coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = result.size.height.coerceIn(constraints.minHeight, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(width, height))
        return layout(width, height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = natural(this)

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = ceil(natural(this) * floor).toInt()

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurable: IntrinsicMeasurable,
        width: Int,
    ): Int = lineHeight(this)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurable: IntrinsicMeasurable,
        width: Int,
    ): Int = lineHeight(this)

    private fun lineHeight(scope: IntrinsicMeasureScope): Int =
        measurer(scope)
            .measure(
                text = text,
                style = style,
                softWrap = false,
                maxLines = 1,
                layoutDirection = scope.layoutDirection,
                density = scope,
            ).size.height

    override fun ContentDrawScope.draw() {
        laidOut?.let { drawText(it) }
        drawContent()
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        this.text = AnnotatedString(this@FitLabelNode.text)
        getTextLayoutResult { results ->
            val shown = laidOut
            if (shown != null) results.add(shown)
            shown != null
        }
    }

    private companion object {
        const val MEASURE_CACHE = 4
    }
}
