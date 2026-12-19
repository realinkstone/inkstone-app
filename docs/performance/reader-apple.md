# Reader performance on Apple

The performance entries of the reader on iPhone and iPad (ADR 0008, ADR 0016, ADR 0017, reader design sections 6.1 and 15.1):
time to the first page, strip scrolling, memory after a 200 page chapter, the cost of auto scroll and the first page of a novel.
They are XCTest `measure` tests in `apple/Tests/ReaderPerfTests`, hosted in the signed iOS app like every other Swift test, so they
run with the same `xcodebuild test` line and need no new target. The Mac has no test bundle and is measured by hand (below).

**Status.** The task `apple-reader-perf` ran the whole set on the iPhone 18 Pro simulator, and it passes. **Nothing has run on a
device.** A simulator is a Mac process: its times, its frame pacing and its memory are not the evidence for the budgets, so the
list at the end is what the orchestrator must still run.

## The fixture

The numbers must not depend on a remote source, so the entries generate their pages and their text in memory.

| Piece | Where | What it is |
| --- | --- | --- |
| Pages | `PerfPages.swift` | A chapter of 200 pages in three shapes, by the rule of the Android fixture: page index modulo 40 equal to 19 is a 900 by 16000 strip page (it decodes to 55 MB, so the reader tiles it), index modulo 33 equal to 7 a 2400 by 1200 spread, every other page 900 by 1300; where both rules apply (139) the strip wins. That is 5 strip pages, 5 spreads and 190 ordinary pages |
| Pictures | `PerfPageImages` | One JPEG per shape, drawn once per process from a fixed generator (panels and specks), so every run decodes the same bytes |
| Host | `GeneratedPageProtocol` | A `URLProtocol` that answers every address on `pages.perf.test`: a ranged request with the first 64 KB and status 206 (the size probe of `RangeHeaderReader`), a plain one with the whole body. No socket is opened |
| Loader | `PerfComicSession` | The production `PageLoader` over the reader's own `ReaderPipelineStack`, made as `ComicPageSourceFactory.make` makes it, with two changes: the generated host instead of the network, and a counting picture loader. The stack comes from `ReaderPipelines.acquire`, so it is sized by `ReaderBudgets.imageCache` for the window and released with the lease, as the screen does. The decode is ImageIO, the cache is the pipeline's `NSCache` in bytes |
| Renderer | `PerfComicRig`, `PerfNovelRig` | The production view controllers in a window over the app (the real display link and clock, not the manual ones of the functional tests) |
| Novel text | `PerfNovelText` | A chapter of exactly 200,000 characters, about 700 paragraphs of 200 to 370 characters, from a fixed word list and a fixed generator |

`PerfExportTests` writes the same pages (`comic/000.jpg` to `comic/199.jpg`) and the chapter (`novel.txt`) to a folder when
`READER_PERF_EXPORT_DIR` names one, for the Mac session. It is skipped otherwise.

### What the entries do not contain

The holder is Kotlin and needs a source, so it is not in the loop. The rigs play its one part that matters here: they begin the
span `screen.reader.load` when the renderer is made and end it at the first `PageDecoded` of a comic (the first `NovelViewport`
of a novel), the rule that `ReaderFirstPictureTest` pins in the shared code. So the number contains the size probe, the fetch,
the decode and the layout, as the budget says, and it does not contain the opener and the page list, which are the shared
part (a title of 500 chapters opened into 200 pages under 100 ms in `ReaderBudgetTest`) and a real network on a device.

The spans are written by `PerfTracer` under their own names, `screen.reader.load` and `reader.novel.paginate`, in the category
`ReaderPerf` of the subsystem `moe.boundless.kmp.perf`. The app's own `SignpostTracer` writes every span under the interval name
`span` with the span's name as detail, which a metric cannot select. The budgets are checked on the length `PerfTracer` keeps for
each span, which is the same begin and end the signpost has; Xcode reports the system's reading of the same interval beside it.

## Where things are

