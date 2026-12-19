package moe.boundless.core.model.panorama

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How soft the cover behind a series page is. */
public enum class PanoramaLook(
    public val storedName: String,
    /** Blur sigma as a fraction of the width the cover is drawn at. */
    public val sigmaFraction: Double,
    /** Where the glass fade begins, as a fraction of the banner height. */
    public val glassFadeStart: Double,
    /** Black veil over the top of the glass banner. */
    public val glassVeil: Double,
    /** The most the cover may weigh in the flat composite. */
    public val flatCap: Double,
) {
    Crisp("crisp", 0.010, 0.46, 0.10, 0.45),
    Smooth("smooth", 0.019, 0.34, 0.16, 0.41),
    Hazy("hazy", 0.034, 0.22, 0.24, 0.36),
    ;

    public companion object {
        public fun of(
            storedName: String?,
            default: PanoramaLook,
        ): PanoramaLook = entries.firstOrNull { it.storedName == storedName } ?: default
    }
}

/** How fast the cover zooms and drifts. */
public enum class PanoramaSpeed(
    public val storedName: String,
    /** Every motion period is divided by this. */
    public val rate: Double,
) {
    Slow("slow", 0.6),
    Normal("normal", 1.0),
    Fast("fast", 1.6),
    ;

    public companion object {
        public fun of(
            storedName: String?,
            default: PanoramaSpeed,
        ): PanoramaSpeed = entries.firstOrNull { it.storedName == storedName } ?: default
    }
}

/** Cover Panorama: a large, softly blurred cover behind the top of series pages that can drift slowly on its own. Off by default. */
public data class CoverPanoramaSettings(
    val enabled: Boolean = false,
    val look: PanoramaLook = PanoramaLook.Smooth,
    val motion: Boolean = true,
    val speed: PanoramaSpeed = PanoramaSpeed.Normal,
)

/** A pose of the cover: its zoom and where it has drifted to, each pan from -1 to 1. */
public data class PanoramaPose(
    val scale: Double,
    val panX: Double,
    val panY: Double,
)

/** The numbers and the motion of the panorama (the Flutter `cover_panorama_math.dart`). Pure, so a test pins every one. */
public object CoverPanorama {
    public const val SATURATION: Double = 1.15
    public const val MIN_SIGMA: Double = 1.5

    public const val GLASS_ROWS: Int = 12
    public const val GLASS_MAX_HEIGHT_DP: Double = 620.0
    public const val GLASS_HEIGHT_SHARE: Double = 0.60
    public const val FLAT_EXTENT_DP: Double = 240.0
    public const val SCROLL_FADE: Double = 0.7
    public const val FADE_SECONDS: Double = 0.6
    public const val FREEZE_BELOW: Double = 0.01
    public const val RESUME_ABOVE: Double = 0.04
    public const val MIN_PAINT_ALPHA: Double = 0.003

    public const val MIN_SCALE: Double = 1.06
    public const val MAX_SCALE: Double = 1.15
    public const val ZOOM_PERIOD: Double = 54.0
    public const val PAN_X_PERIOD: Double = 71.0
    public const val PAN_Y_PERIOD: Double = 43.0
    public const val VERTICAL_BIAS: Double = 0.35

    /** The pan is at most this share of the visible window, so the window never leaves the image. */
    public const val PAN_X_SHARE: Double = 0.03
    public const val PAN_Y_SHARE: Double = 0.02

    /** The pose at rest: no zoom, no drift. */
    public val STILL: PanoramaPose = PanoramaPose(1.0, 0.0, 0.0)

    private const val TAU = 2 * PI
    private const val FNV_OFFSET = 0x811c9dc5L
    private const val FNV_PRIME = 0x01000193L
    private const val MASK_32 = 0xFFFFFFFFL
    private const val HALF_WORD = 65536.0
    private const val WORD_MASK = 0xFFFF
    private const val SIGMA_PAD_STEPS = 3
    private const val NARROW_MOUNT_DP = 500.0
    private const val MEDIUM_MOUNT_DP = 800.0
    private const val NARROW_EDGE_PX = 320
    private const val MEDIUM_EDGE_PX = 480
    private const val WIDE_EDGE_PX = 640
    private const val FLAT_KNEE = 0.6
    private const val FLAT_KNEE_WEIGHT = 0.5

    /** 32 bit FNV-1a over the UTF-8 bytes, so a title always starts its drift at the same place. */
    public fun seedHash(text: String): Int {
        var hash = FNV_OFFSET
        for (byte in text.encodeToByteArray()) {
            hash = ((hash xor (byte.toLong() and 0xFF)) * FNV_PRIME) and MASK_32
        }
        return hash.toInt()
    }

    /** The blur sigma in pixels for a cover [widthPx] wide. */
    public fun sigmaPx(
        look: PanoramaLook,
        widthPx: Double,
    ): Double = max(MIN_SIGMA, look.sigmaFraction * widthPx)

    /** The padding a blur of [sigma] needs around a baked image. */
    public fun bakePad(sigma: Double): Int = ceil(SIGMA_PAD_STEPS * sigma).toInt()

    /** The longest edge to decode the cover at for a mount [widthDp] wide. */
    public fun decodeEdgePx(widthDp: Double): Int =
        when {
            widthDp < NARROW_MOUNT_DP -> NARROW_EDGE_PX
            widthDp < MEDIUM_MOUNT_DP -> MEDIUM_EDGE_PX
            else -> WIDE_EDGE_PX
        }

