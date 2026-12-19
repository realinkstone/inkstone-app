# Benchmarks

The Macrobenchmark module, the baseline profile and how to run them on the Honor foldable (ADR 0008, design sections 12
and 15). The runtime checks that are not benchmarks (Compose stability, lazy items, tracing, StrictMode, R8) are in
[runtime-checks.md](runtime-checks.md).

**Nothing in this document has been run on a device.** On 2026-10-17 the task `benchmarks` wired the module and checked
that the benchmark module compiles for both of its build types and that the app assembles in the `benchmark` and
`nonMinifiedRelease` build types, with the merged manifests as described below. The journeys were written against the
screens of the design and the test tags in `androidApp/.../ui/TestTags.kt`, before those screens existed, so every step of
a journey is unproven until the first run. The checklist at the end is that run.

## What is wired

| Piece | Where | What it is |
| --- | --- | --- |
| Benchmark module | `benchmark/` (`:benchmark`) | A `com.android.test` module that targets `:androidApp`, minSdk 28, self instrumenting. Its journeys are in `benchmark/src/main/kotlin` |
| `benchmark` build type | `androidApp/benchmark.gradle.kts` | The release build (same R8 rules and resource shrinking), signed with the debug key, not debuggable, falls back to `release`. This is what is measured |
| `nonMinifiedRelease` build type | the same file | The `benchmark` build without R8 shrinking and renaming. This is where the profile is collected, because the profile must name the classes before R8 renames them |
| Profileable overlay | `androidApp/src/benchmark/AndroidManifest.xml` | `application > profileable android:shell="true"`. It is merged into the two build types above and into no other. A build that is not debuggable can be measured from the shell only when it is profileable |
| Baseline profile | `androidApp/src/main/baseline-prof.txt` | A seed today (every first party class and method), replaced by the first generated profile. `profileinstaller` is an app dependency, so the profile is applied on a device when the app is installed or updated |
| Regeneration | `scripts/update-baseline-profile.sh` | Runs the generator and merges its files into the profile. Its test is `benchmark/tests/update-baseline-profile-test.sh` |
| Tag contract | `Tags.kt` in the benchmark module and `TestTags.kt` in the app | The module has no code dependency on the app, so the resource ids are written twice. `TestTagsTest` pins the app side. A tag renamed in one place must be renamed in the other |

**Why not the `androidx.baselineprofile` Gradle plugin.** The task asked for it where it works with AGP 9.4.1. Its 1.5.0
release registers its tasks on a test module under AGP 9.4.1, so the plugin itself is not the problem. It cannot be applied
in this build without a change to files the task does not own: a plugin with a version in a `plugins` block loads a second
copy of the Android and Kotlin plugins next to the one the build logic carries, and then the formatting plugin's build
service fails in that module (`Cannot set the value of task ':benchmark:spotlessKotlin' property 'taskService'`). The fix is
the plugin declared `apply false` in the root build file, which is frozen, and its consumer half has to be applied in
`androidApp/build.gradle.kts`, which the task does not edit. It would also create build types named `benchmarkRelease`
and `nonMinifiedRelease`, not the `benchmark` type the task names. So the module uses the manual route: a
`BaselineProfileRule` test that writes the profile and a script that copies it.

## The journeys

All five classes are in `benchmark/src/main/kotlin/moe/boundless/kmp/benchmark`. The steps are shared (`Journeys.kt`), so
the profile covers what the numbers measure. Nodes are found by resource id, which the shell exposes from the test tags
(`testTagsAsResourceId`). The one exception is the source itself: its tile and its catalog row carry the source's id in the
tag, which a run does not know, so a source chosen by name is found by its text.