All of it is under `apple/Tests/ReaderPerfTests`, which the `Tests` path of `BoundlessTests` picks up with no edit of
`project.yml`.

| File | Holds |
| --- | --- |
| `PerfBudgets.swift` | The budgets as constants, the simulator factor, the environment variables of a run |
| `PerfSignposts.swift` | The signpost names, `PerfTracer`, the animation intervals, `HitchMath`, `FrameMonitor`, `FrameProbe` |
| `PerfMetrics.swift`, `PerfFootprint.swift` | The median, the budget checks that log a line and fail only when the run enforces, the process footprint |
| `PerfPages.swift` | The page shapes, the generated JPEGs, the in-memory host, the request source, the book |
| `PerfComicRig.swift` | The display and window helpers, the counting picture loader, the session (stack and page source), the rig and the strip walker |
| `PerfNovel.swift` | The generated chapter and the novel rig |
| `ReaderOpenPerfTests`, `ReaderScrollPerfTests`, `ReaderMemoryPerfTests`, `ReaderPowerPerfTests`, `NovelOpenPerfTests` | The entries |
| `PerfHelperTests`, `PerfExportTests` | The quick tests of the helpers, and the export of the pages for the Mac |

## The entries

| Test | What it does | Metrics | Budget (device) | On the simulator |
| --- | --- | --- | --- | --- |
| `ReaderOpenPerfTests/testOpenColdChapter` | Five iterations. Each makes a new caches folder, a new stack and an empty memory of page sizes, then measures renderer made to first decoded page. Also asserts that the size of the pages was probed | `XCTClockMetric`, `XCTOSSignpostMetric` on `screen.reader.load` | Under 1.5 s | Limit 4.5 s |
| `ReaderOpenPerfTests/testOpenCachedChapter` | The chapter is opened once and closed. Five iterations then open it again on the same caches folder and the same memory of sizes, with no decoded picture in memory. Asserts that no size probe is sent | the same | Under 800 ms | Limit 2.4 s |
| `ReaderScrollPerfTests/testStripScrollKeepsItsFrames` | Three iterations. Auto scroll at 900 points a second for 20 seconds over the strip, which crosses the first 900 by 16000 page and the first spreads. The animation interval `strip.scroll` is written around it. Asserts the strip moved at least half the distance | `XCTClockMetric`, `XCTOSSignpostMetric` on `strip.scroll` | Hitch time ratio at most 5 ms per second | Limit 15 ms per second |
| `ReaderScrollPerfTests/testStripFlingsKeepTheirFrames` | Three iterations. Eight UIKit animated scrolls of 2400 points (`setContentOffset(animated: true)`), 0.8 s apart. Asserts the strip moved at least half the distance | `XCTClockMetric`, `XCTOSSignpostMetric.scrollingAndDecelerationMetric` | Hitch time ratio at most 5 ms per second | Limit 15 ms per second |
| `ReaderMemoryPerfTests/testMemoryAfterReadingToTheEndAndBack` | Three iterations. Opens the chapter, reads the level, walks to the end and back (90 percent of a screen a step, waiting for the pages on screen), reads the level | `XCTMemoryMetric`, the footprint read twice | Growth at most `ReaderBudgets.imageCache` plus 40 MB | The same |
| `ReaderMemoryPerfTests/testClosingTheReaderGivesTheMemoryBack` | Three iterations. Reads the level, opens the reader, reads to the end and back, closes it (renderer, page source, lease), reads the level | `XCTMemoryMetric`, the footprint read twice | At most 50 MB over the level before it opened | The same |
| `ReaderMemoryPerfTests/testTheDecodedCacheHoldsItsByteBudget` | One pass down and one back, counting the pictures the cache could not answer | decode count, `PageLoader.cachedLoad` for what is held | Held bytes at most the budget plus one page; a decode again for each page that left | The same |
| `ReaderPowerPerfTests/testAutoScrollForAMinute` | One iteration. The reader's own auto scroll at its default 60 points a second for a minute. Asserts the strip moved | `XCTCPUMetric`, `XCTClockMetric` | None, the baseline | The same |
| `NovelOpenPerfTests/testOpenPagedAtSeventyPercent` | Five iterations. The 200,000 character chapter opened Paged with the history at 70 percent, a probe animating on the main thread meanwhile. Asserts the first viewport is at 70 percent (within 12 points) | `XCTClockMetric`, `XCTOSSignpostMetric` on `screen.reader.load`, `reader.novel.paginate` and `novel.open` | Load under 1.5 s, pagination under 1.2 s, hitch time ratio at most 5 ms per second | Limits 4.5 s, 3.6 s, 15 ms per second |
| `PerfHelperTests` | Quick tests of the fixture, the budget constants, the hitch arithmetic and the tracer. They run with every test run | | | |

