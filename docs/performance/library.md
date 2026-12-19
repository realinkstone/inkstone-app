# Library performance

How the Library is held to the budgets of ADR 0008 and the library design (sections 7.5, 8, 11 and 20): the scale test that runs
on the JVM, the database the device check uses, the written procedure of the deep page check on the Honor phone, and the
start up comparison for WorkManager. The benchmarks and the memory procedure are in [benchmarks.md](benchmarks.md), the other
runtime tools in [runtime-checks.md](runtime-checks.md).

**What has run.** The scale test and the seed script ran on 2026-10-18, on the JVM, on an Apple silicon Mac with 16 GB, and
the figures below are from that run. **Nothing on a device has run.** The deep page check and the
start up comparison are the procedures for the first device run, and their result tables at the end are empty.

## What is checked where

| What | Budget | Checked by | Where |
| --- | --- | --- | --- |
| An indexed page of any of the eight sorts, deep into the table | 5 ms at the 95th percentile | `LibraryScaleTest`, `LibraryPageBudgetTest` (`core/database`) and `LibraryPagesBudgetTest` (`data/library`), then the deep page check | JVM, then the Honor phone |
| A filtered page (a chip, a rare status, one source) | 25 ms at the 95th percentile | `LibraryPagesBudgetTest`, then the deep page check | JVM, then the Honor phone |
| The Continue row and the source pills | 5 ms | `LibraryScaleTest` | JVM |
| The first page of the Library holder | 50 ms (three store reads of 5 ms each, the mapping and the hand over, with room for a slow runner) | `LibraryScaleTest` | JVM |
| Marking a selection of 1,000 titles unread, half a million marks | 15 s (design 8: 1.5 s for 100 titles, nothing scales with the library) | `LibraryScaleTest` | JVM |
| Scrolling to the end of 10,000 titles with `LoadMore` | each step 25 ms at the 95th percentile, the whole scroll 3 s | `LibraryScaleTest` | JVM |
| A check of 10,000 titles through the real database | see "The update check" below | `LibraryScaleTest` | JVM |
| Every frame while scrolling the Library, under each sort and filter | no janky frame | the deep page check | Honor phone |
| Cold start to the first content, with WorkManager initialized | 500 ms, and not more than 25 ms slower than without it | `StartupBenchmark` twice | Honor phone |

## The scale test

`integration/src/jvmTest/.../LibraryScaleTest.kt`, run with `./gradlew :integration:jvmTest --tests '*LibraryScaleTest'` (a light
build, no lock). It seeds a database file with the settings of a device (WAL, `synchronous=NORMAL`, foreign keys on) with
10,000 titles on ten sources, 1,000 of them read to the end (500 chapters each, 500,000 read marks), and drives the real state
holders over the real data layer. Each figure is a percentile over many calls or the best of five runs after two warm ups, and is
scaled by `scaledBudget` for a slower binary.

| What | Measured on the JVM | Budget |
| --- | --- | --- |
| Seeding 10,000 titles and 500,000 marks (set based SQL) | 1.5 s | none |
| An indexed page, 95th percentile over the 167 pages of the table, each of the eight sorts in both directions | 0.8 to 1.1 ms | 5 ms |
| The Continue row, median of thirty calls | 2.5 ms (the design measured 0.2 ms on an in memory database) | 5 ms |
| The source pills, median of thirty calls | 0.9 ms | 5 ms |
| The first page of the Library holder, from opening it to 60 cards, best of five | 7 ms | 50 ms |
| Scrolling to the end, 166 `LoadMore` steps, the whole scroll | 220 ms | 3 s |
| A `LoadMore` step, 95th percentile | 1.7 ms | 25 ms |
| 1,000 selected titles marked unread in one call (500,000 marks deleted) | 180 ms | 15 s |
| A pull to refresh over 10,000 titles with nothing new | 2.8 s | 6 s, a guard (below) |
| The same check when every title gained a chapter | 4.6 s | 10 s, a guard (below) |

After every flow that writes, the test recomputes the read count, the unread count, the last read time and the progress of every
title from the marks and the history in SQL (`inconsistentTitles`), and the answer is zero.

### The database the test runs on

The flows of `integration` run on a database file in a temporary folder, opened by `createFileDriver`, and not on the in memory
database the JVM driver offers. With real threads the in memory driver shares one connection between them, and a change
notification of a commit can be lost: three saves from three series pages left the Library showing one title. A file under WAL
gives each thread its own connection, as Android and Apple do, and every notification arrived. The in memory driver is still
right for the single threaded tests of the data layer.

### The update check

