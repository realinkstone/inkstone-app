package moe.boundless.desktop.ui.common

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/** What the person chose for the soft edges of scrolling content: a progressive blur, or the plain painted fade only. */
internal enum class BlurPreference { On, Painted }

/** The soft edge setting as a small file in the data folder. A file that cannot be read or written is a quiet default. */
internal class BlurSettingStore(
    private val file: Path,
) {
    fun read(): BlurPreference =
        runCatching {
            val text = Properties().apply { Files.newBufferedReader(file).use { load(it) } }
            if (text.getProperty(KEY).equals(PAINTED, ignoreCase = true)) BlurPreference.Painted else BlurPreference.On
        }.getOrDefault(BlurPreference.On)

    /** False when the file could not be written. */
    fun write(preference: BlurPreference): Boolean =
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            val text = Properties().apply { setProperty(KEY, if (preference == BlurPreference.Painted) PAINTED else "on") }
            Files.newBufferedWriter(file).use { text.store(it, null) }
        }.isSuccess

    private companion object {
        const val KEY = "edges"
        const val PAINTED = "painted"
    }
}

/** Why the blur is not drawn right now, for the note under the setting. */
internal enum class BlurHold { None, ByChoice, ReducedEffects, Processor, TooSlow, Unsupported }

/**
 * How many blurred copies of the content make up the progressive blur, or none for the painted fade. The choice is pure so a test
 * pins it: the person's setting first, then Reduce Motion or Reduce Visual Effects, then drawing with the processor only, then whether
 * the effect can be built at all, and last the frame guard that steps down on a machine that draws the blur slowly.
 */
internal object EdgeBlurModes {
    /** The blurred copies of the best look: sharp, then three blurs of growing radius, mixed by the distance to the edge. */
    const val FULL = 3

    /** One blurred copy mixed with the sharp content: the first step down. */
    const val LIGHT = 1

    /** The guard's last step: the painted fade. */
    const val PAINTED_STEP = 2

    fun blurs(
        preference: BlurPreference,
        reduceMotion: Boolean,
        drawsOnProcessor: Boolean,
        supported: Boolean,
        guardStep: Int,
    ): Int =
        when (hold(preference, reduceMotion, drawsOnProcessor, supported, guardStep)) {
            BlurHold.None -> if (guardStep <= 0) FULL else LIGHT
            else -> 0
        }

    /** What keeps the blur off, or [BlurHold.None] while it is drawn. */
    fun hold(
        preference: BlurPreference,
        reduceMotion: Boolean,
        drawsOnProcessor: Boolean,
        supported: Boolean,
        guardStep: Int,
    ): BlurHold =
        when {
            preference == BlurPreference.Painted -> BlurHold.ByChoice
            reduceMotion -> BlurHold.ReducedEffects
            drawsOnProcessor -> BlurHold.Processor
            !supported -> BlurHold.Unsupported
            guardStep >= PAINTED_STEP -> BlurHold.TooSlow
            else -> BlurHold.None
        }

    /** Whether a Skiko render API name is one of the processor-only ones (`SOFTWARE`, `SOFTWARE_COMPAT`, `SOFTWARE_FAST`). */
    fun isProcessorApi(api: String?): Boolean = api?.trim()?.uppercase()?.startsWith("SOFTWARE") == true
}

/**
 * Watches what the blur costs on this machine while the content scrolls and steps it down when it is too slow, first to fewer
 * blurred copies and then to the painted fade. [record] gets the time one frame spent drawing the band; a window of frames is judged by
 * its upper quartile, so one stall (a garbage collection, a window being dragged) is not a verdict, and two windows over the budget
 * in a row are. The first frames after a start or a step are not counted: the graphics card builds the new shader then.
 */