XCTest runs a `measure` block once more than the iteration count (the first run is a warm up whose numbers it drops from its own
report). The readings the entries keep themselves include that run, so a log has one line more than the count.

### What each number measures

- **`screen.reader.load`** is the span from the renderer being made to the first decoded page picture. It ends at the picture, not
  when the body is published, so decode and layout are inside the number. For the novel it ends at the first `NovelViewport`,
  which comes once the pagination has reached the place the history points at.
- **`reader.novel.paginate`** is the measuring pass, one pass from the first paragraph (a page break depends on the page before
  it), so a resume at 70 percent costs most of it. It runs off the main thread. The entry runs a probe that moves on the main
  thread with every display frame, inside the animation interval `novel.open`, so a main thread that the pass held up shows as late
  frames of the probe.
- **The hitch time ratio** is the milliseconds of late frames in each second of an animation. Apple's good band is at most 5. The
  band allows a few late frames; it does not say that no frame passed 8.3 ms at 120 Hz. That deadline is read from an Animation
  Hitches trace on the device (below). The entries read the ratio from the display link on the main thread (`FrameMonitor`: a gap
  longer than 1.25 frames counts for what it exceeds one frame by), because a test cannot read what a system metric computed.
  The system's own `Hitch Time Ratio` is in Xcode's report of a device run.
- **The footprint** is `phys_footprint` of the process, the figure of Xcode's memory gauge. The two memory budgets are
  differences between two readings, which `XCTMemoryMetric` alone cannot assert, so the tests read the level themselves and
  `XCTMemoryMetric` is recorded beside them for the baseline (`Memory Physical`, the change over the block, and `Memory Peak
  Physical`, the highest level).
- **The decode count** counts the loads the reader's cache could not answer. It is the direct check of the byte budget, because
  the footprint cannot see the cache (see the findings).

### The two memory numbers (ADR 0008 and ADR 0016)

1. **With the reader open**, after the chapter was read to the end and back: within the byte budget of `ReaderBudgets.imageCache`
   plus 40 MB of the level at open. The budget is read from the stack of the window the rig opened (about 145 MB on the
   iPhone 18 Pro simulator, 12 screens of the window).
2. **After the reader closes**: within 50 MB of the level before it opened. The reader's own `ImagePipeline` is dropped when the
   last lease is released (`ReaderPipelines`), so the decoded pictures go with it. The memory half of the image `URLCache` is
   bounded at 20 MB and is not released (`ImageMemory.trim`), which is most of what stays.

## The budgets as constants

`PerfBudgets.swift` holds the numbers of the ADRs, and `PerfHelperTests` pins them.

| Constant | Value | Source |
| --- | --- | --- |
| `cachedFirstPage` | 0.8 s | ADR 0016 |
| `coldFirstPage` | 1.5 s | ADR 0016 |
| `novelLoad` | 1.5 s | ADR 0017 |
| `novelPaginate` | 1.2 s | ADR 0017 |
| `hitchMsPerSecond` | 5 ms per second | Apple's good band, design 6.1 |
| `openHeadroomBytes` | 40 MB | ADR 0016 |
| `closedHeadroomBytes` | 50 MB | ADR 0008 |
| `simulatorFactor` | 3 | Only the limits that are times are scaled, and only when `targetEnvironment(simulator)`. A device holds the number as written. Memory is not scaled |