Design section 11 budgets the runner at 500 ms for 10,000 candidates through the partition and the lanes against a fake library.
Against the real database the same check takes 2.8 s when nothing is new and 4.6 s when every title gained a chapter, and most
of it is the writes: results are applied in batches of eight titles, which is 1,250 transactions, and one transaction costs
about 1.4 ms even for eight rows. Applying the same 10,000 observations through the store took

| Titles per transaction | Time |
| --- | --- |
| 8 (what the runner does) | 1.70 s |
| 100 | 0.22 s |
| 1,000 | 0.13 s |

So the budget of the design is met by the runner and not by the database behind it, and the test holds the whole check to 6 s and
10 s as a guard against a regression. That is a deviation from the figure of the design, and the follow up below removes it.
The follow up is to flush every hundred titles (`UpdateLimits.flushEvery`, a change in `feature/library`): a check cut short by
its deadline would then keep a hundred titles less, and a check of 10,000 titles would cost a fraction of a second of writes.
A commit on a phone is likely to cost more than it does here, so the figure there is likely larger; the device run will say.

The Library, while it is started, asks the database for the counts of its rail again after every commit. The refresh of its
pages is held to once every 500 ms, the counts are not, so a check of 10,000 titles makes an open Library run three count
queries 1,250 times: the count of titles (0.7 ms), the titles on no shelf (1.2 ms, it looks at every title) and the shelves with
their counts (2.3 ms), about 4 ms of reading for every commit. The scale test puts the
Library away with `ScreenStopped` before it measures the check, for a second reason: this JVM driver keeps a connection for each
thread, and when the machine is busy (the test was run with eight busy loops beside it) a batch can lose its snapshot to
`SQLITE_BUSY`, which the runner reports as "could not save a batch of results" and goes on. The titles in that batch are asked
again at the next check, because they keep their old check time. The drivers of the devices write through one connection and do
not do this, but the count queries after each commit are real there, and are the second thing the device run of a check should look at.

## The database for the device check

`scripts/seed-library-db.sh` writes the same database the scale test uses, with `sqlite3` and the three migration files, so the
schema is the one the app derives and the user version is the number of migrations plus one:

```bash
scripts/seed-library-db.sh --out library-seed.db        # 10,000 titles, 1,000 read to the end, 500,000 marks, ten sources
scripts/seed-library-db.sh --help                       # the options: --titles, --sources, --read-per-hundred, --chapters
```

It takes about two seconds and writes a 20 MB file. The titles are on sources `s0` to `s9`, none of which is installed, which
the Library does not mind: a card of a source that is not installed is drawn, and opening it says so. The statuses are Hiatus for
200 titles (the rare status), Completed for 1,400 and Ongoing for the rest, one title in ten is a novel, and none has a rating,
so the content rules show them all to a reader who is signed out. `SeededDatabaseTest` runs the script, compares its rows with
the Kotlin seeder of the scale test, recomputes the maintained columns, and opens the file with the app's own driver and the
Library holder.

## The deep page check

Design section 20, item 4. It reads, on the Honor phone, the two things the JVM cannot: whether the scroll drops frames, and how
long the page query takes on Android's SQLite and storage. The budgets are the page query at 5 ms at the 95th percentile for an
indexed page and at 25 ms for a filtered one, and no janky frame.

**A Macrobenchmark is not the instrument.** It measures the `benchmark` build, which is not debuggable, and `run-as` cannot push a
database into a build that is not debuggable. The check uses the debug build, which is slower than the one users get, so a figure
that passes here should pass there.

### Set up

The commands below run from the repository root with one phone attached (`adb devices` lists exactly one, or `ANDROID_SERIAL`
names it), unlocked, the screen on and kept on (`adb shell svc power stayon usb`), charged, Battery Saver off. The install is a
heavy build (design section 16.3), so it runs under the lock with the Gradle prefix.

```bash
PKG=moe.boundless.kmp

# 1. The debug build, started once so the app has a data folder, then stopped.
./gradlew :androidApp:installDebug
adb shell am start -n $PKG/.MainActivity && sleep 5 && adb shell am force-stop $PKG

# 2. Seed the file and put it where the app's driver opens it. run-as works because the build is debuggable. The user version
#    in the file is the app's, so the driver neither migrates nor recreates it.
scripts/seed-library-db.sh --out library-seed.db
adb push library-seed.db /data/local/tmp/boundless.db
adb shell run-as $PKG sh -c 'mkdir -p databases && cp /data/local/tmp/boundless.db databases/boundless.db && rm -f databases/boundless.db-wal databases/boundless.db-shm'
adb shell rm /data/local/tmp/boundless.db

# 3. Start the app. The Library is the first tab and shows 10,000 titles.
adb shell am start -n $PKG/.MainActivity
```

The helpers below find a node by its resource id, which the shell exposes from the test tags of `LibraryTags.kt`, and refuse to
tap unless the app is in front. They are the same targeting the other procedures use: a dump, not fixed coordinates.

