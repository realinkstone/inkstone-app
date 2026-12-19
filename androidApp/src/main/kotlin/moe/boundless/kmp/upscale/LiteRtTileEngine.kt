package moe.boundless.kmp.upscale

import android.content.Context
import moe.boundless.data.upscale.TileEngine
import moe.boundless.data.upscale.TileEngineFactory
import moe.boundless.data.upscale.UpscaleTiling
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * One loaded copy of the Real-ESRGAN anime x2 model on LiteRT. The graph has a fixed 256 by 256 float input and a 512 by 512 answer,
 * which is what lets a GPU delegate take the whole graph. The buffers are direct and kept, so a tile costs two copies and no allocation.
 */
internal class LiteRtTileEngine private constructor(
    private val interpreter: Interpreter,
    private val delegate: GpuDelegate?,
) : TileEngine {
    private val input = ByteBuffer.allocateDirect(UpscaleTiling.INPUT_FLOATS * FLOAT_BYTES).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(UpscaleTiling.OUTPUT_FLOATS * FLOAT_BYTES).order(ByteOrder.nativeOrder())
    private var closed = false

    override val usesGpu: Boolean get() = delegate != null

    override fun run(
        input: FloatArray,
        output: FloatArray,
    ) {
        check(!closed) { "The engine is closed." }
        this.input.clear()
        this.input.asFloatBuffer().put(input)
        this.output.clear()
        interpreter.run(this.input, this.output)
        this.output.rewind()
        this.output.asFloatBuffer().get(output)
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { interpreter.close() }
        runCatching { delegate?.close() }
    }

    companion object {
        private const val FLOAT_BYTES = 4
        private const val THREADS = 4

        /** The engine on the GPU when [gpu] and it applies, else on the CPU; null when the model cannot be loaded at all. */
        fun create(
            context: Context,
            gpu: Boolean,
        ): LiteRtTileEngine? {
            val model = mapModel(context) ?: return null
            if (gpu) {
                val delegate = runCatching { GpuDelegate() }.getOrNull()
                if (delegate != null) {
                    val interpreter =
                        runCatching {
                            Interpreter(
                                model,
                                Interpreter.Options().setNumThreads(THREADS).addDelegate(delegate),
                            )
                        }.getOrNull()
                    if (interpreter != null && shapesMatch(interpreter)) return LiteRtTileEngine(interpreter, delegate)
                    runCatching { interpreter?.close() }
                    runCatching { delegate.close() }
                }
            }
            val interpreter = runCatching { Interpreter(model, Interpreter.Options().setNumThreads(THREADS)) }.getOrNull() ?: return null
            return if (shapesMatch(interpreter)) {
                LiteRtTileEngine(interpreter, null)
            } else {
                interpreter.close()
                null
            }
        }

        private fun mapModel(context: Context): ByteBuffer? =
            runCatching {
                context.assets.openFd(MODEL_ASSET).use { fd ->
                    fd.createInputStream().channel.use { channel ->
                        channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                    }
                }
            }.getOrNull()

        private fun shapesMatch(interpreter: Interpreter): Boolean {
            val inShape = interpreter.getInputTensor(0).shape()
            val outShape = interpreter.getOutputTensor(0).shape()
            val tile = UpscaleTiling.TILE
            val wide = tile * UpscaleTiling.SCALE
            return inShape.contentEquals(intArrayOf(1, tile, tile, 3)) && outShape.contentEquals(intArrayOf(1, wide, wide, 3))
        }

        const val MODEL_ASSET = "models/realesr_animevideov3_x2_256.tflite"
    }
}

/** Makes the engine from the model in the app's assets. */
internal class LiteRtTileEngines(
    private val context: Context,
) : TileEngineFactory {
    override val isSupported: Boolean = true

    override fun create(preferGpu: Boolean): TileEngine? = LiteRtTileEngine.create(context, preferGpu)
}