| Test | Start mode and compilation | Metrics | Measured block |
| --- | --- | --- | --- |
| `StartupBenchmark#coldStart` and `#warmStart`, each as `[none]`, `[profile]`, `[full]` | Cold or warm, 10 iterations, compilation none, the baseline profile (required, the run fails if it is not installed) and full | `StartupTimingMetric` | `startActivityAndWait()` |
| `ScrollBenchmark#scrollFeed` | Cold, 5 iterations, the profile if there is one | `FrameTimingMetric`, `MemoryUsageMetric` in `Mode.Last` | Ten flings of the feed grid. Set up, outside the measuring: launch, More tab, Sources row, add the repository, install the source, Browse tab, open the source, wait for the first titles |
| `SeriesOpenBenchmark#openFirstTitle` | Cold, 5 iterations, the profile if there is one | `FrameTimingMetric`, `TraceSectionMetric` for the app's `screen.series.load` span | Open the first title and wait for the first chapter row. The feed is open before the measuring starts |
| `BaselineProfileGenerator#startup`, `#browseScroll`, `#seriesOpen` | `BaselineProfileRule`, run on `nonMinifiedRelease` | none | The same three journeys. `startup` also writes a startup profile |

A source that is already installed is not installed again: the setup looks for its tile in Browse first and goes to the
repository only when it is missing, so the second and later iterations spend no time there.

## The reader's benchmark classes

The reader has five classes of its own in the same folder, in files the shell's journeys do not share: `ReaderOpenBenchmark`,
`ReaderNovelOpenBenchmark`, `ReaderScrollBenchmark`, `ReaderMemoryBenchmark` and `ReaderPowerBenchmark`. Their steps are in
`ReaderJourneys.kt`, the string contract with the reader's tags in `ReaderTags.kt`, and their pages and text come from a loopback
fixture source (`FixtureServer.kt`, `FixtureData.kt`) so no number depends on a remote site. The entries, the fixture, the budgets
and the list for a device run are in [reader-android.md](reader-android.md); the Apple half is in [reader-apple.md](reader-apple.md)
and the shared half, with the scale tests that run on the JVM, in [reader.md](reader.md).

| Test | Start mode | Metrics | Measured block |
| --- | --- | --- | --- |
| `ReaderOpenBenchmark#openColdChapter` and `#openCachedChapter` | Cold, 5 iterations | the app's `screen.reader.load` span, `FrameTimingMetric` | Open the first chapter of the fixture comic and wait for the first decoded page, with the chapter never opened and opened before |
| `ReaderOpenBenchmark#fixtureOpensBothTitles` | Cold, 1 iteration | `FrameTimingMetric` | The comic, then the novel, then both closed. It proves the fixture and has no budget |
| `ReaderNovelOpenBenchmark#openPagedAtSeventyPercent` | Cold, 5 iterations | `screen.reader.load`, `reader.novel.paginate`, `FrameTimingMetric` | Open the 200,000 character novel Paged with the history at 70 percent |
| `ReaderScrollBenchmark#scrollTwoHundredPageStrip` | Cold, 5 iterations | `FrameTimingMetric` | Forty flings down the 200 page strip, which cross the 900 by 16000 page and the first spreads |
| `ReaderMemoryBenchmark#readToTheEndAndBack` and `#closingTheReaderGivesTheMemoryBack` | Cold, 3 iterations | total PSS read by the test, `MemoryUsageMetric` | Read a 200 page chapter to the end and back, then close the reader |
| `ReaderPowerBenchmark#autoScrollFiveMinutes` | Cold, 3 iterations | `PowerMetric` | Five minutes of auto scroll. Skipped on a device without power rails |

Run them with the reader's arguments like any other class (`-Pandroid.testInstrumentationRunnerArguments.class=moe.boundless.kmp.benchmark.ReaderOpenBenchmark`).
Their budgets are in the table below with the rest, and none of them has run on a device yet.

## Arguments

| Argument | Default | Meaning |
| --- | --- | --- |
| `repoUrl` | `https://boundless.moe/repo` | The repository the setup adds when the source is not installed yet |
| `sourceName` | none: the first source | Part of the name of the source to install and open, case sensitive. Without it the journeys take the first source listed, so two runs compare only while that list stays the same. Set it for numbers that can be compared |
| `androidx.benchmark.enabledRules` | all | `macrobenchmark` runs only the benchmarks, `baselineprofile` only the generator. Without it a run of the whole module also runs the generator |
| `class` | all classes | A class, or `Class#method`, to run only that test |

