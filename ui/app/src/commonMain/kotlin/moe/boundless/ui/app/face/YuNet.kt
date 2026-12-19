package moe.boundless.ui.app.face

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A colour picture, one value of 0 to 255 per channel and pixel, row by row. */
internal class ColorImage(
    val width: Int,
    val height: Int,
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
) {
    /** The same picture at [w] by [h], each new pixel the mean of those it covers. */
    fun scaled(
        w: Int,
        h: Int,
    ): ColorImage {
        if (w == width && h == height) return this
        val r = IntArray(w * h)
        val g = IntArray(w * h)
        val b = IntArray(w * h)
        for (y in 0 until h) {
            val top = y * height / h
            val bottom = ((y + 1) * height / h).coerceAtLeast(top + 1)
            for (x in 0 until w) {
                val left = x * width / w
                val right = ((x + 1) * width / w).coerceAtLeast(left + 1)
                var sr = 0
                var sg = 0
                var sb = 0
                for (sy in top until bottom) {
                    for (sx in left until right) {
                        val at = sy * width + sx
                        sr += red[at]
                        sg += green[at]
                        sb += blue[at]
                    }
                }
                val n = (bottom - top) * (right - left)
                r[y * w + x] = sr / n
                g[y * w + x] = sg / n
                b[y * w + x] = sb / n
            }
        }
        return ColorImage(w, h, r, g, b)
    }

    /** The picture in grey, as the cascade reads it. */
    fun grey(): GreyImage =
        GreyImage(
            width,
            height,
            IntArray(width * height) { (red[it] * 0.299f + green[it] * 0.587f + blue[it] * 0.114f).roundToInt().coerceIn(0, 255) },
        )
}

/** A face box in a picture's own pixels, with how sure the finder is. */
internal data class Hit(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val confidence: Float,
) {
    val centreX: Float get() = x + w / 2f
    val centreY: Float get() = y + h / 2f
}

/**
 * YuNet, a small face detector (53 thousand weights; MIT, from OpenCV Zoo), run in plain Kotlin so every platform gives the same
 * answers. It is read from a layer list and a weights file made from the original ONNX model, and checked against it to 1e-6.
 */