@Stable
internal class BlurGuard(
    private val budgetNanos: Long = BUDGET_NANOS,
    private val window: Int = WINDOW,
    private val strikesToStep: Int = STRIKES,
    private val warmup: Int = WARMUP,
) {
    private val samples = LongArray(window)
    private var filled = 0
    private var skipped = 0
    private var strikes = 0

    /** 0 is the full blur, 1 the light one, [EdgeBlurModes.PAINTED_STEP] the painted fade. Read while composing, set per window judged. */
    var step by mutableIntStateOf(0)
        private set

    /** The cost of the last judged window, in nanoseconds, for the diagnostics. */
    var lastWindowNanos: Long = 0L
        private set

    /** Takes one frame's cost. Returns true when this frame ended a window that made the guard step down. */
    fun record(nanos: Long): Boolean {
        if (step >= EdgeBlurModes.PAINTED_STEP) return false
        if (skipped < warmup) {
            skipped++
            return false
        }
        samples[filled++] = nanos
        if (filled < window) return false
        filled = 0
        val judged = upperQuartile(samples)
        lastWindowNanos = judged
        strikes = if (judged > budgetNanos) strikes + 1 else 0
        if (strikes < strikesToStep) return false
        step++
        strikes = 0
        skipped = 0
        return true
    }

    /** Forgets the steps taken: the person asked for the blur again. */
    fun reset() {
        step = 0
        filled = 0
        skipped = 0
        strikes = 0
    }

    companion object {
        /** The budget of the band, per frame: a third of a 120 Hz frame is a fifth of a 60 Hz one. */
        const val BUDGET_NANOS = 3_000_000L

        /** Frames judged together. */
        const val WINDOW = 30

        /** Windows over the budget, in a row, that make a step. */
        const val STRIKES = 2

        /** Frames ignored after a start or a step. */
        const val WARMUP = 4

        fun upperQuartile(samples: LongArray): Long {
            val sorted = samples.copyOf().also { it.sort() }
            return sorted[((sorted.size - 1) * UPPER).toInt()]
        }

        private const val UPPER = 0.75
    }
}

/**
 * The soft edge policy of the window: the person's choice, kept in [store], and the guard that steps the blur down. [drawsOnProcessor]
 * is true when Skiko draws on the processor (compatibility mode), where the painted fade is cheaper. [supported] says the blur shader
 * could be built on this machine at all.
 */
@Stable
internal class EdgeBlurPolicy(
    private val store: BlurSettingStore?,
    val drawsOnProcessor: Boolean = false,
    private val supported: () -> Boolean = EdgeBlurEngine::available,
    val guard: BlurGuard = BlurGuard(),
) {
    /** The person's choice. Written through [choose]. */
    var preference by mutableStateOf(store?.read() ?: BlurPreference.On)
        private set

    /** Keeps [next] for this run and the next ones; the guard starts again, as the person asked for the blur. */
    fun choose(next: BlurPreference): Boolean {
        preference = next
        guard.reset()
        return store?.write(next) ?: true
    }

    /** The blurred copies to draw for a window with [reduceMotion] (Reduce Visual Effects or animations off); 0 is the painted fade. */
    fun blurs(reduceMotion: Boolean): Int = EdgeBlurModes.blurs(preference, reduceMotion, drawsOnProcessor, supported(), guard.step)

    /** What holds the blur off, for the note under the setting. */
    fun hold(reduceMotion: Boolean): BlurHold = EdgeBlurModes.hold(preference, reduceMotion, drawsOnProcessor, supported(), guard.step)

    companion object {
        /** The policy of a run: Skiko's render API decides whether the processor draws, from the environment or the property it reads. */
        fun forThisRun(
            store: BlurSettingStore?,
            compatibility: Boolean,
        ): EdgeBlurPolicy {
            val processor =
                compatibility ||
                    EdgeBlurModes.isProcessorApi(System.getenv("SKIKO_RENDER_API")) ||
                    EdgeBlurModes.isProcessorApi(System.getProperty("skiko.renderApi"))
            return EdgeBlurPolicy(store, drawsOnProcessor = processor)
        }
    }
}

/** The policy of the window. Where none is provided (a preview, a test) the soft edges are the painted fade, as they were. */
internal val LocalEdgeBlur =
    staticCompositionLocalOf<EdgeBlurPolicy> { EdgeBlurPolicy(store = null, drawsOnProcessor = true, supported = { false }) }
