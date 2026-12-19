# Reader benchmarks on Android

The Macrobenchmark entries of the reader: time to the first page, strip scroll frames, memory after a 200 page chapter, the
novel's first page and the cost of auto scroll (ADR 0008, ADR 0016, ADR 0017, reader design sections 6.4 and 15). They live in
the module described in [benchmarks.md](benchmarks.md), in files of their own, so the shell's journeys are untouched.

**Nothing in this document has been run on a device.** The task `android-reader-benchmarks` compiled the module for the
`benchmark` build type and assembled the app in it. The journeys were written against the reader's test tags and screens before
any of them ran, so every step is unproven until the first run. The list at the end is that run.

## The fixture

The reader numbers must not depend on a remote source, so the module brings its own, generated and local.

| Piece | Where | What it is |
| --- | --- | --- |
| Server | `FixtureServer.kt` | A loopback HTTP server in the instrumentation process (a `ServerSocket` on 127.0.0.1). It serves `/repo/versioning.json`, `/repo/fixture/index.js`, the covers, the comic pages and the novel text. One request per connection, no state, started on first use and ended with the process |
| Data | `FixtureData.kt` | Everything is generated from the seed 20261017. The pages are drawn once per process with `Bitmap` and `Canvas` (the page number large in the middle) and kept as JPEG bytes |
| Source | `benchmark/src/main/assets/fixture/fixture-source.js` | A short extension named 'Fixture'. Its manifest entry declares the host 127.0.0.1, so the engine's host policy and the image resolver allow it. The server fills the address and the titles into the code before it serves it, and publishes the SHA-256 of what it serves |
| Test APK permission | `benchmark/src/main/AndroidManifest.xml` | `INTERNET`, which a server socket needs |
| App side | `androidApp/src/benchmark/AndroidManifest.xml`, `res/xml/benchmark_network_security_config.xml` | `android:networkSecurityConfig` on the overlay that the `benchmark` and `nonMinifiedRelease` builds merge and `release` does not. The config permits cleartext to 127.0.0.1 and to nothing else |

What it serves, by number:

- **Fixture Comic**, three chapters (`c1` to `c3`) of 200 pages. Page index modulo 40 equal to 19 is a 900 by 16000 strip page
  (it decodes to 55 MB, so the reader tiles it), index modulo 33 equal to 7 a 2400 by 1200 spread, every other page 900 by 1300.
  Where both rules apply (index 139) the strip wins. The three chapters have different addresses and the same 200 pictures.
- **Fixture Novel**, two chapters: 'Part One' of exactly 200,000 characters (about 700 paragraphs of 200 to 370 characters, built
  from a fixed word list) and 'Part Two' of 3,000.

The server prefers port 38417 (instrumentation argument `fixturePort`) and takes a free one only when it is busy. The source's
code carries the address, and the app keeps an installed source between runs, so a run that finds the port taken has to clear
the app's data once (`adb shell pm clear moe.boundless.kmp`) or the installed source points at a dead port. A journey that
fails says how many requests the server answered, which tells that case apart: 0 means the app never reached it.

**Another repository.** A run that passes `repoUrl` uses that source and starts no server. `sourceName` picks the source,
`comicTitle` and `novelTitle` pick the titles by the text of their cards (without them the feed's first card is taken). The
900 by 16000 page and the 200,000 character chapter are then not guaranteed to exist, so the numbers of such a run are not the
reader's budgets.

## The entries

All five classes are in `benchmark/src/main/kotlin/moe/boundless/kmp/benchmark`. `ReaderJourneys.kt` has the steps,
`ReaderTags.kt` the string contract with the reader's tags (the names live in the app's `reader/common/ReaderTags.kt` and its
tests pin them: a rename changes both).