With Gradle an argument is `-Pandroid.testInstrumentationRunnerArguments.<name>=<value>`. With `adb shell am instrument` it
is `-e <name> <value>`. `Example` in the commands below stands for part of the name of a source the repository serves. A name with a space in it
needs the adb form, or one word of the name: the match is on part of the name.

## Before the first run

- The Honor foldable: USB debugging on, unlocked, screen on and kept on (`adb shell svc power stayon usb`), charged, battery
  saver off, on a network that reaches the repository. `adb devices` lists exactly one device, or `ANDROID_SERIAL` names it.
- Android 13 or later. Collecting a profile on a device that is not rooted needs API 33. Android 10 is the first version
  that reads the `profileable` element, so a build that is not debuggable cannot be measured before it.
- Fold state changes the layout and the numbers. Run the scroll and series benchmarks folded and unfolded and write down
  which. The unfolded inner display may show two panes on a series page in one orientation only (design section 18, item 6).
- A repository that serves a source with a feed long enough to matter. The demo repository `https://boundless.moe/repo` is
  the default.
- **The builds are heavy builds.** Hold the lock of design section 16.3 for every Gradle line below, with the Gradle prefix:
  `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process`.
  The device run itself needs no lock. The commands below show the tasks and arguments only.

## Running

Everything below runs from the repository root, with the prefix in front of `./gradlew`. Gradle builds and installs the
`benchmark` build of the app and the test APK, then runs the tests.

```bash
# All benchmarks, not the generator
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=macrobenchmark

# One class, with the source chosen
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.class=moe.boundless.kmp.benchmark.ScrollBenchmark \
  -Pandroid.testInstrumentationRunnerArguments.sourceName=Example

# One method (quote it: the brackets are a shell pattern)
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class='moe.boundless.kmp.benchmark.StartupBenchmark#coldStart'

# Another repository
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=moe.boundless.kmp.benchmark.SeriesOpenBenchmark \
  -Pandroid.testInstrumentationRunnerArguments.repoUrl=https://example.com/repo
```

The same run without Gradle after the two APKs are installed, which is what to use when only the adb output is wanted:

```bash
./gradlew :androidApp:installBenchmark :benchmark:installBenchmark
adb shell am instrument -w \
  -e androidx.benchmark.enabledRules macrobenchmark \
  -e class moe.boundless.kmp.benchmark.ScrollBenchmark \
  -e sourceName Example \
  moe.boundless.kmp.benchmark/androidx.test.runner.AndroidJUnitRunner
```

### Where results land

- With Gradle: `benchmark/build/outputs/connected_android_test_additional_output/`, one folder for the variant and one for the
  device. Each test leaves a `*-benchmarkData.json` with the metrics (median, minimum, maximum and the runs) and a
  `*.perfetto-trace` per iteration that opens in <https://ui.perfetto.dev>. The test report is
  `benchmark/build/reports/androidTests/connected/`. Android Studio shows the same numbers in the Run window.
- With `am instrument`: on the device under `/sdcard/Android/media/moe.boundless.kmp.benchmark/`. Pull it with
  `adb pull /sdcard/Android/media/moe.boundless.kmp.benchmark ./benchmark-results`.
- The exact folder names are those of the Android Gradle plugin and were not seen, because nothing has run. The profile
  script searches all of `benchmark/build/outputs`, so it does not depend on them.

### The numbers

