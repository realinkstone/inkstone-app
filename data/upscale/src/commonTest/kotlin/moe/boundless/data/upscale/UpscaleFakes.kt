package moe.boundless.data.upscale

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.images.ImageRef
import okio.FileSystem
import okio.Path
import kotlin.random.Random

internal fun tempDirectory(): Path =
    FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-upscale-test-${Random.nextLong().toULong().toString(16)}"

/** A "model" that doubles a tile by repeating every pixel, which a tiled run must match exactly because that answer needs no context. */
internal class NearestEngine(
    override val usesGpu: Boolean = false,
    private val millis: () -> Unit = {},
) : TileEngine {
    var runs = 0
    var closed = false
    var onRun: (Int) -> Unit = {}

    override fun run(
        input: FloatArray,
        output: FloatArray,
    ) {
        runs += 1
        onRun(runs)
        millis()
        val tile = UpscaleTiling.TILE
        val out = tile * UpscaleTiling.SCALE
        for (y in 0 until out) {
            for (x in 0 until out) {
                val s = ((y / 2) * tile + (x / 2)) * 3
                val d = (y * out + x) * 3
                output[d] = input[s]
                output[d + 1] = input[s + 1]
                output[d + 2] = input[s + 2]
            }
        }
    }

    override fun close() {
        closed = true
    }
}

internal class FakeEngines(
    val gpuWorks: Boolean = true,
    override val isSupported: Boolean = true,
    val fails: Boolean = false,
) : TileEngineFactory {
    val made = ArrayList<NearestEngine>()
    val asked = ArrayList<Boolean>()

    override fun create(preferGpu: Boolean): TileEngine? {
        asked += preferGpu
        if (fails) return null
        return NearestEngine(usesGpu = preferGpu && gpuWorks).also { made += it }
    }
}

internal class FakeStore(
    var stored: UpscaleBenchmark? = null,
    var probeUnfinished: Boolean = false,
) : UpscaleStateStore {
    override suspend fun benchmark() = stored

    override suspend fun saveBenchmark(benchmark: UpscaleBenchmark) {
        stored = benchmark
    }

    override suspend fun gpuProbeUnfinished() = probeUnfinished

    override suspend fun setGpuProbeUnfinished(started: Boolean) {
        probeUnfinished = started
    }
}

/** A picture library the test fills: each address has a header and pixels, or nothing. */
internal class FakeImages(
    override val maxTextureSide: Int = 16_384,
) : UpscaleImages {
    class Picture(
        val header: SourceHeader?,
        val rgba: ByteArray?,
    )

    val pictures = HashMap<String, Picture>()
    val opened = ArrayList<String>()
    val encoded = ArrayList<Pair<Int, Int>>()
    var gate: CompletableDeferred<Unit>? = null

    fun add(
        url: String,
        width: Int,
        height: Int,
        frames: Int = 1,
        alpha: Int = 255,
        color: (Int, Int) -> Triple<Int, Int, Int> = { x, y -> Triple(x * 7 % 256, y * 13 % 256, (x + y) % 256) },
    ) {
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val (r, g, b) = color(x, y)
                val p = (y * width + x) * 4
                rgba[p] = r.toByte()
                rgba[p + 1] = g.toByte()
                rgba[p + 2] = b.toByte()
                rgba[p + 3] = alpha.toByte()
            }
        }
        pictures[url] = Picture(SourceHeader(width, height, frames), rgba)
    }

    override suspend fun <T> withSource(
        ref: ImageRef,
        block: suspend (OpenedSource) -> T,
    ): T? {
        opened += ref.url
        gate?.await()
        val picture = pictures[ref.url] ?: return null
        return block(
            object : OpenedSource {
                override val header: SourceHeader? = picture.header

                override fun decode(): ByteArray? = picture.rgba
            },
        )
    }

    override fun encodeJpeg(
        rgba: ByteArray,
        width: Int,
        height: Int,
        quality: Int,
    ): ByteArray? {
        encoded += width to height
        // The "JPEG" is the size header and the first bytes, which is all a test needs to tell results apart.
        return byteArrayOf(
            (width and 0xFF).toByte(),
            (width shr 8).toByte(),
            (height and 0xFF).toByte(),
            (height shr 8).toByte(),
            rgba[0],
            rgba[1],
            rgba[2],
        )
    }
}
