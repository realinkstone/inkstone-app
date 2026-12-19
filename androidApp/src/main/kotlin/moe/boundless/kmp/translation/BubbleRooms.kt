package moe.boundless.kmp.translation

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The page colors around a block of text: the fill of the bubble it sits in, and the empty room that bubble has (the Flutter native
 * `sampleBackground` and `findRoom`). Pure pixel work on a bitmap, so it stays apart from the recognizer.
 */
internal object BubbleRooms {
    private const val CLOSE_DISTANCE = 60
    private const val FLAT_SHARE = 0.72
    private const val RING_STEPS = 48
    private const val ROOM_SAMPLES = 5
    private const val MAX_CELLS = 250_000L

    /** The color around [box] on [bitmap] and whether it is even: the median of a ring just outside the text, which in a bubble is its fill. */
    fun sampleBackground(
        bitmap: Bitmap,
        box: Rect,
        letterSize: Int,
    ): Pair<Int, Boolean> {
        val margin = (letterSize * 0.45).toInt().coerceIn(3, 26)
        val left = max(0, box.left - margin)
        val top = max(0, box.top - margin)
        val right = min(bitmap.width - 1, box.right + margin)
        val bottom = min(bitmap.height - 1, box.bottom + margin)
        if (right <= left || bottom <= top) return Pair(WHITE, true)
        val reds = ArrayList<Int>()
        val greens = ArrayList<Int>()
        val blues = ArrayList<Int>()

        fun take(
            x: Int,
            y: Int,
        ) {
            val p = bitmap.getPixel(x, y)
            reds.add((p shr 16) and 0xFF)
            greens.add((p shr 8) and 0xFF)
            blues.add(p and 0xFF)
        }
        val stepX = max(1, (right - left) / RING_STEPS)
        val stepY = max(1, (bottom - top) / RING_STEPS)
        var x = left
        while (x <= right) {
            take(x, top)
            take(x, bottom)
            x += stepX
        }
        var y = top
        while (y <= bottom) {
            take(left, y)
            take(right, y)
            y += stepY
        }
        val medianRed = reds.sorted()[reds.size / 2]
        val medianGreen = greens.sorted()[greens.size / 2]
        val medianBlue = blues.sorted()[blues.size / 2]
        val argb = (0xFF shl 24) or (medianRed shl 16) or (medianGreen shl 8) or medianBlue
        var close = 0
        for (i in reds.indices) {
            val distance = abs(reds[i] - medianRed) + abs(greens[i] - medianGreen) + abs(blues[i] - medianBlue)
            if (distance <= CLOSE_DISTANCE) close++
        }
        return Pair(argb, close >= reds.size * FLAT_SHARE)
    }

    /**
     * The empty room a bubble has around its text: the largest rectangle that holds [box] and stays inside the area of [background] color
     * around it. The area is found by flooding outward from the text over cells that are all the bubble's color, so the bubble's outline
     * stops it; the rectangle then grows inside that area. Null when there is nothing to measure. On a bare white page the area has no
     * outline to stop it and simply fills the search window, which is harmless because the translation is painted in that same color.
     */
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun findRoom(
        bitmap: Bitmap,
        box: Rect,
        background: Int,
        letterSize: Int,
    ): Rect? {
        val letter = max(8, letterSize)
        val reach = letter * 8
        val cell = max(2, letter / 6)
        val areaLeft = max(0, box.left - reach)
        val areaTop = max(0, box.top - reach)
        val areaRight = min(bitmap.width, box.right + reach)
        val areaBottom = min(bitmap.height, box.bottom + reach)
        val width = areaRight - areaLeft
        val height = areaBottom - areaTop
        val cols = width / cell
        val rows = height / cell
        if (cols < 4 || rows < 4 || cols.toLong() * rows > MAX_CELLS) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, areaLeft, areaTop, width, height)
        val bgRed = (background shr 16) and 0xFF
        val bgGreen = (background shr 8) and 0xFF
        val bgBlue = background and 0xFF

