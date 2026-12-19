package moe.boundless.data.upscale

/**
 * One loaded copy of the model, run one tile at a time. [run] takes [UpscaleTiling.INPUT_FLOATS] floats in `[0, 1]`, NHWC, and fills
 * [UpscaleTiling.OUTPUT_FLOATS] floats of the answer. It is called from one coroutine at a time and never from two threads at once.
 * [usesGpu] is true when the platform ran the graph on a GPU or a neural engine.
 */
public interface TileEngine : AutoCloseable {
    public val usesGpu: Boolean

    public fun run(
        input: FloatArray,
        output: FloatArray,
    )
}

/**
 * Makes a [TileEngine], or null when this platform cannot run the model (no native library, a model the runtime rejects). [preferGpu]
 * asks for the accelerated path; an engine that could not get it falls back to the CPU and says so through [TileEngine.usesGpu].
 */
public interface TileEngineFactory {
    public fun create(preferGpu: Boolean): TileEngine?

    /** Whether this build can ever make an engine; false hides the settings and refuses every request. */
    public val isSupported: Boolean
}

/** A platform with no model: every request answers nothing. */
public object NoTileEngines : TileEngineFactory {
    override val isSupported: Boolean = false

    override fun create(preferGpu: Boolean): TileEngine? = null
}