| Test | Start | What it does | Metrics | Budget |
| --- | --- | --- | --- | --- |
| `ReaderOpenBenchmark#openColdChapter` | Cold, 5 iterations | Setup: series page of the comic. Measured: take the first chapter row, wait for the first decoded page | `screen.reader.load`, frames | Median under 1.5 s |
| `ReaderOpenBenchmark#openCachedChapter` | Cold, 5 iterations | Setup also opens the chapter once and closes it. Measured: open it again | `screen.reader.load`, frames | Median under 800 ms |
| `ReaderOpenBenchmark#fixtureOpensBothTitles` | Cold, 1 iteration | The comic, then the novel, then both closed. No budget: it proves the fixture | frames | The test passes |
| `ReaderNovelOpenBenchmark#openPagedAtSeventyPercent` | Cold, 5 iterations | The first setup opens 'Part One', switches it to Paged, scrubs to 70 percent, waits five seconds for the progress write, closes it and kills the process. Every setup then opens the series page. Measured: open 'Part One' | `screen.reader.load`, `reader.novel.paginate`, frames | Load median under 1.5 s, pagination median under 1.2 s, no frame over the deadline |
| `ReaderScrollBenchmark#scrollTwoHundredPageStrip` | Cold, 5 iterations | Setup opens the chapter. Measured: 40 flings down the strip, which cross the first strip page (page 20) and the first spreads | frames | P99 of `frameDurationCpuMs` at most 1000 / refresh rate |
| `ReaderMemoryBenchmark#readToTheEndAndBack` | Cold, 3 iterations | Open, wait three seconds, read the level, fling to the end of chapter block and back to the first page, wait, read again | total PSS read twice, `MemoryUsageMetric` | Growth at most `ReaderBudgets.imageCache` plus 40 MB |
| `ReaderMemoryBenchmark#closingTheReaderGivesTheMemoryBack` | Cold, 3 iterations | Level on the series page, open, read to the end and back, close, wait, send a memory warning, wait, read | total PSS three times, `MemoryUsageMetric` | At most 50 MB over the level before the reader opened |
| `ReaderPowerBenchmark#autoScrollFiveMinutes` | Cold, 3 iterations | Setup opens the chapter. Measured: start auto scroll from the dock, hide the controls, check the pages move, run five minutes | `PowerMetric` (power, by category) | None: the baseline. The test is skipped, with a message, on a device without power rails or with a low battery |

### What each number measures

- **`screen.reader.load`** is the app's span from the holder starting to the first decoded page picture (the first
  `PageDecoded` of a comic, the first `NovelViewport` of a novel). It ends at the picture, not when the body is published, so the
  decode and the layout are inside the number. For the novel the viewport appears once the pagination has reached the place the
  history points at.
- **`reader.novel.paginate`** is the platform's measuring pass, one pass from the first paragraph. A resume at 70 percent costs
  most of the pass, which is why the budget is measured at that place. It runs off the main thread, so no frame should be late
  while it runs; the frame check covers the whole measured block, the transition into the reader included.
- **`frameDurationCpuMs`** is the library's per frame CPU time: how long a frame took to produce on the UI thread and the render
  thread. A frame is on time when it is under one display frame: 16.7 ms at 60 Hz, 8.3 ms at 120 Hz. The deadline is read from
  the display (`Display.refreshRate`), never a flat 16.7. A display that reports its idle rate while the test runs can be told
  the rate with `-e refreshRate 120`.
- **Total PSS** is the `TOTAL PSS` line of `dumpsys meminfo moe.boundless.kmp`, the figure that docs/performance/benchmarks.md
  reads. The library's memory metric gives one number at the end of a block, and these budgets are differences between two
  moments, so the tests read the level themselves. `MemoryUsageMetric` is recorded too, for the memory split (anonymous, file,
  heap, GPU).
- **Power** is the library's `PowerMetric.Power`: milliwatts by category over the five minutes. It needs a device with power rails.

### The two memory numbers (ADR 0008 and ADR 0016)

They measure different moments and both are checked by the same class.

1. **With the reader open**, after the chapter was read to the end and back: within the byte budget of
   `ReaderBudgets.imageCache` plus 40 MB of the level at open. That is the decoded page cache at its ceiling (twelve screens of
   the display, capped at 300 MB, on the Standard tier) plus everything else the reader holds. `readerImageCacheBytes()` copies
   the arithmetic because the module has no code dependency on the app; `-e readerTier light` selects the Light numbers (seven
   screens, 64 MB floor, 160 MB cap). A change to `ReaderBudgets` changes that function.