| Metric | Read it as |
| --- | --- |
| `timeToInitialDisplayMs` | Process start or activity start to the first frame. The app does not call `reportFullyDrawn()` yet, so `timeToFullDisplayMs` is absent. If the 500 ms budget is meant as time to content, the shell has to report it |
| `frameDurationCpuMs`, `frameOverrunMs` | Per frame, with the 50th, 90th, 95th and 99th percentile. A frame is late when `frameOverrunMs` is above 0. `frameOverrunMs` needs Android 12 or later |
| Memory rows (resident anonymous and file memory, heap, GPU, in kB) | What the process held at the end of the scroll. While the screen is open this is bounded by the caches and is not the 50 MB figure (see the memory procedure) |
| `screen.series.loadMs` | The app's span from the series page asking for its data to the details on screen |

## Budgets: the numbers the first run must beat

From ADR 0008. A missed budget is a bug, not a task for later.

| What | Budget | Measured by | Pass when |
| --- | --- | --- | --- |
| Cold start to first content | 500 ms on Android with the baseline profile | `StartupBenchmark#coldStart[profile]` | The median `timeToInitialDisplayMs` is at most 500 ms |
| Scrolling the feed grid | Every frame at the display rate, no dropped frames | `ScrollBenchmark#scrollFeed` | The 99th percentile `frameOverrunMs` is at most 0, folded and unfolded |
| A library page query | 5 ms at the 95th percentile with 10,000 titles | `LibraryScaleTest` (`:integration:jvmTest`) on the JVM, then the deep page check on the Honor phone | The 95th percentile of an indexed page is at most 5 ms and of a filtered page at most 25 ms. The procedure and the figures are in [library.md](library.md), not in these benchmarks |
| Parsing a repository manifest of 5,000 sources | 100 ms | `RepoCatalogPerformanceTest` (`:feature:sources:jvmTest`) | Already asserted by the test, not by these benchmarks |
| Memory after the work | Back within 50 MB of the start, with the image caches excluded | The procedure below | B minus A is at most 50 MB |
| Reader: first page, cold and cached | Under 1.5 s and under 800 ms | `ReaderOpenBenchmark#openColdChapter`, `#openCachedChapter` | The median `screen.reader.load` is under the budget |
| Reader: first page of a 200,000 character novel | Load under 1.5 s, pagination under 1.2 s | `ReaderNovelOpenBenchmark#openPagedAtSeventyPercent` | The median of each span is under the budget, and no frame is over the display's deadline |
| Reader: strip scroll | The 99th percentile of `frameDurationCpuMs` at most 1 / refresh rate | `ReaderScrollBenchmark#scrollTwoHundredPageStrip` | 16.7 ms at 60 Hz, 8.3 ms at 120 Hz |
| Reader: memory with 200 pages open and after closing | The byte budget of `ReaderBudgets.imageCache` plus 40 MB; back within 50 MB | `ReaderMemoryBenchmark` | Growth and the second reading after the trim are under the budgets |

Two comparisons have no budget but must be on file after the first run: `coldStart[profile]` against `coldStart[none]`
(the profile must help), and `SeriesOpenBenchmark` with its `screen.series.load` span (the first numbers become its budget).

## Memory after a long scroll

ADR 0008's 50 MB is a retained figure: memory after the work is back within 50 MB of where it started. The work is scrolling
a feed of 10,000 titles to the cap of 400 pages (20 titles a page, about 8,000 titles) and leaving the screen. Three things
are kept on purpose and are not part of the figure, because the system may take them back: the decoded cover cache (up to
96 MB), and the 8 MB source response cache, which expires after 90 seconds. What counts is the screen's state, the engines
and the views, which are released when the screen goes. `ScrollBenchmark` records `MemoryUsageMetric` too, but that is the
working set while the screen is open, which is bounded by the caches and is far above 50 MB by design.

Use the source with the longest feed, one build (`benchmark`), one device state, nothing else open. If the feed ends before
8,000 titles, the figure is for a shorter scroll and the notes must say how long.