Environment variables reach the tests as `TEST_RUNNER_` variables of `xcodebuild` (the prefix is stripped):

| Variable | Default | Meaning |
| --- | --- | --- |
| `READER_PERF_ENFORCE` | on | `0` logs a missed budget and does not fail it, for a baseline run |
| `READER_PERF_ITERATIONS` | 5 | Iterations of the open and novel entries |
| `READER_PERF_STRIP_SECONDS` | 20 | Length of the strip scroll |
| `READER_PERF_AUTOSCROLL_SECONDS` | 60 | Length of the auto scroll entry |
| `READER_PERF_EXPORT_DIR` | unset | The folder `PerfExportTests` writes to |

Every budget check logs one line, `PERF <label> value <n> <unit> limit <n>`, to the test output, whether it passes or not.

## Running

From `apple/`, after `xcodegen generate`, with the heavy lock of the context pack for the build. The suite of 2,800 tests took
eight minutes with the entries in it (that run was before the flings entry was added, which takes half a minute). The long
entries (the strip scroll, the flings and the auto scroll) take a minute or two each, because of the warm up run and the time the
system takes to collect a signpost interval; they raise their own time allowance to the five minutes that the command line
allows.

```bash
# The whole suite, as build line 4
xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData \
  -parallel-testing-enabled NO -test-timeouts-enabled YES \
  -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test

# Only the performance entries, with the numbers printed (add test-without-building after a build-for-testing)
xcodebuild ... \
  -only-testing:BoundlessTests/ReaderOpenPerfTests -only-testing:BoundlessTests/ReaderScrollPerfTests \
  -only-testing:BoundlessTests/ReaderMemoryPerfTests -only-testing:BoundlessTests/ReaderPowerPerfTests \
  -only-testing:BoundlessTests/NovelOpenPerfTests test 2>&1 | grep 'PERF\|measured'

# A baseline run that fails nothing
TEST_RUNNER_READER_PERF_ENFORCE=0 xcodebuild ... test
```

### On a device

The tests are hosted in the app, so a device runs them as it runs the simulator, signed with the team of the project and with
the device unlocked, charged, Low Power Mode off and the display on:

```bash
xcrun devicectl list devices
xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS \
  -destination 'platform=iOS,id=<UDID>' -derivedDataPath build/DerivedData \
  -parallel-testing-enabled NO -test-timeouts-enabled YES \
  -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 \
  -resultBundlePath /tmp/reader-perf-<device>.xcresult -allowProvisioningUpdates \
  -only-testing:BoundlessTests/ReaderOpenPerfTests ... test
```

The reference devices are the owner's iPhone and the oldest iPhone iOS 17 supports. Run the memory entries on both, the strip and
the novel entries on both, and write down the model, the OS and the refresh rate. Leave the device cool between runs: a hot device
throttles and the strip numbers move.

### Reading the results

```bash
# The metrics of every entry: the measurements of each iteration, by metric, as JSON
xcrun xcresulttool get test-results metrics --path /tmp/reader-perf-<device>.xcresult
# One entry
xcrun xcresulttool get test-results metrics --path ... --test-id 'ReaderScrollPerfTests/testStripScrollKeepsItsFrames()'
```

On a device the animation intervals `strip.scroll` and `novel.open` should report frame rate, number of hitches and `Hitch Time
Ratio` next to their duration (the simulator reports the duration only). The test report in Xcode shows the same and lets a run be
set as the baseline; the first device run commits the baseline numbers to the table at the end (design 15.1).

## Hitches against the 8.3 ms deadline (Instruments on the device)

The ratio of 5 ms per second is the band the tests hold. The design's own deadline is that the 99th percentile frame is no later
than one display frame, which is 8.3 ms at 120 Hz, so a 120 Hz iPhone is read from a trace:

