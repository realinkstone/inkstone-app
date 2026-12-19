package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.GlassKind
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.ShadowSpec
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PanelShapes
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Everything a painted surface draws, as plain values (design 3.3 and 3.8). Made by [SurfaceRecipes] from the resolved look, drawn
 * by [Modifier.panelSurface]. Colors are ARGB ints and a 0 alpha means the layer is absent. Equal specs draw the same, so the
 * modifier keeps its cache across recomposition.
 *
 * The layers run in this order: shadow, [fill], [fillGradient], [tone], [dim], [wash], [hairline] under the content, then [rim]
 * and [topLine] over it.
 */
@Immutable
internal data class PanelSurfaceSpec(
    /** The corner radius in dp. */
    val radiusDp: Float,
    /** A true circle or ellipse, ignoring [radiusDp]. */
    val oval: Boolean = false,
    /** How far the shape runs past the bottom edge, so a sheet shows only its top corners. */
    val bleedBottomDp: Float = 0f,
    /** The drop shadow, drawn from a cached mask. Only large surfaces and selected controls carry one. */
    val shadow: ShadowSpec? = null,
    /** The solid fill. */
    val fill: Int = 0,
    /** A diagonal gradient fill, top left to bottom right. */
    val fillGradient: List<Int> = emptyList(),
    /** The tone layer of a pane or sheet. */
    val tone: Int = 0,
    /** Darkening for white labels over bright art. */
    val dim: Int = 0,
    /** The accent wash, a diagonal gradient. */
    val wash: List<Int> = emptyList(),
    /** A hairline inside the edge, under the content. */
    val hairline: Int = 0,
    /** The width of [hairline] in dp. */
    val hairlineDp: Float = PanelSurfaces.HAIRLINE_DP,
    /** The glass rim: a diagonal gradient stroke inside the edge, over the content. */
    val rim: List<Int> = emptyList(),
    /** The 1 line highlight inside the top edge of a Normal card, over the content. */
    val topLine: Int = 0,
) {
    /** Whether nothing is drawn. */
    val isEmpty: Boolean
        get() =
            shadow == null && fill.isClear() && fillGradient.isEmpty() && tone.isClear() && dim.isClear() && wash.isEmpty() &&
                hairline.isClear() && rim.isEmpty() && topLine.isClear()

    private fun Int.isClear(): Boolean = Argb.alpha(this) == 0
}

/** The constants of the painted surfaces. */
internal object PanelSurfaces {
    /** A hairline and the visible part of a rim. */
    const val HAIRLINE_DP = 1f

    /** The fill of a panel drawn as content on glass. */
    const val ETCHED_FILL_ALPHA = 0.05

    /** The fill of an etched segmented track. */
    const val ETCHED_TRACK_FILL_ALPHA = 0.06

    /** The hairline of a panel drawn as content on glass. */
    const val ETCHED_HAIRLINE_ALPHA = 0.12

    /** The selection rim of a glass control is half this wide. */
    const val SELECTION_RIM_DP = 0.5f

    /** A sheet shell runs this far below its bottom edge, past any inset, so the fill meets the screen edge. */
    const val SHEET_BLEED_DP = 128f

    /** The thickness of a Normal card's top highlight. */
    const val TOP_LINE_DP = 1f

    /** The shadow mask is drawn at a size where its blur has this sigma in pixels, then scaled up by the GPU. */
    const val MASK_SIGMA_PX = 6f

    /** The smallest mask scale, so a huge blur still gets a small bitmap. */
    const val MASK_MIN_SCALE = 0.125f

    /** A mask above this many pixels is skipped rather than allocated. */
    const val MASK_MAX_PIXELS = 4_000_000

    /** Skia's blur sigma is `0.57735 * radius + 0.5` for the radius `BlurMaskFilter` takes. */
    const val SKIA_SIGMA_PER_RADIUS = 0.57735f

    /** Under this sigma a blur is skipped. */
    const val SKIA_MIN_SIGMA = 0.5f

    /** How many sigma of blur a shadow reaches past its rectangle. */
    const val SHADOW_REACH_SIGMAS = 3f

    /** The inset past which a Normal card's top highlight starts, at the line's height, from the corner arc. */
    fun lineInset(
        radius: Float,
        y: Float,
    ): Float {
        val dy = radius - y
        if (dy <= 0f) return 0f
        return radius - sqrt(max(0f, radius * radius - dy * dy))
    }
}

