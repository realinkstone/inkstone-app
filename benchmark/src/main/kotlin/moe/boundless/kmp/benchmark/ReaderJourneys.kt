package moe.boundless.kmp.benchmark

import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlin.math.abs
import kotlin.math.ceil

// The journeys of the reader benchmarks (design section 15, ADR 0016 and 0017). They build on the shell's journeys in
// Journeys.kt: those leave a source's feed on screen, these open a title from it, read it and close it again.

/** The logcat tag of everything the reader benchmarks say about their numbers. */
internal const val READER_LOG_TAG = "ReaderBenchmark"

/** The flings a strip scroll makes. A fling passes a few screens, so this crosses the first strip page (page 20) and a spread. */
internal const val STRIP_FLINGS = 40

/** The most flings reading a whole chapter down, or back up, may take before the scrubber finishes the trip. */
private const val MAX_READ_FLINGS = 150

/** The share of the chapter the novel journeys leave the history at. */
internal const val NOVEL_RESUME_FRACTION = 0.7

/** The progress write is armed by movement and waits four seconds, so five seconds is the first moment it is certain. */
private const val PROGRESS_WRITE_MS = 5_000L

/** The time the pagination of a freshly switched novel needs before its scrubber means a share of the chapter. */
private const val PAGINATION_SETTLE_MS = 3_000L

private const val POLL_MS = 250L
private const val MIN_AUTO_SCROLL_MOVE_PX = 20

/** A title the journeys open: the text of its card in the feed, and the text of the chapter row to take (null for the first row). */
internal data class FixtureTitle(
    val cardText: String?,
    val rowText: String?,
)

/**
 * What a reader run opens. By default the local fixture: the loopback server is started, `http://127.0.0.1:<port>/repo` is the
 * repository and the source is 'Fixture'. A run that passes its own `repoUrl` uses that source instead, and then the 900 by 16000
 * strip page and the 200,000 character chapter are not guaranteed to exist; `comicTitle` and `novelTitle` pick its titles by the
 * text of their cards, and without them the first card of the feed is taken.
 */
internal class ReaderFixture {
    private var server: FixtureServer? = null
    private var resolved: JourneyArguments? = null
    private var comicTitle: FixtureTitle? = null
    private var novelTitle: FixtureTitle? = null

    /** The repository and the source the setup of every journey installs. */
    val arguments: JourneyArguments get() = checkNotNull(resolved) { "ReaderFixture.start() comes first" }

    /** The comic the journeys open. */
    val comic: FixtureTitle get() = checkNotNull(comicTitle) { "ReaderFixture.start() comes first" }

    /** The novel the journeys open. */
    val novel: FixtureTitle get() = checkNotNull(novelTitle) { "ReaderFixture.start() comes first" }

    /** Whether the generated fixture is in use, and so whether its shapes and lengths hold. */
    val usesFixture: Boolean get() = server != null

    /** Decides what the run opens and, for the fixture, draws it and starts the server. Safe to call again. */
    fun start() {
        if (resolved != null) return
        val bundle = InstrumentationRegistry.getArguments()
        if (bundle.getString(JourneyArguments.REPO_URL_KEY)?.isNotBlank() == true) {
            resolved = JourneyArguments.read()
            comicTitle = FixtureTitle(bundle.getString(COMIC_TITLE_KEY)?.trim()?.takeIf { it.isNotEmpty() }, null)
            novelTitle = FixtureTitle(bundle.getString(NOVEL_TITLE_KEY)?.trim()?.takeIf { it.isNotEmpty() }, null)
            return
        }
        val started = FixtureServer.shared()
        server = started
        resolved = JourneyArguments(started.repoUrl, SourceChoice.Named(FixtureData.SOURCE_NAME))
        comicTitle = FixtureTitle(FixtureData.COMIC_TITLE, null)
        novelTitle = FixtureTitle(FixtureData.NOVEL_TITLE, FixtureData.NOVEL_CHAPTER_ONE)
    }

    /** How many requests the fixture server has answered, 0 when it is not in use. */
    val requestCount: Int get() = server?.requestCount ?: 0