```bash
xcrun xctrace list devices
# With the app open on the chapter, attach to it and scroll by hand while it records
xcrun xctrace record --template 'Animation Hitches' --device <UDID> --attach 'Boundless KMP' --time-limit 90s \
  --output /tmp/strip-hitches.trace
```

or Product, Profile in Xcode with the Animation Hitches template and the device chosen. On the device, open a chapter of 200
pages with a 900 by 16000 page in it (see "The Mac" for how to get the generated one) before the recording starts, and scroll the
strip by hand for a minute with long flings across the tall page and the spreads. In the trace:

1. Select the track of the app. The Hitches lane lists every frame that was late, with its duration. Count the frames longer than
   the frame interval of the display (16.7 ms at 60 Hz, 8.3 ms at 120 Hz), and read the `Hitch Time Ratio` of the session.
2. Select a hitch and read its type in the detail pane: a commit hitch is the app's main thread (layout or decode on the main
   thread), a render hitch is the GPU or the render server (a texture too large, tiles drawn late). The reader's budget is that
   there is none of the first kind, and that the second is rare.
3. Check the frame interval of the display itself: the lane shows 8.3 ms intervals only if the screen runs at 120 Hz. **A
   ProMotion iPhone runs Core Animation and display links at 60 Hz unless the app opts in with
   `CADisableMinimumFrameDurationOnPhone`**, which `project.yml` and the plist do not set (they are outside this task). UIKit
   scroll views are not limited by it, so a fling of the strip can run at 120 Hz while the auto scroll, which is a display link, runs
   at 60. Record which rate each session had, and raise the key as a change of the project if the owner wants auto scroll at 120.
4. Save the trace next to the numbers.

## Battery (Instruments on the device)

The entry `testAutoScrollForAMinute` records the CPU of a minute of auto scroll as the proxy. The energy of a long session is read
on the device, with the same chapter:

```bash
xcrun xctrace record --template 'Power Profiler' --device <UDID> --attach 'Boundless KMP' --time-limit 30m \
  --output /tmp/reader-energy.trace
```

The task text calls this the Energy Log; Xcode 27.1 lists no template of that name, and the Power Profiler is the one that records
an app's energy on a device. With an older Xcode the Energy Log template is the same step.

1. Charge the device to full, unplug it from power, turn Low Power Mode off, fix the brightness at a value you write down, turn
   Auto Lock to Never, close the other apps.
2. Open the chapter, turn the controls off, start auto scroll at the default speed (60 points a second) and leave it for thirty
   minutes. Start the trace after the first minute, when the first pages have decoded.
3. In the trace read the average power of the app and its split (CPU, GPU, display, networking). The display is not the reader's;
   the CPU and GPU share is. Compare with the same thirty minutes of the Library tab idle and with the Flutter app on the same
   chapter if one is installed. The reader's design says it has no periodic ticker while still, so a still reader has to be close
   to the idle line.
4. Read the battery percentage before and after as a cross check: it is coarse, and a drop of more than a few percent in thirty
   minutes with the display at the noted brightness is worth a look in the trace.

There is no number to hold yet. The first run commits the baseline to the table at the end.

## The Mac, by hand

`BoundlessMac` has no test bundle, so the numbers of the Mac renderer (AppKit `NSScrollView` and `NSCollectionView`, design 20
item 7) are taken with Instruments, with the same budgets, on the Mac the owner uses and on the oldest Apple silicon Mac that is
at hand.

**The pages.** Write the generated chapter to a folder from the simulator run, and serve it:

```bash
TEST_RUNNER_READER_PERF_EXPORT_DIR=/tmp/reader-perf-pages xcodebuild ... \
  -only-testing:BoundlessTests/PerfExportTests test-without-building
ls /tmp/reader-perf-pages/comic | wc -l     # 200
```