    /** The motion as a pure function of seconds, so a pause never jumps. */
    public fun pose(
        seconds: Double,
        rate: Double,
        seed: Int,
    ): PanoramaPose {
        val phaseX = (seed and WORD_MASK) / HALF_WORD * TAU
        val phaseY = ((seed ushr 16) and WORD_MASK) / HALF_WORD * TAU
        val scale = MIN_SCALE + (MAX_SCALE - MIN_SCALE) * (0.5 - 0.5 * cos(TAU * seconds * rate / ZOOM_PERIOD))
        return PanoramaPose(
            scale = scale,
            panX = sin(TAU * seconds * rate / PAN_X_PERIOD + phaseX),
            panY = sin(TAU * seconds * rate / PAN_Y_PERIOD + phaseY),
        )
    }

    /** Alpha of the glass fade at [fraction] of the banner height: whole until the fade starts, then a smooth ease to nothing. */
    public fun glassAlphaAt(
        look: PanoramaLook,
        fraction: Double,
    ): Double {
        val start = look.glassFadeStart
        if (fraction <= start) return 1.0
        return 1.0 - smootherstep((fraction - start) / (1.0 - start))
    }

    /** The rows of the glass banner, as fractions of its height: the top, then rows across the fade, then the bottom. */
    public fun glassRowFractions(look: PanoramaLook): List<Double> {
        val start = look.glassFadeStart
        val last = GLASS_ROWS - 1
        return buildList {
            add(0.0)
            for (r in 1 until GLASS_ROWS) add(if (r == last) 1.0 else start + (1 - start) * (r - 1) / (last - 1))
        }
    }

    /** The alpha at each row of [glassRowFractions]. */
    public fun glassRowAlphas(look: PanoramaLook): List<Double> = glassRowFractions(look).map { glassAlphaAt(look, it) }

    /** The weight of the cover in the flat composite at [u] of the banner height: 1 at the top, half at 0.6, none at the bottom. */
    public fun flatShape(u: Double): Double {
        val c = u.coerceIn(0.0, 1.0)
        return if (c <= FLAT_KNEE) 1 - FLAT_KNEE_WEIGHT * c / FLAT_KNEE else FLAT_KNEE_WEIGHT * (1 - c) / (1 - FLAT_KNEE)
    }

    public fun flatWeight(
        look: PanoramaLook,
        u: Double,
    ): Double = look.flatCap * flatShape(u)

    /** The height of the glass banner on a page [mountHeight] tall. */
    public fun glassBannerHeight(mountHeight: Double): Double = min(GLASS_MAX_HEIGHT_DP, GLASS_HEIGHT_SHARE * mountHeight)

    /** The height of the flat banner under a top inset. */
    public fun flatBannerHeight(topInset: Double): Double = topInset + FLAT_EXTENT_DP

    /** 1 at the top, easing to 0 over 0.7 of the banner height of scroll. */
    public fun scrollAlpha(
        offset: Double,
        bannerHeight: Double,
    ): Double = if (bannerHeight <= 0) 0.0 else 1 - smoothstep(offset / (SCROLL_FADE * bannerHeight))

    /** The fade in as the page opens, over [FADE_SECONDS]. */
    public fun fadeIn(elapsedSeconds: Double): Double = smoothstep(elapsedSeconds / FADE_SECONDS)

    /** Freezes below 0.01 and resumes above 0.04, so the motion never chatters at the edge. */
    public fun visible(
        alpha: Double,
        wasVisible: Boolean,
    ): Boolean = if (wasVisible) alpha >= FREEZE_BELOW else alpha > RESUME_ABOVE

    /** The window of an [imageWidth] by [imageHeight] picture to draw into a box of the aspect [boxAspect], always inside the picture. */
    public fun srcWindow(
        imageWidth: Double,
        imageHeight: Double,
        boxAspect: Double,
        pose: PanoramaPose,
    ): PanoramaWindow {
        if (imageWidth <= 0 || imageHeight <= 0 ||
            boxAspect <= 0
        ) {
            return PanoramaWindow(0.0, 0.0, max(imageWidth, 0.0), max(imageHeight, 0.0))
        }
        val baseW: Double
        val baseH: Double
        if (imageWidth / imageHeight > boxAspect) {
            baseH = imageHeight
            baseW = baseH * boxAspect
        } else {
            baseW = imageWidth
            baseH = baseW / boxAspect
        }
        val winW = baseW / pose.scale
        val winH = baseH / pose.scale
        val slackX = max(0.0, imageWidth - winW)
        val slackY = max(0.0, imageHeight - winH)
        val ampX = min(0.4 * slackX, PAN_X_SHARE * winW)
        val ampY = min(0.3 * slackY, PAN_Y_SHARE * winH)
        return PanoramaWindow(
            left = 0.5 * slackX + ampX * pose.panX,
            top = VERTICAL_BIAS * slackY + ampY * pose.panY,
            width = winW,
            height = winH,
        )
    }

    private fun smootherstep(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c * c * (c * (c * 6 - 15) + 10)
    }

    private fun smoothstep(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c * (3 - 2 * c)
    }
}

/** A window into a picture, in the picture's own pixels. */
public data class PanoramaWindow(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
)