/** The surface looks of the kit as specs. Pure, so a test reads every number. */
internal object SurfaceRecipes {
    /** The Normal card of design 3.3: solid fill, hairline, top highlight and, when [elevated], the soft card shadow. */
    fun card(
        look: ResolvedLook,
        radius: PanelRadius = PanelRadius.Card,
        elevated: Boolean = true,
    ): PanelSurfaceSpec =
        PanelSurfaceSpec(
            radiusDp = radius.inLook(look),
            shadow = if (elevated) look.surface.cardShadow else null,
            fill = look.surface.surfaceSolid,
            hairline = look.surface.border,
            topLine = look.surface.rim,
        )

    /** A Normal surface with a hairline and nothing else: tiles and groups that do not lift. */
    fun flat(
        look: ResolvedLook,
        radius: PanelRadius,
    ): PanelSurfaceSpec = PanelSurfaceSpec(radiusDp = radius.inLook(look), fill = look.surface.surfaceSolid, hairline = look.surface.border)

    /**
     * Painted glass (design 3.8): the fill at the alpha of [frost], the tone layer of a pane or sheet, an optional [dim], the
     * accent wash and the rim. [accent] is an explicit accent (a branded surface, or the fill's own); null washes with the look's.
     * [strong] is the strong tile wash; [neutral] is the quiet fill next to an active one. [visibility] (0 to 1) scales every
     * alpha, so a fade animates colors and never a layer.
     */
    fun glass(
        look: ResolvedLook,
        kind: GlassKind,
        radius: PanelRadius,
        accent: AccentPalette? = null,
        strong: Boolean = false,
        neutral: Boolean = false,
        frost: Double = kind.frost,
        dim: Double = 0.0,
        visibility: Double = 1.0,
        oval: Boolean = false,
        bleedBottomDp: Float = 0f,
    ): PanelSurfaceSpec {
        val radiusDp = radius.inLook(look)
        val shown = visibility.coerceIn(0.0, 1.0)
        if (shown <= 0.0) return PanelSurfaceSpec(radiusDp = radiusDp, oval = oval)
        val surface = look.surface
        val palette = accent ?: look.accent
        val strength = washStrength(kind, palette, accent != null, strong, neutral)
        val tone = GlassRecipe.toneColor(kind, surface)
        return PanelSurfaceSpec(
            radiusDp = radiusDp,
            oval = oval,
            bleedBottomDp = bleedBottomDp,
            fill = Argb.withAlpha(surface.surfaceSolid, GlassRecipe.paintedAlpha(frost) * shown),
            tone = if (tone == null) 0 else scaled(tone, shown),
            dim = if (dim > 0.0) Argb.withAlpha(Argb.BLACK, dim * shown) else 0,
            wash = GlassRecipe.washColors(palette, strength * shown),
            rim = GlassRecipe.rimColors(surface, shown),
        )
    }

    /** How strongly [kind] washes: the table of design 3.8 on painted glass. */
    fun washStrength(
        kind: GlassKind,
        palette: AccentPalette,
        branded: Boolean,
        strong: Boolean,
        neutral: Boolean,
    ): Double =
        when (kind) {
            GlassKind.Fill -> {
                if (neutral) GlassRecipe.WASH_QUIET else AccentPalettes.glassFillStrength(palette, painted = true)
            }

            GlassKind.Tile -> {
                GlassRecipe.washStrength(kind, branded = strong, painted = true)
            }

            else -> {
                GlassRecipe.washStrength(kind, branded = branded, painted = true)
            }
        }

    /** A panel drawn as content on glass: a faint fill of glass ink and a hairline, at the look's radius. */
    fun etched(
        look: ResolvedLook,
        radius: PanelRadius,
        fillAlpha: Double = PanelSurfaces.ETCHED_FILL_ALPHA,
    ): PanelSurfaceSpec =
        PanelSurfaceSpec(
            radiusDp = radius.inLook(look),
            fill = look.surface.glassInk(fillAlpha),
            hairline = look.surface.glassInk(PanelSurfaces.ETCHED_HAIRLINE_ALPHA),
        )

