package moe.boundless.data.upscale

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpscaleTilingTest {
    private fun picture(
        width: Int,
        height: Int,
    ): ByteArray {
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val p = (y * width + x) * 4
                rgba[p] = (x * 31 + y * 7).toByte()
                rgba[p + 1] = (x * 5 + y * 17).toByte()
                rgba[p + 2] = (x * 3 + y * 11 + 40).toByte()
                rgba[p + 3] = 255.toByte()
            }
        }
        return rgba
    }

    private fun doubled(
        rgba: ByteArray,
        width: Int,
        height: Int,
    ): ByteArray {
        val out = ByteArray(width * 2 * height * 2 * 4)
        for (y in 0 until height * 2) {
            for (x in 0 until width * 2) {
                val s = ((y / 2) * width + (x / 2)) * 4
                val d = (y * width * 2 + x) * 4
                for (c in 0 until 3) out[d + c] = rgba[s + c]
                out[d + 3] = 255.toByte()
            }
        }
        return out
    }

    @Test
    fun `a tiled run equals running the whole picture at once at every size around a tile edge`() =
        runTest {
            val upscaler = TiledUpscaler(NearestEngine())
            for ((w, h) in listOf(1 to 1, 1 to 300, 300 to 1, 207 to 209, 208 to 208, 209 to 208, 417 to 500, 100 to 70)) {
                val source = picture(w, h)
                assertContentEquals(doubled(source, w, h), upscaler.upscale(source, w, h), "size $w by $h")
            }
        }

    @Test
    fun `the number of model runs is the number of tiles`() =
        runTest {
            val engine = NearestEngine()
            TiledUpscaler(engine).upscale(picture(417, 500), 417, 500)
            assertEquals(UpscaleTiling.tileCount(417, 500), engine.runs)
            assertEquals(3 * 3, engine.runs)
            assertEquals(1, UpscaleTiling.tileCount(1, 1))
            assertEquals(1, UpscaleTiling.tileCount(208, 208))
            assertEquals(2, UpscaleTiling.tileCount(209, 1))
        }

    @Test
    fun `a strip page of 720 by 1600 takes thirty two tiles`() {
        // 4 columns of 208 and 8 rows of 208: the figure the page budget is built on.
        assertEquals(4 * 8, UpscaleTiling.tileCount(720, 1600))
    }

    @Test
    fun `pixels past the border repeat the edge and the context ring is dropped from the answer`() {
        val rgba = picture(10, 10)
        val input = FloatArray(UpscaleTiling.INPUT_FLOATS)
        UpscaleTiling.fillInput(rgba, 10, 10, 0, 0, input)
        // The top left of the tile is 24 px outside the picture, so it repeats pixel (0, 0).
        val first = rgba[0].toInt() and 0xFF
        assertEquals(first / 255f, input[0])
        // The tile's pixel (24, 24) is the picture's (0, 0), and (33, 24) its (9, 0).
        val at = (24 * UpscaleTiling.TILE + 33) * 3
        assertEquals((rgba[9 * 4].toInt() and 0xFF) / 255f, input[at])
        // Past the right edge it repeats pixel (9, 0) again.
        val past = (24 * UpscaleTiling.TILE + 60) * 3
        assertEquals((rgba[9 * 4].toInt() and 0xFF) / 255f, input[past])
    }

    @Test
    fun `a gray picture comes back gray and a colored one keeps its color`() {
        val output = FloatArray(UpscaleTiling.OUTPUT_FLOATS)
        for (i in 0 until output.size step 3) {
            output[i] = 0.9f
            output[i + 1] = 0.5f
            output[i + 2] = 0.1f
        }
        val plain = ByteArray(1 * 2 * 1 * 2 * 4)
        UpscaleTiling.copyOutput(output, 1, 1, 0, 0, plain, grayscale = false)
        assertEquals(230, plain[0].toInt() and 0xFF)
        assertEquals(128, plain[1].toInt() and 0xFF)
        val gray = ByteArray(1 * 2 * 1 * 2 * 4)
        UpscaleTiling.copyOutput(output, 1, 1, 0, 0, gray, grayscale = true)
        assertEquals(gray[0], gray[1])
        assertEquals(gray[1], gray[2])
        assertEquals(255, gray[3].toInt() and 0xFF)
    }

    @Test
    fun `black and white is told from color by a sparse sample`() {
        val gray = ByteArray(200 * 200 * 4) { if (it % 4 == 3) 255.toByte() else 120.toByte() }
        assertTrue(UpscaleTiling.looksGrayscale(gray, 200, 200))
        val colored = gray.copyOf()
        for (i in 0 until 200 * 200) colored[i * 4] = 250.toByte()
        assertFalse(UpscaleTiling.looksGrayscale(colored, 200, 200))
        assertFalse(UpscaleTiling.looksGrayscale(ByteArray(0), 0, 0))
    }

    @Test
    fun `a cancel between tiles stops the run`() =
        runTest {
            val engine = NearestEngine()
            val upscaler = TiledUpscaler(engine)
            lateinit var running: Job
            engine.onRun = { if (it == 2) running.cancel() }
            running =
                launch {
                    upscaler.upscale(picture(417, 500), 417, 500)
                }
            running.join()
            assertTrue(running.isCancelled)
            assertEquals(2, engine.runs)
        }

    @Test
    fun `the benchmark is the median of the timed runs after one that is not timed`() {
        val engine = NearestEngine()
        TiledUpscaler(engine).benchmarkMsPerTile(runs = 4)
        assertEquals(5, engine.runs)
    }
}