    /** A sentence for a failed journey: what the server has seen, and the one fix for a source installed on another port. */
    fun status(): String {
        val running = server ?: return "A repository other than the fixture is in use."
        return "The fixture server listens on 127.0.0.1:${running.port} and has answered ${running.requestCount} requests. " +
            "If that is 0 and the Fixture source was installed by an earlier run on another port, clear the app's data once " +
            "(pm clear $APP_PACKAGE)."
    }

    companion object {
        /** The instrumentation arguments that pick the titles of a repository other than the fixture. */
        const val COMIC_TITLE_KEY = "comicTitle"
        const val NOVEL_TITLE_KEY = "novelTitle"
    }
}

/**
 * Starts the app, opens the source's feed and then [title]'s series page, with its chapter rows on screen. A failure says what
 * the fixture server has seen, because a source installed on another port looks like an empty feed.
 */
internal fun MacrobenchmarkScope.openSeriesOf(
    fixture: ReaderFixture,
    title: FixtureTitle,
) {
    try {
        launchApp()
        openSourceFeed(fixture.arguments)
        openTitleFromFeed(title)
    } catch (error: AssertionError) {
        throw AssertionError("${error.message}. ${fixture.status()}", error)
    }
}

/** From the feed: opens [title]'s series page and waits for a chapter row. */
internal fun MacrobenchmarkScope.openTitleFromFeed(title: FixtureTitle) {
    val card =
        if (title.cardText == null) {
            device.requireTagged(Tags.TITLE_CARD_PREFIX, Waits.NETWORK_MS)
        } else {
            device.findLabelled(title.cardText, Waits.NETWORK_MS)
                ?: throw AssertionError("The feed shows no title with the text ${title.cardText}")
        }
    card.click()
    device.requireTagged(Tags.CHAPTER_ROW_PREFIX, Waits.NETWORK_MS)
}

/** From a series page: back to the source's feed. */
internal fun MacrobenchmarkScope.backToFeed() {
    device.pressBack()
    device.requireTag(Tags.BROWSE_GRID)
}

/** From the series page: takes the chapter row of [title] and waits for the reader's first decoded page. */
internal fun MacrobenchmarkScope.openFixtureComic(title: FixtureTitle) {
    device.requireChapterRow(title.rowText).click()
    device.requireTag(ReaderTags.FIRST_PAGE, Waits.NETWORK_MS)
}

/** From the series page: takes the chapter row of [title] and waits for the novel's first viewport. */
internal fun MacrobenchmarkScope.openFixtureNovel(title: FixtureTitle) {
    device.requireChapterRow(title.rowText).click()
    device.requireTag(ReaderTags.NOVEL_VIEWPORT, Waits.NETWORK_MS)
}

/**
 * From the series page: opens the novel's first chapter, switches it to Paged if it is not (the setting stays), scrubs to
 * [fraction], waits for the progress write and closes the reader. The history then holds that share, so the next open resumes
 * there.
 */
internal fun MacrobenchmarkScope.resumeNovelAt(
    title: FixtureTitle,
    fraction: Double,
) {
    openFixtureNovel(title)
    ensureNovelPaged()
    SystemClock.sleep(PAGINATION_SETTLE_MS)
    scrubTo(fraction)
    SystemClock.sleep(PROGRESS_WRITE_MS)
    closeReader()
}

// The capsule offers the page direction only while a novel is Paged, so its presence is the mode. The tags of the two bodies are
// not exposed.
private fun MacrobenchmarkScope.ensureNovelPaged() {
    revealChrome()
    if (device.hasObject(By.res(ReaderTags.DIRECTION_ACTION))) return
    device.requireTag(ReaderTags.LAYOUT_ACTION).click()
    if (!device.wait(Until.hasObject(By.res(ReaderTags.DIRECTION_ACTION)), Waits.SCREEN_MS)) {
        throw AssertionError("The novel did not switch to Paged: no ${ReaderTags.DIRECTION_ACTION} after ${ReaderTags.LAYOUT_ACTION}")
    }
}

