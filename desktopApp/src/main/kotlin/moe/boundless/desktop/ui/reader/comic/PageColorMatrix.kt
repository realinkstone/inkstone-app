package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.PageColorFilter

/**
 * The colour filter of a page as the one matrix a `ColorMatrixColorFilter` takes. The shared [PageColorFilter] gives the stages in
 * order (saturation, brightness and contrast, the paper cast, invert last); Android applies one filter, so they are multiplied
 * into one 4 by 5 matrix, row major with offsets in the 0 to 255 range, which is the layout of `android.graphics.ColorMatrix`.
 */
internal object PageColorMatrix {
    private const val ROWS = 4
    private const val COLUMNS = 5

    /** The matrix for [settings], or null when every stage would change nothing. */
    fun of(settings: ComicReaderSettings): FloatArray? =
        combine(
            PageColorFilter.stages(
                brightness = settings.brightness,
                contrast = settings.contrast,
                saturation = settings.saturation,
                grayscale = settings.grayscale,
                invert = settings.invert,
                paperEffect = settings.paperEffect,
            ),
        )

    /** [stages] applied first to last as one matrix, or null for none. */
    fun combine(stages: List<DoubleArray>): FloatArray? {
        if (stages.isEmpty()) return null
        var result = stages.first()
        for (i in 1 until stages.size) result = multiply(stages[i], result)
        return FloatArray(result.size) { result[it].toFloat() }
    }

    /** The matrix that does [first], then [second]: colour channels mix by the 4 by 4 part and the offsets carry through. */
    fun multiply(
        second: DoubleArray,
        first: DoubleArray,
    ): DoubleArray {
        val out = DoubleArray(ROWS * COLUMNS)
        for (r in 0 until ROWS) {
            for (c in 0 until COLUMNS) {
                var sum = if (c == COLUMNS - 1) second[r * COLUMNS + (COLUMNS - 1)] else 0.0
                for (k in 0 until ROWS) sum += second[r * COLUMNS + k] * first[k * COLUMNS + c]
                out[r * COLUMNS + c] = sum
            }
        }
        return out
    }
}