    /** The accent fill of a Normal button or selected pill: the accent gradient, faded by [visibility]. */
    fun accentGradient(
        look: ResolvedLook,
        radius: PanelRadius,
        accent: AccentPalette?,
        visibility: Double = 1.0,
        oval: Boolean = false,
    ): PanelSurfaceSpec =
        PanelSurfaceSpec(
            radiusDp = radius.inLook(look),
            oval = oval,
            fillGradient = (accent ?: look.accent).accent.map { scaled(it, visibility.coerceIn(0.0, 1.0)) },
        )

    /** The quiet Normal fill of an idle pill: the card color and a hairline, faded by [visibility]. */
    fun quietFlat(
        look: ResolvedLook,
        radius: PanelRadius,
        visibility: Double = 1.0,
        oval: Boolean = false,
    ): PanelSurfaceSpec {
        val shown = visibility.coerceIn(0.0, 1.0)
        return PanelSurfaceSpec(
            radiusDp = radius.inLook(look),
            oval = oval,
            fill = scaled(look.surface.surfaceSolid, shown),
            hairline = scaled(look.surface.border, shown),
        )
    }

    /** The selected thumb of a glass control: the tint to the last accent stop, a 0.5 white rim and the tint shadow. */
    fun selection(
        radiusDp: Float,
        accent: AccentPalette,
    ): PanelSurfaceSpec =
        PanelSurfaceSpec(
            radiusDp = radiusDp,
            shadow = GlassRecipe.selectionShadow(accent),
            fillGradient = GlassRecipe.selectionGradient(accent),
            hairline = GlassRecipe.selectionRim(),
            hairlineDp = PanelSurfaces.SELECTION_RIM_DP,
        )

    /** The shell of a bottom sheet: painted glass of the sheet kind in Liquid Glass, the card color in Normal. */
    fun sheet(
        look: ResolvedLook,
        radius: PanelRadius = PanelRadius.Card,
    ): PanelSurfaceSpec =
        if (look.isGlass) {
            glass(look, GlassKind.Sheet, radius, bleedBottomDp = PanelSurfaces.SHEET_BLEED_DP)
        } else {
            PanelSurfaceSpec(
                radiusDp = radius.inLook(look),
                bleedBottomDp = PanelSurfaces.SHEET_BLEED_DP,
                fill = look.surface.surfaceSolid,
            )
        }

    /** [color] with its own alpha scaled by [factor]. */
    fun scaled(
        color: Int,
        factor: Double,
    ): Int = if (factor >= 1.0) color else Argb.withAlpha(color, Argb.alpha(color) / ALPHA_MAX * factor)

    private const val ALPHA_MAX = 255.0

    private fun PanelRadius.inLook(look: ResolvedLook): Float = radiusDp(look.isGlass).toFloat()
}