/** Leaves the reader for the series page: the close button if the controls show, the back gesture if they do not. */
internal fun MacrobenchmarkScope.closeReader() {
    val close = device.findTag(ReaderTags.CLOSE, Waits.PROBE_MS)
    try {
        if (close != null) close.click() else device.pressBack()
    } catch (_: StaleObjectException) {
        // The controls hid between the look and the tap.
        device.pressBack()
    }
    if (!device.wait(Until.gone(By.res(ReaderTags.SCREEN)), Waits.SCREEN_MS)) {
        throw AssertionError("The reader did not close: ${ReaderTags.SCREEN} is still on screen")
    }
    device.waitForIdle()
    device.requireTagged(Tags.CHAPTER_ROW_PREFIX, Waits.SCREEN_MS)
}

/** Flings the strip down [flings] times. */
internal fun MacrobenchmarkScope.scrollStrip(flings: Int = STRIP_FLINGS) {
    repeat(flings) { flingStrip(Direction.DOWN) }
}

/** Puts the strip's scrubber at the end of the chapter and waits for the end of chapter block. */
internal fun MacrobenchmarkScope.jumpToEnd() {
    scrubTo(END_FRACTION)
    device.wait(Until.hasObject(By.res(ReaderTags.END_BLOCK)), Waits.SCREEN_MS)
}

private const val END_FRACTION = 0.999

/**
 * Reads the open chapter the way a reader does, by flinging: down until the end of chapter block shows, then back up until the
 * first page is back. A trip that has not arrived after [MAX_READ_FLINGS] flings is finished with the scrubber, so a run cannot
 * go on for ever.
 */
internal fun MacrobenchmarkScope.readThroughStrip() {
    var flings = 0
    while (flings < MAX_READ_FLINGS && !device.hasObject(By.res(ReaderTags.END_BLOCK))) {
        flingStrip(Direction.DOWN)
        flings++
    }
    if (!device.hasObject(By.res(ReaderTags.END_BLOCK))) jumpToEnd()
    flings = 0
    while (flings < MAX_READ_FLINGS && !device.hasObject(By.res(ReaderTags.FIRST_PAGE))) {
        flingStrip(Direction.UP)
        flings++
    }
    if (!device.hasObject(By.res(ReaderTags.FIRST_PAGE))) {
        scrubTo(0.0)
        device.wait(Until.hasObject(By.res(ReaderTags.FIRST_PAGE)), Waits.SCREEN_MS)
    }
}

/**
 * Starts the strip's auto scroll from the dock's play disc, hides the controls (auto scroll can pause with them on screen) and
 * checks that the pages are moving, because a power number for a reader that stands still means nothing.
 */
internal fun MacrobenchmarkScope.startAutoScroll() {
    revealChrome()
    device.requireTag(ReaderTags.DOCK_PLAY).click()
    hideChrome()
    val before = device.pageTops()
    SystemClock.sleep(AUTO_SCROLL_CHECK_MS)
    val after = device.pageTops()
    if (before.isNotEmpty() && !moved(before, after)) {
        throw AssertionError("Auto scroll did not move the strip in ${AUTO_SCROLL_CHECK_MS / 1000} s: pages at $before then $after")
    }
}

private const val AUTO_SCROLL_CHECK_MS = 10_000L

// The tops of the pages on screen by their tags, and whether any of them moved or the set changed.
private fun UiDevice.pageTops(): Map<String, Int> {
    val nodes = allTagged(ReaderTags.PAGE_PREFIX) + listOfNotNull(findObject(By.res(ReaderTags.FIRST_PAGE)))
    return try {
        nodes.associate { it.resourceName to it.visibleBounds.top }
    } catch (_: StaleObjectException) {
        emptyMap()
    }
}

private fun moved(
    before: Map<String, Int>,
    after: Map<String, Int>,
): Boolean = before.keys != after.keys || before.any { (tag, top) -> abs((after[tag] ?: top) - top) >= MIN_AUTO_SCROLL_MOVE_PX }

// The node is found again each time: a recycled row can leave an old reference stale.
private fun MacrobenchmarkScope.flingStrip(direction: Direction) {
    val strip = device.requireTag(ReaderTags.STRIP)
    // A gesture that starts at the edge is the system's back or home gesture.
    strip.setGestureMargin(device.displayWidth / 5)
    strip.fling(direction)
    device.waitForIdle()
}

