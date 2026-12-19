package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/**
 * Flings down the 200 page strip of the fixture comic, which holds 900 by 16000 pages and 2400 by 1200 spreads among ordinary
 * ones, and records the frames. The budget is ADR 0016's: the 99th percentile of `frameDurationCpuMs` over every frame of every
 * iteration is at most 1000 divided by the display's refresh rate (16.7 ms at 60 Hz, 8.3 ms at 120 Hz), so a 120 Hz display keeps
 * its rate and the number is never a flat 16.7.
 */
@RunWith(AndroidJUnit4::class)
class ReaderScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val testName = TestName()

    private val fixture = ReaderFixture()

    /** The reader is open on its first page before the measuring starts, so only the scrolling is timed. */
    @Test
    fun scrollTwoHundredPageStrip() {
        fixture.start()
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                openSeriesOf(fixture, fixture.comic)
                openFixtureComic(fixture.comic)
            },
        ) {
            scrollStrip()
        }
        val frames = RunResults.samples(testName.methodName, FRAME_METRIC)
        Budgets.atMost("strip scroll, P99 $FRAME_METRIC over ${frames.size} frames", percentile(frames, P99), frameDeadlineMs(), "ms")
    }

    private companion object {
        const val ITERATIONS = 5
        const val FRAME_METRIC = "frameDurationCpuMs"
        const val P99 = 99.0
    }
}