/** Where a shadow mask goes and how big it is, in device pixels. Pure geometry; [ShadowLayer] draws it. */
@Immutable
internal data class ShadowPlan(
    /** Left edge of the mask on the surface. */
    val left: Float,
    /** Top edge of the mask on the surface. */
    val top: Float,
    /** Width of the mask on the surface. */
    val width: Float,
    /** Height of the mask on the surface. */
    val height: Float,
    /** Mask pixels per surface pixel. */
    val scale: Float,
    /** Width of the mask bitmap. */
    val bitmapWidth: Int,
    /** Height of the mask bitmap. */
    val bitmapHeight: Int,
    /** The shadow rectangle inside the bitmap. */
    val rectLeft: Float,
    /** The shadow rectangle inside the bitmap. */
    val rectTop: Float,
    /** The shadow rectangle inside the bitmap. */
    val rectRight: Float,
    /** The shadow rectangle inside the bitmap. */
    val rectBottom: Float,
    /** The corner radius of the shadow rectangle in bitmap pixels. */
    val corner: Float,
    /** The blur sigma in bitmap pixels. */
    val sigma: Float,
) {
    companion object {
        /**
         * The plan of [spec] under a [widthPx] by [heightPx] surface with corners of [cornerPx] on a screen of [density]. The
         * shadow rectangle is the surface grown by the spread and moved by the offset; null when that is empty, which is why a
         * card shadow (spread -16) only shows on a large surface, or when the mask would be huge.
         */
        fun of(
            spec: ShadowSpec,
            widthPx: Float,
            heightPx: Float,
            cornerPx: Float,
            density: Float,
        ): ShadowPlan? {
            val spread = spec.spread.toFloat() * density
            val rectLeft = -spread + spec.dx.toFloat() * density
            val rectTop = -spread + spec.dy.toFloat() * density
            val rectRight = widthPx + spread + spec.dx.toFloat() * density
            val rectBottom = heightPx + spread + spec.dy.toFloat() * density
            if (rectRight - rectLeft < 1f || rectBottom - rectTop < 1f) return null
            val sigma = spec.blur.toFloat() * density / 2f
            val reach = ceil(PanelSurfaces.SHADOW_REACH_SIGMAS * sigma)
            val scale =
                if (sigma <= 0f) 1f else (PanelSurfaces.MASK_SIGMA_PX / sigma).coerceIn(PanelSurfaces.MASK_MIN_SCALE, 1f)
            val boundsWidth = rectRight - rectLeft + 2f * reach
            val boundsHeight = rectBottom - rectTop + 2f * reach
            val bitmapWidth = max(1, ceil(boundsWidth * scale).toInt())
            val bitmapHeight = max(1, ceil(boundsHeight * scale).toInt())
            if (bitmapWidth.toLong() * bitmapHeight > PanelSurfaces.MASK_MAX_PIXELS) return null
            return ShadowPlan(
                left = rectLeft - reach,
                top = rectTop - reach,
                width = bitmapWidth / scale,
                height = bitmapHeight / scale,
                scale = scale,
                bitmapWidth = bitmapWidth,
                bitmapHeight = bitmapHeight,
                rectLeft = reach * scale,
                rectTop = reach * scale,
                rectRight = (rectRight - rectLeft + reach) * scale,
                rectBottom = (rectBottom - rectTop + reach) * scale,
                corner = max(0f, cornerPx + spread) * scale,
                sigma = sigma * scale,
            )
        }
    }
}

/**
 * A soft shadow drawn from a small cached mask: a blurred rounded rectangle in an 8 bit bitmap, tinted at draw time. The mask is
 * built once per size and look inside the cache block, so a frame only draws one scaled image and allocates nothing. It draws
 * past the surface bounds, like a Flutter `BoxShadow`.
 */
internal class ShadowLayer private constructor(
    private val image: ImageBitmap,
    private val offset: IntOffset,
    private val size: IntSize,
    private val tint: ColorFilter,
) {
    /** Draws the shadow into [scope]. */
    fun draw(scope: DrawScope) {
        scope.drawImage(
            image = image,
            dstOffset = offset,
            dstSize = size,
            colorFilter = tint,
            filterQuality = FilterQuality.Low,
        )
    }

    companion object {
        /** The shadow of [spec] under a surface, or null when the plan says there is nothing to draw. */
        fun build(
            spec: ShadowSpec,
            widthPx: Float,
            heightPx: Float,
            cornerPx: Float,
            density: Float,
        ): ShadowLayer? {
            val plan = ShadowPlan.of(spec, widthPx, heightPx, cornerPx, density) ?: return null
            return ShadowLayer(
                image = shadowMask(plan),
                offset = IntOffset(plan.left.roundToInt(), plan.top.roundToInt()),
                size = IntSize(plan.width.roundToInt(), plan.height.roundToInt()),
                tint = ColorFilter.tint(Color(spec.color)),
            )
        }
    }
}

/**
 * The drawing of one [PanelSurfaceSpec] at one size. Every brush, stroke and mask is built here, once; [drawBehind] and
 * [drawFront] only issue draw calls. The glass rim is a stroke of 1 centered half a dp inside the edge, which covers exactly the
 * inner half of a stroke of 2 clipped to the shape, as Flutter paints it, without a clip.
 */