/** Touches the dock's scrubber at [fraction] of its width, which moves the thumb there at once. Left to right. */
internal fun MacrobenchmarkScope.scrubTo(fraction: Double) {
    val bounds = revealChrome().visibleBounds
    val x = bounds.left + (bounds.width() * fraction.coerceIn(0.0, 1.0)).toInt()
    device.click(x.coerceIn(bounds.left, bounds.right - 1), bounds.centerY())
    device.waitForIdle()
}

// A tap in the middle zone toggles the controls.
private fun MacrobenchmarkScope.revealChrome(): UiObject2 {
    device.findTag(ReaderTags.SCRUBBER, Waits.PROBE_MS)?.let { return it }
    device.click(device.displayWidth / 2, device.displayHeight / 2)
    return device.requireTag(ReaderTags.SCRUBBER)
}

private fun MacrobenchmarkScope.hideChrome() {
    if (device.findTag(ReaderTags.SCRUBBER, Waits.PROBE_MS) == null) return
    device.click(device.displayWidth / 2, device.displayHeight / 2)
    if (!device.wait(Until.gone(By.res(ReaderTags.SCRUBBER)), Waits.SCREEN_MS)) {
        throw AssertionError("The reader controls stayed on screen after a tap in the middle")
    }
}

private fun UiDevice.requireChapterRow(rowText: String?): UiObject2 =
    findChapterRow(rowText, Waits.SCREEN_MS)
        ?: throw AssertionError("The series page shows no chapter row${rowText?.let { " with the text $it" }.orEmpty()}")

private fun UiDevice.findChapterRow(
    rowText: String?,
    timeoutMs: Long,
): UiObject2? {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    do {
        val rows = allTagged(Tags.CHAPTER_ROW_PREFIX)
        val row = if (rowText == null) rows.firstOrNull() else rows.firstOrNull { it.mentions(rowText) }
        if (row != null) return row
        SystemClock.sleep(POLL_MS)
    } while (SystemClock.uptimeMillis() < deadline)
    return null
}

// A row is one merged node whose text may sit on the node or on a child, depending on how the framework merged it.
private fun UiObject2.mentions(text: String): Boolean =
    try {
        text in this.text.orEmpty() || text in contentDescription.orEmpty() || hasObject(By.textContains(text))
    } catch (_: StaleObjectException) {
        false
    }

// A card or a row is a merged node, so its words may be its text or its description.
private fun UiDevice.findLabelled(
    text: String,
    timeoutMs: Long,
): UiObject2? {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    do {
        (findObject(By.textContains(text)) ?: findObject(By.descContains(text)))?.let { return it }
        SystemClock.sleep(POLL_MS)
    } while (SystemClock.uptimeMillis() < deadline)
    return null
}

/** Total PSS of the app in kB, read from `dumpsys meminfo` the way docs/performance/benchmarks.md reads it. */
internal fun MacrobenchmarkScope.totalPssKb(): Long {
    val dump = device.executeShellCommand("dumpsys meminfo $APP_PACKAGE")
    return parseTotalPssKb(dump) ?: throw AssertionError("No total PSS in the meminfo of $APP_PACKAGE: ${dump.take(MEMINFO_SNIPPET)}")
}

private const val MEMINFO_SNIPPET = 300

private val summaryLine = Regex("""TOTAL PSS:\s*([\d,.]+)""")
private val tableRow = Regex("""^\s*TOTAL\s+([\d,.]+)""", RegexOption.MULTILINE)

/** The total PSS in kB of a `dumpsys meminfo` text: the summary line, else the first number of the TOTAL row of the table. */
internal fun parseTotalPssKb(dump: String): Long? {
    val digits = (summaryLine.find(dump) ?: tableRow.find(dump))?.groupValues?.get(1) ?: return null
    return digits.filter { it.isDigit() }.toLongOrNull()
}

/** Tells the app the system is short of memory, the way docs/performance/benchmarks.md does before its second reading. */
internal fun MacrobenchmarkScope.sendTrimMemory(level: String = "RUNNING_CRITICAL") {
    device.executeShellCommand("am send-trim-memory $APP_PACKAGE $level")
}

