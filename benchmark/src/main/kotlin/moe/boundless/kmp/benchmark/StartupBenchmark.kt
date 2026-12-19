package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Start up, cold and warm, under each way the app can be compiled on a device: not at all, from the baseline profile (which
 * must be installed, else the run fails and says so) and fully. The gap between the first two is what the profile buys, and
 * the budget of ADR 0008 (500 ms to the first frame, cold) is read from the profile row.
 */
@RunWith(Parameterized::class)
class StartupBenchmark(
    @Suppress("unused") private val label: String,
    private val compilationMode: CompilationMode,
) {
    @get:Rule
    val rule = MacrobenchmarkRule()

    /** A new process each iteration. */
    @Test
    fun coldStart() = startup(StartupMode.COLD)

    /** The process is kept and the activity is made again. */
    @Test
    fun warmStart() = startup(StartupMode.WARM)

    private fun startup(mode: StartupMode) =
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = mode,
            iterations = ITERATIONS,
            setupBlock = { pressHome() },
        ) {
            startActivityAndWait()
        }

    companion object {
        private const val ITERATIONS = 10

        /** The label names the run in the report, and the mode is what it measures. */
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun compilationModes(): List<Array<Any>> =
            listOf(
                arrayOf("none", CompilationMode.None()),
                arrayOf("profile", CompilationMode.Partial(BaselineProfileMode.Require)),
                arrayOf("full", CompilationMode.Full()),
            )
    }
}
