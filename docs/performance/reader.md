# Reader performance

The budgets of the reader and where each one is held (ADR 0008, ADR 0016, ADR 0017, reader design sections 6, 15 and 16). The
shared half runs on the JVM with the rest of the tests and is asserted by the build. The native half (decoding, scroll frames,
memory with the pictures on screen, text measuring) is measured on a device by the benchmark module on Android and by hosted
XCTest on Apple, and has a document of its own:

- [reader-android.md](reader-android.md): the Macrobenchmark entries, the fixture source, the budgets and the device list.
- [reader-apple.md](reader-apple.md): the XCTest `measure` entries, the budgets as constants, Instruments for hitches and
  battery, and the Mac by hand.

**What has run.** The shared budgets and the scale tests below run on every `:integration:jvmTest` and `:feature:reader:jvmTest`.
Nothing native has run on a device: the figures of the two documents above are the orchestrator's first run.

## What is checked where

| Budget | Held by | Runs on |
| --- | --- | --- |
| The arithmetic between a gesture and the platform's draw: strip geometry, chapter list, pagination, reflow, mark placement, settings document, a 500 chapter open | `ReaderBudgetTest` in `feature/reader`, over fakes | JVM, and the native test binary with the budgets scaled |
| The same work at the size of the design, over the real database, real QuickJS and the real stores | `ReaderScaleTest` in `integration` | JVM |
| What a reader writes while it is open: the position after the delay, the read mark, the reading time | the flows of `integration/.../reader`, listed below | JVM |
| Time to the first page, strip scroll frames, memory after 200 pages and after closing, the novel's first page, the cost of auto scroll | the native entries | a device |

[`scaledBudget`](../../data/testing/src/commonMain/kotlin/moe/boundless/data/testing/PerfBudget.kt) stretches every figure for the
Kotlin/Native test binary, which is an unoptimized build, and `BOUNDLESS_PERF_SLACK` loosens them by a whole number on a machine
that is busy with other builds. A figure that is a measurement is taken after a warm up, so the JIT is not in it.

## The shared budgets

From `ReaderBudgetTest`. Each is a ceiling, not a target.

| What | Budget |
| --- | --- |
| A 500 page strip laid out and 10,000 offset lookups | 10 ms |
| A chapter list of 2,000 chapters sorted, filtered and skipped | 40 ms |
| A 200,000 character chapter paginated from measured lines | 50 ms |
| The reflow map of that chapter to a new layout | 5 ms |
| 500 marks placed in 300 paragraphs | 200 ms |
| The whole settings document encoded and decoded | 10 ms |
| A chapter of a 500 chapter title opened into 200 pages, state built | 100 ms |

Each shared task adds the budget of what it writes beside its own tests: 200 progress events cause one write per four seconds
(`SessionControllerProgressTest`, `ComicFlowProgressTest`, `NovelViewportTest`), a fling sends at most one report in fifty
milliseconds (`ViewportRulesTest`), the preload gate never runs more than its limit (`PreloadGateTest`), and the page window never
names more than Cache Ahead and the tier allow (`ReaderNavigationRulesTest`, `ComicFlowCacheAheadTest`).

## The scale tests over the real stores

`ReaderScaleTest` opens the real reader through Koin over the production database, preferences, source runtime and QuickJS. Only
the network (a fake site serving JSON), the clock, the page warmer and the platform's text measuring are replaced. Figures of the
first run on the development Mac, JVM 17, after a warm up (the machine was otherwise idle):

| Case | What is measured | Budget | Measured |
| --- | --- | --- | --- |
| A title of 2,000 chapters, 1,000 of them read | The reader opened at chapter 1,500 until its pages are on screen: the title, the chapter list, the read marks, the saved position, the pages | 400 ms | 27 to 31 ms |
| A chapter of 200 pages | The reader goes through it a page at a time. After every tenth page the warms asked for are checked | No page past the next eight, each page asked for once, at most four warms at once | Pages 2 to 200, once each, four at once at most |
| A novel chapter of 200,000 characters, 5,000 marks | The pagination from measured lines, then the placement of all 5,000 marks of the title's cap in 1,000 paragraphs | 50 ms and 1,500 ms | 2 ms and 540 to 570 ms |

Notes on the figures:

- **The open** includes the first call of the source for a title it has not seen, but not loading the script engine, which the test
  does once before it measures (the first open of a source in a process pays it, and `ReaderOpenBenchmark` measures that).
- **The window** is `PageWindow.warmAhead`: the next 8 pages for the default Cache Ahead of Standard, and never the page on
  screen, which the platform decodes itself. A scrambled page is never warmed (ADR 0016), which `ReaderOpenFlowTest` pins.
- **The marks** are placed the way the renderer places them, by `MarkAnchors.place` over the paragraphs the holder published. The
  test also checks that the holder put all 5,000 marks into the text after the first layout report, as the renderer relies on.
  Adding the 5,000 marks to the real table one by one took 4 to 5 seconds, which is about 1 ms a mark and is not a budget: a person
  adds a mark at a time.
- The placement budget is the one number here the design did not set. It is about three times the measured figure, so a slower
  machine passes and a change that makes the placement scan the text again for every mark does not.