/** The refresh rate budgets are measured against: the `refreshRate` argument, else the default display's current rate. */
internal fun displayRefreshRateHz(): Float {
    val given = InstrumentationRegistry.getArguments().getString(REFRESH_RATE_KEY)?.toFloatOrNull()
    if (given != null && given > 0f) return given
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    return context
        .getSystemService(DisplayManager::class.java)
        .getDisplay(Display.DEFAULT_DISPLAY)
        .refreshRate
}

/** The instrumentation argument that sets the refresh rate in Hz, for a display that reports its idle rate while the test runs. */
internal const val REFRESH_RATE_KEY = "refreshRate"

/** One frame of the display, in milliseconds: the deadline every frame has to meet (16.7 at 60 Hz, 8.3 at 120 Hz). */
internal fun frameDeadlineMs(): Double = 1000.0 / displayRefreshRateHz()

/** The `p` th percentile (0 to 100) of [samples] by nearest rank. */
internal fun percentile(
    samples: List<Double>,
    p: Double,
): Double {
    require(samples.isNotEmpty()) { "No samples" }
    val sorted = samples.sorted()
    val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
    return sorted[rank - 1]
}

/** Says a number and checks it against its budget. */
internal object Budgets {
    /** The instrumentation argument that turns a missed budget from a failure into a line in the log, for a first baseline run. */
    const val ENFORCE_KEY = "enforceBudgets"

    private val enforced: Boolean
        get() = InstrumentationRegistry.getArguments().getString(ENFORCE_KEY) != "false"

    /** Fails when [actual] is over [limit], unless the run asked only to report. */
    fun atMost(
        label: String,
        actual: Double,
        limit: Double,
        unit: String,
    ) {
        val line = "$label: %.1f $unit, budget %.1f $unit".format(actual, limit)
        Log.i(READER_LOG_TAG, line)
        println(line)
        if (actual > limit && enforced) throw AssertionError("$line. Over the budget.")
    }
}

/**
 * What a finished `measureRepeated` recorded, read back from the library's list of reports for this run. The rule returns
 * nothing, and its metrics cannot be extended, so a budget check has to read the numbers where the library keeps them before it
 * writes its JSON. That list is the library's own, reached by reflection: if a version moves it, the check fails and says so, and
 * the same numbers are in the `*-benchmarkData.json` of the run.
 */
internal object RunResults {
    /** Every frame of every iteration for a per frame metric such as `frameDurationCpuMs`. */
    fun samples(
        testMethod: String,
        metric: String,
    ): List<Double> {
        val sampled = entry(testMethod, "getSampledMetrics", metric)
        val runs = call(sampled, "getRuns") as List<*>
        return runs.flatMap { run -> (run as List<*>).map { (it as Number).toDouble() } }
    }

    /** One value per iteration for a per iteration metric such as `screen.reader.loadMs`. */
    fun perIteration(
        testMethod: String,
        metric: String,
    ): List<Double> {
        val single = entry(testMethod, "getMetrics", metric)
        return (call(single, "getRuns") as List<*>).map { (it as Number).toDouble() }
    }

    /** The median of [values]. */
    fun median(values: List<Double>): Double = percentile(values, 50.0)

    private fun entry(
        testMethod: String,
        group: String,
        metric: String,
    ): Any {
        val report = reportOf(testMethod)
        val metrics = call(report, group) as Map<*, *>
        return metrics[metric]
            ?: throw AssertionError("The report of $testMethod has no $metric in $group, only ${metrics.keys}")
    }

    private fun reportOf(testMethod: String): Any {
        val reports =
            try {
                val writer = Class.forName("androidx.benchmark.ResultWriter")
                writer.getMethod("getReports\$benchmark_common").invoke(writer.getField("INSTANCE").get(null)) as List<*>
            } catch (error: ReflectiveOperationException) {
                throw AssertionError(
                    "The benchmark library's reports could not be read (${error.javaClass.simpleName}); read the run's JSON instead",
                    error,
                )
            }
        return reports.lastOrNull { call(it, "getName").toString().contains(testMethod) }
            ?: throw AssertionError("No report for $testMethod among ${reports.map { call(it, "getName") }}")
    }

    private fun call(
        target: Any?,
        getter: String,
    ): Any? = target!!.javaClass.getMethod(getter).invoke(target)
}
