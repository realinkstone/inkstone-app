package moe.boundless.ui.app.face

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** A picture in grey, one value of 0 to 255 per pixel, row by row. */
internal class GreyImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
) {
    /** The same picture at [w] by [h], each new pixel the mean of those it covers. */
    fun scaled(
        w: Int,
        h: Int,
    ): GreyImage {
        if (w == width && h == height) return this
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val top = y * height / h
            val bottom = ((y + 1) * height / h).coerceAtLeast(top + 1)
            for (x in 0 until w) {
                val left = x * width / w
                val right = ((x + 1) * width / w).coerceAtLeast(left + 1)
                var sum = 0
                for (sy in top until bottom) for (sx in left until right) sum += pixels[sy * width + sx]
                out[y * w + x] = sum / ((bottom - top) * (right - left))
            }
        }
        return GreyImage(w, h, out)
    }

    /** The picture with its greys spread over the whole range, which the detector was trained on. */
    fun equalised(): GreyImage {
        val counts = IntArray(256)
        for (p in pixels) counts[p]++
        val table = IntArray(256)
        val first = counts.firstOrNull { it > 0 } ?: return this
        val span = (pixels.size - first).coerceAtLeast(1)
        var seen = 0
        for (v in 0 until 256) {
            seen += counts[v]
            table[v] = ((seen - first).coerceAtLeast(0) * 255L / span).toInt()
        }
        return GreyImage(width, height, IntArray(pixels.size) { table[pixels[it]] })
    }
}

/** A face found, in the picture's own pixels, with how many windows agreed on it. */
internal data class Face(
    val x: Int,
    val y: Int,
    val size: Int,
    val votes: Int,
)

/** An LBP cascade of boosted stumps, read from the packed text of an OpenCV cascade. */
internal class FaceCascade private constructor(
    private val window: Int,
    private val stages: List<Stage>,
    private val features: Array<IntArray>,
) {
    private class Stage(
        val threshold: Float,
        val feature: IntArray,
        val subsets: IntArray,
        val leaves: FloatArray,
    )

    /** The faces in [image], strongest first. */
    fun detect(image: GreyImage): List<Face> {
        val hits = mutableListOf<Face>()
        var scale = 1f
        while (true) {
            val w = (image.width / scale).roundToInt()
            val h = (image.height / scale).roundToInt()
            if (w < window || h < window) break
            scan(image.scaled(w, h), scale, hits)
            scale *= SCALE_STEP
        }
        return group(hits)
    }

    private fun scan(
        image: GreyImage,
        scale: Float,
        hits: MutableList<Face>,
    ) {
        val stride = image.width + 1
        val sum = IntArray(stride * (image.height + 1))
        for (y in 0 until image.height) {
            var row = 0
            for (x in 0 until image.width) {
                row += image.pixels[y * image.width + x]
                sum[(y + 1) * stride + x + 1] = sum[y * stride + x + 1] + row
            }
        }
        val step = if (scale > 2f) 1 else 2
        for (y in 0..image.height - window step step) {
            for (x in 0..image.width - window step step) {
                if (passes(sum, stride, x, y)) {
                    hits += Face((x * scale).roundToInt(), (y * scale).roundToInt(), (window * scale).roundToInt(), 1)
                }
            }
        }
    }

    private fun passes(
        sum: IntArray,
        stride: Int,
        left: Int,
        top: Int,
    ): Boolean {
        for (stage in stages) {
            var total = 0f
            for (i in stage.feature.indices) {
                val code = code(sum, stride, left, top, features[stage.feature[i]])
                val set = stage.subsets[i * SUBSET + (code ushr 5)] and (1 shl (code and 31)) != 0
                total += stage.leaves[i * 2 + if (set) 0 else 1]
            }
            if (total < stage.threshold - EPSILON) return false
        }
        return true
    }

    // The eight blocks around the middle one of a 3 by 3 grid, clockwise from the top left, each a bit set when it is as bright.
    private fun code(
        sum: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        rect: IntArray,
    ): Int {
        val x = left + rect[0]
        val y = top + rect[1]
        val w = rect[2]
        val h = rect[3]

        fun block(
            column: Int,
            row: Int,
        ): Int {
            val x0 = x + column * w
            val y0 = (y + row * h) * stride
            val y1 = (y + (row + 1) * h) * stride
            return sum[y1 + x0 + w] - sum[y1 + x0] - sum[y0 + x0 + w] + sum[y0 + x0]
        }
        val centre = block(1, 1)
        var code = 0
        if (block(0, 0) >= centre) code = code or 128
        if (block(1, 0) >= centre) code = code or 64
        if (block(2, 0) >= centre) code = code or 32
        if (block(2, 1) >= centre) code = code or 16
        if (block(2, 2) >= centre) code = code or 8
        if (block(1, 2) >= centre) code = code or 4
        if (block(0, 2) >= centre) code = code or 2
        if (block(0, 1) >= centre) code = code or 1
        return code
    }

    // Windows over one face crowd together; a lone window is noise.
    private fun group(hits: List<Face>): List<Face> {
        val groups = mutableListOf<MutableList<Face>>()
        for (hit in hits) {
            val home = groups.firstOrNull { near(it.first(), hit) }
            if (home != null) home += hit else groups += mutableListOf(hit)
        }
        return groups
            .filter { it.size >= MIN_VOTES }
            .map { g ->
                Face(g.sumOf { it.x } / g.size, g.sumOf { it.y } / g.size, g.sumOf { it.size } / g.size, g.size)
            }.sortedByDescending { it.votes.toLong() * it.size }
    }

    private fun near(
        a: Face,
        b: Face,
    ): Boolean {
        val reach = min(a.size, b.size) * 0.4f
        return abs(a.x - b.x) <= reach && abs(a.y - b.y) <= reach && abs(a.size - b.size) <= reach
    }

    companion object {
        private const val SCALE_STEP = 1.12f
        private const val SUBSET = 8
        private const val MIN_VOTES = 3
        private const val EPSILON = 1e-5f

        fun parse(text: String): FaceCascade {
            val lines = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.iterator()
            var window = 24
            val stages = mutableListOf<Stage>()
            val features = mutableListOf<IntArray>()
            while (lines.hasNext()) {
                val head = lines.next().trim().split(' ')
                when (head[0]) {
                    "W" -> {
                        window = head[1].toInt()
                    }

                    "F" -> {
                        features += IntArray(4) { head[it + 1].toInt() }
                    }

                    "S" -> {
                        val count = head[2].toInt()
                        val feature = IntArray(count)
                        val subsets = IntArray(count * SUBSET)
                        val leaves = FloatArray(count * 2)
                        repeat(count) { i ->
                            val weak = lines.next().trim().split(' ')
                            feature[i] = weak[0].toInt()
                            for (s in 0 until SUBSET) subsets[i * SUBSET + s] = weak[1 + s].toInt()
                            leaves[i * 2] = weak[1 + SUBSET].toFloat()
                            leaves[i * 2 + 1] = weak[2 + SUBSET].toFloat()
                        }
                        stages += Stage(head[1].toFloat(), feature, subsets, leaves)
                    }
                }
            }
            require(stages.isNotEmpty() && features.isNotEmpty()) { "not a cascade" }
            return FaceCascade(window, stages, features.toTypedArray())
        }
    }
}