```bash
size=$(adb shell wm size | tail -1 | sed 's/.*: //'); W=${size%x*}; H=${size#*x}
in_front() { adb shell dumpsys window | grep -q "mCurrentFocus.*$PKG"; }
tap_id() {
  in_front || { echo "the app is not in front" >&2; return 1; }
  adb shell uiautomator dump /sdcard/window.xml > /dev/null
  box=$(adb shell cat /sdcard/window.xml | perl -pe 's/></>\n</g' | grep "resource-id=\"$1\"" | head -1 \
    | perl -ne 'print "$1 $2 $3 $4" if /bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/')
  [ -n "$box" ] || { echo "no node $1" >&2; return 1; }
  set -- $box
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}
# Scrolls the grid until two rounds of 40 swipes show the same cards, which is the end of the library.
scroll_to_end() {
  prev=
  while :; do
    adb shell "i=0; while [ \$i -lt 40 ]; do input swipe $((W/2)) $((H*8/10)) $((W/2)) $((H*2/10)) 120; i=\$((i+1)); done"
    adb shell uiautomator dump /sdcard/window.xml > /dev/null
    now=$(adb shell cat /sdcard/window.xml | grep -o 'resource-id="library_card_[^"]*"' | sort | tr '\n' ' ')
    [ "$now" = "$prev" ] && break
    prev=$now
  done
}
scroll_to_top() { adb shell "i=0; while [ \$i -lt 40 ]; do input swipe $((W/2)) $((H*2/10)) $((W/2)) $((H*8/10)) 80; i=\$((i+1)); done"; }
```

### One scroll

For each case below, put the Library in the state the case names, then run this. `gfxinfo` is reset first, the trace covers the
scroll only, and both are read afterwards.

```bash
# Perfetto: the app's own spans need the app's name in atrace_apps. 120 s is more than a scroll to the end takes.
cat > library-trace.cfg <<'EOF'
buffers: { size_kb: 65536 fill_policy: DISCARD }
data_sources: {
  config {
    name: "linux.ftrace"
    ftrace_config {
      ftrace_events: "sched/sched_switch"
      atrace_categories: "view"
      atrace_apps: "moe.boundless.kmp"
    }
  }
}
duration_ms: 120000
EOF
adb shell dumpsys gfxinfo $PKG reset
adb shell "perfetto -c - --txt -o /data/misc/perfetto-traces/library.pftrace" < library-trace.cfg &
sleep 3
scroll_to_end
adb shell pkill perfetto; wait
adb shell dumpsys gfxinfo $PKG > gfxinfo.txt
adb pull /data/misc/perfetto-traces/library.pftrace library.pftrace
grep -E "Total frames rendered|Janky frames|50th|90th|95th|99th" gfxinfo.txt
```

