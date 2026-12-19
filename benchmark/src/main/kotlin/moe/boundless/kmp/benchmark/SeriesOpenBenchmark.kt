package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens the first title of a source's feed and waits for a chapter row. Besides the frames it records the app's own
 * `screen.series.load` span (TraceNames.SCREEN_SERIES), the time from the page asking for its data to the details on screen.
 */
@RunWith(AndroidJUnit4::class)
class SeriesOpenBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val arguments = JourneyArguments.read()

    /** The feed is open and loaded before the measuring starts, so only the title opening is timed. */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun openFirstTitle() =
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(FrameTimingMetric(), TraceSectionMetric(SERIES_LOAD_SPAN)),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                launchApp()
                openSourceFeed(arguments)
            },
        ) {
            openFirstTitle()
        }

    private companion object {
        const val ITERATIONS = 5

        // The string of TraceNames.SCREEN_SERIES, which this module cannot import.
        const val SERIES_LOAD_SPAN = "screen.series.load"
    }
}