        // A cell is open when every sample in it is the bubble's color.
        val open = BooleanArray(cols * rows)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                var clean = true
                var sy = 0
                while (sy < ROOM_SAMPLES && clean) {
                    val y = r * cell + (sy * (cell - 1)) / (ROOM_SAMPLES - 1)
                    var sx = 0
                    while (sx < ROOM_SAMPLES) {
                        val x = c * cell + (sx * (cell - 1)) / (ROOM_SAMPLES - 1)
                        val p = pixels[y * width + x]
                        val d = abs(((p shr 16) and 0xFF) - bgRed) + abs(((p shr 8) and 0xFF) - bgGreen) + abs((p and 0xFF) - bgBlue)
                        if (d > CLOSE_DISTANCE) {
                            clean = false
                            break
                        }
                        sx++
                    }
                    sy++
                }
                open[r * cols + c] = clean
            }
        }

        // The text's own cells are inside the bubble whatever color they are.
        val boxLeft = ((box.left - areaLeft) / cell).coerceIn(0, cols - 1)
        val boxRight = ((box.right - 1 - areaLeft) / cell).coerceIn(0, cols - 1)
        val boxTop = ((box.top - areaTop) / cell).coerceIn(0, rows - 1)
        val boxBottom = ((box.bottom - 1 - areaTop) / cell).coerceIn(0, rows - 1)
        val seen = BooleanArray(cols * rows)
        val queue = IntArray(cols * rows)
        var head = 0
        var tail = 0
        for (r in boxTop..boxBottom) {
            for (c in boxLeft..boxRight) {
                val i = r * cols + c
                seen[i] = true
                queue[tail++] = i
            }
        }
        while (head < tail) {
            val i = queue[head++]
            val r = i / cols
            val c = i % cols
            if (c > 0 && open[i - 1] && !seen[i - 1]) {
                seen[i - 1] = true
                queue[tail++] = i - 1
            }
            if (c < cols - 1 && open[i + 1] && !seen[i + 1]) {
                seen[i + 1] = true
                queue[tail++] = i + 1
            }
            if (r > 0 && open[i - cols] && !seen[i - cols]) {
                seen[i - cols] = true
                queue[tail++] = i - cols
            }
            if (r < rows - 1 && open[i + cols] && !seen[i + cols]) {
                seen[i + cols] = true
                queue[tail++] = i + cols
            }
        }

        // An area that reaches the edge of the search window anywhere but the page's own edge has no outline around it: it is the page, not
        // a bubble.
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (!seen[r * cols + c]) continue
                val leaksLeft = c == 0 && areaLeft > 0
                val leaksRight = c == cols - 1 && areaRight < bitmap.width
                val leaksTop = r == 0 && areaTop > 0
                val leaksBottom = r == rows - 1 && areaBottom < bitmap.height
                if (leaksLeft || leaksRight || leaksTop || leaksBottom) return null
            }
        }

        // How far the flooded area reaches along each row and column.
        val rowMin = IntArray(rows) { cols }
        val rowMax = IntArray(rows) { -1 }
        val colMin = IntArray(cols) { rows }
        val colMax = IntArray(cols) { -1 }
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (!seen[r * cols + c]) continue
                if (c < rowMin[r]) rowMin[r] = c
                if (c > rowMax[r]) rowMax[r] = c
                if (r < colMin[c]) colMin[c] = r
                if (r > colMax[c]) colMax[c] = r
            }
        }

        fun fits(
            a: Int,
            b: Int,
            c: Int,
            d: Int,
        ): Boolean {
            if (a < 0 || b < 0 || c >= cols || d >= rows) return false
            for (r in b..d) if (rowMin[r] > a || rowMax[r] < c) return false
            for (x in a..c) if (colMin[x] > b || colMax[x] < d) return false
            return true
        }
        var a = boxLeft
        var b = boxTop
        var c = boxRight
        var d = boxBottom
        if (!fits(a, b, c, d)) return null
        // A bubble's margin round its lettering is a few letters, no more.
        val room = letter * 3 / cell + 1
        var grew = true
        while (grew) {
            grew = false
            if (a > boxLeft - room && fits(a - 1, b, c, d)) {
                a--
                grew = true
            }
            if (c < boxRight + room && fits(a, b, c + 1, d)) {
                c++
                grew = true
            }
            if (b > boxTop - room && fits(a, b - 1, c, d)) {
                b--
                grew = true
            }
            if (d < boxBottom + room && fits(a, b, c, d + 1)) {
                d++
                grew = true
            }
        }
        return Rect(
            areaLeft + a * cell,
            areaTop + b * cell,
            min(areaRight, areaLeft + (c + 1) * cell),
            min(
                areaBottom,
                areaTop + (d + 1) * cell,
            ),
        )
    }

    private const val WHITE = -1
}