internal class YuNet private constructor(
    private val ops: List<Op>,
    private val weights: FloatArray,
    private val heads: List<Head>,
    private val tensors: Int,
) {
    /** A stack of [channels] pictures of [height] by [width] numbers. */
    internal class Tensor(
        val channels: Int,
        val height: Int,
        val width: Int,
        val data: FloatArray,
    )

    private sealed interface Op {
        val out: Int
    }

    private class Conv(
        override val out: Int,
        val input: Int,
        val cin: Int,
        val cout: Int,
        val k: Int,
        val stride: Int,
        val pad: Int,
        val group: Int,
        val weightAt: Int,
        val biasAt: Int,
    ) : Op

    private class Relu(
        override val out: Int,
        val input: Int,
    ) : Op

    private class Pool(
        override val out: Int,
        val input: Int,
    ) : Op

    private class Resize(
        override val out: Int,
        val input: Int,
    ) : Op

    private class Add(
        override val out: Int,
        val a: Int,
        val b: Int,
    ) : Op

    private class Head(
        val name: String,
        val tensor: Int,
        val sigmoid: Boolean,
    )

    /** Every head of the net for [input], by name (cls8, obj16, bbox32 and so on). The input sides must be multiples of 32. */
    fun forward(input: Tensor): Map<String, Tensor> {
        val t = arrayOfNulls<Tensor>(tensors)
        t[0] = input
        for (op in ops) {
            t[op.out] =
                when (op) {
                    is Conv -> conv(t[op.input]!!, op)
                    is Relu -> relu(t[op.input]!!)
                    is Pool -> pool(t[op.input]!!)
                    is Resize -> resize(t[op.input]!!)
                    is Add -> add(t[op.a]!!, t[op.b]!!)
                }
        }
        return heads.associate { head ->
            val source = t[head.tensor]!!
            val shown =
                if (head.sigmoid) {
                    Tensor(source.channels, source.height, source.width, FloatArray(source.data.size) { sigmoid(source.data[it]) })
                } else {
                    source
                }
            head.name to shown
        }
    }

    private fun conv(
        x: Tensor,
        op: Conv,
    ): Tensor {
        val oh = (x.height + 2 * op.pad - op.k) / op.stride + 1
        val ow = (x.width + 2 * op.pad - op.k) / op.stride + 1
        val out = FloatArray(op.cout * oh * ow)
        val inPerGroup = op.cin / op.group
        val outPerGroup = op.cout / op.group
        for (co in 0 until op.cout) {
            val group = co / outPerGroup
            val base = co * oh * ow
            val bias = weights[op.biasAt + co]
            for (i in 0 until oh * ow) out[base + i] = bias
            for (ci in 0 until inPerGroup) {
                val channel = (group * inPerGroup + ci) * x.height * x.width
                val weightBase = op.weightAt + (co * inPerGroup + ci) * op.k * op.k
                for (ky in 0 until op.k) {
                    for (kx in 0 until op.k) {
                        val weight = weights[weightBase + ky * op.k + kx]
                        val first = if (op.pad - kx <= 0) 0 else (op.pad - kx + op.stride - 1) / op.stride
                        val last = min(ow - 1, (x.width - 1 + op.pad - kx) / op.stride)
                        for (oy in 0 until oh) {
                            val iy = oy * op.stride + ky - op.pad
                            if (iy < 0 || iy >= x.height) continue
                            val rowIn = channel + iy * x.width - op.pad + kx
                            val rowOut = base + oy * ow
                            for (ox in first..last) out[rowOut + ox] += weight * x.data[rowIn + ox * op.stride]
                        }
                    }
                }
            }
        }
        return Tensor(op.cout, oh, ow, out)
    }

    private fun relu(x: Tensor): Tensor = Tensor(x.channels, x.height, x.width, FloatArray(x.data.size) { max(0f, x.data[it]) })

    private fun pool(x: Tensor): Tensor {
        val oh = x.height / 2
        val ow = x.width / 2
        val out = FloatArray(x.channels * oh * ow)
        for (c in 0 until x.channels) {
            for (y in 0 until oh) {
                for (xx in 0 until ow) {
                    val at = c * x.height * x.width + 2 * y * x.width + 2 * xx
                    out[(c * oh + y) * ow + xx] = max(max(x.data[at], x.data[at + 1]), max(x.data[at + x.width], x.data[at + x.width + 1]))
                }
            }
        }
        return Tensor(x.channels, oh, ow, out)
    }

    private fun resize(x: Tensor): Tensor {
        val oh = x.height * 2
        val ow = x.width * 2
        val out = FloatArray(x.channels * oh * ow)
        for (c in 0 until x.channels) {
            for (y in 0 until oh) {
                for (xx in 0 until ow) out[(c * oh + y) * ow + xx] = x.data[(c * x.height + y / 2) * x.width + xx / 2]
            }
        }
        return Tensor(x.channels, oh, ow, out)
    }

    private fun add(
        a: Tensor,
        b: Tensor,
    ): Tensor {
        require(a.data.size == b.data.size) { "sizes differ" }
        return Tensor(a.channels, a.height, a.width, FloatArray(a.data.size) { a.data[it] + b.data[it] })
    }

    private fun sigmoid(v: Float): Float = 1f / (1f + exp(-v))

    /**
     * The faces in [image], in its own pixels, sure to at least [threshold], most sure first. The picture is shrunk to fit
     * [WORK_WIDTH] by [WORK_HEIGHT] (faces on covers are big, and a smaller picture is quicker and found as many), and padded to
     * multiples of 32 with black.
     */
    fun detect(
        image: ColorImage,
        threshold: Float = THRESHOLD,
    ): List<Hit> {
        val shrink = min(1f, min(WORK_WIDTH.toFloat() / image.width, WORK_HEIGHT.toFloat() / image.height))
        val sw = (image.width * shrink).roundToInt().coerceAtLeast(1)
        val sh = (image.height * shrink).roundToInt().coerceAtLeast(1)
        val small = image.scaled(sw, sh)
        val pw = (sw + 31) / 32 * 32
        val ph = (sh + 31) / 32 * 32
        val data = FloatArray(3 * pw * ph)
        for (y in 0 until sh) {
            for (x in 0 until sw) {
                val at = y * sw + x
                // OpenCV feeds blue, green, red as they are, 0 to 255.
                data[y * pw + x] = small.blue[at].toFloat()
                data[pw * ph + y * pw + x] = small.green[at].toFloat()
                data[2 * pw * ph + y * pw + x] = small.red[at].toFloat()
            }
        }
        return decode(forward(Tensor(3, ph, pw, data)), threshold).map {
            Hit(it.x / shrink, it.y / shrink, it.w / shrink, it.h / shrink, it.confidence)
        }
    }

    companion object {
        const val THRESHOLD = 0.3f
        const val WORK_WIDTH = 256
        const val WORK_HEIGHT = 384
        private const val NMS = 0.3f
        private val STRIDES = intArrayOf(8, 16, 32)

        /** The boxes the heads of [outputs] call faces, sure to at least [threshold], after dropping overlaps. */
        internal fun decode(
            outputs: Map<String, Tensor>,
            threshold: Float,
        ): List<Hit> {
            val found = mutableListOf<Hit>()
            for (stride in STRIDES) {
                val cls = outputs["cls$stride"]!!
                val obj = outputs["obj$stride"]!!
                val box = outputs["bbox$stride"]!!
                val cells = cls.height * cls.width
                for (row in 0 until cls.height) {
                    for (col in 0 until cls.width) {
                        val at = row * cls.width + col
                        val score = sqrt(cls.data[at].coerceIn(0f, 1f) * obj.data[at].coerceIn(0f, 1f))
                        if (score < threshold) continue
                        val cx = (col + box.data[at]) * stride
                        val cy = (row + box.data[cells + at]) * stride
                        val w = exp(box.data[2 * cells + at]) * stride
                        val h = exp(box.data[3 * cells + at]) * stride
                        // exp can overflow to infinity on a odd network output; such a box is no face.
                        if (!cx.isFinite() || !cy.isFinite() || !w.isFinite() || !h.isFinite()) continue
                        found += Hit(cx - w / 2f, cy - h / 2f, w, h, score)
                    }
                }
            }
            val kept = mutableListOf<Hit>()
            for (hit in found.sortedByDescending { it.confidence }) {
                if (kept.none { overlap(it, hit) > NMS }) kept += hit
            }
            return kept
        }

        /** How much of the two boxes together is shared. */
        internal fun overlap(
            a: Hit,
            b: Hit,
        ): Float {
            val ix = max(0f, min(a.x + a.w, b.x + b.w) - max(a.x, b.x))
            val iy = max(0f, min(a.y + a.h, b.y + b.h) - max(a.y, b.y))
            val shared = ix * iy
            return shared / (a.w * a.h + b.w * b.h - shared + 1e-9f)
        }

        /** The net from its layer list [text] and the little endian floats of its [weights]. */
        fun parse(
            text: String,
            weights: ByteArray,
        ): YuNet {
            val floats =
                FloatArray(weights.size / 4) {
                    val i = it * 4
                    Float.fromBits(
                        (weights[i].toInt() and 0xFF) or
                            ((weights[i + 1].toInt() and 0xFF) shl 8) or
                            ((weights[i + 2].toInt() and 0xFF) shl 16) or
                            ((weights[i + 3].toInt() and 0xFF) shl 24),
                    )
                }
            val ops = mutableListOf<Op>()
            val heads = mutableListOf<Head>()
            var tensors = 1
            for (line in text.lineSequence().filter { it.isNotBlank() }) {
                val p = line.trim().split(' ')
                val n = p.drop(1).map { it.toIntOrNull() }
                when (p[0]) {
                    "conv" -> ops += Conv(n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4]!!, n[5]!!, n[6]!!, n[7]!!, n[8]!!, n[9]!!)
                    "relu" -> ops += Relu(n[0]!!, n[1]!!)
                    "maxpool" -> ops += Pool(n[0]!!, n[1]!!)
                    "resize" -> ops += Resize(n[0]!!, n[1]!!)
                    "add" -> ops += Add(n[0]!!, n[1]!!, n[2]!!)
                    "out" -> heads += Head(p[1], p[2].toInt(), p[3] == "1")
                }
                ops.lastOrNull()?.let { tensors = max(tensors, it.out + 1) }
            }
            require(ops.isNotEmpty() && heads.size == 9) { "not YuNet" }
            return YuNet(ops, floats, heads, tensors)
        }
    }
}