The app needs a source that lists a title whose chapter has those 200 pages. The Android benchmarks have such a source, a
short extension named Fixture (`benchmark/src/main/assets/fixture/fixture-source.js`, described in reader-android.md), and the
page rule is the same, so the Android server's responses can be reproduced with any static server over the exported folder. How
the Mac gets the title is not settled by this task: write down in the results table what was used. A title from the demo
repository that has a chapter of at least 200 pages with one very tall page also serves for the memory and scroll checks; then
the numbers are not the fixture's and the table says so.

**Build.** Use a Release build of the `BoundlessMac` scheme, so that Instruments sees what ships, and run it from Finder or with
`open`; the tracing steps below attach to the running app by its name, `Boundless KMP`.

1. **Time to first page.** Time Profiler with the Points of Interest track. The app's own spans are intervals named `span` in
   category Points of Interest of `moe.boundless.kmp`, with the span's name as detail: read `screen.reader.load` from open to the
   first decoded page. Cold is the first open after the app starts; cached is the second open after closing the reader. Budgets
   under 1.5 s and under 800 ms.
2. **Strip scroll.** Animation Hitches if the template takes the Mac app as its target; otherwise Time Profiler and the main
   thread's call tree with the wheel scrolled for a minute across the tall page. A trackpad fling, a mouse wheel and the arrow
   keys, once each. No main thread work over a frame (16.7 ms at 60 Hz, 8.3 ms at 120 Hz on a ProMotion Mac display).
3. **Memory with the chapter open and after closing.** Read the footprint with `footprint "Boundless KMP"` (or Activity Monitor,
   Memory column) at three moments: before the reader opens, with the first page up, and after reading to the end and back; then
   again after closing the reader and waiting five seconds. Budgets: the second against the first within the byte budget of
   `ReaderBudgets.imageCache` for the window plus 40 MB, the fourth within 50 MB of the first. The window is bigger than a phone,
   so the cache budget is bigger (up to 300 MB). Allocations with a mark generation before and after the pass shows what stayed.
4. **Novel.** The 200,000 character chapter (`novel.txt`, one paragraph per blank line) from the same source, Paged, resumed at 70
   percent: `screen.reader.load` under 1.5 s and `reader.novel.paginate` under 1.2 s.

## Findings of the simulator run

These are facts of the run that the device run should confirm or retire. None is a failure of a budget.

1. **The system reported no frame data on the simulator.** `XCTOSSignpostMetric` reported the duration of the animation
   intervals `strip.scroll` and `novel.open` and nothing else, so there is no `Hitch Time Ratio` from the system in a simulator
   run. The entries' own reading from the display link was 0 late frames in 1199 over the 20 seconds of the strip at 60 Hz, and
   0 during the novel open. `PerfHelperTests` shows the same reading finds a main thread that was blocked for 150 ms.
2. **A signpost metric cannot be wrapped.** A metric class of the test's own that forwards to `XCTOSSignpostMetric` fails inside
   MetricKit (`MXMOSSignpostMetric` asserts while it builds its probe), so a test cannot read the system's number. The budgets are
   therefore checked on `PerfTracer`'s own intervals and the display link, and the system's metric is passed to `measure` as it is.
3. **The footprint cannot see the decoded cache.** With the cache full (32 pictures, 143 MB of 145 MB) the footprint read as low as
   52 MB: ImageIO's decoded buffers are purgeable, so they leave the footprint when they are not in use. The footprint is right for
   the second memory budget (what stays after close) and for transient growth, and it cannot say how many bytes the cache holds,
   so `testTheDecodedCacheHoldsItsByteBudget` reads the cache itself through `PageLoader.cachedLoad` and counts decodes.
4. **The footprint swings by 100 MB or more during the read.** Sampled every 15 steps of a diagnostic pass, the footprint moved
   between about 50 and 210 MB while the cache stayed at 141 to 143 MB, in a pattern that fits the five tall pages being in view
   and then out of it (this run did not check the match). The memory budget is for the level at rest after the pass, which it
   meets (growth 3 MB against a limit of 185 MB), and the highest level on the way is logged on the line `PERF memory open` and
   is in `Memory Peak Physical`. If a tall page does hold that much while it is on screen, it is the tile layer or ImageIO's decode
   buffers, and the question for the device is Allocations and VM Tracker with a strip page in view.