```bash
PKG=moe.boundless.kmp
# Total proportional set size in kB. If the line is missing, use the first number of the TOTAL row of the table.
pss() { adb shell dumpsys meminfo $PKG | awk '/TOTAL PSS:/ {print $3; exit}'; }

# 1. A fresh process on the Browse tab, the source installed, nothing opened. Reading A.
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity
sleep 30
A=$(pss); echo "A = $A kB"

# 2. Open the source by hand (tap its tile), then scroll the feed until it stops growing.
size=$(adb shell wm size | tail -1 | sed 's/.*: //'); W=${size%x*}; H=${size#*x}
prev=
while :; do
  adb shell "i=0; while [ \$i -lt 100 ]; do input swipe $((W/2)) $((H*8/10)) $((W/2)) $((H*2/10)) 150; sleep 0.4; i=\$((i+1)); done"
  adb shell uiautomator dump /sdcard/window.xml > /dev/null
  now=$(adb shell cat /sdcard/window.xml | grep -o 'resource-id="title_card_[^"]*"' | sort | tr '\n' ' ')
  [ "$now" = "$prev" ] && break
  prev=$now
done

# 3. Leave the screen (back to Browse), simulate the memory warning, let it settle. Reading B.
adb shell input keyevent KEYCODE_BACK
sleep 10
adb shell am send-trim-memory $PKG RUNNING_CRITICAL
sleep 30
B=$(pss); echo "B = $B kB"
echo "B minus A = $(( (B - A) / 1024 )) MB, the budget is 50"
```

