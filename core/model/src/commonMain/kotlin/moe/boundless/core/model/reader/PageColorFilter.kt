package moe.boundless.core.model.reader

/**
 * The ordered colour stages a page goes through, innermost first, as 4 by 5 matrices (20 values, row major, offsets in the
 * 0 to 255 range) that Android's `ColorMatrixColorFilter` and Core Image's `CIColorMatrix` both take after the usual scaling.
 * Saturation first, then brightness and contrast, then the paper cast, then invert last so it flips the warmed page.
 */
public object PageColorFilter {
    /** Boundless own warm cast: blue pulled down most, green a little, red kept. */
    public val PaperEffect: DoubleArray =
        doubleArrayOf(
            1.0,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            0.96,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            0.84,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            1.0,
            0.0,
        )

    /** Inverts the colours. */
    public val Invert: DoubleArray =
        doubleArrayOf(
            -1.0,
            0.0,
            0.0,
            0.0,
            255.0,
            0.0,
            -1.0,
            0.0,
            0.0,
            255.0,
            0.0,
            0.0,
            -1.0,
            0.0,
            255.0,
            0.0,
            0.0,
            0.0,
            1.0,
            0.0,
        )

    /** Multiplies each channel by brightness over 100, then scales around the 128 midpoint by contrast over 100. 100 is unchanged. */
    public fun brightnessContrast(
        brightnessPercent: Double,
        contrastPercent: Double,
    ): DoubleArray {
        val b = brightnessPercent / 100
        val c = contrastPercent / 100
        val t = 128 * (1 - c)
        return doubleArrayOf(
            c * b,
            0.0,
            0.0,
            0.0,
            t,
            0.0,
            c * b,
            0.0,
            0.0,
            t,
            0.0,
            0.0,
            c * b,
            0.0,
            t,
            0.0,
            0.0,
            0.0,
            1.0,
            0.0,
        )
    }

    /** Luminance weighted saturation, 0 (grey) to 100 (unchanged). */
    public fun saturation(saturationPercent: Double): DoubleArray {
        val s = saturationPercent / 100
        val r = LUM_R
        val g = LUM_G
        val b = LUM_B
        return doubleArrayOf(
            r + (1 - r) * s,
            g - g * s,
            b - b * s,
            0.0,
            0.0,
            r - r * s,
            g + (1 - g) * s,
            b - b * s,
            0.0,
            0.0,
            r - r * s,
            g - g * s,
            b + (1 - b) * s,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            1.0,
            0.0,
        )
    }

    /** The matrices to apply, innermost first, leaving out every stage that would change nothing. Empty at the defaults. */
    public fun stages(
        brightness: Double,
        contrast: Double,
        saturation: Double,
        grayscale: Boolean,
        invert: Boolean,
        paperEffect: Boolean,
    ): List<DoubleArray> {
        val sat = if (grayscale) 0.0 else saturation
        return buildList {
            if (sat != 100.0) add(saturation(sat))
            if (brightness != 100.0 || contrast != 100.0) add(brightnessContrast(brightness, contrast))
            if (paperEffect) add(PaperEffect)
            if (invert) add(Invert)
        }
    }

    private const val LUM_R = 0.213
    private const val LUM_G = 0.715
    private const val LUM_B = 0.072
}
