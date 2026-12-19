package moe.boundless.kmp.benchmark

import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.max
import kotlin.math.min

/**
 * Memory around a 200 page chapter (ADR 0016, relation to ADR 0008). The two entries read the app's total PSS from
 * `dumpsys meminfo`, as docs/performance/benchmarks.md does, because the library's memory metric gives one number at the end
 * of a block and these budgets are differences between two moments. The library's `MemoryUsageMetric` is recorded as well.
 */
@RunWith(AndroidJUnit4::class)
class ReaderMemoryBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val fixture = ReaderFixture()

    /**
     * With the reader open: reads the chapter to the end and back, and holds the growth over the level at open to the byte
     * budget of `ReaderBudgets.imageCache` plus 40 MB. Page cache at its ceiling plus everything else the reader holds.
     */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun readToTheEndAndBack() {
        fixture.start()
        val growthsKb = mutableListOf<Long>()
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(MemoryUsageMetric(MemoryUsageMetric.Mode.Last)),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = { openSeriesOf(fixture, fixture.comic) },
        ) {
            openFixtureComic(fixture.comic)
            SystemClock.sleep(SETTLE_MS)
            val atOpen = totalPssKb()
            readThroughStrip()
            SystemClock.sleep(SETTLE_MS)
            val afterRead = totalPssKb()
            report("open $atOpen kB, after the read $afterRead kB")
            growthsKb += afterRead - atOpen
        }
        val budgetMb = readerImageCacheBytes() / BYTES_PER_MB + OPEN_SLACK_MB
        Budgets.atMost("memory with the chapter open, growth over the level at open", growthsKb.max().toMb(), budgetMb.toDouble(), "MB")
    }

    /**
     * Reads the chapter, closes the reader, tells the app the system is short of memory and reads again. The level must be back
     * within 50 MB of the one before the reader opened, because the reader's own memory cache goes when the last lease closes.
     */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun closingTheReaderGivesTheMemoryBack() {
        fixture.start()
        val leftKb = mutableListOf<Long>()
        var before = 0L
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(MemoryUsageMetric(MemoryUsageMetric.Mode.Last)),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                openSeriesOf(fixture, fixture.comic)
                SystemClock.sleep(SETTLE_MS)
                before = totalPssKb()
            },
        ) {
            openFixtureComic(fixture.comic)
            readThroughStrip()
            closeReader()
            SystemClock.sleep(SETTLE_MS)
            val closed = totalPssKb()
            sendTrimMemory()
            SystemClock.sleep(TRIM_SETTLE_MS)
            val trimmed = totalPssKb()
            report("before the reader $before kB, closed $closed kB, after the memory warning $trimmed kB")
            leftKb += trimmed - before
        }
        Budgets.atMost("memory after the reader closes, left over the level before it opened", leftKb.max().toMb(), CLOSED_BUDGET_MB, "MB")
    }

    private fun report(line: String) {
        android.util.Log.i(READER_LOG_TAG, line)
        println(line)
    }

    private fun Long.toMb(): Double = this / KB_PER_MB

    private companion object {
        const val ITERATIONS = 3

        // Time for the preloads and the decodes that follow a move to finish, and for the memory warning to be answered.
        const val SETTLE_MS = 3_000L
        const val TRIM_SETTLE_MS = 20_000L
        const val KB_PER_MB = 1024.0
        const val CLOSED_BUDGET_MB = 50.0
    }
}

private const val BYTES_PER_MB = 1L shl 20

/** The 40 MB the reader may hold over its page cache: the tiles, the analysis caches and the chrome. */
private const val OPEN_SLACK_MB = 40L

/**
 * The decoded page budget of `ReaderBudgets.imageCache` for this display, a copy of its arithmetic because the module has no code
 * dependency on the app: the Standard tier is twelve screens capped at 300 MB, the Light tier seven capped at 160 MB with a
 * floor of 64 MB (`-e readerTier light` picks it). A change to `ReaderBudgets` changes this.
 */
internal fun readerImageCacheBytes(): Long {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val screenBytes = device.displayWidth.toLong() * device.displayHeight.toLong() * BYTES_PER_PIXEL
    val light = InstrumentationRegistry.getArguments().getString("readerTier") == "light"
    val screens = if (light) 7 else 12
    val ceiling = (if (light) 160L else 300L) * BYTES_PER_MB
    val floor = (if (light) 64L else 0L) * BYTES_PER_MB
    return min(max(screenBytes * screens, floor), ceiling)
}

private const val BYTES_PER_PIXEL = 4L