internal class SurfacePainter(
    spec: PanelSurfaceSpec,
    width: Float,
    height: Float,
    density: Float,
) {
    private val boxSize: Size
    private val corner: CornerRadius
    private val cornerPx: Float
    private val shadow: ShadowLayer?
    private val fill: Color?
    private val fillBrush: Brush?
    private val tone: Color?
    private val dim: Color?
    private val washBrush: Brush?
    private val hairline: Color?
    private val hairlineStroke: Stroke
    private val hairlineRect: StrokeRect
    private val rimBrush: Brush?
    private val rimStroke: Stroke
    private val rimRect: StrokeRect
    private val topLine: Color?
    private val topLineOrigin: Offset
    private val topLineSize: Size

    init {
        val boxHeight = height + spec.bleedBottomDp * density
        boxSize = Size(width, boxHeight)
        cornerPx = if (spec.oval) min(width, boxHeight) / 2f else min(spec.radiusDp * density, min(width, boxHeight) / 2f)
        corner = CornerRadius(cornerPx)
        shadow = spec.shadow?.let { ShadowLayer.build(it, width, boxHeight, cornerPx, density) }
        fill = spec.fill.colorOrNull()
        fillBrush = diagonal(spec.fillGradient, boxSize)
        tone = spec.tone.colorOrNull()
        dim = spec.dim.colorOrNull()
        washBrush = diagonal(spec.wash, boxSize)
        hairline = spec.hairline.colorOrNull()
        val hairlinePx = spec.hairlineDp * density
        hairlineStroke = Stroke(width = hairlinePx)
        hairlineRect = StrokeRect.inside(boxSize, hairlinePx, cornerPx)
        rimBrush = diagonal(spec.rim, boxSize)
        val rimPx = PanelSurfaces.HAIRLINE_DP * density
        rimStroke = Stroke(width = rimPx)
        rimRect = StrokeRect.inside(boxSize, rimPx, cornerPx)
        topLine = spec.topLine.colorOrNull()
        val lineHeight = PanelSurfaces.TOP_LINE_DP * density
        val lineTop = PanelSurfaces.HAIRLINE_DP * density
        // Flutter clips the line to the card's content box, which sits inside the hairline, so the arc is measured from there.
        val inset = lineTop + PanelSurfaces.lineInset(cornerPx, lineHeight / 2f)
        topLineOrigin = Offset(inset, lineTop)
        topLineSize = Size(max(0f, width - 2f * inset), lineHeight)
    }

    /** Draws what sits under the content: shadow, fills, tone, dim, wash and hairline. */
    fun drawBehind(scope: DrawScope) {
        with(scope) {
            shadow?.draw(this)
            fill?.let { drawRoundRect(it, size = boxSize, cornerRadius = corner) }
            fillBrush?.let { drawRoundRect(it, size = boxSize, cornerRadius = corner) }
            tone?.let { drawRoundRect(it, size = boxSize, cornerRadius = corner) }
            dim?.let { drawRoundRect(it, size = boxSize, cornerRadius = corner) }
            washBrush?.let { drawRoundRect(it, size = boxSize, cornerRadius = corner) }
            hairline?.let {
                drawRoundRect(it, hairlineRect.origin, hairlineRect.size, hairlineRect.corner, style = hairlineStroke)
            }
        }
    }

    /** Draws what sits over the content: the glass rim and the top highlight. */
    fun drawFront(scope: DrawScope) {
        with(scope) {
            rimBrush?.let { drawRoundRect(it, rimRect.origin, rimRect.size, rimRect.corner, style = rimStroke) }
            topLine?.let { drawRect(it, topLineOrigin, topLineSize) }
        }
    }

    /** A stroke rectangle: the edge inset by half the stroke width, so the stroke lies inside the shape. */
    private class StrokeRect(
        val origin: Offset,
        val size: Size,
        val corner: CornerRadius,
    ) {
        companion object {
            fun inside(
                box: Size,
                strokePx: Float,
                cornerPx: Float,
            ): StrokeRect {
                val half = strokePx / 2f
                return StrokeRect(
                    origin = Offset(half, half),
                    size = Size(max(0f, box.width - strokePx), max(0f, box.height - strokePx)),
                    corner = CornerRadius(max(0f, cornerPx - half)),
                )
            }
        }
    }

    private companion object {
        fun Int.colorOrNull(): Color? = if (Argb.alpha(this) == 0) null else Color(this)

        // The gradient of Flutter's Alignment.topLeft to bottomRight: corner to corner of the box.
        fun diagonal(
            colors: List<Int>,
            box: Size,
        ): Brush? =
            when {
                colors.isEmpty() -> {
                    null
                }

                colors.size == 1 -> {
                    Brush.linearGradient(listOf(Color(colors[0]), Color(colors[0])))
                }

                else -> {
                    Brush.linearGradient(
                        colors = colors.map { Color(it) },
                        start = Offset.Zero,
                        end = Offset(box.width, box.height),
                    )
                }
            }
    }
}

