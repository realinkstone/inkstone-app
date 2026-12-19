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
import org.junit.rules.TestName
import org.junit.runner.RunWith

/**
 * Opens the 200,000 character novel chapter in Paged mode on a cold process, with the history at 70 percent (ADR 0017).
 * `screen.reader.load` ends at the first `NovelViewport`, which for a novel is once the pagination has reached the place, and
 * `reader.novel.paginate` is the platform's measuring pass: one pass from the first paragraph, so a deep resume costs most of
 * it. The budgets are the load under 1.5 s, the pagination under 1.2 s, and no frame over the display's deadline while the
 * chapter opens, because the pass runs off the main thread. The first device run commits the baseline (design 15.1).
 */
@RunWith(AndroidJUnit4::class)
class ReaderNovelOpenBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val testName = TestName()

    private val fixture = ReaderFixture()

    /**
     * The first setup writes the history: it opens the chapter, switches it to Paged, scrubs to 70 percent, waits for the
     * write and kills the process. Every iteration then starts a new process on the series page, so the measured open is the
     * first time the process draws a reader.
     */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun openPagedAtSeventyPercent() {
        fixture.start()
        var historyWritten = false
        rule.measureRepeated(
            packageName = APP_PACKAGE,
            metrics =
                listOf(
                    FrameTimingMetric(),
                    TraceSectionMetric(READER_LOAD_SPAN),
                    TraceSectionMetric(PAGINATE_SPAN),
                ),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.UseIfAvailable),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = {
                if (!historyWritten) {
                    openSeriesOf(fixture, fixture.novel)
                    resumeNovelAt(fixture.novel, NOVEL_RESUME_FRACTION)
                    killProcess()
                    historyWritten = true
                }
                openSeriesOf(fixture, fixture.novel)
            },
        ) {
            openFixtureNovel(fixture.novel)
        }
        val method = testName.methodName
        Budgets.atMost(
            "novel open, median $READER_LOAD_SPAN",
            RunResults.median(RunResults.perIteration(method, READER_LOAD_METRIC)),
            LOAD_BUDGET_MS,
            "ms",
        )
        Budgets.atMost(
            "novel open, median $PAGINATE_SPAN",
            RunResults.median(RunResults.perIteration(method, PAGINATE_METRIC)),
            PAGINATE_BUDGET_MS,
            "ms",
        )
        val frames = RunResults.samples(method, FRAME_METRIC)
        Budgets.atMost("novel open, slowest frame $FRAME_METRIC", frames.max(), frameDeadlineMs(), "ms")
    }

    private companion object {
        const val ITERATIONS = 5

        // The strings of TraceNames.SCREEN_READER and TraceNames.READER_PAGINATE, and the names the library gives their metrics.
        const val READER_LOAD_SPAN = "screen.reader.load"
        const val READER_LOAD_METRIC = "screen.reader.loadMs"
        const val PAGINATE_SPAN = "reader.novel.paginate"
        const val PAGINATE_METRIC = "reader.novel.paginateMs"
        const val FRAME_METRIC = "frameDurationCpuMs"
        const val LOAD_BUDGET_MS = 1_500.0
        const val PAGINATE_BUDGET_MS = 1_200.0
    }
}
