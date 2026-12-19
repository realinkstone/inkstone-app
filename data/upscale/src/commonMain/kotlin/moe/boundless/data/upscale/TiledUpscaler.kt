package moe.boundless.data.upscale

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlin.time.TimeSource

/**
 * Runs an [engine] over a whole picture: the tiles of [UpscaleTiling], one model run each. It keeps the buffers of one tile, so one
 * instance serves one coroutine at a time. A coroutine that is cancelled between two tiles stops there, which is how a page that is
 * scrolled past stops costing battery.
 */
public class TiledUpscaler(
    private val engine: TileEngine,
) {
    private val input = FloatArray(UpscaleTiling.INPUT_FLOATS)
    private val output = FloatArray(UpscaleTiling.OUTPUT_FLOATS)
    private val columns = IntArray(UpscaleTiling.TILE)

    public val usesGpu: Boolean get() = engine.usesGpu

    /**
     * Upscales the straight RGBA picture [rgba] twice. The answer is [UpscaleTiling.SCALE] times as wide and as tall, straight RGBA with
     * every pixel opaque. [onTile] hears how many tiles are done and how many there are.
     */
    public suspend fun upscale(
        rgba: ByteArray,
        width: Int,
        height: Int,
        grayscale: Boolean = false,
        onTile: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ByteArray {
        val out = ByteArray(width * UpscaleTiling.SCALE * height * UpscaleTiling.SCALE * 4)
        val total = UpscaleTiling.tileCount(width, height)
        var done = 0
        var y0 = 0
        while (y0 < height) {
            var x0 = 0
            while (x0 < width) {
                currentCoroutineContext().ensureActive()
                UpscaleTiling.fillInput(rgba, width, height, x0, y0, input, columns)
                engine.run(input, output)
                UpscaleTiling.copyOutput(output, width, height, x0, y0, out, grayscale)
                done++
                onTile(done, total)
                // The loop is long and CPU bound, so every tile lets the dispatcher run what else is waiting, and notice a cancel.
                yield()
                x0 += UpscaleTiling.CORE
            }
            y0 += UpscaleTiling.CORE
        }
        return out
    }

    /**
     * The median milliseconds of one model run, after one run that is not timed: the first accelerated run also uploads the weights and
     * finishes setting up its kernels, so it is not what reading will see.
     */
    public fun benchmarkMsPerTile(runs: Int = 4): Int {
        input.fill(0.5f)
        engine.run(input, output)
        val times = IntArray(runs)
        for (i in 0 until runs) {
            val start = TimeSource.Monotonic.markNow()
            engine.run(input, output)
            times[i] = start.elapsedNow().inWholeMilliseconds.toInt()
        }
        times.sort()
        return times[times.size / 2]
    }
}