The loop ends when two rounds of 100 swipes show the same visible titles, which is the end of the feed (the cap or the
source's own end). `RUNNING_CRITICAL` is the level the design names. If B minus A is over the budget, send
`adb shell am send-trim-memory $PKG COMPLETE`, wait, and read again. A figure that falls sharply was cover cache, which the
system takes back and the budget excludes; a figure that stays is state the app kept. Record both readings.

## The baseline profile

The seed in `androidApp/src/main/baseline-prof.txt` marks every first party class and method. It keeps a build from shipping
with nothing, and the generated profile replaces it. To regenerate:

1. A clean tree for the profile (`git status` shows nothing for `androidApp/src/main`), the device as above, the lock held.
2. Run the script from the repository root, with the prefix's `JAVA_HOME`:

   ```bash
   REPO_URL=https://boundless.moe/repo SOURCE_NAME=Example scripts/update-baseline-profile.sh
   ```

   It clears the profile files of earlier runs, runs `:benchmark:connectedNonMinifiedReleaseAndroidTest` with only the
   generator enabled, merges the files the three journeys wrote (comments and anything that is not a rule dropped, duplicates
   removed, sorted, so a second run with the same coverage gives the same file), and writes `baseline-prof.txt` beside the
   app. A startup profile, if the run wrote one, goes to `startup-prof.txt` there. With nothing found it writes nothing and
   exits 1. `--from <folder>` installs files from a run made elsewhere (Android Studio) and runs nothing.
3. Look at the diff. A generated profile names the libraries the journeys really ran (Compose, Coil, Koin), so it is no longer
   the two lines of the seed. If it is still short, a journey stopped early: read its log.
4. Build the `benchmark` type again and check the profile is in the APK:

   ```bash
   unzip -l androidApp/build/outputs/apk/benchmark/androidApp-benchmark.apk | grep dexopt
   ```

   Both `assets/dexopt/baseline.prof` and `baseline.profm` must be there.
5. Run `StartupBenchmark` again. `coldStart[profile]` must beat `coldStart[none]`.
6. Commit the profile files and nothing else of the tree: `git add androidApp/src/main/baseline-prof.txt` (and
   `startup-prof.txt` when there is one), never `git add -A`. Regenerate before a release and after a screen changes a lot.

`BaselineProfileGenerator` must run on `nonMinifiedRelease` and never on `benchmark`. The script does that. A profile
collected on the `benchmark` build names classes as R8 renamed them, and R8 would rename the names again.

## Checks on the build

These are what `benchmarks` ran. Paths are under `androidApp/build/intermediates`.

```bash
# Gradle, one acquire of the lock, these tasks as the arguments of ./gradlew
:benchmark:compileBenchmarkKotlin :benchmark:compileNonMinifiedReleaseKotlin \
:androidApp:assembleBenchmark :androidApp:assembleNonMinifiedRelease :androidApp:processReleaseManifest \
:benchmark:assembleBenchmark :benchmark:assembleNonMinifiedRelease

# The merged manifests: profileable in the two measuring builds, not in release
grep -c profileable merged_manifests/benchmark/processBenchmarkManifest/AndroidManifest.xml                # 1
grep -c profileable merged_manifests/nonMinifiedRelease/processNonMinifiedReleaseManifest/AndroidManifest.xml  # 1
grep -c profileable merged_manifests/release/processReleaseManifest/AndroidManifest.xml                    # 0

# The APK: debug signature, not debuggable (no application-debuggable line), profile inside
apksigner verify --print-certs androidApp/build/outputs/apk/benchmark/androidApp-benchmark.apk
aapt2 dump badging androidApp/build/outputs/apk/benchmark/androidApp-benchmark.apk | grep application-debuggable
unzip -l androidApp/build/outputs/apk/benchmark/androidApp-benchmark.apk | grep dexopt
```

Gradle tasks by name:

| Task | What it does |
| --- | --- |
| `:androidApp:assembleBenchmark`, `:androidApp:installBenchmark` | The measured app build |
| `:androidApp:assembleNonMinifiedRelease`, `:androidApp:installNonMinifiedRelease` | The app build the profile is collected on |
| `:benchmark:compileBenchmarkKotlin`, `:benchmark:compileNonMinifiedReleaseKotlin` | Compile the journeys |
| `:benchmark:assembleBenchmark`, `:benchmark:installBenchmark` | The test APK that holds them |
| `:benchmark:connectedBenchmarkAndroidTest` | Run the benchmarks on the connected device |
| `:benchmark:connectedNonMinifiedReleaseAndroidTest` | Run the profile generator on the connected device |

## The first run: a checklist

Tick each line with the date and the device, and put the numbers in the table under it.

- [ ] **It compiles.** `:benchmark:compileBenchmarkKotlin` and `:androidApp:assembleBenchmark` pass on the tree being run.
- [ ] **The journeys run to the end.** Each test passes. A failure reading `No node with resource id X` means the shell or a
      screen named a tag differently: fix `Tags.kt` and `TestTags.kt` together. Check the three steps that guess: the
      keyboard action in `addRepository` (the address is added and the keyboard closes), the install button picked by the
      height of the source's name, and the wait for the install to start.
- [ ] **The profile is not empty.** The generated `baseline-prof.txt` replaced the seed and the APK holds
      `assets/dexopt/baseline.prof` (see above).
- [ ] **Startup improves with the profile.** `coldStart[profile]` is faster than `coldStart[none]`, and its median
      `timeToInitialDisplayMs` is at most 500 ms.
- [ ] **Frame timing has no janky frames.** The 99th percentile `frameOverrunMs` of `ScrollBenchmark` is at most 0, folded
      and unfolded.
- [ ] **Memory returns within 50 MB after the long scroll.** B minus A is at most 50 MB by the procedure above.
- [ ] **Nothing in StrictMode logs.** StrictMode is on in debuggable builds only, so the `benchmark` build never logs it.
      Install the debug build (`:androidApp:installDebug`), run the journeys by hand (add the repository, install the source,
      scroll the feed, open a title) and read `adb logcat -d -s StrictMode` afterwards. It must be empty.

| Check | Value | Device and fold state | Date |
| --- | --- | --- | --- |
| `coldStart[none]` median `timeToInitialDisplayMs` | not run | | |
| `coldStart[profile]` median `timeToInitialDisplayMs` | not run | | |
| `coldStart[full]` median `timeToInitialDisplayMs` | not run | | |
| `warmStart[profile]` median `timeToInitialDisplayMs` | not run | | |
| `scrollFeed` 99th percentile `frameOverrunMs` | not run | | |
| `openFirstTitle` `screen.series.loadMs` | not run | | |
| Memory A, B and B minus A | not run | | |