## The flows

The end to end flows are in `integration/src/jvmTest/kotlin/moe/boundless/integration/reader`. The reader is opened as a view
opens it, `ReaderViewModel` from Koin with the chapter as its one parameter, and a test plays the renderer: it sends the viewport
reports, the decoded pages and the selections a renderer sends, with numbers it chooses. The source is a short script on real
QuickJS that passes JSON through, so a test decides what a site answers.

| Class | What it proves |
| --- | --- |
| `ReaderOpenFlowTest` | A chapter opened from a series page arrives as image references; the dock and the title; a scrambled source flags its references and Cache Ahead leaves them alone; a chapter the source lost, a source that is not installed, a title the rules hide; a chapter that fails and Retry; an empty and a locked chapter; the load span ends at the first decoded page, once |
| `ReaderProgressFlowTest` | The row at once; a resume keeps its saved position instead of writing 0, and closing while the chapter loads never overwrites it; the position four seconds after the movement, and the Library card follows; stopping the screen writes at once; one write for a flood of reports; finishing a chapter marks it read and the next chapter resumes, also by turning past the last page of a paged chapter; incognito and Always Incognito write no history (the read mark is still written); a read that stops and an entry cleared at once keeps its last position and its time; a mature title carries its rating and the Library and History hide it signed out |
| `ReaderComicFlowTest` | A one page chapter in Auto Advance, and as the last chapter; a paged position reopens on the same cell; a long strip at the same share; the next chapter asked for ahead once; Skip Read Chapters over real read marks; Hide Read from the chapter sheet reaches the series page; Mark Read Up To Here |
| `ReaderSettingsFlowTest` | Settings written by the Reading screen reach an open comic and novel reader; the quick sheet's reading mode is the source's; the Incognito Mode row pauses and resumes the history row; the selection offer's Turn On and Not Now |
| `ReaderNovelFlowTest` | A highlight made on a page of a fake measured pagination reaches the real marks table in the look chosen on the Reading screen; a larger type reflows the pages while the mark and the reader's place stay on the same character; the chapter comes back at the share of characters it was left at; the position on a timer and Next recording the chapter finished; notes, bookmarks, edits and removals; the marks of other chapters and titles stay out of the text and a mark whose text is gone is kept |
| `ReaderFeatureGraphTest` | Every state holder and store of the reader resolves in the full app graph, the platform seams have their quiet defaults, and an app's own replaces them |
| `NovelFontFilesTest` | The 14 `NovelFont` entries against the 13 font files of the Android resources and the 13 of the Apple folder |
| `ReaderScaleTest` | The three cases above |

Run them with the rest of the module, or alone:

```bash
./gradlew :integration:jvmTest --tests 'moe.boundless.integration.reader.*'
```

A test waits for a state in real time, because the work runs on real threads, and the figures above are printed on lines that start
with `SCALE`.

## What remains for a device

The checks of section 20 of the [reader design](../design/reader.md) that no JVM test can make, in the order of that list. The
automated half of the checklist (the `jvmTest` of every module, the native compile, build lines 1, 3 and 4, the stability and lazy
item gates and the R8 build) is what this task ran.

1. **Android phone** (the Honor daily phone is never uninstalled): open a chapter from the series page, the Library, History and
   Continue; the long strip over 200 pages with pinch, double tap, pan handoff and zoom out below 1; a 900 by 16000 page; a
   scrambled chapter; a page that fails and Retry; paged left to right, right to left and vertical with every tap preset and a custom
   grid; volume keys on and off; a hardware keyboard attached with the strip open, which must not restart the activity; rotation lock,
   immersive mode and a cutout; Keep Screen On; the four navigation modes; Skip Read Chapters; incognito from the quick sheet; kill
   the app with the reader open and reopen it; the notification shade in immersive mode leaving no black gap; the memory back within
   50 MB after closing.
2. **Tablet, fold and e-ink**: the strip column, the dock width, the chapter sheet as a side sheet, the flash on a page turn.
3. **iPhone and iPad**: the same list without the volume keys, plus the Dynamic Island, the home indicator, Low Power Mode,
   orientation, the strip under the zoom container, Stage Manager and split view resizing, the keyboard shortcuts and the sheets as
   popovers.
4. **Mac** (the AppKit renderers have no test bundle, so this is the whole check): the Reader menu and its enabled state, trackpad
   pinch and smart magnify, the long strip under magnification, the paged swipe and arrow keys, the wheel, right click page actions,
   hover edges, Cmd keys, native full screen, the display sleep assertion, the battery on a laptop, the novel selection menu and share
   card, and the memory near its start after closing.
5. **Novels**: scroll and paged, every one of the fourteen faces, every size and margin change keeping the place, a rotation,
   highlight, note, bookmark, find, share as card, the auto dark page, e-ink, resume across devices.
6. **Settings**: every row round trips; a Flutter `reading_preferences_store_v1` document imported by hand reads as the same
   settings and writes back the same keys.
7. **Performance**: the Macrobenchmark entries and the Apple performance tests on the reference devices, the baseline committed, and
   Instruments for the strip session (allocations, hitches, thermal), the memory after the reader is closed, and the same numbers on
   the Mac by hand.
