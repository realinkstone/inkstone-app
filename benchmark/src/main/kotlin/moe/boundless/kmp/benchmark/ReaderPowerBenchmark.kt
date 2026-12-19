package moe.boundless.kmp.benchmark

import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.PowerCategory
import androidx.benchmark.macro.PowerCategoryDisplayLevel
import androidx.benchmark.macro.PowerMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The cost of reading: five minutes of auto scroll on the strip with the controls hidden, measured with `PowerMetric` (ADR 0016,
 * idle cost). It needs a device that reports power rails; any other skips the test with a message. There is no budget, the
 * numbers are the baseline and are compared between builds.
 */
@RunWith(AndroidJUnit4::class)
class ReaderPowerBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val fixture = ReaderFixture()

    /** Starts auto scroll in the measured block and lets it run; the setup leaves the reader open on its first page. */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun autoScrollFiveMinutes() {
        assumeTrue(NO_RAILS_MESSAGE, PowerMetric.deviceSupportsHighPrecisionTracking())
        assumeTrue(LOW_BATTERY_MESSAGE, PowerMetric.deviceBatteryHasMinimumCharge())
        fixture.start()
        val categories =
            listOf(
                PowerCategory.CPU,
                PowerCategory.GPU,
                PowerCategory.DISPLAY,
                PowerCategory.MEMORY,
                PowerCategory.NETWORK,
                PowerCategory.UNCATEGORIZED,
            ).associateWith { PowerCategoryDisplayLevel.TOTAL }
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(PowerMetric(PowerMetric.Power(categories))),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                openSeriesOf(fixture, fixture.comic)
                openFixtureComic(fixture.comic)
            },
        ) {
            startAutoScroll()
            SystemClock.sleep(RUN_MS)
        }
    }

    private companion object {
        const val ITERATIONS = 3
        const val RUN_MS = 5 * 60 * 1000L
        const val NO_RAILS_MESSAGE =
            "Skipped: PowerMetric needs a device that reports power rails (a Pixel 6 or later), and this one does not."
        const val LOW_BATTERY_MESSAGE =
            "Skipped: PowerMetric needs a battery with enough charge, and this device has too little."
    }
}