2. **After the reader closes**: within 50 MB of the level before it opened (ADR 0008). The reader's own memory cache is released
   when the last `ReaderLoaders` lease closes, so only the covers' caches remain. The test reads after a settle, sends
   `am send-trim-memory RUNNING_CRITICAL` as the procedure in benchmarks.md does, waits and reads again; the second reading is
   the one checked, and both are in the log.

## Running

Everything runs from the repository root, with the Gradle prefix and the heavy lock of design section 16.3 for the build (the
device run itself needs no lock):
`JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process`.
The device is the Honor foldable as described in benchmarks.md, unlocked, charged, battery saver off. Folded and unfolded are
different layouts: run the scroll and memory entries both ways and write down which.

```bash
# Proof of the fixture first: one pass, no budget
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.class='moe.boundless.kmp.benchmark.ReaderOpenBenchmark#fixtureOpensBothTitles'

# One class
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.class=moe.boundless.kmp.benchmark.ReaderScrollBenchmark

# All reader entries
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.class=moe.boundless.kmp.benchmark.ReaderOpenBenchmark,moe.boundless.kmp.benchmark.ReaderNovelOpenBenchmark,moe.boundless.kmp.benchmark.ReaderScrollBenchmark,moe.boundless.kmp.benchmark.ReaderMemoryBenchmark,moe.boundless.kmp.benchmark.ReaderPowerBenchmark
```

The same without Gradle, after `:androidApp:installBenchmark :benchmark:installBenchmark`:

```bash
adb shell am instrument -w \
  -e androidx.benchmark.enabledRules macrobenchmark \
  -e class moe.boundless.kmp.benchmark.ReaderMemoryBenchmark \
  -e refreshRate 120 \
  moe.boundless.kmp.benchmark/androidx.test.runner.AndroidJUnitRunner
```

### Arguments

| Argument | Default | Meaning |
| --- | --- | --- |
| `repoUrl`, `sourceName` | the fixture, 'Fixture' | As in benchmarks.md. A `repoUrl` turns the fixture off |
| `comicTitle`, `novelTitle` | the fixture's titles | With another `repoUrl`: the text of the card to open. Without them the first card is taken |
| `fixturePort` | 38417 | The port the server asks for first |
| `refreshRate` | the display's | Hz the frame deadline is computed from |
| `enforceBudgets` | true | `false` logs a missed budget instead of failing, for a baseline run |
| `readerTier` | standard | `light` checks the memory growth against the Light budget |

### Reading the results

- The library writes the same files as the other entries (see benchmarks.md): `*-benchmarkData.json` with the median, minimum
  and maximum of each metric and `*.perfetto-trace` per iteration. The metric names are `screen.reader.loadMs`,
  `reader.novel.paginateMs`, `frameDurationCpuMs` with its P50, P90, P95 and P99, `frameOverrunMs` (Android 12 or later), the
  memory rows, and the power rows.
