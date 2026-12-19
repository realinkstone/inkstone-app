package moe.boundless.kmp.reader.curl

import android.graphics.Color

/** What shows on the back of a lifted page: paper a little off the page's own colour, so the back reads as the back. */
internal object CurlPaper {
    val light: FloatArray = rgb(0xF1, 0xEE, 0xE7)
    val dark: FloatArray = rgb(0x2C, 0x2C, 0x2E)
    val black: FloatArray = rgb(0x1A, 0x1A, 0x1A)

    /** Toward cream on a light page and toward grey on a dark one. */
    fun derived(background: Int): FloatArray {
        val base = floatArrayOf(Color.red(background) / MAX, Color.green(background) / MAX, Color.blue(background) / MAX)
        val luminance = LUMA_RED * base[0] + LUMA_GREEN * base[1] + LUMA_BLUE * base[2]
        val target = if (luminance > LIGHT_PAGE) light else dark
        return FloatArray(3) { base[it] + (target[it] - base[it]) * MIX }
    }

    private fun rgb(
        r: Int,
        g: Int,
        b: Int,
    ) = floatArrayOf(r / MAX, g / MAX, b / MAX)

    private const val MAX = 255f
    private const val LUMA_RED = 0.2126f
    private const val LUMA_GREEN = 0.7152f
    private const val LUMA_BLUE = 0.0722f
    private const val LIGHT_PAGE = 0.35f
    private const val MIX = 0.6f
}
