package moe.boundless.ui.app.face

import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YuNetTest {
    private val files = "src/commonMain/composeResources/files/"
    private val net = YuNet.parse(File(files + "yunet.txt").readText(), File(files + "yunet.bin").readBytes())

    @Test
    fun `the net gives the numbers the original model gives`() {
        // Golden outputs of the ONNX model (run by OpenCV) for this picture: blue, green and red are ((x*7 + y*13 + c*29) mod 256).
        val h = 96
        val w = 64
        val input =
            YuNet.Tensor(
                3,
                h,
                w,
                FloatArray(3 * h * w) { i ->
                    val c =
                        i / (h * w)
                    val y = i / w % h
                    val x = i % w
                    ((x * 7 + y * 13 + c * 29) % 256).toFloat()
                },
            )
        val golden =
            Regex("\"(\\w+)\": \\[([^\\]]*)]")
                .findAll(File("src/jvmTest/resources/yunet_golden_96x64.json").readText())
                .associate { it.groupValues[1] to it.groupValues[2].split(",").map { v -> v.trim().toFloat() } }
        val out = net.forward(input)
        assertEquals(golden.keys, out.keys)
        var worst = 0f
        for ((name, expected) in golden) {
            val got = out.getValue(name).data
            assertEquals(expected.size, got.size, name)
            for (i in expected.indices) worst = maxOf(worst, abs(expected[i] - got[i]))
        }
        assertTrue(worst < 1e-3f, "worst difference $worst")
    }

    @Test
    fun `a cell that is sure becomes a box`() {
        // A 32 by 32 picture: 4 by 4 cells at stride 8, 2 by 2 at 16 and 1 by 1 at 32. Only the stride 8 cell at row 1, column 2 is sure.
        fun t(
            c: Int,
            cells: Int,
        ) = YuNet.Tensor(c, 1, cells, FloatArray(c * cells))

        fun map(
            stride: Int,
            side: Int,
        ): Map<String, YuNet.Tensor> =
            mapOf(
                "cls$stride" to YuNet.Tensor(1, side, side, FloatArray(side * side)),
                "obj$stride" to YuNet.Tensor(1, side, side, FloatArray(side * side)),
                "bbox$stride" to YuNet.Tensor(4, side, side, FloatArray(4 * side * side)),
            )
        val outputs = map(8, 4) + map(16, 2) + map(32, 1)
        val cell = 1 * 4 + 2
        outputs.getValue("cls8").data[cell] = 1f
        outputs.getValue("obj8").data[cell] = 1f
        val box = outputs.getValue("bbox8").data
        box[cell] = 0.5f
        box[16 + cell] = 0.5f
        box[32 + cell] = ln(2f)
        box[48 + cell] = ln(2f)
        val hits = YuNet.decode(outputs, 0.3f)
        assertEquals(1, hits.size)
        // Centre ((2 + 0.5) * 8, (1 + 0.5) * 8) = (20, 12), 16 across.
        assertEquals(12f, hits[0].x, 1e-4f)
        assertEquals(4f, hits[0].y, 1e-4f)
        assertEquals(16f, hits[0].w, 1e-4f)
        assertEquals(1f, hits[0].confidence, 1e-4f)
        assertTrue(t(1, 1).data.size == 1)
    }

    @Test
    fun `boxes over one face are one box`() {
        val a = Hit(10f, 10f, 40f, 40f, 0.9f)
        val b = Hit(12f, 11f, 40f, 40f, 0.6f)
        val far = Hit(100f, 100f, 40f, 40f, 0.5f)
        assertTrue(YuNet.overlap(a, b) > 0.8f)
        assertEquals(0f, YuNet.overlap(a, far))
    }

    @Test
    fun `a flat picture has no face`() {
        val flat = ColorImage(90, 130, IntArray(90 * 130) { 128 }, IntArray(90 * 130) { 128 }, IntArray(90 * 130) { 128 })
        assertTrue(net.detect(flat).isEmpty())
    }
}
