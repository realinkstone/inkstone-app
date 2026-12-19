package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Flings the feed grid of one source ten times and records the frames and the memory the app holds when it stops. The
 * budget is every frame on time (ADR 0008). The memory here is the working set while the screen is open, which is bounded by
 * the caches and is not the 50 MB figure; that one is read after leaving the screen, by the procedure in
 * docs/performance/benchmarks.md.
 */
@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val arguments = JourneyArguments.read()

    /** Each iteration starts a new process, so every run begins from the same cold feed. */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun scrollFeed() =
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(FrameTimingMetric(), MemoryUsageMetric(MemoryUsageMetric.Mode.Last)),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                launchApp()
                openSourceFeed(arguments)
            },
        ) {
            flingGrid()
        }

    private companion object {
        const val ITERATIONS = 5
    }
}