// A node, not drawWithCache: that modifier compares its lambda by identity and rebuilds on every new one, which would rebuild the
// shadow mask whenever a recomposition makes an equal spec. This element compares the spec by value, so the cache survives.
private data class PanelSurfaceElement(
    val spec: PanelSurfaceSpec,
) : ModifierNodeElement<PanelSurfaceNode>() {
    override fun create(): PanelSurfaceNode = PanelSurfaceNode(spec)

    override fun update(node: PanelSurfaceNode) = node.update(spec)

    override fun InspectorInfo.inspectableProperties() {
        name = "panelSurface"
        properties["spec"] = spec
    }
}

private class PanelSurfaceNode(
    private var spec: PanelSurfaceSpec,
) : Modifier.Node(),
    DrawModifierNode {
    private var painter: SurfacePainter? = null
    private var builtWidth = 0f
    private var builtHeight = 0f
    private var builtDensity = 0f

    fun update(next: PanelSurfaceSpec) {
        if (next == spec) return
        spec = next
        painter = null
        invalidateDraw()
    }

    override fun onDetach() {
        painter = null
    }

    override fun ContentDrawScope.draw() {
        if (spec.isEmpty || size.width <= 0f || size.height <= 0f) {
            drawContent()
            return
        }
        var current = painter
        if (current == null || builtWidth != size.width || builtHeight != size.height || builtDensity != density) {
            current = SurfacePainter(spec, size.width, size.height, density)
            painter = current
            builtWidth = size.width
            builtHeight = size.height
            builtDensity = density
        }
        current.drawBehind(this)
        drawContent()
        current.drawFront(this)
    }
}

/**
 * Draws [spec] behind the content and its rim over it, in one cached layer: brushes, strokes and the shadow mask are built when
 * the size, the density or the spec changes, then every frame is draw calls only. Equal specs are equal modifiers, so a
 * recomposition keeps the cache. A surface is faded by its spec's alpha values, never by `Modifier.alpha` or `graphicsLayer` on
 * the container (design 4.3, rule 1).
 */
internal fun Modifier.panelSurface(spec: PanelSurfaceSpec): Modifier = this.then(PanelSurfaceElement(spec))

/** The shape of [radius] in this theme, to clip content to a surface. */
internal fun PanelShapes.of(radius: PanelRadius): RoundedCornerShape =
    when (radius) {
        PanelRadius.Pill -> pill
        PanelRadius.Button -> button
        PanelRadius.Tile -> tile
        PanelRadius.Card -> card
        PanelRadius.Big -> big
    }

/**
 * A painted surface around [content]: draws [spec], clips the content to [radius] and pads it. When [providesSurface] the content
 * sees [GlassPlacement.Surface], so a surface inside it draws etched.
 */
@Composable
internal fun SurfaceBox(
    spec: PanelSurfaceSpec,
    radius: PanelRadius,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(Dimens.panelCardPadding),
    providesSurface: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = MaterialTheme.panel.shapes.of(radius)
    // The tap sits inside the clip, so its ripple takes the card's rounded corners and the shadow past the bounds is left whole.
    val tap = if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier
    val box: @Composable () -> Unit = {
        Box(
            modifier =
                modifier
                    .panelSurface(spec)
                    .clip(shape)
                    .then(tap)
                    .padding(padding),
            content = content,
        )
    }
    if (providesSurface) {
        CompositionLocalProvider(LocalGlassPlacement provides GlassPlacement.Surface, content = box)
    } else {
        box()
    }
}

/** The recipe of a card for the theme in use, remembered so a recomposition builds no new spec. */
@Composable
internal fun rememberCardSpec(
    radius: PanelRadius,
    elevated: Boolean,
): PanelSurfaceSpec {
    val theme = MaterialTheme.panel
    return remember(theme, radius, elevated) { SurfaceRecipes.card(theme.look, radius, elevated) }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelSurfacePreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        val spec =
            remember(theme) {
                if (theme.isGlass) {
                    SurfaceRecipes.glass(theme.look, GlassKind.Surface, PanelRadius.Card)
                } else {
                    SurfaceRecipes.card(theme.look)
                }
            }
        SurfaceBox(spec = spec, radius = PanelRadius.Card, modifier = Modifier.padding(24.dp)) {
            Text("A painted surface", color = theme.text)
        }
    }