- Every budget check also prints one line to logcat under the tag `ReaderBenchmark` (and to the test's output): the label, the
  number and the budget. The memory tests print the levels they read (`adb logcat -d -s ReaderBenchmark`).
- A budget check reads the numbers from the library's own list of results for the run, by reflection, because the rule returns
  nothing and its metrics cannot be extended. If a library version moves that list, the check fails with a message that says so
  and the numbers are still in the JSON. `-e enforceBudgets false` does not help there: the read itself fails.
- Judge the strip number on the 99th percentile over all frames of all iterations, which is what the test prints, not on the
  median of the library's P99 column.

## Budgets (ADR 0016, ADR 0017, ADR 0008)

A missed budget is a bug, not a task for later. The first device run commits the baseline for the entries marked so.

| What | Budget | Held by |
| --- | --- | --- |
| Time to first page, cold process | Under 1.5 s | `openColdChapter` |
| Time to first page, cached chapter | Under 800 ms | `openCachedChapter` |
| First page of a novel, 200,000 characters resumed at 70 percent | `screen.reader.load` under 1.5 s, `reader.novel.paginate` under 1.2 s, no frame over the display's deadline. The first run commits the baseline | `openPagedAtSeventyPercent` |
| Strip scroll | P99 of `frameDurationCpuMs` at most 1 / refresh rate (16.7 ms at 60 Hz, 8.3 ms at 120 Hz) | `scrollTwoHundredPageStrip` |
| Memory with a 200 page chapter open | Growth over the level at open at most the byte budget of `ReaderBudgets.imageCache` plus 40 MB | `readToTheEndAndBack` |
| Memory after the reader closes | Within 50 MB of the level before it opened (ADR 0008) | `closingTheReaderGivesTheMemoryBack` |
| Idle cost | No budget, a baseline of the power of five minutes of auto scroll | `autoScrollFiveMinutes` |

## What the orchestrator must run on a device

Nothing below has run. In this order:

1. **One run of the fixture server against the installed `benchmark` build:** `ReaderOpenBenchmark#fixtureOpensBothTitles`. The
   loopback address, the cleartext allowance of the `benchmark` build and the engine's host policy for 127.0.0.1 are designed
   and compiled, not run (reader design section 19, item 18). A failure that says 0 requests means the app never reached the
   server: check the merged manifest has `networkSecurityConfig`, then clear the app's data if an earlier run left the source on
   another port.
2. **The journeys' guesses.** A failure reading `No node with resource id X` is a tag that the reader or the shell names
   differently: fix `ReaderTags.kt` and the app together. Things to look at the first time: the title card and the chapter row
   are found by the text of the title and of the row (they are merged nodes); the novel is switched to Paged by the layout action
   and recognised by the page direction action appearing; the scrubber is touched at a share of its width; the controls hide with a
   tap in the middle.
3. **The fixture's shapes.** Take a screenshot at page 20 of the comic (the strip page shows its height every 1,000 pixels) and
   at page 8 (the spread) to see that the reader got them. Confirm the novel chapter is about 700 paragraphs.
4. **`ReaderOpenBenchmark`, both entries**, folded and unfolded, then **`ReaderNovelOpenBenchmark`**. Check in a trace that
   `screen.reader.load` and `reader.novel.paginate` are present in the app's process and that the novel's history really is at
   70 percent (the viewport should show text from the middle of the chapter).
5. **`ReaderScrollBenchmark`** folded and unfolded, with the real refresh rate of the display while it scrolls. If the display
   reports a lower idle rate, pass `-e refreshRate`.
6. **`ReaderMemoryBenchmark`**, both entries. Compare the levels in the log. A closed reading that stays high after the memory
   warning is state the app kept: look at `ReaderLoaders` leases first.
7. **`ReaderPowerBenchmark`** on a device that reports power rails; on the Honor it is expected to skip with its message.
8. **Fill the table** and commit the baseline for the novel open (design 15.1).

Before the baseline profile is generated again (`scripts/update-baseline-profile.sh`) the build change described under
"Known problem" has to be made.

## Known problem: the `nonMinifiedRelease` build

The overlay manifest is merged into the `benchmark` and the `nonMinifiedRelease` builds, and `androidApp/benchmark.gradle.kts`
points the `nonMinifiedRelease` source set at that one file. It points the manifest only, not the resources, so
`@xml/benchmark_network_security_config` resolves in the `benchmark` build and not in `nonMinifiedRelease`:
`:androidApp:processNonMinifiedReleaseResources` fails with "resource xml/benchmark_network_security_config not found". That file
is outside this task, so the fix is listed for the integration. Inside the `sourceSets.maybeCreate("nonMinifiedRelease")` block
add one line beside the `manifest` line:

```kotlin
"res" { "srcDir"("src/benchmark/res") }
```

With it `:androidApp:processNonMinifiedReleaseResources` passes (checked in this task and not kept).

## The first run: results

| Check | Value | Device and fold state | Date |
| --- | --- | --- | --- |
| `openColdChapter` median `screen.reader.load` | not run | | |
| `openCachedChapter` median `screen.reader.load` | not run | | |
| `openPagedAtSeventyPercent` median `screen.reader.load` | not run | | |
| `openPagedAtSeventyPercent` median `reader.novel.paginate` | not run | | |
| `openPagedAtSeventyPercent` slowest frame | not run | | |
| `scrollTwoHundredPageStrip` P99 `frameDurationCpuMs` and the deadline | not run | | |
| `readToTheEndAndBack` growth and its budget | not run | | |
| `closingTheReaderGivesTheMemoryBack` left over | not run | | |
| `autoScrollFiveMinutes` power | not run | | |
