package moe.boundless.core.model.reader.curl

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where a paper roll sits for one frame of a page turn: the paper rolls over a cylinder of [radius] whose axis is the fold line, which
 * is perpendicular to ([dirX], [dirY]) and [fold] along it. All lengths are in the page's pixels (points on Apple, dp on Android).
 * The shader reads these as its uniforms, the same on every platform (the Flutter `page_curl.frag`).
 */
public data class SheetPose(
    val dirX: Double,
    val dirY: Double,
    val fold: Double,
    val radius: Double,
    /** Strength of the soft shadow the roll throws on the page below, 0 to 1. */
    val shadow: Double,
)

/** The paper roll of a one sheet turn (the Flutter `_CurlPainter`). Pure. */
public object SheetCurl {
    /** The roll is a tenth of the page wide. */
    private const val RADIUS_SHARE: Double = 0.1
    private const val START_REACH: Double = 1.5
    private const val END_REACH: Double = 3.5
    private const val SHADOW_FROM: Double = 0.7
    private const val SHADOW_SPAN: Double = 0.3

    /**
     * The pose at progress [t] (0 shows the flat page, 1 shows it fully turned away) for a page [width] by [height]. [tilt] (radians,
     * small) lifts one corner first; [rtl] lifts from the left edge, as manga pages turn.
     *
     * At t = 0 the fold lies past the lifting edge by more than the shading reaches, and at t = 1 the roll and its shadow are clear of
     * the far edge, so both ends match the real page exactly and swapping the real page in never pops.
     */
    public fun poseAt(
        t: Double,
        width: Double,
        height: Double,
        rtl: Boolean,
        tilt: Double,
    ): SheetPose = poseAt(t, Rect(0.0, 0.0, width, height), rtl, tilt)

    /** The same for a page drawn at [page] inside a larger view, so the roll is sized by the page and runs past its edges and no further. */
    public fun poseAt(
        t: Double,
        page: Rect,
        rtl: Boolean,
        tilt: Double,
    ): SheetPose {
        val progress = t.coerceIn(0.0, 1.0)
        val dirX = (if (rtl) -1.0 else 1.0) * cos(tilt)
        val dirY = sin(tilt)
        val radius = page.width * RADIUS_SHARE
        val projected =
            listOf(page.left to page.top, page.right to page.top, page.left to page.bottom, page.right to page.bottom)
                .map { (x, y) -> x * dirX + y * dirY }
        val far = projected.max()
        val near = projected.min()
        val start = far + radius * START_REACH
        val end = near - radius * END_REACH
        val fold = start + (end - start) * progress
        val shadow = 1.0 - Easing.EaseIn.transform(((progress - SHADOW_FROM) / SHADOW_SPAN).coerceIn(0.0, 1.0))
        return SheetPose(dirX, dirY, fold, radius, shadow)
    }
}

/** The spread of two pages split at its spine, on the device pixel grid (the Flutter `SpineGeometry`). */
public data class SpineGeometry(
    val width: Double,
    val height: Double,
    val pixelRatio: Double,
    /** The leaf that lifts is the right half, or the left half in right to left reading. */
    val leafOnRight: Boolean,
    /** Where the leaf's page is drawn when it does not fill its half: the fold rolls the page and never the backdrop around it. */
    val page: Rect? = null,
) {
    /** Rounded so an odd pixel width leaves the leaf the wider half; the edge of the leaf's page when it is known. */
    val spine: Double
        get() {
            page?.let { return if (leafOnRight) it.left else it.right }
            val half = width * pixelRatio / 2
            val pixels = if (leafOnRight) kotlin.math.floor(half + EPSILON) else kotlin.math.ceil(half - EPSILON)
            return pixels / pixelRatio
        }

    /** The leaf's rectangle: left, top, right, bottom. */
    public val leaf: Rect
        get() = page ?: if (leafOnRight) Rect(spine, 0.0, width, height) else Rect(0.0, 0.0, spine, height)

    /** The half that stays. */
    public val staticHalf: Rect get() = if (leafOnRight) Rect(0.0, 0.0, spine, height) else Rect(spine, 0.0, width, height)

    private companion object {
        const val EPSILON = 1e-4
    }
}

/** A rectangle by its edges. */
public data class Rect(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top

    public fun inflated(by: Double): Rect = Rect(left - by, top - by, right + by, bottom + by)

    public fun intersect(other: Rect): Rect =
        Rect(max(left, other.left), max(top, other.top), min(right, other.right), min(bottom, other.bottom))

    public fun including(
        x: Double,
        y: Double,
    ): Rect = Rect(min(left, x), min(top, y), max(right, x), max(bottom, y))
}

/** Where a spine turn's leaf is at one frame (the Flutter `SpineCurlPose`). */
public data class SpinePose(
    val dirX: Double,
    val dirY: Double,
    val fold: Double,
    val radius: Double,
    val shadow: Double,
    /** How much of the front's ink shows through the back, 0 to 1. */
    val bleed: Double,
    val tilt: Double,
    /** Everything the shader can paint lies inside this rectangle. */
    val paintBounds: Rect,
)

/** The leaf of a spread rolling toward the spine. Pure. */
public object SpineCurl {
    private const val RADIUS_SHARE: Double = 0.12
    private const val MIN_RADIUS: Double = 16.0
    private const val MAX_RADIUS: Double = 110.0
    private const val TAPER_REACH: Double = 2.4

    public fun poseAt(
        t: Double,
        geometry: SpineGeometry,
        tilt0: Double,
    ): SpinePose {
        val progress = t.coerceIn(0.0, 1.0)
        val leaf = geometry.leaf
        val tilt = tilt0 * (1 - progress) * (1 - progress)
        val dirX = (if (geometry.leafOnRight) 1.0 else -1.0) * cos(tilt)
        val dirY = sin(tilt)
        val corners = listOf(leaf.left to leaf.top, leaf.right to leaf.top, leaf.left to leaf.bottom, leaf.right to leaf.bottom)
        val projected = corners.map { (x, y) -> x * dirX + y * dirY }
        val far = projected.max()
        val near = projected.min()
        val extent = far - near

        val r0 = (RADIUS_SHARE * leaf.width).coerceIn(MIN_RADIUS, MAX_RADIUS)
        // Wide enough that the fold never turns back as the roll grows or shrinks.
        val taper = TAPER_REACH * r0 / extent
        val radius = r0 * smoothstep(0.0, 1.0, min(1.0, min(progress / taper, (1 - progress) / taper)))
        val fold = far - progress * extent - kotlin.math.PI * radius / 2
        val shadowReach = max(TAPER_REACH * radius, 0.03 * geometry.width)

        // A leaf point at src lands, past the roll, at src + k * dir.
        val k = 2 * fold + kotlin.math.PI * radius
        var bounds = leaf
        for ((x, y) in corners) {
            val shift = k - 2 * (x * dirX + y * dirY)
            bounds = bounds.including(x + dirX * shift, y + dirY * shift)
        }
        val pad = 1.7 * radius + shadowReach + geometry.height * abs(tilt) + 4
        bounds = bounds.inflated(pad).intersect(Rect(0.0, 0.0, geometry.width, geometry.height))

        return SpinePose(
            dirX = dirX,
            dirY = dirY,
            fold = fold,
            radius = radius,
            shadow = smoothstep(0.0, 0.12, progress) * (1 - smoothstep(0.75, 1.0, progress)),
            bleed = 1 - smoothstep(0.8, 1.0, progress),
            tilt = tilt,
            paintBounds = bounds,
        )
    }

    private fun smoothstep(
        a: Double,
        b: Double,
        x: Double,
    ): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }
}
