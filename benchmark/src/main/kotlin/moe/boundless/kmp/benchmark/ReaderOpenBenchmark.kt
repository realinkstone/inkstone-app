package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/**
 * Time to the first page of a comic (ADR 0016): from the tap on a chapter row to the first decoded page picture, as the app's
 * own `screen.reader.load` span (TraceNames.SCREEN_READER). That span ends at the first `PageDecoded`, not when the body is
 * published, so the decode and the layout are inside the number. The budgets are under 1.5 s on a cold process and under 800 ms
 * on a chapter that was just read. The pages come from the local fixture source, never a remote one.
 */
@RunWith(AndroidJUnit4::class)
class ReaderOpenBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val testName = TestName()

    private val fixture = ReaderFixture()

    /** A new process each time, the series page open before the measuring starts, then the first chapter opened. */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun openColdChapter() {
        fixture.start()
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(FrameTimingMetric(), TraceSectionMetric(READER_LOAD_SPAN)),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = { openSeriesOf(fixture, fixture.comic) },
        ) {
            openFixtureComic(fixture.comic)
        }
        checkLoad("cold chapter", COLD_BUDGET_MS)
    }

    /** The setup reads the chapter once and closes it, so the measured open finds its pages in the reader's disk cache. */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun openCachedChapter() {
        fixture.start()
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(FrameTimingMetric(), TraceSectionMetric(READER_LOAD_SPAN)),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                openSeriesOf(fixture, fixture.comic)
                openFixtureComic(fixture.comic)
                closeReader()
            },
        ) {
            openFixtureComic(fixture.comic)
        }
        checkLoad("cached chapter", CACHED_BUDGET_MS)
    }

    /**
     * One pass over the fixture with no budget: the comic, then the novel. It proves the loopback server, the cleartext
     * allowance of the `benchmark` build and the engine's host policy for 127.0.0.1 before the measured entries are trusted.
     */
    @Test
    fun fixtureOpensBothTitles() {
        fixture.start()
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            iterations = 1,
            startupMode = StartupMode.COLD,
            setupBlock = { openSeriesOf(fixture, fixture.comic) },
        ) {
            openFixtureComic(fixture.comic)
            closeReader()
            backToFeed()
            openTitleFromFeed(fixture.novel)
            openFixtureNovel(fixture.novel)
            closeReader()
        }
        if (fixture.usesFixture) {
            assertTrue("The app asked the fixture server for nothing. ${fixture.status()}", fixture.requestCount > 0)
        }
    }

    private fun checkLoad(
        label: String,
        budgetMs: Double,
    ) {
        val loads = RunResults.perIteration(testName.methodName, READER_LOAD_METRIC)
        Budgets.atMost("$label, median $READER_LOAD_SPAN", RunResults.median(loads), budgetMs, "ms")
    }

    private companion object {
        const val ITERATIONS = 5

        // The strings of TraceNames.SCREEN_READER and the metric name the library gives a section: the name and Ms.
        const val READER_LOAD_SPAN = "screen.reader.load"
        const val READER_LOAD_METRIC = "screen.reader.loadMs"
        const val COLD_BUDGET_MS = 1_500.0
        const val CACHED_BUDGET_MS = 800.0
    }
}