The slices: `screen.library.page` is one page of the Library, from the request to the cards in the state (the first page of a
visit is `screen.library.load`). It holds the store read and the mapping, so it is above the query alone, and a page that passes
here has a query that passes. With `trace_processor_shell` (from <https://get.perfetto.dev/trace_processor>):

```bash
cat > pages.sql <<'EOF'
SELECT COUNT(*) AS pages,
       ROUND(AVG(dur) / 1e6, 2) AS mean_ms,
       ROUND(MAX(dur) / 1e6, 2) AS max_ms,
       ROUND((SELECT dur FROM slice WHERE name = 'screen.library.page' ORDER BY dur
              LIMIT 1 OFFSET (SELECT CAST(COUNT(*) * 0.95 AS INT) - 1 FROM slice WHERE name = 'screen.library.page')) / 1e6, 2) AS p95_ms
FROM slice WHERE name = 'screen.library.page';
EOF
trace_processor_shell -q pages.sql library.pftrace
```

If the query returns no row, the app's spans are not in the trace: check that `atrace_apps` names the package of the build and that
the build is the debug one.

### The cases

Eleven scrolls, each from the top and each to the end.

| Case | How to put the Library in it |
| --- | --- |
| The eight sorts, one scroll each: Title, Date added, Last read, Chapter count, Tracker score, Latest updated, Unread count, New chapters | `tap_id library_sort_button`, then `tap_id library_sort_<key>` (`library_sort_title`, `library_sort_dateadded`, `library_sort_lastread`, `library_sort_chaptercount`, `library_sort_trackerscore`, `library_sort_latestupdated`, `library_sort_unreadcount`, `library_sort_newchapters`), then `tap_id library_sort_descending` for the descending direction, close the sheet and `scroll_to_top` |
| The Unread chip (9,000 of the titles), under the Title sort | `tap_id library_chip_unread` |
| A rare status, Hiatus (200 titles, one in fifty), under the Title sort | `tap_id library_filter_button`, then `tap_id library_filter_status_hiatus` and `tap_id library_filter_done` |
| One source (1,000 titles), under the Title sort | `tap_id library_filter_button`, then `tap_id library_filter_source_s3` and `tap_id library_filter_done` |

Clear a filter with `tap_id library_filter_clear` in the sheet before the next case. Each scroll gives one `gfxinfo.txt` and one
trace: keep them, named for the case.

### Reading it

- **Janky frames.** `Janky frames: 0` for the scroll. The debug build is slower than the release build the users get, so a
  few janky frames here are read against the release build with the `benchmark` type before they are called a defect; the
  `ScrollBenchmark` of [benchmarks.md](benchmarks.md) is the measurement of the release build for the feed grid, and the Library
  has no benchmark of its own yet.
- **The page slices.** The 95th percentile of `screen.library.page` is at most 5 ms for the sort cases and at most 25 ms for the
  three filter cases. The Unread chip and a rare status read many rows before they have a page (design 7.2), which is why their
  budget is larger.
- **If a sort is slower.** Android 8 ships SQLite 3.18, which may run a row value comparison as a range and a sort. The page
  builder probes its own plan once and falls back to the portable form (design 7.4), so a slow sort on a phone that old is the
  portable form being slow, or the probe choosing wrongly. Force the portable form for a build (the probe in `SqlLibraryPages`
  answers `Portable`), scroll again and compare. Report both traces.

## Start up with WorkManager

WorkManager initializes before the first frame, from the `androidx.startup` provider, and ADR 0008 budgets cold start at 500 ms
with the Library as the first content (design section 20, item 8, risk 13). The comparison is `StartupBenchmark#coldStart[profile]`
on the build as it is, then on the same build with the initializer removed. The rule: a median more than 25 ms slower with the
initializer means on demand initialization, scheduled after the first frame, in a follow up.

The builds are heavy builds under the lock, the phone is prepared as in [benchmarks.md](benchmarks.md), and the profile must be
installed (`coldStart[profile]` fails and says so when it is not).

```bash
# 1. As it is. Three runs, because the median of ten starts moves by a few milliseconds between runs.
for run in 1 2 3; do
  ./gradlew :benchmark:connectedBenchmarkAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=macrobenchmark \
    -Pandroid.testInstrumentationRunnerArguments.class='moe.boundless.kmp.benchmark.StartupBenchmark#coldStart'
  cp -r benchmark/build/outputs/connected_android_test_additional_output "with-initializer-$run"
done
```

For the second build, add this to `androidApp/src/benchmark/AndroidManifest.xml` inside `<application>`, next to `profileable`.
It is merged into the `benchmark` build and no other, and **it is never committed**: `git checkout androidApp/src/benchmark/AndroidManifest.xml`
puts the file back.

```xml
<provider
    android:name="androidx.startup.InitializationProvider"
    android:authorities="${applicationId}.androidx-startup"
    android:exported="false"
    tools:node="merge">
    <meta-data
        android:name="androidx.work.WorkManagerInitializer"
        android:value="androidx.startup"
        tools:node="remove" />
</provider>
```

Then run the loop again, copying to `without-initializer-$run`, and check the merged manifest of the second build has no
`WorkManagerInitializer` (`grep -c WorkManagerInitializer androidApp/build/intermediates/merged_manifests/benchmark/processBenchmarkManifest/AndroidManifest.xml`
prints 0; with the first build it prints 1). Compare the median `timeToInitialDisplayMs` of the `[profile]` row, the median of the
three runs of each build.

The build without the initializer is for this measurement only. `BoundlessApplication` is not a `Configuration.Provider`, so
`WorkManager.getInstance` throws in it: `LibraryUpdateScheduling` catches the failure and writes it to the error log, the app
starts, and the periodic job is not scheduled. That is the cost the comparison must not include, and it is why the follow up, if
the rule asks for it, is on demand initialization (a `Configuration.Provider` on the application and the provider entry removed
for good), and not the removal alone.

## Results

Fill in each line with the date and the device.

| Check | Value | Device and fold state | Date |
| --- | --- | --- | --- |
| Janky frames, Title sort, scroll to the end | not run | | |
| Janky frames, the other seven sorts | not run | | |
| Janky frames, the Unread chip, a rare status, one source | not run | | |
| `screen.library.page` p95, the eight sorts | not run | | |
| `screen.library.page` p95, the Unread chip | not run | | |
| `screen.library.page` p95, a rare status | not run | | |
| `screen.library.page` p95, one source | not run | | |
| `coldStart[profile]` median, with the initializer | not run | | |
| `coldStart[profile]` median, without it | not run | | |
| The difference, and whether it is over 25 ms | not run | | |