5. **`scrollingAndDecelerationMetric` reported nothing.** It is in `testStripFlingsKeepTheirFrames` because the design names it, and
   it is accepted without an error, but a scroll that the test starts with `setContentOffset(animated: true)` is not a touch, and
   the run showed no scroll signposts from UIKit for it (only the clock was reported). Whether a device run shows any is part of
   the device run. A real swipe is the way to get the system's numbers, by hand with Animation Hitches (below) or from a UI test
   target, which this task cannot add (`project.yml` is frozen). Until then the entry's budget is held on the display link's reading
   of the main thread, like the others.
6. **ImageIO logs `initImage failed err=-50`** while the size of a page is probed from the first 4 KB steps of its file. The probe
   succeeds on the next step and the page loads; the line is noise from reading a partial JPEG.

## What the orchestrator must run

In this order, on the reference devices, never the Honor (it is an Android phone):

1. **The suite once on the simulator**, to see all entries pass on the build under test (build line 4).
2. **`ReaderOpenPerfTests` on the reference iPhone**, cold and cached. The numbers will be larger than the simulator's because a
   device decodes more slowly than a Mac, and the network is not in them (the host is in memory), so they are the renderer's part
   of the budget. Read the `Duration (screen.reader.load)` lines. On the oldest iPhone expect the cold number to be closest to
   the budget.
3. **`NovelOpenPerfTests` on the reference iPhone and the oldest iPhone.** Read `reader.novel.paginate` (budget 1.2 s) and the
   hitch time ratio of `novel.open` from the report. This is where the measuring pass is judged: the simulator did it in
   about 55 ms, a device will not.
4. **`ReaderScrollPerfTests`, then the Animation Hitches trace** by hand on the 120 Hz iPhone, with the note on the display rate
   above. Judge the tall page and the spreads.
5. **`ReaderMemoryPerfTests`**, then Allocations and VM Tracker on the strip session, including the tall page (finding 4) and the
   memory after the reader is closed (the entry plus a hand reading from Xcode's memory gauge).
6. **`ReaderPowerPerfTests`**, then the thirty minute Power Profiler session.
7. **The Mac session** (items 1 to 4 under "The Mac, by hand").
8. **Commit the baseline**: fill the table below, and set the baselines in Xcode's test report for the entries that have none.

## Results

Simulator, iPhone 18 Pro, Xcode 27.1, 2026-10-18, on the build of the task. The simulator is not a budget check.

| Check | Value | Limit on the simulator | Device and date |
| --- | --- | --- | --- |
| Open, cold, median `screen.reader.load` | 0.020 s | 4.5 s | device: not run |
| Open, cached, median `screen.reader.load` | 0.013 s | 2.4 s | device: not run |
| Novel open, median `screen.reader.load` | 0.064 s | 4.5 s | device: not run |
| Novel open, median `reader.novel.paginate` | 0.054 s | 3.6 s | device: not run |
| Novel open, hitch time ratio (display link) | 0 ms per second | 15 | device: not run |
| Strip scroll, hitch time ratio (display link) | 0 ms per second over 1199 frames | 15 | device: not run |
| Strip flings, hitch time ratio (display link) | 0 ms per second over 384 frames | 15 | device: not run |
| Memory, growth after reading to the end and back | 3 MB | 185 MB (budget 145 MB plus 40 MB) | device: not run |
| Memory, left after the reader closes | 19 MB | 50 MB | device: not run |
| Decoded cache held after the pass down | 142.8 MB in 32 pictures | 145 MB plus one page | device: not run |
| Decodes down, back, cache answers on the way back | 236, 180, 74 | | device: not run |
| Auto scroll for a minute, CPU time | 5.9 s of 59 s | none | device: not run |
| Instruments hitches, 8.3 ms deadline | not run | | |
| Power Profiler, thirty minutes | not run | | |
| Mac: open, strip, memory, novel | not run | | |
