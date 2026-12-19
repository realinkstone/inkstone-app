# Reader: comics and novels

How a reader opens a chapter, reads a comic as a long strip or in pages, reads a novel scrolling or in pages, changes how that
looks, and leaves a trace in the history and the read marks, on Android, iPhone, iPad and Mac. It also holds the reading
settings, the novel notes, highlights and bookmarks, and the chapter sheets. This is the design, the contracts that are already in
the code, and the split of the work.

Reference: the Flutter app in `boundless-wt/onboarding`: `lib/screens/reader` (both reader screens and every part of their chrome),
`lib/widgets/reader`, `lib/widgets/sheets` (chapter sheet, Pages grid, marks, excerpts), `lib/widgets/settings` (the reading
setting rows and the quick sheet), `lib/screens/settings/library/reading_settings_*`, `lib/state/preferences` (comic, novel
and reading preference stores, tap grid, floating buttons, key direction), `lib/state/library/novel_marks_store.dart`,
`lib/services/reader`, `lib/services/page_rendering`, `lib/services/performance/device_profile.dart`, `lib/utils/reading_clock.dart`,
`lib/platform/macos/mac_reader_*`, and the tests under `test` for those. Decision records: [ADR 0001](../adr/0001-native-ui-on-a-shared-kotlin-core.md),
[ADR 0004](../adr/0004-state-and-presentation.md), [ADR 0008](../adr/0008-performance.md), [ADR 0009](../adr/0009-design-system-and-liquid-glass.md),
[ADR 0011](../adr/0011-image-pipeline.md), [ADR 0013](../adr/0013-library-data-model.md),
[ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md), and the two this slice adds:
[ADR 0016](../adr/0016-comics-renderer-technology.md) (the comics renderer) and [ADR 0017](../adr/0017-novel-text-layout.md) (novel text
layout). Rules this design obeys: [ARCHITECTURE.md](../../ARCHITECTURE.md). The conventions of the library design (its sections 4
and 17.2 to 17.5: presentation, worktrees, the heavy build lock, sanctioned edits, task rules) apply here unchanged; this document
repeats the commands where a task needs them.

## 1. What is built and what is not

The architect built the shared contract of the reader in the baseline, with tests that are green on the JVM. Nothing below is
compiled for Android or Apple yet; the pre flight of 17.2 does that.

| Built in the baseline (design phase) | Where |
| --- | --- |
| Every enum and rule of the readers: reading modes, tap zones and the 3 by 3 grid, chapter navigation settings and the pull thresholds, floating buttons, hardware key map, e-ink refresh, progress cadence, the chapter list rules, the strip geometry, the zoom arithmetic, webtoon detection, colour filter stages, border crop and background sampling over a tiny `PixelGrid`, budgets per tier and the default disk cache of the reader, the decode plan, the network policy, the labels, the paged position rule (`PagedProgress`), the strip scroll share, the marks sheet's tabs, sort and search (`MarksArrangement`), the text and size rules of the share card (`ExcerptCard`) and the thumbnail options of the Pages tab (`PageThumbSize`, `PageThumbAspect`) | `core/model/.../reader` |
| The comic and novel settings (every key, default and normalisation of the Flutter stores) and the aggregate with the source and title overrides | `core/model/.../reader/ComicReaderSettings.kt`, `NovelReaderSettings.kt`, `ReaderSettings.kt` |
| Novel text: paragraph splitting, pagination in character offsets over a `ParagraphMeasurer`, anchors, reflow, resume, mark anchors, find, decorations | `core/model/.../reader/novel` |
| The stored settings document, byte compatible with `reading_preferences_store_v1`, lenient reading, and the DataStore store (the document is split into a facade, a reader and a writer) | `core/preferences/.../reader` |
| The notes, highlights and bookmarks table (migration 4) and `NovelMarks` over it, with the fake | `core/database` (`4.sqm`, `NovelMarkEntity.sq`), `data/reader`, `data/testing` |
| `ChapterContent.scrambled`, the three trace names of the reader, the two thumbnail options of `ChapterListPreferences` (the series page's merged contract, extended in the baseline) | `core/model`, `core/tracing`, `core/preferences`, `data/testing` |
| The feature module: state and events, the holder with opening, body loading (a completed download first), settings collection beside the first load, the chrome auto hide (`ChromeDriver`) and the `ChromeControl` the controllers use, the first load span that ends at the first decoded page or the first laid out novel page, a destroy hook that lets the parts finish a pending write after the screen's scope is gone, the routing of `Retry` and of the events every controller sees, the six controller stubs, the opener and `ChapterPagesLoader`, the sheet states (the chapter sheet with its Pages tab, the marks sheet with the title's chapters, the Share as Card request), the shared rules (key map, chapter navigator, transitions, page window with `canWarm`, reading clock, progress tracker, preload gate, battery probe, `WindowPlan`, the window reapply rule, the viewport report rules with the offset interval, the landing place, the novel selection rules), the platform seams with defaults (`ReaderDevice` says whether volume keys exist) and the seams of other slices (including the downloaded pages), the Reading settings holder with an explicit surface, the quick sheet's Rotation and Privacy (Incognito Mode) sections and a first slice of the row tables, the Koin module | `feature/reader` |
| Budget tests for the shared parts | `feature/reader/.../ReaderBudgetTest.kt`, `core/model/.../ReaderMiscTest.kt` |
| The reader's model packages in the Compose stability list | `androidApp/compose-stability.conf` |
| The layout rows of the two new modules and the carve out sentence for `data/testing` (it now also uses `data/reader`), as CONTRIBUTING's "Adding a module" asks | `README.md`, `ARCHITECTURE.md` |

| Not built (the tasks of 17) | Task |
| --- | --- |
| The scrambled flag from the source's reply | `reader-source-gateway` |
| Chapter stepping, completion, progress and history writes, reading time, presence seams | `reader-session` |
| Taps, keys, zoom commands, auto scroll, floating buttons, reading mode actions | `reader-comic-input` |
| Viewport to progress, the four navigation modes, preloading, Cache Ahead, webtoon detection | `reader-comic-flow` |
| Novel viewport and progress, Find in Chapter, edge navigation | `reader-novel-vm` |
| Highlights, notes, bookmarks, the marks sheet state, Share as Card | `reader-novel-marks` |
| The chapter sheet with its Pages tab, jump to page, page actions, Mark Read Up To Here | `reader-sheets-vm` |
| The complete row tables of the settings pages, the editors | `reader-settings-vm` |
| The Android and iPhone and iPad renderers, the chrome, the sheets, the settings screens, the wiring | the Android and Apple tasks |
| The AppKit renderers, keys, window, battery and keep awake of the Mac | `apple-reader-mac` |
| End to end flows, graph resolution, scale tests, final documents | `reader-integration` |

Built after the first cut: the dual page spread, split double pages and Separate First Page on Android and on iPhone and iPad
(section 5.3a), and smooth mouse wheel scrolling of the long strip on Android (the system glides a wheel on iPad and the Mac).
Later slices, with a tracker row each and no code: page curl, the spine overlay, Share Page (the page actions row is shown disabled),
the safety lease (its "On for this title because ..." line on the Incognito Mode row)
and parental reading hours (a gate seam), and the comments of a chapter (a destination the comments slice answers). Translation
and upscaling get a tracker row and no new seam either, because the contract already names where they would plug in: a translated
novel arrives as other paragraphs of the body, an upscaled chapter through `DownloadedPages` (it answers with the `file` references of the
upscaled copy), and the stored `upscaleWebtoonPages` key exists.

## 2. Decisions at a glance

| Decision | Choice | Why |
| --- | --- | --- |
| Where the line between shared and native falls | Shared Kotlin owns every decision that must be the same on both platforms (what a tap does, what a key does, when to change chapter, what to prefetch, what to write to history, how a page break is chosen, where a mark sits). Native code owns pixels, scroll physics, decoding and text measuring. | A decision tested once on the JVM is one fewer behavior to keep equal on two renderers. |
| One holder per reader | `ReaderViewModel` is the state holder of both readers, with six controllers behind it. Which reader runs is `ReaderUiState.kind`. | The chrome, the chapter stepping, the progress, the sheets and the settings are the same for a comic and a novel. |
| Controllers, not one big file | `SessionController`, `ComicInputController`, `ComicFlowController`, `NovelController`, `NovelMarksController`, `SheetsController`, each owned by one task, offered every event in turn through `ReaderHost`. | Tasks run two at a time and must not share a file. |
| Renderer technology | iPhone and iPad: UIKit hosted in SwiftUI, Liquid Glass chrome. Mac: AppKit hosted in SwiftUI (`NSScrollView` with magnification, `NSCollectionView`, TextKit 2 `NSTextView`) behind the same events and commands, because `BoundlessMac` is a native macOS target with no UIKit. Android: `RecyclerView` plus a zoom layer, Compose Material 3 chrome. | ADR 0016. |
| Files on Apple | A file imports one UI framework at most and is wrapped whole in `#if canImport(UIKit)` or `#if os(macOS)`; the logic lives in files that import neither, so the other target compiles it and the iOS test bundle tests it. | The Mac target compiles all of `Shared/Sources` and has no test bundle. |
| State that stays in the renderer | The zoom scale (and so the zoom buttons) and the live pull hint with its haptic tick. | They change every frame while a finger moves; a round trip through the holder would lag the finger. The holder gets only what it must decide: a release, a key, a tap. |
| Text layout | TextKit 2 and `StaticLayout` behind `ParagraphMeasurer`; pagination, anchors and progress in character offsets. | ADR 0017. |
| Pictures | A page is an `ImageRef` in state; bytes never pass through Kotlin, with one bounded exception: on the scrambled path the loader reads the page's body and hands it to `ImageDescrambleGateway`, off the main thread and traced `image.descramble`, and decodes what comes back (ADR 0016, 0011). That path writes nothing to the disk cache, so a scrambled page is never warmed and its tile source is in memory. | ADR 0008, 0011, 0016. |
| Navigation | The reader is a pushed full screen destination over the shell (ADR 0015). One route, `OpenChapter(ChapterRef)`, from the series page, the Library, History and Continue Reading; the reader resolves where to start itself (`ReaderOpener`, `ResumeResolver`'s data). | The destination carries no position (section 18). |
| Settings | One stored JSON document with the Flutter keys; the pages are data (`SettingRow` tables) drawn by four plain rows (switch, slider, picker, button) and two editors (tap grid, pinned buttons) per platform. | Eighty rows written once, tested once. |
| The reader's caches | A process scoped holder per platform (`ReaderLoaders` on Android, `ReaderPipelines` on Apple) hands the open reader's own loader or pipeline to its route by a lease and to the Koin bound page warmer by `current`; the warmer does nothing when no reader is open. | The warmer is bound once for the process and the route's loader is made per route: only a holder connects them (6.3). |
| Idle cost | Nothing runs per frame or per second while the reader is still. The timers that exist are single delayed tasks: the progress write (armed by movement), the chrome hide (armed while the controls show), the reading time credit (every 2 minutes while the reader is in front) and, only while the info bar shows the clock, one tick at the minute. | Battery (ADR 0008). |
| Incognito | Session switch or the source's Always Incognito: no history row, no reading time, no presence; read marks and novel marks are still written. The session switch is flipped by the Privacy row of the quick settings sheet (`IncognitoSession.set`, never the reading settings), and a source that forces it shows the row on and locked. | The Flutter rule (`shouldRecordHistory`) and its sheet row (`_incognitoSection`). |
| Glass | Allowed on the chrome; never under an opacity or fade. Visibility toggles and slides. | The owner's rule for v4 surfaces. |

## 3. Module layout

```text
core/model/.../reader/            pure rules and models (JVM tested)
core/model/.../reader/novel/      text, pagination, anchors, find, decorations, MarksArrangement, ExcerptCard
core/preferences/.../reader/      ReaderSettingsJson, ReaderPreferences, DataStoreReaderPreferences, readerPreferencesModule
core/database/                    migration 4, NovelMarkEntity.sq
data/reader/                      NovelMarks (contract), SqlNovelMarks, readerDataModule
data/testing/                     FakeReaderPreferences, FakeNovelMarks
feature/reader/
  ReaderUiState.kt  ReaderSheets.kt (the sheet states)  ReaderEvent.kt  ReaderViewModel.kt  ReaderStateEdits.kt  ReaderFeatureModule.kt
  open/        ReaderOpener (the one route into the reader), OpenedState, ChapterBodies, ChapterPagesLoader (a download first, then the source)
  rules/       ReaderKeys, ChapterNavigator, ChapterTransitions, ReaderOpening (with the landing place), PageWindow, ReadingClock,
               ChromeAutoHide, ProgressTracker, BatteryProbe, PreloadGate, WindowPlan (bars, cutout, keep awake, orientation),
               WindowReapply, ViewportRules (ViewportReport, ViewportProgress), NovelSelection
  platform/    PageWarmer, NetworkClassSource, ReaderDevice (the platform seams); ReaderSeams (what other slices plug in:
               ReadingPresence, HandoffPublisher, AccountProgressSink, TrackerSink, AutoDeleteSink, ReadingGate,
               DownloadedPages)
  session/     ReaderHost, ReaderServices, ReaderController, ChapterSteps, ProgressSink, ChromeControl, ChromeDriver, SessionController
  comic/       ComicInputController, ComicFlowController
  novel/       NovelController, NovelMarksController
  sheets/      SheetsController
  settings/    ReadingSettingsViewModel, ReadingSettingsUiState, SettingSpecs
```

The layer rule holds: `feature/reader` uses `core/*` and `data/sources`, `data/content`, `data/library` and `data/reader`, and no other
feature. What a platform module uses of `rules` is public (`KeyPress`, `ReaderKey`, `ReaderKeyMap`, `WindowPlan`, `WindowReapply`,
`WindowTrigger`, `ViewportReport`, `ReaderKind`, `NovelSelection`, `BatteryProbe`, `BatteryReading`); the rest of `rules` is
internal, and so are the services and the controllers. It does not use `feature/series` or `feature/history`: where the Library and History resolve a resume position with
`ResumeResolver`, the reader asks the position of the one chapter it was opened with (`ReadingHistory.positionOf`) and nothing
else. The native tasks use the module only through its state and events.

**Koin modules.** `readerPreferencesModule` (core/preferences), `readerDataModule` (data/reader), `readerFeatureModule`
(feature/reader). The feature module binds the three platform seams to quiet defaults (`NoPageWarmer`, `UnknownNetwork`,
`StandardDevice`); each app root lists its own module after it to replace them (`androidReaderModule`, `readerBridgeModule`). The
seams of other slices (`ReadingPresence`, `HandoffPublisher`, `AccountProgressSink`, `TrackerSink`, `AutoDeleteSink`,
`ReadingGate`, `DownloadedPages`) are looked up with `getOrNull` when the holder is made and default to nothing, so a later slice binds
its own and the reader needs no change.
`ReaderViewModel` takes one parameter, the `ChapterRef`, and `ReadingSettingsViewModel` takes the `ReadingSettingsKind` and an
optional `ReadingSettingsSurface` (`Page`, the default, or `QuickSheet(series)` for the sheet of an open reader). The settings holder
also reads the `IncognitoSession` (the sheet's Privacy row writes it) and the `InstalledSourceRepository` (the sheet looks up its
source's Always Incognito). Both factories are exercised by `ReaderFeatureModuleTest`.

**Database.** Migration 4 adds `novelMarkEntity` (primary key `sourceId, mangaId, id`; chapter, kind, quote, prefix, occurrence,
paragraph, progress, colour, style, note, two times) and two indexes. A title keeps at most 5000 marks and a note at most 5000
characters. Reading settings stay in DataStore as one JSON document, not in SQL: they are read as a whole by three screens and
written rarely.

## 4. Presentation conventions

The conventions of the library design (section 4) hold: a holder is a `ScreenViewModel<S, E>`; the state is a data class with
no function types; a one shot effect is a field with an id the view hands back (`NavHandled`, `MessageShown`, `CommandHandled`,
`ToastShown`, `LandingHandled`); a view holds no logic; text a source or an error supplied is shown as is and everything else is a
platform resource. What the reader adds:

- **`ReaderHost` and the controllers.** `ReaderViewModel` owns the state flow and the single lane (the default dispatcher limited to
  one coroutine at a time, so no controller needs a lock between two suspension points; a controller that suspends re-checks its
  generation or the chapter on screen when it resumes, because the lane orders steps, not the calls that span several). It answers the events of the chrome itself and offers every other event
  to the controllers in order until one returns true. A controller sees the holder only through `ReaderHost`: the chapter, the
  `ReaderServices` (opener, preferences, `ChapterListPreferences`, read marks, history and recorder, incognito, novel marks, the three
  platform seams, `ReaderSeams`, tracer, dispatchers), the settings in force, the open session, `update` for the state, and the helpers `toast`, `command`, `navigate`
  and `message` that mint their own ids. Controllers talk to each other through three interfaces on the host and nothing else:
  `ChapterSteps` (step, open, reload) and `ProgressSink` (moved, landed, finished, trustworthy), installed by `SessionController`,
  and `ChromeControl` (toggle, activity), installed by the holder because it owns the auto hide countdown. A controller that is
  not for the open kind returns false. Which controller answers which event is the table of section 17.9; three events (the
  screen starting, the screen stopping, a sheet closing) are offered to every controller, the rest stop at the first owner.
- **Commands.** The holder never moves a scroll view. It puts a `ReaderCommand` (turn a page, scroll a share of the viewport,
  show a page, scroll to a fraction, zoom step, reset zoom, a line step, a flash) in `ReaderUiState.command` with an id. The view
  performs it once and sends `CommandHandled(id)`. A second command before the first is acknowledged replaces it, which is what a
  held key wants.
- **Retry.** Before the reader is open (phase not Ready) `Retry` opens the title again. Once it is open `Retry` is offered to the
  controllers: the session reloads the chapter on screen, which stepping may have moved away from the route's, and the chrome and
  the dock stay.
- **Landing.** After a chapter opens, `ReaderLanding(id, chapterId, page, fraction)` inside `ComicBook` or `NovelText` says where
  to put the viewport once. The view sends `LandingHandled(id)` after it placed it; until then the progress tracker holds the
  resume position so an unlanded 0 never overwrites it (section 9).
- **Viewport events are coalesced, and report geometry.** A renderer sends `ComicViewport` or `NovelViewport` at most once per
  display frame, and whenever `ViewportReport.comicDue` (or `novelDue`) says so: something the holder decides on changed (the
  chapter, the page or the cell, the extent, the offset to a whole dp or point, or whether the last page has decoded). A change of
  the offset alone is sent at most once per 50 ms, and a last report goes out when the scroll comes to rest (`settled`), so a
  fling at 120 Hz crosses into the holder about twenty times a second and not every frame, and the last offset is never dropped;
  the decisions that read the offset use windows of 40 dp and more, not single frames. The first
  report of each chapter on screen is sent once its layout has settled, and each layout pass that changes the extent sends
  another. A chapter that fits its viewport (a one page chapter, a short strip, novel text that fits one screen or one page) never
  scrolls, so these two reports (extent 0, then `lastPageDecoded`) are everything the holder ever hears from it, and Auto Advance,
  Infinite Scroll, the lookahead and the end of the series all run from them (section 8.2). A renderer reports what it measured
  (cell and cell count, extent and offset), never a share of the chapter: the holder derives the progress with `ViewportProgress`
  (a paged position is `PagedProgress.fractionOf(cell, cellCount)`, a strip's `StripGeometry.scrollFraction(offset, extent)`, a
  novel's `ProseDocument.fractionOf`), so two platforms cannot write two numbers for one place. The holder publishes state only
  when a field a view draws changed (the `ReaderProgress`, the page, the chrome); a scroll at 120 Hz does not recompose the screen
  at 120 Hz.
- **Strings.** English text authored in shared code is limited to the `UserMessage` texts, the toasts the Flutter reader shows
  ("This is the first chapter.", "You're all caught up. No newer chapters yet.", "Skipped 2 read chapters", "Incognito: history
  paused" is a flag the view words), the default name printed on a share card (`ExcerptCard.DEFAULT_READER_NAME`, which is part of
  the image) and the short formats of `ReaderLabels` and `PullToChange.text` ("Ch. 3 of 40", "Page 5 of 20",
  "Battery about 55 percent, charging", "Pull for Chapter 31"), which are functions of numbers that both platforms must word alike;
  a platform that localises them later swaps one function. Every other label, title and hint of the chrome, the sheets and the
  settings is a platform resource.
- **Ids.** `IdSequence` per holder. Lists keyed in a view use the chapter id, the page index and the mark id; the fixture of every
  holder test that keys a list repeats an id where an id can repeat (a chapter id repeated in a source's list, two marks with the
  same quote).


## 5. Screens

Every screen is the state of `ReaderViewModel` (`ReaderUiState`) or of `ReadingSettingsViewModel` drawn natively. Each table row
is one element: the state it reads, the events it sends, what Android draws and what Apple draws. "Both" means the same thing in
the platform's own idiom. The leaf composables and views that the tasks write have the signatures of 17.8.

### 5.1 Opening the reader, and the screens that are not pages

The reader opens from the series page (a chapter row, Continue), the Library (Continue Reading on a card), History (a row), and the
shell's Continue Reading button and `boundless://continue` (the update notification lands on the Library, so no notification opens
a chapter). Each of them ends in an `OpenChapter(ChapterRef)` request, and the screen that owns the request maps it to the reader
route pushed over the tabs (ADR 0015). Not all of them end there today: the series page and the shell's Continue button and
link go through `ShellActions.openChapter` and the shell's request performer, but the Library and History screens and the
performer drop `OpenChapter` until this slice, so the wiring tasks add the one lambda or branch each (section 17.4 item 3). The
route carries three strings (`sourceId`, `mangaId`, `chapterId`) and nothing else, so a link can build it; a reader who stepped
to another chapter has the chapter on screen kept beside the route (section 13), so a process death returns to it.

| `ReaderPhase` / body | State | Shown | Events |
| --- | --- | --- | --- |
| Opening | `phase = Opening`, `title` null until known | Black page, the cover when known, the series title, a progress indicator. The chrome is up (close button only). | `Close` |
| Failed | `phase = Failed`, `error` | The error state of the app (kind icon, sentence) with Retry and Close. | `Retry`, `Close` |
| Blocked | `phase = Blocked` | "This title is hidden by your content settings." Close. Nothing from the title is shown. | `Close` |
| Source unavailable | `phase = SourceUnavailable` | "This source is not installed, is switched off, or is closed by the restricted content lock." Close. | `Close` |
| Chapter missing | `phase = ChapterMissing` | "This chapter is no longer listed by the source." with an Open Series action. | `Close`, `OpenSeries` |
| Body loading | `phase = Ready`, `body = Loading` | The cover and the chapter label under the chrome. | chrome events |
| Body failed | `body = Failed(error)` | Error state with Retry (a chapter that fails after the reader opened keeps the chrome and the dock). Retry reloads the chapter on screen, not the route's. | `Retry` |
| Locked | `body = Locked(unlockAt)` | A countdown to the unlock time, the chapter label; at zero it sends `Unlocked`, which reloads. | `Unlocked` |
| Empty | `body = Empty` | "This chapter has no pages." for a comic and "This chapter has no text." for a novel, with Retry. | `Retry` |
| Comic | `body = Comic(book)` | The comic renderer (5.3). | 5.3 |
| Novel | `body = Novel(text)` | The novel renderer (5.4). | 5.4 |

The opening is one function, `ReaderOpener.open`, and is the defense behind each entry's own gate: it checks that the source is
installed, enabled and not closed by the restricted lock, asks the content rules (a hidden title is `Blocked` even if a stale
History row or a link got this far), fetches the title and the chapter list, finds the requested chapter by id and by number
(`ChapterMissing` otherwise), builds the reader's list with the skip rules, and lands from the history position of that chapter
(`ReaderOpening.landing`). Section 7 draws the flow.

### 5.2 The chrome (Flutter v4)

The chrome is the same for both readers; what differs is which actions the top capsule offers and what the dock's scrubber
means. State: `ReaderChrome.visible`, `ReaderTitle`, `ReaderChapter`, `ReaderProgress`, `ReaderAutoScroll`, the settings in
force. The holder owns the auto hide: a delay of 30 s (Low), 4 s (High), 2 s (Highest), never (Lowest), restarted by
`ChromeActivity` (taps, scrolls that are not auto scroll, scrubber drags), held while a sheet or dialog is open (`HoldChrome`) and
while a pointer rests in the edge band on a Mac (`HoverEdge`). The chrome is up when the reader opens.

| Element | Reads | Sends | Android | Apple |
| --- | --- | --- | --- | --- |
| Close button | chrome visible | `Close` | 46 dp round, top leading, Material surface | 46 pt round, Liquid Glass, top leading |
| Action capsule | kind, reading mode, direction, `title.incognito` | comics: `CycleReadingMode`, `ToggleReadingDirection`; novels: `StepFontSize(false)` and `StepFontSize(true)`, `ToggleNovelLayout`, `ToggleReadingDirection` while paged, `OpenFind`, `ToggleBookmark`, `OpenMarks`; both: `OpenQuickSettings`, `OpenComments` | 46 dp high capsule of icon buttons; the direction shows as the text LTR or RTL | one glass capsule, `GlassGroup` |
| Incognito banner | `title.incognito` | none | "Incognito: history paused" chip under the capsule | same, glass chip |
| Dock card | `chapter`, `progress`, `title`, `flowsAcrossChapters` | `OpenChapterSheet` (title tap), `PreviousChapter`, `NextChapter`, `ScrubTo`, `ToggleAutoScroll` | Card radius 30, at most 640 dp on large windows. In Infinite Scroll (a long strip comic or a scrolling novel, `flowsAcrossChapters`) the row has no chapter buttons: the labels sit on the title's edges and the track takes the width, at the buttons' height | same, glass |
| Scrubber | `progress.fraction`, page count, `ScrubberLabelStyle`, reading direction | `ScrubTo(fraction)` while dragging | Slider track with ticks when 80 pages or fewer, a bubble with the page while dragging; a paged chapter of one page draws a full track while its progress stays 0. On a stitched strip the share is the chapter in view's own (`ComicViewport.chapterStart` and `chapterExtent` from `StitchedStrip.chapterRange`), so a chapter scrolled into starts at 0, and a scrub scrolls within that chapter | Same, adjustable accessibility element with the page value |
| Start and end labels | `ReaderLabels`: a strip shows the percent, a paged comic the cell label and the page count, a novel the page or the percent; in Infinite Scroll the end label is the chapter's place, `ReaderLabels.chapterPlace` (`36/38`, heard as `Ch. 36 of 38`) | tap on the start label: `OpenJumpToPage` (paged comic, more than one page) | text | text |
| Play and pause | `autoScroll.playing`, `bottomBarCenterSlot`, `autoPageTurnSeconds` | `ToggleAutoScroll` | 40 dp highlight disc | same |
| Right edge rail | strip or novel scroll, `progress` | `ScrubTo`, keyboard and wheel steps of 0.02 | 38 dp rail with groove and quarter marks, 24 dp thumb, 52 dp hit area | same in glass |
| Info bar | settings `infoBar*`, `progress`, clock, battery | none | Only while the chrome is hidden: "Ch. N of M", "Page 5 of 20" or "Pages 3-4 of 20" (a spread), the strip percent, clock, battery; centered or split; outlined text or a scrim | same; the status bar already shows clock and battery on a phone that is not full screen |
| Novel status footer | `chapter`, position label | none | 11.5 sp, no touches, only while the chrome is hidden | same |
| Floating buttons | `floatingButtons` (at most four), availability | `RunFloating(button)` | 46 dp round, half opacity while the chrome is hidden (a Material surface may fade), labels optional | glass discs that stay opaque; while the chrome is hidden only the icon and the label dim to half opacity |
| Zoom buttons | not the chrome's: the comic body draws them, because the zoom scale lives in the renderer (section 5.3) | none | see 5.3 | see 5.3 |
| Toast | `toast` (text and the `ReaderToastIcon` of the Flutter toast) | `ToastShown(id)` | Snackbar-like pill above the dock, with a Material icon | glass pill, with an SF Symbol |
| Message | `message` | `MessageShown(id)` | `MessageHost` | alert or banner per the app's helper |

Rules the views follow. A glass or blurred surface is never under an `alpha`, `opacity` or fade animation: the surface is
shown and hidden by a visibility toggle (`if visible`) and a slide of 280 ms (the dock 360 ms) with ease out, and only its
content fades. A Material surface on Android is not glass and may fade as a whole (the floating buttons). The tone of the novel
chrome (light or dark icons) follows the luminance of the page behind it (light above 0.35); the comic chrome is always the dark
tone, as in the Flutter reader, whose comic screen passes the dark tone at every site and only the novel screen reads the page.
Reduce Motion removes the slide. Every control has a tag or an identifier and a label. The chrome never takes touches that the
renderer needs: taps on the page go to the renderer, and the middle zone toggles the chrome through the holder.

### 5.3 The comic viewport

State: `ComicBook(chapters, landing)`, `ComicReaderSettings`, `ReaderAutoScroll`, the current `ReaderCommandRequest`. The renderer
(ADR 0016) draws the pages and sends events; the holder decides.

| Part | State | Events out | Notes |
| --- | --- | --- | --- |
| Long strip | `readingMode` long strip or with gaps | `ComicViewport`, `Tap`, `PullReleased`, `TouchingPages`, `PageDecoded` | Heights from the learned aspects (`StripGeometry`); a page decoding above the viewport never moves the page being read. Reports extent and offset, never a share, and an offset that moves alone at most every 50 ms (section 4). Side padding and a centred column on large windows in landscape. |
| Paged | `readingMode` paged LTR, RTL or vertical | `ComicViewport`, `PagedOverscroll`, `Tap`, `PageDecoded` | One page, or a spread later, per cell. Reports the cell and the cell count; the holder writes `cell / (cells - 1)` (`PagedProgress`, 0 for a single cell) and the scrubber, a jump and a resume invert it with `cellOf`. Wide pages (aspect above 1.15, never the first page) may rotate, auto zoom or pan. `TurnPage(auto = true)` from the auto page turn is dropped while the page is zoomed in or touched. |
| Short content | the chapter fits the viewport: a one page chapter, a short strip | one `ComicViewport` once layout settles, one more when the last page decodes | Nothing will scroll, so these reports are all the holder hears: the strip reads progress 1 and Auto Advance, Infinite Scroll, the lookahead and the end of the series run from them (8.2). In Pull, Auto Advance and Infinite Scroll (a strip in every mode, as the Flutter screens do) the view still lets the finger drag past its ends, so a pull can happen on a one page chapter: `alwaysBounceVertical` and `alwaysBounceHorizontal` on UIKit, `overScrollMode` always on Android, `verticalScrollElasticity` allowed on AppKit (`ChapterNavigationSettings.overscrollsShortContent`). |
| Zoom | settings | none (local), commands in | Pinch to 4x, floor 0.8x unless Disable Zoom Out, double tap to 2.5x at the point with the animation speed setting (none with Reduce Motion or e-ink), a pan that hits an edge hands over to the scroll or the swipe. |
| Zoom buttons | `settings.zoomButtons`, paged comics; the zoom the renderer holds | none (local: the same step as the `ZoomStep` command) | Plus and minus at the trailing edge, dimmed at the limits 0.8 (1 with Disable Zoom Out) and 4. Android: 46 dp Material buttons at half opacity while `chromeVisible` is false. Apple: glass discs that stay opaque, only the icon dims. |
| Pull hint | `settings.chapterNavigation`, `ReaderChapter.nextLabel` and `previousLabel` | `PullReleased` only | The renderer adds the drag to the shared `PullToChange`, shows the pill after 16 points ("Pull for Chapter 31", then "Release for Chapter 31" once armed), gives one haptic tick when it arms if `PullToChange.ticks(...)` allows it (a touch, a device that can, the setting on), and sends the release. No event or state moves while the finger does. |
| Page states | per page | `Tap` on Retry | Placeholder of the right height, a progress ring with the bytes loaded, an error line ("Page 7: No connection", "Timed out", "Server error", "Couldn't load this page") with Retry that evicts the cache entry. |
| End of chapter block | `ComicChapter.endsSeries`, `nextLabel` | `NextChapter` | "End of <chapter>", Add a Comment (a seam), the top comments (a seam), then the Next card ("Next: <name>") or "End of series". Under Pull it reads "Pull up for <label>". |
| Stitch divider | Infinite Scroll | none | "END OF X" over a short bar and the next chapter's name, in the app face, read as "End of X. Now: Y.", unless Always Show Chapter Transition is off. No buttons: the strip runs on by itself. The same on every platform. |
| Overlays | settings | none | Dimmer (colour and opacity, tint blend), the page flash for e-ink, the colour filter per page. |
| Background | `imageBackground` | none | Black, dim, white, theme, or auto: each page paints its own sampled edge colour behind it. |

### 5.3a Spreads, split pages and the wheel

`SpreadPlanner` (`core/model`) groups the pages of a paged chapter into cells and both renderers call it: `pairs` decides whether
a window shows two pages (only the two horizontal paged layouts; Off never, Always always, Landscape in a window wider than tall,
or split by a vertical fold when Pair Pages on Unfolded Foldables is on; a tablet that never chose waits for 900 dp), and `cells`
makes the cells: pairs in order, Separate First Page keeping page 0 alone, a wide page (aspect over 1.15, known only after it
decoded) standing alone and ending the pair before it, and with pairing off Split Double Pages turning a wide page other than the
first into two cells (the half read first first). A cell is `SpreadCell(pages, half)`. The renderer asks again, once a frame later and
only when the plan changed, when the window changes size or a wide page turns up, and keeps the page in view.
A spread is one zoom surface: Android moves a stage that holds both pages (`SpreadZoom`, through `ZoomTarget`), iOS zooms the stage
inside `PagedZoomScrollView`. Each page is shown whole and pushed against the spine (`align`); half of a split page is the same
picture with `half` set, drawn from a half of the bitmap (Android) or the layer's `contentsRect` (iOS). The report carries `pageSpan`,
which the dock and the information bar read as `Pages 3-4 of 20`. Pair Pages on Unfolded Foldables and the mouse wheel row are
Android's rows (`androidHardware`). The foldable report comes from the Jetpack window library (`FoldWatcher`).
`SmoothWheel` is the glide of the wheel (each notch queues 96 dp and the strip eases toward it, time constant 110 ms); Android's
`WheelGlide` drives it from the strip list. The Mac renderer has the same spreads and halves (`MacPageScrollView` holds a second page view; `ComicReaderMacController+Spreads` plans the cells and plans again when a wide page turns up or the window changes, keeping the page in view). Not built: the page curl and the spine overlay.

### 5.4 The novel viewport

State: `NovelText(chapterId, title, paragraphs, landing, marks, matches, currentMatch)`, `NovelReaderSettings`.

| Part | Events out | Notes |
| --- | --- | --- |
| Scroll mode | `NovelViewport`, `Tap`, `Selection` | A list of paragraph views; the viewport reports the first visible paragraph and character offset, the scroll extent and the scroll offset. Text that fits one screen reports extent 0 once layout settles and reads as read (progress 1, the lookahead runs); a view shorter than its viewport still lets the finger drag past its ends in Pull, Auto Advance and Infinite Scroll. |
| Paged mode | `NovelViewport`, `Tap`, `Selection` | One page is a text view of its slices, set up exactly as the measurer was (11.1); swipe past the last page is the edge navigation of the mode, also on a chapter of one page, which reads as read and lets the swipe happen. Optional spread with a spine later. |
| Selection | `Selection(paragraph, start, end)` | Only while text is selectable: Show Actions On Long Tap is on, or the device selects with a pointer (the Mac); see 11.7. One paragraph. The platform menu has Highlight, Note, Copy, Share Card; Highlight, Note and Share Card send `AddHighlight`, `AddNote(text)` and `ShareAsCard()`, and Copy is the platform's. |
| Long tap | `Tap(longTap = true)`, `AcceptSelectionOffer`, `DeclineSelectionOffer` | With text selectable the text view owns the long press and the reader hears nothing. With it off the long tap stops running auto scroll unless Tap To Pause Instead Of Hold is on, and the first one opens the selection offer (`ReaderSheet.SelectionOffer`: "Highlight and Add Notes", Turn On, Not Now), remembered in `markSelectionOffered`. Turn On switches Show Actions On Long Tap on: without the offer a reader could never reach Highlight or Note by default (11.7). |
| Marks | `EditMark`, `RemoveMark`, `ToggleBookmark` | Highlights as background runs in the mark colour and style, notes underlined, bookmarks as a ribbon on the page. |
| Find | `OpenFind`, `FindQuery`, `FindStep` | The hits as runs, the current one emphasised; the bar shows "3 of 12". |
| Status footer | none | Chapter name and position, only while the chrome is hidden. |
| Top bar actions | `StepFontSize`, `ToggleNovelLayout`, `ToggleReadingDirection`, `OpenFind`, `ToggleBookmark`, `OpenMarks` | Font size in steps of 10 percent inside 80 to 160, Scroll or Paged (Paged returns to the direction it last had), the direction while paged. All write the novel settings and the open text reflows. |
| Pull hint | `PullReleased`, `PagedOverscroll` | As in 5.3: the renderer owns the live pill and the tick; Scroll mode past either end, Paged mode past the first or last page. |

### 5.5 Sheets

One sheet at a time, named by `ReaderUiState.sheet`. A sheet closes with `CloseSheet` and holds the chrome while it is open.

| Sheet | State | Events | Android | Apple |
| --- | --- | --- | --- | --- |
| Chapters | `ChapterSheetState` (rows, query, Hide Read, order, current row; the tab, the Pages tab with the chapter it is on and its state, the thumbnail options, the latest chapter) | `SheetQuery`, `SheetHideRead`, `SheetTab`, `SheetStepPages`, `SheetRetryPages`, `SheetThumbSize`, `SheetThumbAspect`, `OpenChapterOf(id, page)`, `MarkReadUpTo(id)` | Modal bottom sheet, side sheet on a large window; search field with the Hide Read switch (the series page's own), rows with number, label, scanlator, time, read check, current marker, lock countdown; long press for Mark Read Up To Here; header actions Jump to Latest Chapter and Mark Read Up To Here (asked first). Pages tab: a stepper over the listed chapters, a lazy thumbnail grid, the Size and Shape options, and Loading, Text, Empty, Locked and Retry states | Detents medium and large on iPhone, popover or sidebar sheet on iPad and Mac; context menu for Mark Read Up To Here; the same Pages tab |
| Quick settings | `ReadingSettingsUiState` of the sheet's own `ReadingSettingsViewModel(kind, QuickSheet(series))` | `ReadingSettingsEvent`, `OpenReadingSettings` | Sections over the generic rows, opening with Rotation (where a lock means something) and Privacy (the Incognito Mode switch, on and locked while the source is Always Incognito); reading mode and colour filter apply to the title; an "All reading settings" button | Same |
| Jump to page | `JumpToPage(pageCount, current)`, opened by `OpenJumpToPage` (the start label) or the Jump To Page floating button | `JumpToPage(page)` | Dialog with a number field and a slider, clamped | Alert with a field and a stepper |
| Page actions | `PageActions(chapterId, page)` | `ReloadChapter`, `JumpToPage`, share (disabled, later) | Bottom sheet from a long press when Show Actions On Long Tap is on, and on a Mac right click always | Context menu or sheet |
| Find | `Find(query, matchCount, current)` | `FindQuery`, `FindStep`, `CloseSheet` (which also clears `NovelText.matches`) | Bar under the top controls | Bar under the top controls |
| Marks | `Marks(marks, chapters)`; the tab, the sort and the search are the view's, and `MarksArrangement` decides the rows | `JumpToMark`, `EditMark`, `RemoveMark`, `ShareAsCard(markId)` | Tabs All, Highlights, Notes, Bookmarks; By Chapter (group headers) or Newest First (chapter label in the row); search over the text, the note and the chapter name; "Chapter unavailable" and no jump when the chapter is not listed; edit note dialog with a 5000 character limit; delete, asking first when the mark carries a note; Share as Card on rows with text | Same |
| Share as Card | `ShareCard(request)`; the template, font, page and name chosen in the editor are the view's and are not kept | opened by `ShareAsCard`; it sends nothing but `CloseSheet` | The novel task's `ShareCardEditor`: preview at 360 dp, templates Plain, Margin and Folio, fonts, pages, "Name on the card", Share | Same, and Save on the Mac |
| Selection offer | `SelectionOffer` | `AcceptSelectionOffer`, `DeclineSelectionOffer`, `CloseSheet` (a decline) | Alert "Highlight and Add Notes" with Turn On and Not Now | Alert with the same two buttons |

### 5.6 Reading settings screens

Two pages, Comics and Novels, behind a segmented switch, reached from More (a Reading row) and from the quick sheet. State is
`ReadingSettingsUiState(kind, surface, sections, titleFilterCount, isLoaded, message)`; the surface is `Page` (More) or `QuickSheet(series)` (an open reader), given to the holder, and tells the view whether to show the All Reading Settings button. A section is a list of `SettingRow`: `Toggle`,
`Slider`, `Choice`, `Action`, `TapGrid`, `FloatingButtons`. A platform draws these six kinds of row (four plain ones and two editors) and nothing else, with text from its
resources by row id (`<id>` title, `<id>_summary` hint, `<id>_<option>` option name) and a test that fails on a missing string.
Events: `SetToggle`, `SetNumber`, `SetChoice`, `Run`, `SetTapGridCell`, `UseTapPreset`, `ClearTapGrid`, `ResetTapGrid`, `ToggleFloatingButton`, `MessageShown`.
The sections and the keys in them are the table of section 10. A change is written to the one stored document and the open
reader sees it at once (the holder collects the same flow). A section's heading is the resource `section_<id>`.

The quick sheet's holder opens with two sections of its own, before the tables, as the Flutter sheet does: `rotation` (the
`rotationLock` row, only where the device honours a lock, and then not repeated among the Display rows) and `privacy`, whose
`incognito` Toggle row is the session switch. It is written through `SetToggle("incognito", on)` to `IncognitoSession` and never
to the reading settings, and it follows the switch when the reader's banner or another screen flips it. While the source has
Always Incognito the row is on and not enabled, and its hint is the resource `incognito_always_summary` (a Toggle's `hintId`)
in place of `incognito_summary`. The safety lease line of the Flutter row ("On for this title because ...") is a seam: the safety
slice adds it to `IncognitoSession` and one more hint variant. The page of More has neither section.


## 6. Renderers: technology, the native and shared split, budgets

The reasons and the alternatives are in [ADR 0016](../adr/0016-comics-renderer-technology.md) and [ADR 0017](../adr/0017-novel-text-layout.md).
This section is the working summary a task reads.

| Concern | Shared Kotlin (JVM tested) | Android | iPhone and iPad | Mac |
| --- | --- | --- | --- | --- |
| What a tap does | `TapZoneMap`, `ReaderTapGrid`, `invertTapZones`, long tap rules (ComicInputController) | sends `Tap(x, y)` as fractions | same | same, and `Tap(secondary: true)` from the right click |
| What a key does | `ReaderKeyMap`, `resolveKeyForward` | Compose key events, volume keys when the setting is on (`supportsVolumeKeys`) | `onKeyPress`, `UIKeyCommand`; no volume keys (10.4) | `onKeyPress` and the Reader menu (`ReaderCommands`) |
| Page and strip geometry | `StripGeometry`, `PagedFit`, `ZoomTransform`, `ReaderLabels` | computes with them in the recycler layout | same | same, in the collection view layout |
| Chapter stepping | `ChapterNavigator`, `ChapterTransitions`, the session | none | none | none |
| Preloading | `PreloadGate`, `PageWindow` (with `canWarm`), `NetworkPolicy` | `CoilPageWarmer` on the loader of the open reader, from `ReaderLoaders` | `SwiftPageWarmer` on the stack of the open reader, from `ReaderPipelines` | same |
| Decoding | `PageDecoding.plan`, budgets | Coil sized requests, `BitmapRegionDecoder` tiles (over the cache entry, or the descrambled bytes in memory for a scrambled page) | ImageIO downsampling, `CATiledLayer` tiles (over the cache file, or the descrambled bytes in memory) | ImageIO, `CATiledLayer` in a layer backed view |
| Image analysis | `BorderCrop`, `PageBackgroundSample`, `WebtoonDetection`, `PageColorFilter` over a `PixelGrid` | reads a small `Bitmap`, applies `ColorMatrixColorFilter` | reads a small `CGImage`, applies `CIColorMatrix` | same |
| Scroll and zoom physics | none | `RecyclerView` plus `ZoomLayout` | `UICollectionView` plus the zoom container, `UIScrollView` per paged cell | `NSScrollView` with magnification over `NSCollectionView`, an `NSScrollView` per page |
| Live pull hint and zoom buttons | `PullToChange`, `ZoomTransform` | drawn by the body | SwiftUI overlay of the body | same overlay |
| Text measuring | `ProsePagination`, `ProseDocument`, `MarkAnchors`, `ProseFind`, `ProseDecorations` | `StaticLayout` via `ParagraphMeasurer` | TextKit 2 (`UITextView`) via `ParagraphMeasurer` | TextKit 2 (`NSTextView`) via `ParagraphMeasurer` |
| Chrome | the state | Compose Material 3 | SwiftUI with Liquid Glass | the same SwiftUI |
| Viewport reports | `ViewportReport` (`comicDue`, `novelDue`), `ViewportProgress`, `PagedProgress`, `StripGeometry.scrollFraction` | sends geometry whenever `comicDue` says so | the same | the same |
| Window | `WindowPlan.of(state, device)`: the bars, the cutout, keep awake, the orientation | `ReaderWindowEffect` applies it, and again whenever the window regains focus and on resume | `UIKitWindowController` | `MacWindowController` (full screen presentation, display sleep assertion) |
| History, marks, progress | `ProgressTracker`, `ReadingClock`, the session | none | none | none |

### 6.1 Budgets

| Budget | Value | How it is held and tested |
| --- | --- | --- |
| Decoded page cache | `ReaderBudgets.imageCache(width, height, sharper)`: 12 screens (Standard) or 7 (Light), at most 300 MB or 160 MB, floor 64 MB on Light; Sharper Pages 20 or 10 screens, at most 600 MB or 300 MB, 600 or 300 pictures | The reader's own cache (6.3), not the covers cache, is configured from it. Android bounds it in bytes only, because Coil's `MemoryCache` has no count limit; Apple's `NSCache` takes the picture count too. `ReaderMiscTest` pins the arithmetic. Native: the memory benchmarks. |
| One page decoded whole | 32 MB (Standard) or 20 MB (Light), and a side no longer than the texture limit; beyond that, tiles of 512 px | `PageDecodingTest`. Native: a 900 by 16000 page, which the Android benchmarks generate in their local fixture source (6.4) and the Apple performance tests generate in memory. |
| Time to first page | under 800 ms on a cached chapter, under 1.5 s on a cold one. The `screen.reader.load` span ends at the first decoded page (`PageDecoded`), not when the body is published, so decode and layout are inside the number | Android `TraceSectionMetric`, Apple signpost metric. The shared part (open a chapter of 500 chapters into 200 pages) is under 100 ms in `ReaderBudgetTest`, and `ReaderFirstPictureTest` pins when the span ends. |
| First page of a novel | a 200,000 character chapter resumed at 70 percent: `screen.reader.load`, which for a novel ends at the first `NovelViewport` once the pagination has reached the place, under 1.5 s, and the `reader.novel.paginate` pass under 1.2 s, on the reference phone and the oldest supported iPhone; the pass is off the main thread, so no frame is late while it runs. It is one pass from the first paragraph (a page break depends on the page before it), so a deep resume costs most of it | `ReaderNovelOpenBenchmark` (both spans, `FrameTimingMetric`) and the Apple novel entry (the same signposts); the first device run commits the baseline (15.1). The shared arithmetic is the 50 ms of `ReaderBudgetTest`; the measuring is the native part |
| Strip scroll | the 99th percentile of the frame duration is at most 1 / the display's refresh rate (16.7 ms at 60 Hz, 8.3 ms at 120 Hz) on the reference phone and the oldest supported iPhone, so a 120 Hz device keeps its rate | `FrameTimingMetric` (P99 of `frameDurationCpuMs` against the refresh rate read from the device); on Apple the hitch time ratio (at most 5 ms per second, Apple's good band, which allows a few late frames) in the tests and, for the 120 Hz deadline itself, an Instruments Animation Hitches trace on the device |
| Memory with a 200 page chapter open | after reading it to the end and back, within the byte budget plus 40 MB of the level at open (up to 300 MB + 40 MB on a Standard window, about 125 MB + 40 MB on a phone) | `MemoryUsageMetric`, `XCTMemoryMetric` |
| Memory after the reader closes | back within 50 MB of the level before it opened (ADR 0008, which ADR 0016 does not replace); the reader's memory cache is released on close (6.3) | the same benchmark closes the reader and measures again (15.1) |
| Reader disk cache | `ReaderBudgets.READING_CACHE_DEFAULT_BYTES`, 1 GB, until the Storage slice makes the Reading Cache limit a setting | `ReaderMiscTest`; the native cache tests |
| Background fetches | 4 at once, 2 on Light; each limited to 45 s | `PreloadGateTest` |
| Chapter list | 2,000 chapters sorted and filtered in 40 ms | `ReaderBudgetTest` |
| Novel pagination | 200,000 characters in 50 ms of arithmetic over measured lines, a reflow map in 5 ms, 500 marks placed in 200 ms | `ReaderBudgetTest` |
| Settings document | encode and decode in 10 ms | `ReaderBudgetTest` |
| Idle | nothing runs per frame or per second while the reader is still; the only timers are single delayed tasks: the progress write, the chrome hide, the reading time credit every 2 minutes, and the info bar clock at the minute while it shows | `ProgressTracker` and `ChromeAutoHide` arm one delay on movement; the Flutter periodic 4 second ticker is not ported |
| Battery | no wake lock beyond Keep Screen On; no polling of the battery faster than the status rule; auto scroll uses the display clock and stops when the app is hidden | on device checks |

### 6.2 The Mac

`BoundlessMac` is a native macOS target (`platform: macOS`, AppKit, not Catalyst) that compiles every file of `apple/Shared/Sources`.
UIKit does not exist there and the Mac has no test bundle. So the Apple work is split by what a file may import, and the Mac is
given its own renderer instead of a UIKit one it cannot build.

- **A file imports one UI framework at most and is guarded.** A UIKit file is wrapped whole in `#if canImport(UIKit)` (as
  `AppShell.swift` and `ImageMemory.swift` already are), an AppKit file in `#if os(macOS)`, and a file that imports neither
  (SwiftUI, Foundation, CoreGraphics, ImageIO, CoreImage, CoreText, Network, the Kotlin framework) compiles on both targets. The
  logic lives in the third kind, so the iOS test bundle tests it. The Mac build of build line 3 is the check that no UIKit file
  escaped its guard; every Apple UI task runs it. The briefs of the bridge, the comic, the novel and the wiring tasks say which
  of their files are which.
- **One task gives the Mac its renderers: `apple-reader-mac`** (`Features/Reader/Mac/**`). They sit behind the same events and
  commands as the iOS ones, so the shared holder knows nothing of it, and they reuse `Comic/Core` and `Novel/Core` of the iOS
  tasks (decode and tile plans, zoom clamps, filter matrices, command mapping, fonts, slice mapping). The wiring task chooses the
  renderer by `#if` in `ReaderBodyView`.
- **Comics.** `NSViewControllerRepresentable` over an `NSScrollView`. The long strip is an `NSCollectionView` with a custom layout
  from `StripGeometry`; `allowsMagnification` gives pinch and smart magnify between the shared limits (AppKit asks the collection
  view for the items of the visible rect only, which keeps cell reuse under magnification, unlike a `UIScrollView` zoom; a
  device pass confirms it, and the fallback is the zoom container of the iOS renderer). Paged mode is one zoomable page view
  turned by commands, a two finger swipe and the arrow keys. Tiles are a layer backed `CATiledLayer`. The wheel and the trackpad
  scroll natively; the smooth wheel is a later slice.
- **Novels.** TextKit 2 `NSTextView`: one view per page in paged mode, one view over the chapter in an `NSScrollView` in scroll
  mode (TextKit 2 lays out the viewport only), a `ParagraphMeasurer` over `NSFont`, native selection clamped to one paragraph with
  a context menu for Highlight, Note, Copy and Share Card.
- **Keys and menu.** `onKeyPress` in the host for the keys of `ReaderKeyMap`; the Reader menu (`ReaderCommands`, Mac target only)
  has the items of the Flutter `MacReaderMenuRegistry`: next and previous page, next and previous chapter, chapter list, reader
  settings, find, add bookmark, marks, zoom, show or hide controls and close.
- **Window.** The shared `WindowPlan` decides; `MacWindowController` applies it: native full screen hides the menu bar and the
  Dock when the plan is immersive, the orientation is ignored (`rotationLockIgnored`), and `keepAwake` holds an
  `IOPMAssertionCreateWithName` display sleep assertion for as long as the window shows. The battery is `IOPSCopyPowerSourcesInfo`
  (a desktop Mac has none and the info bar leaves it out).
- **Checks.** The Foundation only helpers (key table, wheel and magnification rules, hover bands, the power source parser, the
  assertion policy, the paragraph map) are tested in the iOS bundle; the AppKit views are compile checked and listed in the Mac
  device pass (section 20, item 7).

### 6.3 The reader's image caches

ADR 0011 sizes the image caches for covers: on Android a Coil memory cache of 15 percent of the memory class capped at 96 MB and a
128 MB disk cache, on Apple an `NSCache` of at most 128 MB and a `URLCache` of 256 MB. The reader needs more (a Standard window
holds up to 300 MB of decoded pages, 600 MB with Sharper Pages) and has to give it back, so it does not use those caches. It
derives its own, in its own folders, and ADR 0011 is not edited.

- **Android:** `ReaderImageLoader` (`android-reader-foundation`) is the app loader's `newBuilder()` with a `MemoryCache` of
  `ReaderBudgets.imageCache(window, sharper).bytes` and a `DiskCache` in `cache/reader_pages` of
  `ReaderBudgets.READING_CACHE_DEFAULT_BYTES`. It keeps the `ImageRef` mapping and the descramble fetcher, so scrambled pages and
  per source headers work as for covers. Coil bounds the memory cache in bytes only; the picture count of
  `ReaderBudgets.imageCache` is Apple's `NSCache` limit.
- **Apple:** `ReaderPipelineStack` (`apple-reader-bridge`) makes an `ImagePipeline` from an `ImagePipelineConfiguration` with
  `memoryCostLimit` and a count limit from the same budget and a `urlCacheDiskCapacity` of `READING_CACHE_DEFAULT_BYTES`, in a
  `reader_pages` directory.
- **One holder per process connects the route and the warmer.** The page warmer is a Koin bound seam of the process
  (`CoilPageWarmer`, `SwiftPageWarmer`), resolved when the holder is built, and the loader or the pipeline is made per route: with
  nothing between them a warm would land in the covers' cache, or nowhere, and two windows (iPad) would share one delegate that
  belongs to one. So each platform has a process scoped holder, `ReaderLoaders` on Android (a Koin `single` of
  `androidReaderModule`) and `ReaderPipelines` on Apple (made by `ReaderPlatformInstaller.installOnce`, in the environment as
  `\.readerPipelines`). The route calls `acquire(window, sharper)` when it opens and keeps the lease it gets (Android:
  `remember`, closed in a `DisposableEffect`; Apple: held by `ReaderScreen`, released when the screen goes). The first lease makes
  the loader or stack with the budget of its window, a lease from a second window shares it so memory stays at one budget, and a
  lease closed twice releases once. The warmer reads `current` on every call and does nothing, answering success, when no reader
  is open; it never makes a loader or a pipeline of its own. Each platform tests the lease protocol and the warmer against the
  holder (foundation and bridge tasks), and the wiring tasks test that the route closes its lease.
- **The memory half is released when the last lease closes.** Android clears the memory cache and shuts the loader down; Apple
  drops the stack and its `NSCache` goes with it. The disk half stays, so a chapter read before is served without the network.
  After a reader only the covers' caches remain, at their ADR 0011 sizes (the Flutter app instead lowered one shared cache from
  the reader budget back to its 96 MB idle size on close). This is what returns the process to its idle level (ADR 0008's 50 MB),
  where ADR 0016's budget plus 40 MB describes the reader while it is open.
- **The disk is sized for chapters.** A 200 page chapter at 1 to 3 MB a page is 200 to 600 MB, which the 128 MB covers cache could
  not hold; the claim of `PageWindow` that a warmed page is a disk hit, and that going back does not refetch, holds only because
  the reader's disk cache is its own and larger.
- **A scrambled page is the exception.** Its path writes nothing to the disk cache (ADR 0016), so a warm cannot be a disk hit
  and is skipped (`PageWindow.canWarm`), going back to a scrambled page fetches and descrambles it again unless its decoded
  picture is still in the memory cache, and a scrambled page that the plan marks `Tiles` is tiled from the descrambled bytes held
  in memory, which the comic tasks count in the page budget and drop with the page. A scrambled chapter reads without Cache
  Ahead; no active source sets the flag today (section 19, item 14).
- **The Reading Cache limit** of the Flutter app (`reading_cache_budget.dart`: 100 MB to 10 GB or unrestricted, default 1 GB, an
  LRU trim over page images, chapter text, upscaled images and saved series, every 10 minutes and after writes) is a user facing
  Storage setting and belongs to the Storage slice. The reader starts at the default and reads the limit through the same
  constant until that slice changes it (section 18.1). The decoded page budgets of the Flutter app come from
  `device_profile.dart`, which is `ReaderBudgets`.

### 6.4 The benchmark fixtures

The 900 by 16000 page, the 200 page chapters and the 200,000 character novel must exist whatever a remote repository serves, so no
benchmark reads them from the demo repository. Apple's performance tests generate their pages in memory. Android's benchmarks
bring a local fixture source: a loopback server in the instrumentation process serves a generated repository, one source and the
generated pictures and text, and the `benchmark` build alone allows cleartext to 127.0.0.1 (`android-reader-benchmarks`). The
loopback address and the engine's host policy are proven only by the first device run, which the orchestrator makes.

## 7. Opening a chapter and loading pages

```text
entry (series row, Library card, History row, Continue, link)
  -> shell: OpenChapter(ChapterRef) -> push reader route (sourceId, mangaId, chapterId)
  -> ReaderViewModel(ChapterRef)                         [span screen.reader.load begins]
       lane: settings = ReaderPreferences.settings.first()    chrome shown, auto hide armed
       ReaderOpener.open(chapter, options)
         InstalledSourceRepository.get(sourceId)          -> SourceUnavailable
         ContentAccess.current(); source locked?          -> SourceUnavailable
         SourceRuntime.clientFor(sourceId)                -> Failed(error)
         client.details(mangaId) and client.chapters(mangaId) in parallel
         ContentRules.actionFor(source, rating) == Hide   -> Blocked
         ReaderOpening.indexOf(chapters, chapterId)       -> ChapterMissing
         ReadMarks.observe(series).first()                -> read ids
         ReaderChapterList.of(...)                        sorted, canonical duplicates, skips (requested chapter bypasses them)
         ReadingHistory.positionOf(chapter)               -> ReaderOpening.landing -> StartPosition(fraction, isSeed)
       state: phase Ready, title, chapter, settings        then onOpened(session) to every controller
       ChapterPagesLoader: seams.downloads.contentOf(chapter), else
       client.chapterPages(mangaId, chapterId)            (SourceClient: cache, rate lanes, challenge)
         Success -> ChapterBodies.of(kind, content, landing, ...)
                      comic: pages as ImageRef(url, sourceId, headers, scrambled)  -> ComicBook
                      novel: paragraphs (ProseText.paragraphs, optional indent)    -> NovelText
                      no pages / text, name carries a countdown -> Locked ; else Empty
         Failure -> body Failed(error)                    [span ends now: nothing to draw]
  -> view: renders body; places the viewport at the ReaderLanding; sends LandingHandled(id)
  -> renderer: first page decoded -> PageDecoded; first novel page laid out -> NovelViewport
                                                          [span screen.reader.load ends here]
```

Facts the diagram hides:

- **Pages are references.** A comic body holds `ImageRef`s (url, source id, request headers, scrambled flag). `ImageRequestResolver`
  turns one into the request the platform loader runs. The page bytes are fetched, decoded and cached by the platform; Kotlin
  never sees them (ADR 0008, 0011; rule 2 of ADR 0011 gives a non http address a placeholder, so the `file` references of a download
  need the Downloads slice to teach the resolver a `file` branch, and none exist before it).
- **The scrambled path is the one place bytes enter Kotlin.** A scrambled page is fetched by the loader, which reads the whole
  body into memory (Android caps it at 64 MB, `MAX_SCRAMBLED_BODY_BYTES`; the Apple path has no cap today, section 19 item 17),
  hands the bytes and the response headers to `ImageDescrambleGateway.descramble(bytes, headers): Outcome<ByteArray>` on the
  default dispatcher (a Kotlin interface, so the bytes cross into Kotlin and back; never the main thread; traced
  `image.descramble`) and decodes what comes back. ADR 0011 records this as the one extended exception to ADR 0008, and ADR 0016
  restates it for the reader. The page has its own cache key, so a plain and a scrambled copy never collide, and nothing is
  written to the disk cache: the result is decoded and dropped. So a scrambled page is never warmed (`PageWindow.canWarm`), going
  back to it repeats the fetch and the descramble unless its decoded picture is still in the memory cache, and a huge scrambled
  page is tiled from the descrambled bytes held in memory (6.3).
- **One request per chapter.** `ChapterPagesLoader` asks the downloaded pages first (`DownloadedPages`, bound by the Downloads
  slice; a completed download answers with `file` references and until then none exists) and then `chapterPages` through
  `SourceClient`, which owns the response cache and the rate lane. The first open, a step, a reload and the lookahead all come
  through it.
  Reload Chapter calls it with `bypassCache`. The next chapter's lookahead is the same call made early; the session keeps the
  answer once and the next load consumes it. An empty answer is never kept.
- **The page window.** The renderer holds decoded only what is near the viewport, inside the byte budget. The shared side asks
  for pictures beyond that to be warmed: `PageWindow.warmAhead(fromPage, pageCount, cacheAhead, budgets)` is the next 3, 8, 20
  or all pages, never more than the tier's ceiling (12 on Light), and a scrambled page is left out (`PageWindow.canWarm`).
  `PreloadGate.warm` queues each, dedupes by key, runs at most 4 at once (2 on Light), gives each 45 s, and drops what the policy no
  longer allows when the network changes. A warm is a fetch into the reader's disk cache and nothing more: no decode and no entry
  in the memory cache, so it cannot evict a page on screen, and reaching the page is a disk hit that decodes at the width it is
  shown at. The warmer reaches the open reader's cache through the process scoped holder (6.3). `NetworkGate` is Always, Wi-Fi
  only (blocked only on a known cellular connection) or Never.
- **Aspects.** `PageDecoded(chapterId, page, aspect)` feeds the strip geometry, wide page rules and webtoon detection.
  `PageWindow.aspectPeek` names the pages whose sizes are read ahead for page pairing (12 on Standard, 6 on Light).
- **Early access.** A chapter with no pages whose name carries a countdown (`parseLockedChapterCountdown`) is `Locked`.
- **Cancel.** The holder's lane is cancelled when the screen goes; an in flight `chapterPages` for a chapter the reader left
  publishes nothing (a generation counter, tested with a held call).

## 8. Chapter navigation

### 8.1 What can change the chapter

Next and Previous come from the dock buttons, the keys (Cmd or Ctrl plus an arrow), a tap zone action, the end block's Next card,
a pull, the Auto mode, Infinite Scroll, the chapter sheet and the marks sheet. All of them end in one place:
`ChapterSteps.step(forward, cause)` or `ChapterSteps.open(chapterId, page)` of `SessionController`.

`ChapterNavigator.step` decides the target. With Skip Read Chapters on, Next and Previous pass over read chapters when an unread
one lies that way (the toast "Skipped N read chapters"); when every chapter that way is read, the plain neighbour is used, so a
button never goes missing. There is no chapter that way: `End` with the toast "This is the first chapter." or "You're all caught
up. No newer chapters yet."; going forward off the end still finishes the open chapter.

### 8.2 The state machine

The session is in one of these states; the table is every transition.

| From | Event | Guard | To | Effects |
| --- | --- | --- | --- | --- |
| Opening | opened | source, rules and chapter found | Loading | title and chapter published, settings applied, `onOpened` to every controller |
| Opening | opened | hidden, source unavailable, chapter missing | a terminal phase | the matching `ReaderPhase`, Close only |
| Opening | opened | fetch failed | Failed | `error`; the first load span ends |
| Failed (the phase) | `Retry` | the reader is not open | Opening | the holder opens the title again |
| Loading | pages arrive | pages or text present | Reading | body published with the landing; the first load span ends later, once, at the first `PageDecoded` or `NovelViewport` |
| Loading | pages arrive | none, the name carries a countdown | Locked | countdown to `unlockAt` |
| Loading | pages arrive | none | Empty | |
| Loading | load fails | | BodyFailed | the error under the chrome |
| Loading | step (any cause) | | Loading | ignored: a mashed Next never skips a chapter |
| BodyFailed, Empty | `Retry` | the reader is open (the holder offers it to the session) | Loading | generation plus one, the chapter on screen and not the route's, the chrome and the dock stay |
| Locked | `Unlocked` | | Loading | |
| Reading | step | `ChapterNavigator.step` gives `To(index, skipped)` | Stepping | finishes the open chapter when `stepsForward` and its body was shown (records 1.0, `markRead`), toast of the chapter label or "Skipped N read chapters" |
| Reading | step | gives `End(forward)` | Reading | the End toast; when forward, the open chapter is finished |
| Reading | `PullReleased` | the mode is Pull, the distance reaches the threshold, the neighbour exists | Stepping | cause Pull |
| Reading | `PullReleased` | below the threshold, a cancelled drag, or no neighbour that way | Reading | nothing |
| Reading | true bottom | Auto Advance, once per load, last page decoded, a next chapter exists | Stepping | cause AutoAdvance |
| Reading | scroll near the end | Infinite Scroll, the step target is the next chapter | Reading | the next chapter is appended; progress becomes untrusted |
| Reading | true bottom | the last chapter, once, last page decoded | Finished | records 1.0, `markRead`, the series end block stays |
| Reading | `ComicViewport` or `PageDecoded` | the chapter fits its viewport (extent 0) and its last page has decoded | as the three rows above that apply | progress reads 1.0, then Auto Advance steps once, Infinite Scroll appends once, the last chapter finishes once and the lookahead starts: a chapter that never scrolls produces no other event, so these two are evaluated, not only a scroll |
| Stepping | | | Loading | generation plus one, the target chapter's pages requested (or taken from the lookahead cache) |

Pulling and Armed are not session states. While the finger is down the renderer holds the drag in the shared `PullToChange`, draws
the hint and gives the one haptic tick when it arms (section 5.3); the session sees only the release.

Each load increments a generation; a result of an older generation is dropped, so leaving a chapter while its pages are in flight
publishes nothing.

### 8.3 The four modes

| Mode | Comic long strip | Comic paged | Novel scroll | Novel paged |
| --- | --- | --- | --- | --- |
| Buttons | End block with the Next card; dock buttons; keys and tap zones | Dock buttons; a tap, key or swipe past the last cell steps the chapter (a swipe must go more than 70 past the edge) | Dock buttons | Dock buttons; a firm swipe (70) past the first or last page |
| Pull | Past either end the hint "Pull up for <label>", then "Release for <label>", one haptic tick at the threshold on a touch screen; release past the `PullSensitivity` threshold (Light 56, Normal 80, Firm 120) steps | A swipe past the first or last cell by the pull threshold steps, with the same hint | Pull past the end by the pull threshold, with the hint | Pull past an edge page by the pull threshold, with the hint |
| Auto Advance | At the true bottom (within 40 of the extent), once per load, when the last page has decoded and a next chapter exists, steps by itself | As Buttons, and the mouse wheel also crosses the chapter edge | A drag that comes to rest at the end, or a drag past the end let go after 24, steps (never a wheel, a key or a jump) | A forward swipe past the last page of 24 steps; going back needs the firm 70 |
| Infinite Scroll | The next chapter is stitched under a divider when the scroll is within the larger of 20 percent of the extent and 800 of the end, only if the step target is the next chapter (otherwise the Next card shows); the current chapter is the last whose top is at or above the viewport top plus one | Acts as Auto Advance | Acts as Auto Advance | Acts as Auto Advance |

In every mode the next chapter is fetched ahead when `preloadNextChapter` is on: at 0.8 of the strip or the paged cells (a paged
chapter of one cell counts as at its end, `PagedProgress.prefetchFractionOf`), two pages from the end of a paged novel, once per
chapter, only when a step target exists. Infinite Scroll always loads ahead.

A chapter that fits its viewport is judged like any other, but from different events. Its strip never scrolls, so the flow
re-evaluates the true bottom, Auto Advance, Infinite Scroll, the lookahead and the end of the series on every `ComicViewport` and
every `PageDecoded`, and a one page chapter in Auto Advance steps once its page has decoded (the Flutter fix in
`_detectNonScrollableChapter`). A novel whose text fits reads as read and starts its lookahead from its first report. In Pull,
Auto Advance and Infinite Scroll the view stays draggable past its ends (5.3), so a pull or a drag past the end works on a one
page chapter too.

### 8.4 Completion

A chapter is finished, and marked read, when: the reader steps forward off it and its body was shown (a step from a chapter that
never loaded claims nothing); the reader reaches the true bottom of the last chapter (once, last page decoded); Infinite Scroll
crosses it and it was shown with its last page decoded (a fling over a short chapter credits nothing); a jump from the chapter
sheet claims nothing about the chapters it skips. Finishing records progress 1.0, calls `ReadMarks.markRead(Reader)`, and
raises the seams: the account push, the tracker progress push (`pushProgressForChapterCompletion`), auto delete of read chapters.
The seams have no-op defaults until their slices.

## 9. Progress and history

| Rule | Value or behavior |
| --- | --- |
| Write cadence | One delayed write, armed by the first movement that differs enough from the last write (`ProgressCadence.shouldWrite`), fires 4 s later. An idle reader arms nothing. |
| Minimum step | 0.005 of the chapter between writes (moving to another chapter always writes). |
| Account push | At most every 45 s while the reader keeps moving; always with a flush. |
| Flush | On `ScreenStopped` (another screen covers the reader, the app goes to the background) and on `Close`. The views send `ScreenStarted` from the RESUMED lifecycle state (Android) or the active scene with the reader in front (Apple) and `ScreenStopped` from PAUSED or when another screen is pushed over the reader, so a settings screen over the reader stops the clock. The writes run not cancellable, and `ReaderController.onDestroyed`, called from the holder's `onCleared` on the lane, finishes what a pop right after `ScreenStopped` (a link, a shell request) cancelled before it was handled. |
| Resume seed | The position the reader was asked to restore is held (written in place of 0) until the view has landed (`LandingHandled`) or a real move happens, so a slow first layout never erases the saved place (`holdsUnlandedSeed`). |
| Stitched strip | While more than one chapter is stitched the scroll fraction is not a chapter fraction (`trustworthy = false`): the write delay and a flush write nothing, and the history is written when the chapter in view changes and when a chapter is finished. |
| What a row holds | The merged `ReadingSession`, every field: source (`sourceLabel`, the source's name), series, title, chapter id, the raw index of the chapter in the source's list (not the reader's filtered list), subtitle (the label), number, fraction, `isNovel`, cover, `sourceAlwaysIncognito` (the recorder applies the incognito rule from it), and `contentRating`, the rating of the title being read (`ready.details.contentRating`), so that History hides what the Library hides for a rated title that was read and never saved. One row per chapter; a second write replaces it and keeps its reading time. |
| Paged comics | The fraction is `cell / (cells - 1)` (`PagedProgress.fractionOf`), 0 for a single cell. The scrubber, a jump and a resume turn it back into a cell with `PagedProgress.cellOf`, rounding half up as the Dart `round` does, so a position written on one device lands on the same page on another. A strip's fraction is its scroll over its extent, 1 for a chapter that fits (`StripGeometry.scrollFraction`). |
| Novels | The fraction is the share of the chapter's characters before the first visible line (`ProseDocument.fractionOf`), so it does not move with the layout; text that fits one screen or one page reads 1 (`ViewportProgress.novel`). |
| Incognito | The session switch or the source's Always Incognito: no row, no reading time, the clock is discarded, no presence. Read marks and novel marks are still written, as in the Flutter reader. |
| Reading time | A `ReadingClock` counts while the reader is in front and the app is in the foreground, ignores a gap of more than 3 minutes (idle cap), is credited to the chapter every 2 minutes and when the chapter changes, the app pauses or the reader closes (`ReadingRecorder.addReadingTime`). `input()` is called on user activity. |
| Landing on a finished chapter | A chapter marked read, or a position near its end, opens at the top (`ResumeResolver.isFinishedPosition`). |
| What counts as reading activity | `ReadOrigin.Reader` marks; a manual mark and a backfill do not. |

Seams of other slices (`ReaderSeams`, quiet defaults, section 18): `ReadingPresence` (Discord Rich Presence on the Mac, skipped in
incognito), `HandoffPublisher`, `AccountProgressSink`, `TrackerSink`, `AutoDeleteSink`, and `ReadingGate` (parental
reading hours and the safety lease: when it closes, the reader closes). The session calls them through `runDetached`; their
slices implement them.

## 10. Settings

### 10.1 Storage and shape

One JSON document in DataStore under the key `reading_preferences_store_v1`, byte compatible with the Flutter store so the backup
importer copies it:

```json
{ "comics": { ... every ComicReaderSettings key ... },
  "novels": { ... every NovelReaderSettings key ... },
  "readingModeOverrides": { "<sourceId>": "pagedRtl" },
  "titleReadingModeOverrides": { "<sourceId>:<mangaId>": "longStrip" },
  "titleColorFilters": { "<sourceId>:<mangaId>": { "brightness": 100, ... } } }
```

Keys equal the Dart field names; enums are their lower-first `name` (`storedName`); an unknown name falls back to the default
(an older build reading a newer value keeps working); a wrong type in a field is skipped and the rest of the document still
reads (lenient, deviation 9). The comic document also writes the legacy keys of the old chapter navigation pair
(`chapterTransitionMode`, `longStripPullToChangeChapter`, `skipChaptersMarkedRead`) so an older build still reads the mode, and a
document that has only those reads as the matching mode. Writes normalise (ranges, the e-ink clamps,
the tap grid): `ComicReaderSettings.normalized` and `NovelReaderSettings.normalized`. `ReaderPreferences.update` is atomic and
publishes only a real change.

### 10.2 Precedence

Reading mode for a title = the title's override, else its source's override, else the global comic setting. The colour filter
for a title = the title's own filter, else the global colour settings. The quick settings sheet edits the global settings, except
the reading mode (it writes the source's override and clears the title's, so a single tap on the mode cycle is "this source from
now on") and the colour filter (per title). The webtoon detector writes the title override once, only for a paged title with no
override, and only with Auto Detect Webtoon on.

### 10.3 The pages

The sections and keys of the pages are the Flutter screen's. The task `reader-settings-vm` derives the exact order and which rows
need which condition from `reading_settings_screen.dart`, `reading_settings_comic_part.dart`, `reading_settings_novel_part.dart`
and `reading_setting_defs.dart`; the groups are:

| Page | Section | Keys |
| --- | --- | --- |
| Comics | Chapters | `chapterOrder`, `skipFilteredChapters`, `skipDuplicatedChapters`, `skipSubChapters` |
| Comics | Chapter Navigation | `chapterNavigation` (`mode`, `pullSensitivity`, `pullHaptics`, `preloadNextChapter`, `skipReadChapters`) |
| Comics | Display | `rotationLock`, `fullScreen`, `keepScreenOn`, `showPageNumber`, `showContentInCutout`, `scrubberLabelStyle`, `infoBar*` (enabled, progress, clock, battery, layout, transparent) |
| Comics | Page Turning | `animatePageTransitions`, `pageCurl`, `spine`, `spineWidth`, `pageEdges` |
| Comics | Controls | `tapZones`, `invertTapZones`, `customTapGridEnabled` and `tapGrid`, `invertHardwareKeys`, `hardwareKeysFollowReadingDirection`, `volumeKeysPageTurn`, `volumeKeyScrollPercent`, `tapToPauseInsteadOfHold`, `showActionsOnLongTap` |
| Comics | Loading and Storage | `autoDeleteReadChapters`, `preloadPolicy`, `cacheAhead`, `sharperPages` |
| Comics | E-Ink | `einkMode`, `flashOnPageChange`, `flashEveryPages`, `flashDurationMs`, `flashColor` |
| Comics | Reading Mode | `readingMode`, `doubleTapAnimationSpeed`, `autoDetectWebtoon`, `verticalNavigatorModes` |
| Comics | Color Filter | `brightness`, `contrast`, `saturation`, `tintBlendMode`, `grayscale`, `invert`, `paperEffect`, the dimmer (`dimmerEnabled`, `dimmerOpacity`, `dimmerColor`) |
| Comics | Background | `imageBackground`, `pageSpacing` |
| Comics | Reading Behavior | `alwaysShowChapterTransition`, `chapterTitleCard`, `autoScrollSpeed`, `autoScrollPauseWithChrome`, `autoPageTurnSeconds`, `menuHideSensitivity` |
| Comics | Paged | `splitDoublePages`, `dualPageSpread`, `dualPageOnFoldable`, `separateFirstPage`, `scaleType`, `zoomStartPosition`, `cropBorders`, `cropBordersLongStrip`, `autoDetectCropAmount`, `cropAmount`, `pagedAutoZoomWidePages`, `pagedPanWideImages`, `pagedRotateWidePages`, `longStripAutoZoomWidePages`, `longStripPanWideImages`, `longStripRotateWidePages`, `longStripSidePadding`, `endOfChapterAlignment`, `longStripPinchZoom`, `smoothWheelScroll` |
| Comics | Navigation | `postScrollTapCooldown`, `doubleTapToZoom`, `disableZoomOut`, `bottomBarCenterSlot`, `zoomButtons` |
| Comics | Actions | `floatingButtons`, `floatingButtonLabels` |
| Novels | Reading Mode | `readingMode` (scroll, paged LTR, paged RTL), `lastPagedRtl`, `showReadingStatus` |
| Novels | Typography | `font`, `fontSize`, `lineSpacing`, `paragraphSpacing`, `margins`, `marginsVertical`, `justify`, `firstLineIndent` |
| Novels | Background | `textBackground`, `autoDarkPage`, `darkPage`, the dimmer |
| Novels | Page | `dualPage`, `spine`, `spineWidth`, `pageEdges`, `pageCurl`, `animatePageTransitions` |
| Novels | Input and Chapters | `tapZones`, `invertTapZones`, `customTapGrid`, `volumeKeysPageTurn`, `invertHardwareKeys`, `skipChaptersMarkedRead`, `autoScrollSpeed`, `tapToPauseInsteadOfHold`, `showActionsOnLongTap`, `preloadPolicy`, `autoDeleteReadChapters` |
| Novels | Display | `rotationLock`, `fullScreen`, `keepScreenOn`, `showPageNumber` |
| Novels | E-Ink | `einkMode`, `flashOnPageChange`, `flashEveryPages`, `flashDurationMs`, `flashColor` |
| Novels | Actions | `markColor`, `markStyle`, `markSelectionOffered`, Reset Novel Reader Settings |

AI upscaling is a later slice and has no row here. Text Replacement is a page of its own (text-replace.md) with a row on the Novels page.

Defaults that matter for tests: comics start in Long Strip with Fit Width, Buttons navigation, full screen on, the chrome hides after
30 s (Low), zoom buttons off, Cache Ahead standard (8 pages), preload policy Always. Novels start in Scroll, font System at 100
percent, line spacing 1.0, paragraph spacing 14, margins 100 percent, background Paper, marks yellow highlighter. The complete
default of every key is in `ComicReaderSettings` and `NovelReaderSettings` and in their KDoc.

### 10.4 What a platform adds

A row may be hidden or disabled by the device: the rotation lock where `rotationLockIgnored` (iPad, Mac), e-ink options where
`supportsEink` is false, the two volume key rows (`volumeKeysPageTurn`, `volumeKeyScrollPercent`) wherever `supportsVolumeKeys` is
false, Sharper Pages on the Light tier, the dual page rows on a phone. `ReaderDevice` carries these; the holder applies them, and
a write for a row the device hides is ignored whatever a stale view sends, so both platforms hide the same rows.

**Volume keys are Android only, as in the Flutter app** (`volumeKeys` is `shown: androidOnly`, and `reader_volume_keys.dart`
says iOS has no public API for it). An `AVAudioSession` output volume observer is not a capture: the system volume and its HUD
still change, and at the minimum or maximum volume no event fires, so the row text "The volume buttons stop changing the volume
inside the reader" would be untrue on an iPhone. So `ReaderDevice.supportsVolumeKeys` is true on Android only, the bridge's
`DeviceSnapshot.supportsVolumeKeys` is false on every Apple device, and Apple has no volume key observer. The Mac has no volume
rows either.

## 11. Novel layout, pagination and marks

Everything in [ADR 0017](../adr/0017-novel-text-layout.md) applies. What the tasks need beyond it:

### 11.1 The pipeline

`ChapterBodies` splits the chapter text into paragraphs (`ProseText.paragraphs`), indents them when First Line Indent is on, and
puts them in `NovelText`. The renderer measures with its engine through `ParagraphMeasurer`, calls
`ProsePagination.paginate(paragraphs, measurer, maxWidth, maxHeight, paragraphSpacing)` and draws the slices. The text area is
the window minus the margins: horizontally 24 pt times `margins` / 100 (48 pt outside a spread), on a wide window a column of
700 pt times 100 / `margins`; vertically the page insets scaled by `marginsVertical` / 100, with the top never smaller than the
cutout plus 8 pt in full screen. The font size is 16 pt (18 pt on a large window) times `fontSize` / 100 times the face's
`sizeScale`.

**One rule for drawing a page** (ADR 0017). A page is one text view holding the text of its slices, set up with exactly what the
measurer used: the same width, font, size scale, line spacing and justification, simple line breaking and no hyphenation, so
it breaks lines where the paginator measured. A slice's `top` and `height` are the paginator's arithmetic, not a rectangle the
platform clips to; the clip window only widens the view's visible bounds so glyph bleed is not cut. A scroll mode paragraph is
the same paragraph at the same width. Each platform builds the measurer's layout and the page's from one function so they
cannot drift, and a test checks that a page's text lays out in the line count its slices measured (hosted Swift tests on Apple;
Android has no text layout in a JVM test, so there it is a device test in the report).

### 11.2 Reflow

On a change of font, size, spacing, margins, justify, indent or window size: paginate again off the main thread, take
`ProsePagination.anchorAt(oldPages, currentPage)`, and show `pageOf(newPages, anchor)` (`reflowedPageIndex`). Scroll mode keeps the
first visible `ProseAnchor` the same way. Pagination is one pass from the first paragraph, because a page break depends on the page
before it and `pageOf`, `anchorAt` and `reflowedPageIndex` need every page, so a page deep in the chapter appears when the pass
reaches it: the old page stays on screen until the new pagination is ready for it, and a first open shows the loading state until
the pass reaches the resume place. There is no incremental API. The cost is budgeted (6.1) and benchmarked on both platforms, and
scroll mode lays out only the paragraphs near the viewport.

### 11.3 Progress and resume

The viewport reports `NovelViewport(paragraph, offset, fraction, page, pageCount, extent, scrollOffset)`; `fraction` is
`ProseDocument.fractionOf`, and text that fits (`ViewportProgress.novelFits`: one page when paged, extent 0 when scrolling) reads 1. A
resume is `ProseDocument.anchorAt(fraction)` followed by `pageOf` or a scroll to the paragraph. The dock's start label for a novel
is the page ("Page 3 of 41" while paged) or the percent in scroll mode.

### 11.4 Marks

A highlight, a note and a bookmark are a `NovelMark(id, chapterId, kind, quote, prefix, occurrence, paragraph, progress, color,
style, note, createdAt, updatedAt)`. The reader builds the anchor from the selection with `MarkAnchors.build` and places marks
with `MarkAnchors.place` when a chapter opens or its text changes. Placement order: the stored paragraph with its prefix, then
the occurrence in that paragraph, then the whole chapter; whitespace and quote characters are normalised on both sides
(`normalizeWithMap` keeps the map back to the original offsets so a decoration lands on the right characters). A mark that
cannot be placed is kept and listed in the marks sheet but not drawn. A bookmark stores an excerpt of the page top and is found
again with `locateBookmark`. The store caps a title at 5000 marks and a note at 5000 characters, and the update time only moves
forward.

The marks sheet lists the whole title's marks (`ReaderSheet.Marks(marks, chapters)`, the chapters in reading order). The tab, the
sort and the search are the view's own state, and `MarksArrangement` decides the rows from them on both platforms: the tabs All,
Highlights (a note is also a highlight), Notes and Bookmarks; By Chapter (reading order, then the place in the chapter, a mark of
a chapter that is not listed last) or Newest First; a search over the text, the note and the chapter name; the label of the
chapter in each row, and "Chapter unavailable" with no jump for a mark whose chapter the sheet does not list; a confirmation before
a mark that carries a note is deleted; Share as Card on the rows that have text to quote. The Dart cases of `arrangeMarks` are
`MarksArrangementTest`.

### 11.5 Find, share, e-ink

Find in Chapter is `ProseFind.find` over the paragraphs (case insensitive, whitespace and quote folding, at most 2000 hits); the
hits are drawn through `ProseDecorations` and the page of a hit is `ProseFind.pageOf`. Share as Card is an editor sheet (`ReaderSheet.ShareCard(ShareCardRequest)`, opened by `ShareAsCard` from the selection menu or a
row of the marks sheet): a live preview of a card 360 wide (`ExcerptCard.WIDTH`, rendered at three times that for sharing), the
templates Plain, Margin and Folio, the fourteen fonts, the page colours, a "Name on the card" field (40 characters at most, a
default name when blank), Share, and Save on the Mac, whose share menu cannot keep a file. The template, font, page and name start
from the reader's own font and page and are not kept. The words on the card are decided in shared code: `ExcerptCard.quote`
collapses indent and whitespace, drops empty lines and cuts at 1200 characters with an ellipsis, and `quoteSize` sizes the quote by
its length, so both platforms print the same text; the drawing is the platform's. Android writes the PNG under
`cacheDir/reader_share/` and shares it through a `FileProvider` (`<applicationId>.reader.share`, declared by `android-reader-wiring`
with its path file), because an image `ACTION_SEND` needs a content URI and the app asks for no storage permission; the Apple
platforms render the card with `ImageRenderer` and hand the image to the system share sheet. E-ink uses `EinkRefresh` and `FlashCounter` (a flash every Nth turn,
clamped 1 to 10, hold 50 to 1000 ms) and the `Flash` command; page curl and animations are off in e-ink mode.


### 11.6 Fonts

`NovelFont` has fourteen entries: the system face and thirteen bundled families (Literata, EB Garamond, Crimson Text, Libre
Baskerville, Atkinson Hyperlegible, Lexend, Nunito, Courier Prime, OpenDyslexic, Coming Soon, Patrick Hand, Comic Neue, Kalam).
That is thirteen files and thirteen licence texts, copied from `assets/fonts/novel` of the Flutter app; OpenDyslexic is an
OpenType file (`.otf`) and the others are TrueType. Libre Baskerville and Lexend are variable fonts, which the Flutter app pins to
weight 400 (`FontVariation.weight(400)`) so they do not render at their heaviest instance. Android pins it in the `font-family`
XML with `android:fontVariationSettings`, Apple with a CoreText variation on the font descriptor, and a test on each platform
checks that the two faces carry it. A face a build lacks falls back to the system face, and the layout is measured with the
face actually used.

### 11.7 Selection and its offer

Text is selectable only while Show Actions On Long Tap is on, because the platform's selection takes the long press; the Mac, where
a mouse drags a selection, is the exception (`ReaderDevice.selectsWithPointer`). `NovelSelection.selectable` is the one test, and
the renderers use it: a text view is selectable exactly when it says so, and a `Selection` event exists only then.

With selection on, a tap that finds auto scroll running stops it. With selection off the long press is free, and the reader takes
it in this order (`NovelSelection.longTap`, ported from `_handleLongPress` and `_offerTextSelection`): the renderer reports
`Tap(longTap = true)`; running auto scroll stops, unless Tap To Pause Instead Of Hold moved the stop to a tap; then, if the offer
was never shown, the reader writes `markSelectionOffered = true` and opens `ReaderSheet.SelectionOffer` ("Highlight and Add Notes",
Turn On, Not Now). Turn On (`AcceptSelectionOffer`) writes `showActionsOnLongTap = true` and closes the offer; Not Now
(`DeclineSelectionOffer`, or any other way of closing it) only closes it, and it is not offered again. The novel controller opens
the offer (it receives the long tap, and the offer holds only a flag, so `host.update` may open it) and the marks controller
answers the two events. (The Flutter code stops auto scroll on a long tap with Tap To Pause on as well; its setting text and the
comic reader say the hold is free then, so this follows the text.)

## 12. Image processing

Everything here needs pixels, so the platform reads them and the shared rules decide. These rules never receive a full
picture: they receive a `PixelGrid` (width, height, one RGB value per pixel) of a small raster the platform already holds, or the
aspect ratio of a page. (The one place a whole picture's bytes reach Kotlin is the scrambled path of section 7, which is the
descrambler's and not these rules'.) The numbers are the Flutter app's.

| Feature | Platform work | Shared rule |
| --- | --- | --- |
| Auto crop borders | Decode a thumbnail with a long side of 256 px once per page, hand it over as a grid. | `BorderCrop.scan`: samples 24 points along each edge row, compares to the corner colour with a tolerance of 12 per channel, caps a scan at 20 percent of either axis, returns the insets; `transformFor(scale, alignX, alignY)` recentres an asymmetric crop. Up to 3 chapters keep scan results. The fixed percent crop (0 to 25) is `fixedPercentScale`. While a scan has not landed, the fixed percent is used. Long strip uses `cropBordersLongStrip`, falling back to `cropBorders`. |
| Page background (Auto) | Decode a 48 by 48 thumbnail of the page (not for pictures under 4 px or over 24 MB), keep the colour of the last 160 pages. | `PageBackgroundSample.of(grid)`: average of the ring; the page is uniform if 90 percent of the ring is within a tolerance of 22 of the average, then that colour (snapped to white at 250 and above, to black at 5 and below), else white or black by luminance above 0.5. In a strip each page paints its own colour behind itself; in paged mode the current page and the next two are sampled. |
| Webtoon detection | Report each decoded page's aspect (`PageDecoded`). | `WebtoonDetection`: skip the first page, take four, the median aspect at most 0.45 is a webtoon; fewer than two samples is no answer. One directional: it only switches a paged title to a long strip. |
| Colour filters | Apply one colour matrix or filter chain per page, and the dimmer and flash overlays. | `PageColorFilter`: four stages in a fixed order, saturation (grayscale is saturation zero), brightness and contrast about the mid grey of 128, the paper matrix, invert; the same matrices on both platforms. `TintBlendMode` and the dimmer colour and opacity are the overlay's. |
| Wide pages | Report aspects. | A page with aspect above 1.15 (never the first page) may rotate 90 degrees (portrait only), auto zoom to `clamp(aspect, 1.4, 2.2)` anchored by `ZoomStartPosition` (Automatic is right for right to left, else left), or pan only. |
| Huge pages | Read the picture's size from its header. | `PageDecoding.plan`: whole or tiles (section 6.1). The Flutter app's texture workaround is replaced by this. |
| Scrambled pages | The loader fetches the body, hands it to `ImageDescrambleGateway` and decodes what comes back (section 7, ADR 0016). | none: the descrambler is the source engine's. Nothing is cached on disk, so no warm and an in memory tile source. |
| Upscaling | none | Later slice (a tracker row); it would answer through the `DownloadedPages` seam with the `file` references of an upscaled copy. |

A scan or a sample that fails (a decode error, a cancelled load) leaves the default: no crop, the configured background. It is
never an error the reader sees.

## 13. Platform behavior

| Behavior | Android | iPhone and iPad | Mac |
| --- | --- | --- | --- |
| Immersive mode | Full Screen on: sticky immersive bars through `WindowInsetsController`, transparent system bar colours, applied again whenever the window regains focus and on resume, because OEM skins (the owner's Honor phone) drop the sticky mode on a transient focus loss such as the notification shade or a permission dialog and leave a black gap (Mihon's `onWindowFocusChanged`); the chrome insets include the cutout when Show Content In Cutout is on, which is the default (off, the pages keep clear of a camera cutout and a black bar shows above them) | Full Screen on: the status bar and home indicator hidden; the chrome stays inside the safe area | Full Screen on and the window in native full screen: the menu bar and the Dock hidden; the chrome stays inside the window |
| Orientation | `requestedOrientation` from the plan (Rotation Lock and the session rotation of the floating button); restored when the reader closes | `UIWindowScene.requestGeometryUpdate` on iPhone; ignored on iPad (`rotationLockIgnored`) | none: a window resizes (`rotationLockIgnored`) |
| Keep Screen On | `FLAG_KEEP_SCREEN_ON` through owner tokens (the plan's `keepAwake` is the setting or a running auto scroll; the last release clears it) | `isIdleTimerDisabled` through the same owner tokens | an `IOPMAssertion` display sleep assertion while the plan says so and the window shows |
| Keys | Compose key events: arrows, Space, Page keys, Enter, Escape, volume keys when Volume Keys Page Turn is on (consumed only then) | `onKeyPress` and `UIKeyCommand` (iPad keyboard); no volume keys, iOS has no public way to capture them (10.4) | `onKeyPress`: also Cmd plus and minus and zero, Cmd W, Home, End, Up and Down by a line; the Reader menu |
| Pointer | Mouse wheel scrolls (smooth wheel is a later slice); the activity handles keyboard and navigation configuration changes (`keyboard` and `navigation` in `configChanges`), so attaching a keyboard keeps the strip position | iPad pointer: wheel, pinch, a secondary click for the page actions | Trackpad pinch and smart magnify, wheel, right click for the page actions, hover edges for the chrome |
| Back | Closes a sheet first, then the reader | The back swipe and the Escape key; the same order | The Escape key and Cmd W; the same order |
| Process death | The route's three strings rebuild the holder, and the chapter on screen is kept in the entry's `SavedStateHandle` (`chapterId`), so a reader who stepped returns to it; the position was flushed on `ScreenStopped` | Same, with `@SceneStorage` | Same |
| Battery and clock | `BatteryManager`; the clock from the system | `UIDevice` battery level in steps of 5, shown with a "~" when the level is a multiple of 5; on a phone the status bar already shows both when the bars are not hidden | IOKit power sources; a desktop Mac has no battery and the bar leaves it out |
| E-ink | Supported (a flash overlay and no animations) | Not offered | Not offered |
| Discord Rich Presence | none | none | Mac only, a seam called by the session (not in incognito) |
| Handoff | none | a seam called by the session | a seam called by the session |
| Reading hours (parental controls) | A gate seam: closes the reader at the end of the allowed hours | Same | Same |

The window state is decided by the shared `WindowPlan` (tested on the JVM) and applied by one effect per platform.

## 14. Error and empty states

The reader shows an error only where the reader cannot continue; a failed page is local to its cell. `AppError` maps to the
app's `ScreenError` (kind and sentence) through `toScreenError`; the view picks the icon by kind.

| Where | Cause | Shown | Action |
| --- | --- | --- | --- |
| Whole reader | Source, title or chapter list fetch failed | Error state, no chapter | Retry, Close |
| Whole reader | Content rules hide the title | "This title is hidden by your content settings." | Close |
| Whole reader | Source gone, off or locked | "This source is not installed, is switched off, or is closed by the restricted content lock." | Close |
| Whole reader | Chapter not in the list and not found by number | "This chapter is no longer listed by the source." | Open series, Close |
| Chapter | `chapterPages` failed | Error state under the chrome | Retry |
| Chapter | No pages, countdown in the name | Countdown, reloads at zero | none |
| Chapter | No pages, no countdown | "This chapter has no pages." (comic) or "This chapter has no text." (novel) | Retry |
| Page | Network, timeout, server or decode error | "Page 7: No connection" and the rest of the Flutter sentences, in the cell | Retry (evicts the cache entry) |
| Page | Descramble failed | "Page 7: Couldn't load this page" | Retry |
| Navigation | No next or previous chapter | Toast "You're all caught up. No newer chapters yet." or "This is the first chapter." | none |
| Settings write | Refused | Message "Couldn't save your reading settings." | none |
| Marks | Title full (5000), store refused | Message | none |
| Progress write | Refused | Nothing shown; the detail goes to the `ErrorLog` and the next write retries | none |

## 15. Performance rules applied (ADR 0008)

- **No full decode on the main thread.** Pictures are decoded at the size shown on a background queue or executor, never larger
  than their own size; pages beyond the budget are tiled.
- **Bounded memory.** The decoded page cache is bounded in bytes by `ReaderBudgets`, not in pictures; the Light tier lowers it;
  Sharper Pages raises it within a cap. A 200 page chapter costs the same as its last twelve screens. The cache is the reader's own and is released when the reader closes (6.3).
- **Bounded concurrency.** Four background fetches (two on Light), 45 s each, deduplicated, dropped when the network class no
  longer allows them.
- **Coalesced events.** A renderer reports the viewport at most once per frame and only on change, an offset that moves alone at
  most every 50 ms (`ViewportReport.comicDue`), so a fling does not cross into Kotlin and onto the lane every frame; the holder
  publishes state only on a visible change; progress is written on a 4 s delay armed by movement.
- **No idle work.** No periodic ticker and no per frame work while the reader is still. The hide timer, the progress delay, the
  reading time credit (every 2 minutes) and the info bar clock (at the minute, only while it shows) are single delayed tasks,
  cancelled when the screen goes.
- **Lists.** Every lazy list (strip, chapter sheet, marks, Pages grid) has stable keys and content types; a list is read once per
  composition or `body`.
- **Compose stability.** `ReaderUiState` and its parts are plain data classes of stable types (the stability gate checks the
  screens); `ReaderCommand` and `ReaderSheet` are sealed interfaces of data classes. The model packages the leaf composables take are
  listed in `androidApp/compose-stability.conf` by the baseline (`core.model.reader.*` and `core.model.reader.novel.*`, because the
  pattern covers one package), so no UI task edits that file.
- **Start up.** The settings document is read once when the holder starts; opening does the two network calls in parallel; the first
  page decode starts as soon as the pages are known, before the chrome finishes sliding in.
- **Battery.** No wake lock beyond Keep Screen On; auto scroll runs on the display clock only while the reader is in front.

### 15.1 Tests for the budgets

Shared parts: `ReaderBudgetTest` (in `feature/reader`) holds the budget tests of the contract, using `scaledBudget` so a slow CI
machine scales them: a 500 page strip laid out with 10,000 lookups in 10 ms, a 2,000 chapter list sorted and filtered in 40 ms,
a 200,000 character chapter paginated in 50 ms with a reflow map in 5 ms, 500 marks placed in 300 paragraphs in 200 ms, the settings
document encoded and decoded in 10 ms, a title of 500 chapters opened into 200 pages in 100 ms. `PageDecodingTest` pins when a page
is tiled. Each shared task adds the budget test of what it writes (the session's 200 progress events cause at most one write per
4 s; the preload gate never runs more than its limit; the page window never names more than the ceiling). `reader-integration`
adds the scale tests over the real stores.

Native parts: benchmark entries, written by `android-reader-benchmarks` and `apple-reader-perf` (17.7). They record time to first
page (the `screen.reader.load` span, which ends at the first decoded page), the first page of a novel (a 200,000 character chapter
resumed at 70 percent: that span, which then ends at the first `NovelViewport`, and the `reader.novel.paginate` pass, budgeted in
6.1), strip scroll frames (P99 frame duration against 1 / the refresh rate), memory after a 200 page chapter with the reader open
(the byte budget plus 40 MB) and again after the reader is closed (within 50 MB of the level before it opened, ADR 0008), and the
cost of five minutes of auto scroll (`PowerMetric` on Android, `XCTCPUMetric` and an Energy Log on Apple), and compare against
ADR 0016 and ADR 0017. Their pages and text are generated, never read from a remote source: Apple generates them in memory,
Android serves them from a local fixture source (6.4). The Mac has no test bundle and is measured by hand with Instruments; the
Apple document says how. The numbers come from a device run by the orchestrator; the first run commits a baseline.

## 16. Tracing and testing

**Tracing.** Three spans, named in `TraceNames`: `screen.reader.load` (the holder starts to the first page picture on screen: the
first `PageDecoded` of a comic, the first `NovelViewport` of a novel, or at once for a body with nothing to draw; ended once, and
`ReaderFirstPictureTest` pins it), `reader.chapter.load` (one chapter's pages), `reader.novel.paginate` (one pagination, the
platform's measuring pass). The platforms add their own signposts and trace sections under the same names (`ReaderOpenBenchmark`
reads `screen.reader.load`, `ReaderNovelOpenBenchmark` also `reader.novel.paginate`).

**Testing.**

- Shared: `commonTest`, fakes not mocks (`FakeReaderPreferences`, `FakeNovelMarks`, `FakeSourceClient` with `pagesHandler` and
  `pagesCalls`, `FakeReadingHistory`, `FakeReadMarks`), `ReaderFixture` (a lazy holder over fakes, `settle()`, `advance(ms)` that moves the
  wall clock and the virtual clock together) for everything that goes through the holder. A test that leaves a screen while a
  call is in flight holds the call on a gate and checks that nothing is published.
- SQL: `jvmTest` with the JDBC driver (`SqlNovelMarksTest`, `NovelMarkMigrationTest`, `verifySqlDelightMigration`).
- Every holder that keys a list has a fixture that repeats an id where it can repeat.
- Android UI tasks: JVM unit tests of the pure parts they split out, tag name tests, the string coverage walk, and a device list
  in the report. Apple UI tasks: hosted Swift tests that drive the view controllers with in-memory loaders, identifier tests, and
  a simulator list in the report.
- Dart parity: each task names the Dart tests it ports; a Dart test with no counterpart is listed in section 18.1.

## 17. The work

### 17.1 The tasks

Twenty six tasks in fourteen waves of at most two. Each owns disjoint paths; no task edits a path another owns. `Depends on` decides where a worktree starts (17.2) and names the library tasks (the draft list is a local checkout) whose files a reader task edits: a library file that appears in a reader task's `Owns` (the build file, the application class, the routes, the manifest, the Library and History route files, the shell's request performer and tab scaffold) is edited only after the library task that owns it has merged, because the reader task depends on it. The frozen files, changed only by the architect or the orchestrator, are listed in 17.4 item 4. A task that needs a change in one of them asks the orchestrator, who makes it between waves. A task that needs a test double the fakes lack writes it in its own test folder.

**Dependencies the briefs need are already in the baseline.** `feature/reader`, `data/reader` are registered in `settings.gradle.kts` and have their build files; `core/preferences` has the JSON library; `androidx.recyclerview` 1.4.0 is in the version catalog and is added to the Android build by `android-reader-foundation`; no Apple dependency is added. The reader's model packages are in `androidApp/compose-stability.conf` too, so no UI task edits that file. A brief that finds another missing dependency stops and asks the orchestrator. Every wiring file a shared task fills already exists, one per area, owned by exactly one task (the six controller files, `SettingSpecs.kt`, `ReadingSettingsViewModel.kt`).

| Id | Task | Kind | Depends on | Owns |
| --- | --- | --- | --- | --- |
| `reader-source-gateway` | Source gateway: the scrambled flag of a chapter's pages | shared | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/JsonSourceMapper.kt`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/runtime/JsonSourceMapperScrambledTest.kt` |
| `reader-session` | Reader session: chapter stepping, completion, progress and history writes, reading clock, presence seams | shared | none | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/session/SessionController.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/session/chapters/**`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/session/progress/**`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/session/presence/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/session/SessionController*Test.kt`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/session/chapters/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/session/progress/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/session/presence/**` |
| `reader-comic-input` | Comic input: tap zones, keys, the paged step, zoom commands, scrubber, floating buttons, auto scroll, reading mode actions | shared | `reader-session` | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/comic/ComicInputController.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/comic/input/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/comic/input/**` |
| `reader-comic-flow` | Comic flow: viewport to progress, the four chapter navigation modes, the preload gate, Cache Ahead and webtoon detection | shared | `reader-session` | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/comic/ComicFlowController.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/comic/flow/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/comic/flow/**` |
| `reader-novel-vm` | Novel reader holder: viewport and character progress, Find in Chapter, edge navigation, status footer, auto scroll | shared | `reader-session` | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/novel/NovelController.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/novel/viewport/**`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/novel/find/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/novel/viewport/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/novel/find/**` |
| `reader-novel-marks` | Novel marks: selection to highlight, note and bookmark, editing, jumping, and the marks sheet state | shared | `reader-session` | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/novel/NovelMarksController.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/novel/marks/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/novel/marks/**` |
| `reader-sheets-vm` | Reader sheets: the chapter sheet with its Pages tab, jump to page, page actions and Mark Read Up To Here | shared | `reader-session` | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/sheets/SheetsController.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/sheets/chapters/**`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/sheets/pages/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/sheets/**` |
| `reader-settings-vm` | Reading settings holder: the complete row tables of the comic and novel pages, overrides, reset and title filters | shared | none | `feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/settings/SettingSpecs.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/settings/ReadingSettingsViewModel.kt`<br>`feature/reader/src/commonMain/kotlin/moe/boundless/feature/reader/settings/specs/**`<br>`feature/reader/src/commonTest/kotlin/moe/boundless/feature/reader/settings/**` |
| `android-reader-foundation` | Android reader foundation: build wiring, page warmer, network class, device, texture limit, window effects, battery | build-infra | `android-library-background` | `androidApp/build.gradle.kts`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/reader/platform/**`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/reader/common/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/platform/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/common/**`<br>`androidApp/src/main/res/values/strings_reader.xml` |
| `android-reader-comic` | Android comic renderer: RecyclerView long strip and paged mode, zoom layer, tiles, page loading, image processing | android-ui | `android-reader-foundation`, `reader-comic-input`, `reader-comic-flow` | `androidApp/src/main/kotlin/moe/boundless/kmp/reader/comic/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/comic/**`<br>`androidApp/src/main/res/values/strings_reader_comic.xml` |
| `android-reader-chrome` | Android reader chrome: top bar, dock with scrubber, info bar, floating buttons, toasts and the state screens | android-ui | `android-reader-foundation`, `reader-session` | `androidApp/src/main/kotlin/moe/boundless/kmp/reader/chrome/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/chrome/**`<br>`androidApp/src/main/res/values/strings_reader_chrome.xml` |
| `android-reader-settings` | Android Reading settings: the generic row screens, tap grid editor, floating button picker and title filters | android-ui | `android-reader-foundation`, `reader-settings-vm` | `androidApp/src/main/kotlin/moe/boundless/kmp/reader/settings/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/settings/**`<br>`androidApp/src/main/res/values/strings_reader_settings.xml` |
| `android-reader-sheets` | Android reader sheets: chapter sheet with its Pages tab, quick settings sheet, jump to page, page actions, find, marks | android-ui | `android-reader-foundation`, `android-reader-settings`, `reader-sheets-vm`, `reader-novel-vm`, `reader-novel-marks` | `androidApp/src/main/kotlin/moe/boundless/kmp/reader/sheets/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/sheets/**`<br>`androidApp/src/main/res/values/strings_reader_sheets.xml` |
| `android-reader-novel` | Android novel renderer: StaticLayout pagination, scroll and paged text views, selection, marks, find and share card | android-ui | `android-reader-foundation`, `reader-novel-vm`, `reader-novel-marks` | `androidApp/src/main/kotlin/moe/boundless/kmp/reader/novel/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/novel/**`<br>`androidApp/src/main/res/values/strings_reader_novel.xml`<br>`androidApp/src/main/res/font/novel_*.ttf`<br>`androidApp/src/main/res/font/novel_*.otf`<br>`androidApp/src/main/res/font/novel_*.xml`<br>`androidApp/src/main/res/raw/novel_licence_*.txt` |
| `android-reader-wiring` | Android reader wiring: the route, the screen, navigation from every entry, Koin graph and the Reading row in More | android-ui | `android-reader-foundation`, `android-reader-comic`, `android-reader-chrome`, `android-reader-settings`, `android-reader-sheets`, `android-reader-novel`, `android-shell`, `android-library`, `android-history`, `reading-history` | `androidApp/src/main/kotlin/moe/boundless/kmp/BoundlessApplication.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/settings/SettingsScreen.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/reader/ReaderRoute.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/reader/ReaderScreen.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/reader/ReaderKeys.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/reader/wiring/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/reader/wiring/**`<br>`androidApp/src/main/res/values/strings_reader_wiring.xml`<br>`androidApp/src/main/AndroidManifest.xml`<br>`androidApp/src/main/res/xml/reader_share_paths.xml`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/library/*Route.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/history/*Route.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/navigation/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/navigation/**` |
| `android-reader-benchmarks` | Android reader benchmarks: time to first page, strip scroll frames, memory after 200 pages, novel open | android-ui | `android-reader-wiring` | `benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderJourneys.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderTags.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderOpenBenchmark.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderNovelOpenBenchmark.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderScrollBenchmark.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderMemoryBenchmark.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/ReaderPowerBenchmark.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/FixtureServer.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/FixtureData.kt`<br>`benchmark/src/main/assets/fixture/**`<br>`benchmark/src/main/AndroidManifest.xml`<br>`androidApp/src/benchmark/AndroidManifest.xml`<br>`androidApp/src/benchmark/res/xml/benchmark_network_security_config.xml`<br>`docs/performance/reader-android.md` |
| `apple-reader-bridge` | Apple reader bridge: umbrella exports, screen factories, platform seams in Swift and the callback bridge | build-infra | `apple-library-background` | `shared/build.gradle.kts`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/ReaderBridge.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/Screens.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/BoundlessApple.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/Services.kt`<br>`shared/src/appleTest/kotlin/moe/boundless/shared/ReaderBridgeTest.kt`<br>`shared/src/appleTest/kotlin/moe/boundless/shared/ReaderScreensTest.kt`<br>`apple/Shared/Sources/Features/Reader/Platform/**`<br>`apple/Tests/ReaderPlatformTests/**` |
| `apple-reader-comic` | Apple comic renderer: UICollectionView long strip and paged mode, zoom container, ImageIO decoding, tiles, image processing | apple-ui | `apple-reader-bridge`, `reader-comic-input`, `reader-comic-flow` | `apple/Shared/Sources/Features/Reader/Comic/**`<br>`apple/Tests/ReaderComicTests/**` |
| `apple-reader-chrome` | Apple reader chrome: Liquid Glass top bar, dock with scrubber, info bar, floating buttons, toasts and the state screens | apple-ui | `apple-reader-bridge`, `reader-session` | `apple/Shared/Sources/Features/Reader/Chrome/**`<br>`apple/Tests/ReaderChromeTests/**` |
| `apple-reader-settings` | Apple Reading settings: the generic row screens, tap grid editor, floating button picker and title filters | apple-ui | `apple-reader-bridge`, `reader-settings-vm` | `apple/Shared/Sources/Features/Reader/Settings/**`<br>`apple/Tests/ReaderSettingsTests/**` |
| `apple-reader-sheets` | Apple reader sheets: chapter sheet with its Pages tab, quick settings sheet, jump to page, page actions, find, marks | apple-ui | `apple-reader-bridge`, `apple-reader-settings`, `reader-sheets-vm`, `reader-novel-vm`, `reader-novel-marks` | `apple/Shared/Sources/Features/Reader/Sheets/**`<br>`apple/Tests/ReaderSheetsTests/**` |
| `apple-reader-novel` | Apple novel renderer: TextKit 2 pagination, scroll and paged text views, selection, marks, find and share card | apple-ui | `apple-reader-bridge`, `reader-novel-vm`, `reader-novel-marks` | `apple/Shared/Sources/Features/Reader/Novel/**`<br>`apple/Tests/ReaderNovelTests/**` |
| `apple-reader-mac` | Apple Mac readers: the AppKit comic and novel renderers, keys, window, battery and keep awake | apple-ui | `apple-reader-bridge`, `apple-reader-comic`, `apple-reader-novel` | `apple/Shared/Sources/Features/Reader/Mac/**`<br>`apple/Tests/ReaderMacTests/**` |
| `apple-reader-wiring` | Apple reader wiring: the route, the screen, navigation from every entry, Mac commands and the Reading row in More | apple-ui | `apple-reader-bridge`, `apple-reader-comic`, `apple-reader-chrome`, `apple-reader-settings`, `apple-reader-sheets`, `apple-reader-novel`, `apple-reader-mac`, `apple-shell`, `apple-library`, `apple-history`, `apple-series-library`, `reading-history` | `apple/Shared/Sources/Navigation/Routes.swift`<br>`apple/Shared/Sources/Navigation/Destinations.swift`<br>`apple/Shared/Sources/Navigation/NavigationModel.swift`<br>`apple/Shared/Sources/Features/Series/SeriesRoutes.swift`<br>`apple/Shared/Sources/Features/Library/*Routes.swift`<br>`apple/Shared/Sources/Features/History/*Routes.swift`<br>`apple/Shared/Sources/Features/Settings/ReadingSettingsRow.swift`<br>`apple/Shared/Sources/Features/Reader/ReaderScreen.swift`<br>`apple/Shared/Sources/Features/Reader/ReaderRoutes.swift`<br>`apple/Shared/Sources/Features/Reader/Host/**`<br>`apple/Shared/Sources/BoundlessApp.swift`<br>`apple/macOS/ReaderCommands.swift`<br>`apple/Tests/ReaderWiringTests/**`<br>`apple/Tests/SeriesTests/SeriesActionsTests.swift`<br>`apple/Tests/ShellTests/**`<br>`apple/Tests/FoundationTests/NavigationModelTests.swift`<br>`apple/Tests/LibraryTests/**`<br>`apple/Tests/HistoryTests/**` |
| `apple-reader-perf` | Apple reader performance tests: time to first page, strip scroll hitches, memory after 200 pages | apple-ui | `apple-reader-wiring` | `apple/Tests/ReaderPerfTests/**`<br>`docs/performance/reader-apple.md` |
| `reader-integration` | Reader integration: end to end flows over the real data layer, the graph, the scale tests, final documents and verification | shared | `library-integration`, `reader-source-gateway`, `reader-session`, `reader-comic-input`, `reader-comic-flow`, `reader-novel-vm`, `reader-novel-marks`, `reader-sheets-vm`, `reader-settings-vm`, `android-reader-foundation`, `android-reader-comic`, `android-reader-chrome`, `android-reader-settings`, `android-reader-sheets`, `android-reader-novel`, `android-reader-wiring`, `android-reader-benchmarks`, `apple-reader-bridge`, `apple-reader-comic`, `apple-reader-chrome`, `apple-reader-settings`, `apple-reader-sheets`, `apple-reader-novel`, `apple-reader-mac`, `apple-reader-wiring`, `apple-reader-perf` | `integration/build.gradle.kts`<br>`integration/src/jvmTest/kotlin/moe/boundless/integration/reader/**`<br>`androidApp/proguard-rules.pro`<br>`ARCHITECTURE.md`<br>`README.md`<br>`docs/PORTING.md`<br>`docs/performance/reader.md`<br>`docs/performance/benchmarks.md` |

### 17.2 The baseline commit and worktrees: at most two at a time

The same model as the library (library 17.2) for the same reason: 16 GB of RAM, one Gradle process per worktree, many tasks editing
one module under `allWarningsAsErrors`.

**The baseline.** The architect's work sits uncommitted in a local checkout (branch `design/reader`, cut
from `2ab908b`), because the architect never commits. **The orchestrator commits it as the baseline** before any task starts:

```bash
cd <your checkout>
git status --short        # every line must be architect work (the paths below); anything else stays out of the commit
git add ARCHITECTURE.md README.md androidApp/compose-stability.conf core data docs feature gradle settings.gradle.kts
git status --short        # nothing may remain unstaged or untracked
git commit -m "Add the reader contract: design, ADRs 16 and 17, migration 4, reader rules, settings, novel text, marks, state holder skeleton, fakes"
cd <your checkout>
test -z "$(git status --short)"
git merge --no-ff design/reader -m "Merge the reader contract"     # no file is edited on both sides (checked when this was written)
git tag reader-baseline    # the commit wave 1 starts from; written down as <baseline>
test -z "$(git status --short)"
```

Never `git add -A` here: other agents leave diffs, staged files and stashes in this repository. `reader-tasks.json` lives in
a local checkout, outside the repository, and is not committed. If master has moved and a file was edited on both
sides, stop and report the path; the architect's side is the new `reader/` folders and the small edits listed in section 1.

**Before wave 1, one heavy acquire (the pre flight).** No native or Android target has compiled the reader's modules or its tests
(the design phase may only run JVM tasks), and a JVM only API in a `commonMain` or `commonTest` file passes `jvmTest` and fails here.
Under the lock, from the baseline:

```bash
cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:model:compileTestKotlinMacosArm64 :core:tracing:compileTestKotlinMacosArm64 :core:database:compileTestKotlinMacosArm64 :core:preferences:compileTestKotlinMacosArm64 :data:reader:compileTestKotlinMacosArm64 :data:sources:compileTestKotlinMacosArm64 :data:testing:compileTestKotlinMacosArm64 :feature:reader:compileTestKotlinMacosArm64 :core:model:compileAndroidMain :data:reader:compileAndroidMain :feature:reader:compileAndroidMain
```

A JVM only API in a file the architect wrote is fixed in the baseline by the orchestrator before the tag moves. Waves 1 and 2 would
otherwise find it in two worktrees at once. The files most likely to need it are the ones with string and character handling
(`ProseText`, `MarkAnchors`, `ProseFind`), the JSON reader (`ReaderSettingsJson`) and the test clocks.

- **The main checkout is clean (`git status --short` prints nothing) before every `git worktree add` and before every `git merge`.**
  If it is not, stop: commit what is yours and leave what is not, never `git stash` or `git checkout .` away someone else's work.
- **Where a worktree starts.** Every worktree starts from the tip of `master` at the moment its wave opens (`git worktree add ... HEAD`
  in the main checkout). In wave 1 the tip is the baseline commit. A task with no dependency in a later wave starts from the tip
  too, so it tests against the code that already merged. A task with dependencies starts after each of them has been merged, and
  the library tasks it names (`dependsOn`) must be on master first.
- **A task commits all its work on its branch before it reports done**; a merge takes only commits.

Per wave, in the main checkout:

```bash
cd <your checkout>
# 1. merge each finished task of the previous wave, in dependency order
test -z "$(git status --short)"
git merge --no-ff task/<id> -m "Merge task <id>: <title>"
test -z "$(git status --short)"
# 2. open the next wave's worktrees from the tip of master (in wave 1 the tip is reader-baseline)
git worktree add ../wt/<task> -b task/<id> HEAD
cp <briefs> ../wt/<task>/
cd ../wt/<task>     # work and commit here, on branch task/<id>
```

- The orchestrator merges every task of a wave into `master` before it opens the next wave. Because owned paths are disjoint,
  `git merge task/<id>` does not conflict; if one does, stop and report the two tasks and the path.
- Remove a worktree with `git worktree remove` once its branch is merged. Never `clean`, never a destructive git command.
- The reader slice and the library slice share master. The reader tasks that name a library task in `dependsOn` wait for it; the
  others (the shared tasks of waves 1 to 4 and the Android and Apple foundation tasks) can run before the library slice
  finishes, in the gaps between its waves, but never more than two worktrees run at a time across both slices.


### 17.3 Gradle prefix and the heavy build lock

Every Gradle run uses this prefix, one Gradle process at a time per worktree:

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process <tasks>
```

Light tasks (`compileKotlinJvm`, `jvmTest`, `spotlessApply`, `spotlessCheck`, `verifySqlDelightMigration`) run without the lock. Run
`spotlessApply spotlessCheck` as its own Gradle call, before the compile and test call: in one call, formatting reads a module's
`build` folder while its compile writes it and fails with "Could not read path ... build/classes". Never run `clean`.
**Heavy builds** are: any Android compile or assemble (`compileAndroidMain` and `compileDebugKotlin` included), an Android R8 run,
any Kotlin/Native task (`compileKotlinMacosArm64`, `compileTestKotlinMacosArm64`, `macosArm64Test`), `xcodebuild` (its pre-build step
runs Gradle for the Kotlin/Native framework) and `xcodebuild test`. **Only one heavy build may run at a time across all agents.**

**How to run one.** A foreground tool call is killed after 10 minutes. A wait for the lock plus a build can be longer, and a shell
killed while it holds the lock leaves every other agent waiting. So acquire, build and release are **one script, started as a
background command** (`run_in_background`), and the task waits for it to end. It waits for the lock in a bounded loop (two hours),
runs the build line, stops the Gradle daemons when that is safe, releases the lock and exits with the build's status:

```bash
# Stops the Gradle daemons only when no Gradle client is running. A bare ./gradlew --stop ends every daemon of this Gradle
# version on the machine, the sibling worktree's light run included. The [M] keeps pgrep from matching this script's own text.
stop_daemons() {
  if ! pgrep -f 'org.gradle.wrapper.GradleWrapper[M]ain' > /dev/null; then
    (cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --stop)
  fi
}
n=0
until mkdir /tmp/kmp-heavy.lock 2>/dev/null; do
  n=$((n + 1)); if [ "$n" -gt 480 ]; then echo "heavy lock busy for 2 hours"; exit 75; fi; sleep 15
done
( <BUILD LINE> )
status=$?
stop_daemons
rmdir /tmp/kmp-heavy.lock
exit $status
```

Stopping daemons matters on 16 GB: the prefix daemon (2 GB), the daemon Xcode's pre-build step starts with the repository's
`gradle.properties` (3 GB) and a second worktree's daemon can coexist, and the Kotlin/Native compiler adds its own. The
`pgrep` guard means a stop never kills another worktree's in-flight light run; when a client is running the stop is skipped
and the daemons are stopped by the next heavy script or by the task's own last call. A client can still start between the
check and the stop, and that run dies with "daemon disappeared": run it again. A task also calls `stop_daemons` (the same
function, pasted into its shell) once after its last Gradle call. Never hold the lock while editing, thinking or waiting for
another tool. If a tool call dies while it holds the lock, the next agent removes `/tmp/kmp-heavy.lock` only after checking that no
`gradlew` or `xcodebuild` process is running (`pgrep -fl 'gradlew|xcodebuild'`).

**The build lines.** `<BUILD LINE>` is one of these, exactly. A brief names which ones the task runs.

1. Android (every Android UI task), then the stability gate and the lazy item gate outside the lock (neither builds anything):

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true
cd ../wt/<task> && scripts/check-compose-stability.sh
cd ../wt/<task> && scripts/check-lazy-items.sh
```

2. Native compile (every shared Kotlin task), with the modules the brief lists. A JVM only API in `commonMain` or `commonTest` passes
   `jvmTest` and fails here:

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:<module>:compileTestKotlinMacosArm64
```

3. iOS build (compile only, unsigned), followed in the same acquire by the Mac build:

```bash
cd ../wt/<task>/apple && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build
cd ../wt/<task>/apple && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build
```

   Every Apple UI task runs both, because `Shared/Sources` is compiled by the iOS and the Mac target alike; join them with `&&`
   inside `<BUILD LINE>`. `BoundlessMac` is a native macOS target with no UIKit (design 6.2), so the Mac build is what fails on a
   UIKit file that is not wrapped whole in `#if canImport(UIKit)`; an AppKit file is wrapped in `#if os(macOS)`. The Mac is compile
   checked only.

4. Swift unit tests (`xcodebuild test`), **signed** and hosted by BoundlessiOS. The signing flag is not passed: the project's
   `DEVELOPMENT_TEAM` signs the app, so the host app starts as it does for the owner.

```bash
cd ../wt/<task>/apple && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test
```

   The Swift tests run in the iOS bundle only (the Mac target has no test bundle), so the Mac's logic is written as files that import
   only Foundation and CoreGraphics and tested here, and its AppKit views are in the device list. A hosted run launches the app in the simulator,
   which is why it must be signed: an unsigned build white-screens in the Keychain hang. The `perl alarm` ends `xcodebuild` after 30
   minutes and the test time limits end a stuck test, so a hang cannot keep the lock for ever; after one, kill the leftovers of your
   own run (`pgrep -fl 'xcodebuild|xctest|Boundless KMP'`), and the script still releases the lock. `-parallel-testing-enabled NO`
   stops Xcode cloning simulators, which 16 GB cannot take.

The unsigned flag belongs to compile only builds and nothing else. **An unsigned build is never launched.** The signed run of the app
on a device or simulator is the orchestrator's.

- Keep the lock for as short as the build. The Xcode pre-build step starts its own Gradle (3 GB heap), not the prefix above, so the
  lock covers the whole `xcodebuild`.
- Android tasks run `spotlessApply spotlessCheck` (light) first, then build line 1 under one acquire.

### 17.4 Sanctioned cross task edits

There are four, each at a moment only one task can act:

1. **A compile error in a file the architect wrote** that only a native or Android compile finds (the pre flight of 17.2 should have
   caught it) is fixed by the task that meets it, in the smallest way, and listed in its report. If two tasks meet the same one,
   the orchestrator keeps one fix at the merge.
2. **`androidApp/proguard-rules.pro`** is edited by `reader-integration` alone, and only if R8 finds a missing rule.
3. **The `OpenChapter` mapping in the Library, History and shell files, one task per platform.** Of the entries to the reader only
   the series page reaches `ShellActions.openChapter` today. The Library and History screens map a destination carrying a
   `ChapterRef` to nothing, and the shell's request performer accepts `ShellDestination.OpenChapter` and drops it (the library
   design says so until the reader ships), which is where the Continue Reading button and `boundless://continue` end.
   - Android: `android-reader-wiring` gives `LibraryRoute` and `HistoryRoute` an `onOpenChapter: (ChapterRef) -> Unit` that their
     `NavRequestEffect` calls (the `*Route.kt` files of `library/` and `history/`), passes `actions::openChapter` to both from
     `TabsScaffold.kt`, and makes `ShellRequestPerformer.kt` push the reader for `OpenChapter`, changing its test case. These are
     edits to files of `android-library`, `android-history` and `android-shell`, made after those merged (the wiring task depends
     on them); any other file that maps `OpenChapter`, and any Android test that expects the drop (searched under
     `androidApp/src/main` and `androidApp/src/test`), is a sanctioned edit, and each is listed in the report.
   - Apple: `apple-reader-wiring` changes that one mapping in the Library, History and Series folders wherever it is (the
     `*Routes.swift` files are listed, any other file is a sanctioned one line edit) and lists each in its report. It depends on
     `apple-library`, `apple-history` and `apple-series-library`, which own those folders, so the edit comes after they merged.
     The merged Swift tests assert the opposite of what it builds, and the `apple-shell` draft adds more ('OpenChapter dropped'
     cases), so build line 4 (every test of `BoundlessTests`) would go red on files the task does not own. It therefore also owns
     those test edits: it searches `OpenChapter` under `apple/Tests`, changes each assertion that expects the drop to expect the
     reader route, and lists each in its report. The known ones are `SeriesActionsTests.testAnOpenChapterRequestOpensNothingYet`
     in `apple/Tests/SeriesTests/SeriesActionsTests.swift` (the route is the reader's and the tab's path holds it),
     `ShellRoutingTests.testOpeningAChapterIsAcknowledgedAndOpensNothing` in `apple/Tests/ShellTests/ShellRoutingTests.swift` (its
     message, 'the reader slice returns a route here', is the cue), and the cases `apple-shell`, `apple-library` and
     `apple-history` write (`apple/Tests/ShellTests/**`, `apple/Tests/FoundationTests/NavigationModelTests.swift`,
     `apple/Tests/LibraryTests/**`, `apple/Tests/HistoryTests/**`). The acknowledgement test next to the first one
     (`testAnOpenChapterRequestIsStillAcknowledgedSoItCanNotRepeat`) stays true and stays as it is, and so does every other line of
     those files. Every such path is in the task's `ownedPaths`, ordered after its owner by `dependsOn`.
4. **Frozen reader files.** The contract the architect wrote is frozen: `ReaderUiState.kt`, `ReaderSheets.kt`, `ReaderEvent.kt`,
   `ReaderViewModel.kt`, `ReaderStateEdits.kt`, `session/ReaderHost.kt`, `session/ChromeDriver.kt`, `ReaderFeatureModule.kt`, `settings/ReadingSettingsUiState.kt`, `rules/**`, `open/**`, `platform/**`,
   everything in `core/model/.../reader`, `core/preferences/.../reader`, `ChapterListPreferences.kt` and its store, `data/reader`, `data/testing`, `androidApp/compose-stability.conf` and `ReaderTestSupport.kt`. A
   task that needs a new field, event, command, rule or fake asks the orchestrator, who makes the change between waves for all
   tasks at once. A task that needs a test double the fakes lack writes it in its own test folder.

Each platform's wiring files have exactly one owner, though a platform has several owners in turn: the build file and the platform
seams of Android belong to `android-reader-foundation`; the manifest (the `FileProvider` of the share card, whose images need a
content URI, and `keyboard|navigation` in the activity's `configChanges`, so attaching a keyboard does not recreate it),
`res/xml/reader_share_paths.xml`, the routes, the graph, the Koin list, the More row and the edits of item 3 to
`android-reader-wiring`. On Apple the umbrella build, the screen factories, the Swift seams and the reader's image stack to
`apple-reader-bridge`, the Mac renderers, window and battery to `apple-reader-mac`, and the routes, the host, the Mac commands, the
More row and the test edits of item 3 to `apple-reader-wiring`.

### 17.5 Rules every task follows

- Work in your own worktree (17.2), one Gradle build at a time, the commands of 17.3, never `clean`, never a destructive git command.
  Commit on the task branch when the work is green; the orchestrator merges branches and a merge takes only what was committed.
- Touch only the paths you own. A frozen file (17.4), a new dependency or a schema change goes to the orchestrator.
- Style: no em dash, en dash or two hyphens as punctuation anywhere (code, comments, docs, strings). Comments are short and say
  why. Public API has KDoc and everything else is `internal`. Return `Outcome`, never throw across a module boundary (rethrow
  `CancellationException`; a detached coroutine uses `runDetached`). Test names are plain words with no commas, dots, colons or
  parentheses inside the backticks. Never use `removeFirst`, `removeLast`, `getFirst` or `getLast`. Fakes, not mocks. Every behavior
  gets a test. A common test uses only common API (`kotlin.time` for timing, no `java.*`), because the native compile of 17.3 builds
  it too. A SQL backed test is a `jvmTest`.
- Shared Kotlin tasks end with build line 2 for the modules they changed, and every holder that keys a list has a test with a
  fixture that repeats an id where an id can repeat.
- A holder test that leaves a screen while a call is in flight holds the call on a gate (a `CompletableDeferred` in its own test
  double); the holder must finish it and publish nothing.
- A controller that turns an event into a state change tests it through `ReaderFixture` (the real holder over fakes), not by
  calling the controller, so the order of controllers and the lane are part of what is tested.
- UI tasks: the state holder is the logic. A view holds none beyond layout. Read a Kotlin list once per `body` or composition.
  Every lazy list item has a key and a content type. Every interactive element has a test tag (Android: `Modifier.tag(...)`; Apple:
  an accessibility identifier) and a content description or label. Tags live in the task's own tags file built on the helper of
  `reader/common/ReaderTags.kt`. A glass or blurred surface is never under an opacity or fade animation.
- Android UI tasks make their heavy compile build line 1 (with `-PcomposeReports=true`) and run both gate scripts; Apple UI tasks run
  build lines 3 and 4. The reader's model packages are already in `androidApp/compose-stability.conf`, so an unstable parameter of a
  reader type is fixed in the code; a type from another package goes to the orchestrator. Apple files follow the `#if` rule of 6.2.
- Strings a view shows live in the platform's resources, never in shared Kotlin, except text a source or an error supplied, the
  English text of a `UserMessage`, the toasts of section 8, the default name printed on a share card and the short formats of
  `ReaderLabels` and `PullToChange.text` (section 4). Android: `strings_reader_<area>.xml` with the `reader_<area>_` prefix. Apple: each task owns
  `Features/Reader/<Area>/Reader<Area>.xcstrings` (the app's convention, as `Features/Browse/Browse.xcstrings`) and reads it with
  `String(localized: "reader.<area>.<name>", table: "Reader<Area>")`; a dotted key with no catalog entry would show the key itself, so
  the key coverage tests read that table.
- Fonts and any other file copied from the Flutter app keep their licence texts, listed in the task's report.
- A UI task ends with a short report: what was built, the commands run and their results, what the orchestrator must still check on
  a device or simulator.


### 17.6 Dependency graph and waves

Dependencies, in words:

- `reader-session` and `reader-source-gateway` depend on nothing: they are written against the contracts and the fakes that the baseline holds.
- `reader-comic-input`, `reader-comic-flow`, `reader-novel-vm`, `reader-novel-marks` and `reader-sheets-vm` call the session through `ChapterSteps` and `ProgressSink`, and test through the real holder, so they need `reader-session` merged. `reader-settings-vm` depends on nothing.
- `android-reader-foundation` needs `android-library-background` (it owns `androidApp/build.gradle.kts`); `apple-reader-bridge` needs `apple-library-background` (it owns the umbrella files). Both libraries merged before this design was written.
- Each renderer, chrome, settings, sheets and novel UI task needs its platform's foundation (or bridge) and the shared holder tasks whose events and commands it speaks: comic needs `reader-comic-input` and `reader-comic-flow`, chrome needs `reader-session`, settings needs `reader-settings-vm`, sheets need `reader-sheets-vm`, `reader-novel-vm`, `reader-novel-marks` and their platform's settings task (the quick sheet embeds its rows), novel needs `reader-novel-vm` and `reader-novel-marks`.
- `apple-reader-mac` needs `apple-reader-bridge` (the seams it implements), `apple-reader-comic` and `apple-reader-novel` (the `Core` folders it reuses).
- The wiring tasks need every UI task of their platform (the Apple one also `apple-reader-mac`, which it composes), the library shell of the platform (`android-shell`, `apple-shell`, which in turn need the Library, History, series and Search screens and `shell-vm`), the Library, History and series screens whose route files they edit (`android-library`, `android-history`, `apple-library`, `apple-history`, and for the Apple series route `apple-series-library`, which `apple-shell` already needs), and `reading-history` (the history and recorder bindings the reader's graph resolves).
- The benchmark task and the performance task need their platform's wiring (the reader must be reachable). `reader-integration` needs every reader task and `library-integration`.

| Wave | Tasks | Why together |
| --- | --- | --- |
| 1 | `reader-session`, `reader-source-gateway` | The session is the base every other holder task calls into; the gateway is a one file change in `data/sources` |
| 2 | `reader-comic-input`, `reader-comic-flow` | The two controllers of the comic reader: input and flow touch different files of `feature/reader` |
| 3 | `reader-novel-vm`, `reader-novel-marks` | The two controllers of the novel reader: viewport and find, marks |
| 4 | `reader-sheets-vm`, `reader-settings-vm` | The chapter sheets and the settings tables; two holders of `feature/reader` that touch no common file |
| 5 | `android-reader-foundation`, `apple-reader-bridge` | The first Android and Apple compiles of the reader modules, with the dependency and umbrella wiring every UI task needs |
| 6 | `android-reader-comic`, `apple-reader-comic` | The renderers, the heaviest UI tasks, one per platform; no shared file |
| 7 | `android-reader-chrome`, `apple-reader-chrome` | The chrome of both platforms |
| 8 | `android-reader-settings`, `apple-reader-settings` | The Reading settings screens, which the quick sheet of wave 9 embeds |
| 9 | `android-reader-sheets`, `apple-reader-sheets` | The sheets, which use the settings rows of wave 8 |
| 10 | `android-reader-novel`, `apple-reader-novel` | The novel renderers |
| 11 | `android-reader-wiring`, `apple-reader-mac` | The Android wiring (routes, screens, key handling, the Koin list, the More row, the manifest and the Library, History and shell edits) and the Mac renderers (the iOS `Core` folders of waves 6 and 10 are merged); different platforms, no shared file |
| 12 | `apple-reader-wiring`, `android-reader-benchmarks` | The Apple wiring, which composes the Mac renderers and edits the Library and History mappings; the Android benchmarks, which need the reachable Android reader |
| 13 | `apple-reader-perf` | The Apple performance tests, which need the reachable Apple reader; alone because only the integration task is left after it |
| 14 | `reader-integration` | End to end flows, scale tests, final documents and verification |

**A device build in the middle of the plan.** The Android and Apple apps list the reader's Koin modules only in the wiring tasks of waves 11 and 12, and the reader's graph needs `ReadingHistory` and `ReadingRecorder` (`reading-history`) and the real read marks. Until then the app on master has no reader to open, which is why nothing fails to resolve; from the merge of the wiring tasks on, `reading-history` must be on master (the wiring tasks depend on it). The Settings document is read by the Reading screens and by the reader from the same DataStore file as the library preferences, so `storage-setup` (which owns the preference module list) must also be merged before an app build is run on a device.

### 17.7 What each task ports and writes

The brief of each task is in a local checkout (the `description` field) and repeated here. Dart paths are relative to a local checkout. A task is done when its tests are green, the Dart tests it ports have a counterpart, and its app (for a UI task) compiles.

**`reader-source-gateway`**

- Kind: shared. Modules: `:data:sources`
- Depends on: none
- Ports: `lib/sources/image_descrambler.dart`, `lib/sources/js_engine/js_extension_engine.dart`

Make the platform loader's descramble path reachable (ADR 0011, ADR 0016). `ChapterContent.scrambled` exists and `ChapterBodies` already turns it into `ImageRef.scrambled`; nothing sets it yet. In `JsonSourceMapper.chapterContent` read an optional boolean `scrambled` from the `getChapterDetails` result: absent or not a boolean means false, true means the source wants the platform to put every page back in order after fetching it (a source that descrambles inside its own script, the way comix.to does with `App.descrambleImage`, leaves it absent). Document the key in the KDoc of `chapterContent`. Do not change `ChapterContentCache`, the client or the runtime: a cached `ChapterContent` is a data class and carries the flag. The key is new extension API: no Inkstone extension sets it yet and the Flutter reader never descrambles, so until one does the platform descramble path is built and tested and unreachable in production (design section 19). The downloads first rule of `chapter_pages_loader.dart` is not this task's: the baseline holds it as `ChapterPagesLoader` and the `DownloadedPages` seam, tested in `ReaderViewModelTest`.

Tests in `JsonSourceMapperScrambledTest`: true is read; absent is false; a string or a number is false and the rest of the chapter still maps; a chapter with text and the flag keeps both; the flag survives `withFallbackHeaders`.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:sources:compileKotlinJvm :data:sources:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:sources:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-session`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: none
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/installed_source_prose_reader_screen.dart`, `lib/screens/reader/prose_chapter_navigation.dart`, `lib/screens/reader/reader_progress_cadence.dart`, `lib/utils/reading_clock.dart`, `lib/utils/reading_activity.dart`, `lib/widgets/reader/reader_chapter_loading.dart`, `lib/services/discord/discord_rich_presence.dart`
- Dart tests ported: `test/screens/reader/chapter_navigation_reader_test.dart`, `test/screens/reader/comic_reader_history_test.dart`, `test/screens/reader/prose_reader_history_test.dart`, `test/screens/reader/prose_chapter_navigation_test.dart`, `test/screens/reader/prose_reader_discord_test.dart`, `test/utils/reading_clock_test.dart`, `test/utils/reading_activity_test.dart`, `test/sources/locked_chapter_test.dart`, `test/history_store_reading_time_test.dart`, `test/services/discord/discord_reading_ipc_test.dart`

Fill `SessionController` (section 8 and 9). It installs itself as `host.steps` (`ChapterSteps`) and `host.progress` (`ProgressSink`) when built, so the other controllers ask it for chapter changes and report movement to it. Opening: on `onOpened` start `ProgressTracker.open(chapterId, seed)` with the resume fraction, record the history row unless incognito (`ReadingRecorder.record(ReadingSession(...))`, every field of the merged `ReadingSession` set from `OpenResult.Ready`: `sourceLabel` the source's name, `title`, `chapterLabel`, `chapterIndex` the raw index in the source's list, `chapterNumber`, `progressFraction`, `isNovel` from the reader kind, `coverUrl`, `sourceAlwaysIncognito` the installed source's switch, and `contentRating = ready.details.contentRating`, the rating of the title being read, so that History hides what the Library hides even for a rated title that was read and never saved), start the `ReadingClock` on `ScreenStarted` and pause it on `ScreenStopped`. Stepping: `step(forward, cause)` runs `ChapterNavigator.step` with the read marks as `isRead`, shows the End toast (`ReaderToastIcon.FirstChapter` or `CaughtUp`), finishes the open chapter when going on (`ChapterNavigator.stepsForward`, `ReadMarks.markRead(Reader)`, record 1.0, not while the body has not loaded), shows 'Skipped N read chapters' (`ReaderToastIcon.SkippedChapters`; a plain chapter change toast, when Chapter Change Toast is on, carries `ReaderToastIcon.Chapter`), and loads the target with a generation counter so a stale load publishes nothing; a step while the body is still loading is ignored. Reload, Retry, Unlocked, `OpenChapterOf` and the landing (`ReaderLanding` with a fresh id, built with `ReaderOpening.landingPlace` as the holder builds the first one: a paged comic lands on the cell `PagedProgress.cellOf` gives its saved share, a strip and a novel on the share itself) go through the same load, which reads the pages through `ChapterPagesLoader` of the baseline (a completed download first, then the source). `Retry` reaches this controller only once the reader is open, because the holder reopens the title itself while the phase is not Ready: it reloads the chapter on screen, which stepping may have moved away from the route's, with generation plus one, keeps the chrome and the dock, and does nothing unless the body is Failed or Empty. `onOpened` arrives as soon as the title and chapter are published, before the pages, so the history row and the reading clock start with the chapter, and a hung load does not delay them. The controller answers `Retry`, `Unlocked`, `NextChapter` and `PreviousChapter`, sees `ScreenStarted` and `ScreenStopped` with every other controller (the views send them from the RESUMED and PAUSED lifecycle states and the active and inactive scene phases, so a settings screen pushed over the reader stops the clock), and returns false for the rest (design 17.9). The lookahead cache keeps the next chapter's pages once (an empty result is not cached) and the next load consumes it. Progress: `moved` arms one four second delay when `ProgressTracker.moved` says so, `due` writes, `flush` on `ScreenStopped` and `Close` (every write that must not be lost, `flush`, `onClosing` and the reading time credit, runs under `withContext(NonCancellable)`; and `onDestroyed`, the hook the baseline holder calls from `onCleared` on the lane after the screen's scope is cancelled, because a link or a shell request can pop the reader right after `ScreenStopped`, before the stop was handled, writes what is still pending and stops the presence, and does nothing when a stop or a close already wrote it), a push to the account only on the 45 second cadence (`host.services.seams.account`), `finished` records 1.0 and marks read, `stitched(true)` for a stitched strip, whose reports count only with the chapter's own range (`chapterStart` and `chapterExtent`). Reading time is credited every two minutes and on chapter change, pause and close through `ReadingRecorder.addReadingTime`; incognito (session or the source's Always Incognito) writes no row and discards the clock. The seams of other slices are in `host.services.seams` with quiet defaults (`ReaderSeams`): `ReadingPresence` and `HandoffPublisher` (skipped in incognito), `TrackerSink` and `AutoDeleteSink` for the completion side effects, and `ReadingGate` (when `open` turns false the reader closes with a message). Call them through `runDetached` so a failing slice never breaks reading. Locked chapters: an empty page list whose chapter name carries a countdown becomes `ReaderBody.Locked`.

Tests (all over `ReaderFixture`): retry after stepping reloads the chapter on screen and keeps the chrome (the holder's routing has its own baseline test with a recorder; this is the same case through the real controller) and a retry on a body that is loading or shown does nothing; next and previous with and without Skip Read Chapters; the first and last chapter toasts; the last chapter marks read; a stale load is dropped; a step during load is ignored; a step, a reload and a jump land a paged comic on the cell its share stands for; prefetch is consumed once; progress writes at 4 seconds and not before; a seed is held until landed; flush on stop and close; a push on 45 seconds only; incognito writes nothing and discards time; reading time credit; chapter change flushes time to the chapter left; the locked countdown; presence and handoff calls and their incognito skip; a gate that closes ends the reader; a throwing seam does not stop reading; the history row carries `sourceLabel`, `isNovel`, `sourceAlwaysIncognito` and the rating, and a recorded row of a Mature title carries Mature while a title with no rating records none; popping the reader right after `ScreenStopped` (send the event, clear the holder, run what is pending) still writes the last position and the reading time once, and a second hook after a stop writes nothing more.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-comic-input`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: `reader-session`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/tap_zone_navigation.dart`, `lib/screens/reader/reader_keyboard_shortcuts.dart`, `lib/screens/reader/reader_floating_buttons.dart`, `lib/screens/reader/page_flash_layer.dart`, `lib/services/reader_volume_keys.dart`, `lib/services/reader/eink_refresh.dart`, `lib/platform/macos/mac_reader_shortcuts.dart`, `lib/state/preferences/reader_tap_grid.dart`, `lib/state/preferences/reader_key_direction.dart`
- Dart tests ported: `test/screens/reader/reader_keyboard_shortcuts_test.dart`, `test/screens/reader/installed_source_reader_hardware_keys_test.dart`, `test/screens/reader/installed_source_reader_mac_keys_test.dart`, `test/screens/reader/reader_floating_buttons_test.dart`, `test/screens/reader/reader_comic_controls_test.dart`, `test/screens/reader/installed_source_reader_paged_test.dart`, `test/services/reader_volume_keys_test.dart`, `test/services/reader/eink_refresh_test.dart`, `test/state/preferences/reader_tap_grid_test.dart`, `test/state/preferences/reader_key_direction_test.dart`, `test/state/preferences/reader_floating_button_test.dart`

Fill `ComicInputController` (sections 5.3 and 8). Answers `Tap` (resolves the zone with `TapZoneMap` or the custom grid with `effectiveTapGrid`, mirrored by `invertTapZones` and the paged right to left base; a long tap runs the grid's long action, or the page actions sheet when Show Actions On Long Tap is on, or stops auto scroll unless Tap To Pause Instead Of Hold; a secondary click, `Tap.secondary`, opens the page actions whatever the setting says; the page actions sheet carries only ids, so this controller opens it with `host.update`; the middle zone and Enter toggle the chrome through `host.chrome` and every tap and key calls `host.chrome.activity()`), `Key` (`ReaderKeyMap` and `resolveKeyForward`, volume keys with the page turn setting and the scroll share, Mac shortcuts for zoom, first and last page, Cmd+W, line steps), `ScrubTo` (a paged comic turns the share into a cell with `PagedProgress.cellOf(fraction, cellCount)`, the inverse of what the flow wrote, taking `ReaderProgress.cellCount` or, before the first report, the page count of the chapter on screen, and sends `ShowPage`; a strip sends `ScrollToFraction`), `JumpToPage(page)` (a `ShowPage` command, and the JumpToPage sheet the dialog came from is closed; opening that sheet is the sheets' work), `StepPage` (one page forward or back whatever the key inversion says, for the Mac menu and accessibility actions), `ToggleAutoScroll` (speed from `autoScrollSpeed`, pauses with the chrome when asked, stops at the end, auto page turn seconds, each turn a `TurnPage(forward = true, auto = true)` that the renderer drops while the page is zoomed in or touched, as the Flutter tick waits and tries again next time), `TouchingPages`, `RunFloating` (Rotate Screen holds `ReaderUiState.sessionRotation` from `nextSessionRotation` and says so in a toast (`ReaderToastIcon.Rotation`), Auto Scroll, Download Chapter (a seam, its toast carries `ReaderToastIcon.Download` once the Downloads slice answers) and Share Page as seams; Jump To Page and Reader Settings open sheets, which is the sheets' work, so this controller returns false for those two), `CycleReadingMode`, `ToggleReadingDirection` (write the source's override through `ReaderPreferences`), the post scroll tap cooldown, the e-ink flash counter and `Flash` command, and the zoom key commands (`ZoomStep`, `ResetZoom`; the zoom buttons are drawn by the comic leaf, which zooms locally). The overscroll gestures, `PullReleased` and `PagedOverscroll`, are `reader-comic-flow`'s, not this controller's. The paged step pans a tall page in steps of at most 80 percent before it turns the page, then the chapter (`host.steps.step(..., TapZone)`). Output is `ReaderCommand` values and state only.

Tests: a secondary click opens the page actions with Show Actions On Long Tap off; `StepPage` ignores inverted keys; Rotate Screen holds and frees the session rotation; the middle zone and Enter toggle the chrome through the host; every preset in `TapZoneMap` through `Tap`; a custom grid cell; inverted zones; a long tap for each of its three meanings; `ScrubTo` of a paged comic lands on `cellOf` for 1, 2, 3, 4 and 10 pages with a half way share rounding up, and a strip scrolls to the share; every key for LTR, RTL, vertical and invert; volume keys on and off; first and last page keys; the paged step crossing a chapter edge; auto scroll start, pause with chrome, stop at end; auto page turn, whose commands carry the auto flag where a key or a tap turn does not; the reading mode cycle writes the source override and clears the title one; direction toggle; floating buttons availability; e-ink flash every Nth turn; the cooldown.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-comic-flow`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: `reader-session`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/long_strip_pull_listener.dart`, `lib/screens/reader/chapter_pull_listener.dart`, `lib/screens/reader/long_strip_offsets.dart`, `lib/services/reader/preload_gate.dart`, `lib/services/page_rendering/webtoon_detector.dart`, `lib/widgets/reader/chapter_pull_hint.dart`, `lib/widgets/reader/reader_wheel_guard.dart`, `lib/services/performance/device_profile.dart`
- Dart tests ported: `test/screens/reader/long_strip_pull_listener_test.dart`, `test/screens/reader/long_strip_offsets_test.dart`, `test/screens/reader/long_strip_seam_test.dart`, `test/screens/reader/installed_source_reader_pages_test.dart`, `test/services/reader/preload_gate_test.dart`, `test/services/page_rendering/webtoon_detector_test.dart`, `test/widgets/reader/chapter_pull_hint_test.dart`, `test/widgets/reader/reader_wheel_guard_test.dart`

Fill `ComicFlowController` (sections 7 and 8). `ComicViewport` becomes `ReaderProgress` through `ViewportProgress.comic` (a paged layout's fraction is `PagedProgress.fractionOf(cell, cellCount)`, never a number the renderer made up; a strip's is `StripGeometry.scrollFraction(offset, extent)`, 1 for a chapter that fits) and `host.progress.moved`, published only when something a view draws changed; the dock labels come from `ReaderLabels`. The controller remembers the last viewport of each chapter on screen and the pages that have decoded (a `PageDecoded` for the last page, or `lastPageDecoded` in a report), and re-evaluates `atTrueBottom`, `shouldAutoAdvance`, `shouldLoadNextStripChapter`, the prefetch gates and `shouldFinishLastChapter` on every `ComicViewport` and on every `PageDecoded`, not only when something scrolled: a one page chapter or a short strip never scrolls, so after its last page decodes the only events are that `PageDecoded` and the report that follows, and a controller that waited for movement would let Auto Advance, Infinite Scroll and the end of the series stop silently (the Flutter bug fixed in `_detectNonScrollableChapter`). The once per load flags are keyed by chapter id and reset when the book is replaced; after every suspension (the next chapter's fetch, a warm) the controller checks the chapter and the load generation again, because the lane orders steps and not whole calls. The four modes of `ChapterNavigationSettings`: Buttons (the dock buttons only), Pull (`PullReleased` against the `PullSensitivity` threshold; the live hint and the haptic tick belong to the renderer, which accumulates the drag in the shared `PullToChange`, so no event is sent while the finger moves and there is no pull state to keep), Auto (`ChapterTransitions.shouldAutoAdvance`: at the true bottom, last page decoded, once per load, then `host.steps.step(true, AutoAdvance)`), Infinite Scroll (`shouldLoadNextStripChapter` appends the next chapter to `ComicBook.chapters` once, only when the step target is the next chapter, divider text 'End of X. Now: Y.', completion of the chapter left only when it was shown and its last page decoded, `stitched(true)` while more than one chapter is stitched, the history taking the share of the chapter in view from its range, the chapter in view is the last whose top is at or above the viewport top plus one). `PagedOverscroll` (a paged swipe past the first or last cell: more than 70 steps in Buttons mode, the pull threshold in Pull mode, and Auto and Infinite act as Auto Advance) goes through the same `host.steps.step(..., Pull)`. The controller answers `ComicViewport`, `PageDecoded`, `PullReleased` and `PagedOverscroll` of a comic, and sees `ScreenStarted` and `ScreenStopped` to close and reopen the preload gate (design 17.9). The true bottom of the last chapter finishes the series once (`shouldFinishLastChapter`). Prefetch of the next chapter at 0.8 of the way (a paged chapter is judged by `PagedProgress.prefetchFractionOf`, a single cell counting as the end), once per chapter, only with Preload Next Chapter on and a step target. Cache Ahead: `PageWindow.warmAhead` indices go through `PreloadGate.warm` and the platform `PageWarmer`, tier budgets from `ReaderDevice.tier`, gate from `preloadPolicy`, network from `NetworkClassSource`; the gate is closed with the screen. A warm fills the reader's disk cache and nothing else (design 7), and a scrambled page is skipped (`PageWindow.canWarm`): its path writes nothing to the disk cache (ADR 0016), so a warm would be a download for nothing. `PageDecoded` feeds aspects: wide pages (above 1.15, never page 0), and `WebtoonDetection` (skip the first page, sample four, median at most 0.45) turns a paged title into a long strip once, writing the title override, only when Auto Detect Webtoon is on and no override exists.

Tests: progress from the viewport (a paged fraction is `cell / (cells - 1)` whatever else the report carries, a strip's is its scroll over its extent); a one page strip: progress reads 1.0 at its first report, Auto Advance steps once and only after the page decoded, Infinite Scroll appends the next chapter once, the last chapter finishes once, the lookahead starts, and each of them also fires when the page decodes after the report and not only when the report arrives; each mode end to end through `ReaderFixture` with a recording `PageWarmer` and fake network; Pull below and above each threshold, a cancelled pull and a pull toward a missing neighbour; a paged overscroll in each mode; Auto advance once per load and not before the last page decoded; Infinite append once, not after a skip-read step target, divider text, completion rule, untrusted progress; last chapter finish once; prefetch once and not for an empty result; Cache Ahead windows for 3, 8, 20 and All and the Light ceiling; a scrambled chapter warms nothing and a plain one warms its window; wifi only blocks known cellular and allows unknown; webtoon detection writes the override once.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-novel-vm`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: `reader-session`
- Ports: `lib/screens/reader/installed_source_prose_reader_screen.dart`, `lib/screens/reader/prose_pagination.dart`, `lib/screens/reader/prose_find.dart`, `lib/screens/reader/prose_find_bar.dart`, `lib/screens/reader/prose_chapter_navigation.dart`, `lib/screens/reader/prose_indent.dart`, `lib/screens/reader/reader_status_footer.dart`, `lib/state/preferences/novel_reader_settings.dart`
- Dart tests ported: `test/screens/reader/prose_find_reader_test.dart`, `test/screens/reader/prose_find_bar_test.dart`, `test/screens/reader/prose_find_test.dart`, `test/screens/reader/prose_prefetch_gate_test.dart`, `test/screens/reader/prose_resume_page_test.dart`, `test/screens/reader/prose_reflow_test.dart`, `test/screens/reader/prose_paged_swipe_rebuild_test.dart`, `test/screens/reader/prose_chrome_toggle_test.dart`, `test/screens/reader/prose_tap_grid_test.dart`, `test/screens/reader/prose_mac_keys_test.dart`, `test/screens/reader/prose_eink_test.dart`, `test/screens/reader/prose_indent_test.dart`, `test/screens/reader/reader_status_footer_test.dart`, `test/screens/reader/prose_text_replace_test.dart`

Fill `NovelController` (sections 5.4 and 11). `NovelViewport` becomes `ReaderProgress` and `host.progress.moved` with the character fraction (`ViewportProgress.novel`: `ProseDocument.fractionOf`, and 1 for text that fits one screen or one page), the status footer text (chapter name plus position label, only while the chrome is hidden), the dock labels, and the landing: the first `ReaderLanding` of a novel carries the resume fraction, and a later reflow re-lands at the anchor the renderer reports. A report is also sent when the extent changes and once layout settles for a chapter that fits (`ViewportReport.novelChanged`, 11.3); the controller then reads progress 1, starts the lookahead (`shouldPrefetchNovel`) and keeps the edge navigation working, and the renderer lets the finger drag past the ends of content shorter than the viewport in Pull, Auto Advance and Infinite Scroll (`overscrollsShortContent`), so a one page chapter can be pulled or advanced. Selection and the long tap (11.7): text is selectable only while Show Actions On Long Tap is on or the device selects with a pointer (`NovelSelection.selectable`); a tap that finds running auto scroll stops it when selection or Tap To Pause asks (`tapStopsAutoScroll`); with selection off a `Tap(longTap = true)` stops running auto scroll unless Tap To Pause is on and, the first time, writes `markSelectionOffered = true` through `ReaderPreferences.updateNovels` and opens `ReaderSheet.SelectionOffer` with `host.update` (`NovelSelection.longTap`); its two answers belong to the marks controller. Edge navigation in scroll mode (pull past either end by the Auto or Firm threshold of `ChapterTransitions.novelEdgeThreshold`) and in paged mode (swipe past the last page), the Auto mode advance, prefetch of the next chapter two pages before the end (`shouldPrefetchNovel`), novel auto scroll speed, the tap zones and keys of `NovelReaderSettings` (shared `TapZoneMap` and `ReaderKeyMap`), the e-ink flash, `ChapterBodies` paragraphs with First Line Indent. Find in Chapter: `OpenFind`, `FindQuery` (`ProseFind.find`, at most 2000 hits, normalised query), `FindStep` (`ProseFind.step`, wraps), the hits in `NovelText.matches` and `currentMatch`, `ReaderSheet.Find` with count and index, a landing to the hit's place. The text replace rules run on the raw chapter text as it loads (`ReaderReplace`, `NovelReplace`, text-replace.md); Share as card is the marks controller's `ShareAsCard` and the platform's drawing. For a novel this controller also answers `Tap` and `Key` (the novel tap zones and keys; the middle zone and Enter toggle the chrome through `host.chrome`), `StepPage`, `ScrubTo` and `JumpToPage` (a place in the chapter, as a landing), `ToggleAutoScroll` and `TouchingPages`, `PullReleased` and `PagedOverscroll` (the edge navigation above), and the top bar's `StepFontSize` (`NovelReaderSettings.withFontStep`, written with `ReaderPreferences.updateNovels`), `ToggleNovelLayout` (`withLayout`) and `ToggleReadingDirection` (`withDirection`, paged only). It sees `CloseSheet` with every controller and clears `NovelText.matches` when the Find sheet is the one closing, returning false so the sheets close it (design 17.9).

Tests: a text that fits one screen and a single page each report progress 1 and start the lookahead, and a longer text keeps its character share; selection gating for each combination of the setting and the pointer, and the long tap: the first with selection off opens the offer and remembers it, a second does not, running auto scroll stops except with Tap To Pause, and a long tap on selectable text does nothing; the font step stays inside 80 to 160 and is written; the layout toggle remembers the last paged direction; the direction toggle does nothing in Scroll; a scrubber move and a jump land at a place; closing Find clears the hits; viewport to fraction and progress writes; resume landing once and after a reflow; edge pull thresholds in scroll and paged modes; Auto advance; prefetch window; find with unicode case and quote folding, the hit cap, step wrap, empty query clears; the status footer only with the chrome hidden; indent applied to paragraphs; text transform identity.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-novel-marks`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: `reader-session`
- Ports: `lib/screens/reader/novel_marks_anchor.dart`, `lib/screens/reader/prose_mark_editor.dart`, `lib/screens/reader/prose_selection_actions.dart`, `lib/screens/reader/prose_decorations.dart`, `lib/state/library/novel_marks_store.dart`, `lib/widgets/sheets/novel_marks_sheet.dart`, `lib/widgets/sheets/novel_excerpt_sheet.dart`, `lib/widgets/novel_excerpt_card.dart`
- Dart tests ported: `test/screens/reader/prose_marks_reader_test.dart`, `test/screens/reader/prose_selection_actions_test.dart`, `test/screens/reader/novel_marks_anchor_test.dart`, `test/screens/reader/prose_decorations_test.dart`, `test/state/library/novel_marks_store_test.dart`, `test/state/library/novel_marks_bookmark_test.dart`, `test/widgets/novel_marks_sheet_test.dart`, `test/widgets/novel_excerpt_card_test.dart`

Fill `NovelMarksController` (section 11.4). It observes `NovelMarks.observeChapter` for the open chapter and keeps `NovelText.marks` current; `Selection` is held privately; `AddHighlight` and `AddNote` build a `NovelMarkDraft` with `MarkAnchors.build` (quote, prefix, occurrence, paragraph, chapter fraction) and the colour and style of `NovelReaderSettings`, add it through `NovelMarks.add`, and clear the selection; a full title (5000 marks) or a refused write is a `UserMessage`; `EditMark` (note, colour and style, a null field left alone) and `RemoveMark` go through `NovelMarks.edit(id, NovelMarkChange(color, style, note))` and `remove`; `ToggleBookmark` adds a bookmark at the top of the page with `bookmarkExcerpt`, or removes the one there (`locateBookmark`); `OpenMarks` opens `ReaderSheet.Marks(marks, chapters)` with `observeTitle` (kept current while the sheet is open) and the title's chapters as `MarksChapter(id, label)` in reading order, the reader's list labelled as the dock labels its chapters; `JumpToMark` places the mark (`MarkAnchors.place`, `locate`), in this chapter as a landing and in another one through `host.steps.open(chapterId)` followed by the landing; a mark whose chapter is not in the sheet's `chapters` jumps nowhere (its row reads "Chapter unavailable", `MarksArrangement.chapterLabel` is null) and a mark that cannot be placed says so once. The tab (All, Highlights, Notes, Bookmarks), the sort (By Chapter, Newest First) and the search are the view's own state; the baseline's `MarksArrangement.arrange` decides the rows from them (the cases of the Flutter `arrangeMarks` are its `MarksArrangementTest`), `startsGroup` the chapter headers, `deleteNeedsConfirm` which delete the view asks about first (a mark that carries a note, the Flutter "Delete Note" dialog) and `canShareCard` which rows offer Share as Card. The mark colour and style defaults come from the settings. It also answers the selection offer the novel controller opens (`ReaderSheet.SelectionOffer`, 11.7): `AcceptSelectionOffer` writes `showActionsOnLongTap = true` through `ReaderPreferences.updateNovels` and closes the sheet, `DeclineSelectionOffer` closes it; `markSelectionOffered` was already written when the offer was shown, so Not Now is final. `ShareAsCard(markId)` opens the Share as Card editor, `ReaderSheet.ShareCard(ShareCardRequest)`: for a mark of the marks sheet its quote, its colour as the accent and its chapter's label, for `markId` null the text of the held selection (the paragraph's slice), the chapter on screen's label and the reader's mark colour; the quote goes through the baseline's `ExcerptCard.quote`, so both platforms cut the same text, and nothing opens for a bookmark or a quote that is blank once cleaned; the title is the novel's title (the Flutter sheet had it only for a saved title, deviation 28). The editor itself is the novel renderer task's.

Tests: editing only the colour keeps the note and the style, editing only the style keeps the colour, and a note edit turns a highlight into a note; each action against `FakeNovelMarks`; anchors survive a reflow and a chapter edit; a duplicated phrase uses the occurrence; a bookmark toggles; the cap message; a mark in another chapter opens it; an unplaceable mark; the sheet follows changes made elsewhere; incognito does not stop marks (marks are the reader's notes, not history); Turn On switches Show Actions On Long Tap on and closes the offer, Not Now only closes it and leaves the setting off, and the answers do nothing when no offer is open; the marks sheet carries the title's chapters in reading order and follows the reader's list; a mark of an unlisted chapter does not jump; `ShareAsCard` from a highlight carries its quote, colour and chapter label, from a selection the selected slice, and opens nothing for a bookmark, a blank quote or no selection, and a long quote is cut by `ExcerptCard.quote`.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-sheets-vm`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: `reader-session`
- Ports: `lib/widgets/sheets/reader_chapter_sheet.dart`, `lib/widgets/sheets/reader_pages_grid.dart`, `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/reader_chapter_list.dart`, `lib/state/preferences/chapter_list_preferences_store.dart`
- Dart tests ported: `test/widgets/sheets/reader_chapter_sheet_test.dart`, `test/widgets/sheets/reader_chapter_sheet_list_options_test.dart`, `test/widgets/sheets/reader_chapter_sheet_pages_test.dart`, `test/widgets/sheets/reader_pages_grid_test.dart`, `test/widgets/sheets/reader_sheets_tablet_test.dart`, `test/screens/reader/reader_chapter_list_test.dart`

Fill `SheetsController` (section 5.5). `OpenChapterSheet` builds `ChapterSheetState` from the reader's chapter list, the read marks and `ChapterListPreferences` (observed while the sheet is open): rows with label, number text, read, current, the locked countdown text of an early access chapter, scanlator and time; `SheetQuery` filters by name, number and scanlator ignoring case; `SheetHideRead`; the order from `ComicReaderSettings.chapterOrder`; `currentRow` is -1 when a filter hides the chapter; `OpenChapterOf(chapterId, page)` closes the sheet and calls `host.steps.open`; `MarkReadUpTo` marks every chapter up to the one named read through `ReadMarks.markRead(Manual)` and shows the count; the Pages tab, which browses the pages of any chapter as the Flutter Pages mode does: `SheetTab(Pages)` shows it on the chapter on screen and loads that chapter's pages through `ChapterPagesLoader` (a download first, then the source), `SheetStepPages(forward)` moves to the listed chapter before or after it (the neighbours in the list the sheet shows, ignoring Hide Read and the search, with `ChapterPagesView.previousId`, `nextId`, `position` and `count` for "3 of 40"), each chapter's answer is kept and shown as a `ChapterPagesState` (Loading; Ready with the page references and `currentPage` for the open chapter only; Text for a text chapter; Empty, or Locked with the unlock time when the chapter name carries a countdown; Failed with the error), an answer to an older request never replaces the one on screen (a request counter, the Flutter `_loadSeq`), `SheetRetryPages` fetches again with `bypassCache`, a page picked is `OpenChapterOf(chapterId, page)`, and `SheetThumbSize` and `SheetThumbAspect` write `ChapterListPreferences.setPageThumbSize` and `setPageThumbAspect`, which the state shows (the thumbnails are the view's); Hide Read is the series list's switch, `ChapterListPreferences.hideRead` through `host.services.chapterList` (`SheetHideRead` writes it, `ChapterSheetState.hideRead` follows it, and so does the series page), and the chapter on screen stays listed whatever it says; Jump to Latest Chapter is `OpenChapterOf(latestChapterId)`; Mark Read Up To Here is `MarkReadUpTo` for the chapter on screen (the header action, which the view confirms first, "Mark chapters read?") or for a row (long press); `ReaderSheet.JumpToPage`, opened by `OpenJumpToPage` (the dock's start label) and by `RunFloating(JumpToPage)` (paged comics with more than one page; the sheet carries the page count and the current page; the page it picks is `JumpToPage(page)`, which `reader-comic-input` answers, so this controller does not), and `RunFloating(ReaderSettings)`, which opens the quick settings sheet; the page actions sheet (Reload Chapter calls `host.steps.reload`, Jump To Page, Share Page disabled until the later slice); `OpenChapterOf`, `ReloadChapter` and `MarkReadUpTo` are this controller's events; `OpenQuickSettings`, `OpenReadingSettings` (a `ReaderDestination.ReadingSettings(kind)` request), `OpenComments`, `CloseSheet`, which every controller sees (this one clears the sheet); sheets hold the chrome (`HoldChrome` is the view's, the holder also keeps the auto hide paused while `sheet != null`).

Tests: the start label and the Jump To Page floating button open the same sheet and the picked page is left to the comic input; Reader Settings opens the quick sheet; the rows for a list with duplicates, skips and locked chapters; each filter and their combinations; order; the current row; opening a chapter with a page; mark up to here counts; jump clamps; reload; sheets close on navigation; one sheet at a time; the Pages tab: each state shown (Loading, Ready, Text, Empty, Locked, Failed), stepping to the listed neighbours and stopping at both ends, Retry fetching past the cache, a slow answer for a chapter left behind not replacing the one on screen (a held call), `currentPage` set for the open chapter only, a page pick opening that chapter at that page, the thumbnail options persisted and shown; Hide Read shared with `ChapterListPreferences` (a change made by the series page reaches the sheet) with the open chapter kept; Jump to Latest Chapter; a chapter list that repeats a chapter id.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`reader-settings-vm`**

- Kind: shared. Modules: `:feature:reader`
- Depends on: none
- Ports: `lib/widgets/settings/reading_setting_defs.dart`, `lib/widgets/settings/reading_setting_def.dart`, `lib/widgets/settings/reading_setting_rows.dart`, `lib/widgets/settings/reader_quick_settings_sheet.dart`, `lib/widgets/settings/reader_quick_comic_part.dart`, `lib/widgets/settings/reader_quick_novel_part.dart`, `lib/widgets/settings/reader_color_filter_controls.dart`, `lib/widgets/settings/novel_reset_dialog.dart`, `lib/screens/settings/library/reading_settings_screen.dart`, `lib/screens/settings/library/reading_settings_comic_part.dart`, `lib/screens/settings/library/reading_settings_novel_part.dart`, `lib/state/preferences/reading_preferences_store.dart`, `lib/state/preferences/reader_floating_button.dart`, `lib/screens/settings/library/tap_grid_editor_screen.dart`
- Dart tests ported: `test/widgets/settings/reading_setting_defs_test.dart`, `test/widgets/settings/reader_quick_settings_sheet_test.dart`, `test/widgets/settings/reader_quick_comic_controls_test.dart`, `test/widgets/settings/reader_color_filter_controls_test.dart`, `test/widgets/settings/reader_sheet_incognito_lease_test.dart`, `test/screens/settings/reading_settings_general_test.dart`, `test/screens/settings/reading_settings_rotation_test.dart`, `test/screens/settings/prose_layout_settings_test.dart`, `test/screens/settings/prose_input_eink_settings_test.dart`, `test/screens/settings/prose_marks_settings_test.dart`, `test/state/preferences/novel_reset_test.dart`, `test/state/preferences/novel_font_test.dart`, `test/state/preferences/novel_theme_test.dart`, `test/screens/settings/comic_controls_settings_test.dart`, `test/screens/settings/comic_page_rendering_settings_test.dart`, `test/screens/settings/comic_status_loading_settings_test.dart`, `test/screens/settings/hardware_keys_settings_test.dart`, `test/screens/settings/spine_settings_test.dart`, `test/screens/settings/tap_grid_editor_test.dart`, `test/state/preferences/title_color_filter_test.dart`

Complete `ComicSpecs` and `NovelSpecs` (section 10) so every key of `ComicReaderSettings` and `NovelReaderSettings` has a `SettingSpec` in the section and order of the Flutter screen, and the quick settings sections that the Flutter sheet shows are views over the same specs. The quick sheet (surface `QuickSheet`) opens with the Rotation and Privacy sections the baseline holder already builds, and this task keeps them first and untouched: Rotation is the `rotationLock` row, only where the device honours a lock; Privacy is the `incognito` Toggle, the session switch, written through `IncognitoSession.set` and never through the reading settings, on and not enabled while the source has Always Incognito (hint `incognito_always_summary`), with the lease line left as a seam. After them come the Flutter sheet's own sections, in its order: for comics Reading Mode, Display, Color Filter, Dual Page, Page Spacing, Auto-Scroll Speed, Image Reader Background and Image Reader Dimmer (`reader_quick_comic_part.dart`); for novels Reading Mode, Font, Spacing, Auto-Scroll Speed (Scroll only), Text Reader Background, Dark Mode Page (while Auto Dark Page is on), Reading Status, Navigation, E-Ink, Text Reader Dimmer and Highlights (`reader_quick_novel_part.dart`; Text Replacement is a later slice, Reset Novel Reader Settings stays at the foot). Add `quickSections` beside `sections` in `ComicSpecs` and `NovelSpecs` and let the holder pick by surface. Rows depend on the settings in force (`enabled`: Crop Amount while cropping is off, Flash options while e-ink or flash is off; hidden: rotation lock where the device ignores it, e-ink where unsupported, Sharper Pages, spreads on a phone, and the two volume key rows `volumeKeysPageTurn` and `volumeKeyScrollPercent` anywhere but Android: `Specs.toggle` and `Specs.slider` take `offered = { it.supportsVolumeKeys }` as the baseline rows do, the Flutter `androidOnly`; a write for a row the device hides is ignored). Add the editors the generic rows cannot express: the custom tap grid (`SetTapGridCell`, `UseTapPreset`, `ClearTapGrid` for every cell none and `ResetTapGrid` back to the seed of the Tap Zones preset in force), the pinned buttons (`ToggleFloatingButton`, at most four), the per title colour filter count and Clear All Title Filters, Reset Novel Reader Settings (`resetAppearance`), the dark page choice. The novel Reading Mode rows write through `NovelReaderSettings.withLayout` and `withDirection`, so `lastPagedRtl` follows the choice as the Flutter `setNovelLayout` and `setNovelDirection` do (the quick sheet and the top bar buttons must never disagree). Every change goes through `ReaderPreferences.updateComics` or `updateNovels` (normalised there), the comic page edits the global comics; the holder takes an explicit `ReadingSettingsSurface` (in the baseline, and carried in the state): on `QuickSheet(series)` the reading mode row writes the source's override and clears the title's, the colour filter rows write the title's own filter and the sections are the quick ones; on `Page` every row edits the global settings. Nothing is guessed from whether a title was passed.

Tests: one test per spec group applies each spec and checks exactly its field changed and the stored JSON key; ranges clamp; enabled and hidden rules; the tap grid editor from a preset with Clear All and Reset to Defaults; the novel layout and direction rows keep the last paged direction; the surface decides the sections and where the reading mode and the filter are written; the quick sheet's sections come in the Flutter order after Rotation and Privacy, and the baseline tests of those two stay green (the Incognito Mode row writes the session and not the reading settings, locks for Always Incognito, follows the banner, is absent from the page of More; the lease cases of `reader_sheet_incognito_lease_test` are the safety slice's seam); floating buttons cap; the volume key rows appear only when `supportsVolumeKeys`; reset keeps what it should (`RESET_KEYS`); title filter clearing; section order equals the table in the design.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileKotlinJvm :feature:reader:jvmTest. Heavy (17.3, build line 2, one acquire of the lock script): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:reader:compileTestKotlinMacosArm64. A JVM only API in a common file is fixed before the task reports done.
Done when every test named above is written and green on the JVM, the native test compile passes, and every Dart test listed has a counterpart or is listed with its reason in the report.

**`android-reader-foundation`**

- Kind: build-infra. Modules: `:androidApp`
- Depends on: `android-library-background`
- Ports: `lib/services/reader/reader_status_service.dart`, `lib/services/reader/preload_gate.dart`, `lib/utils/reading_activity.dart`, `lib/services/performance/device_profile.dart`, `lib/widgets/reader/chapter_pull_hint.dart`, `lib/services/page_rendering/gpu_texture_limit.dart`, `lib/services/android_window_focus.dart`, `lib/screens/reader/installed_source_reader_screen.dart`
- Dart tests ported: `test/services/reader/reader_status_service_test.dart`, `test/screens/reader/reader_wakelock_owners_test.dart`, `test/widgets/reader/chapter_pull_hint_test.dart`

First Android reader task; every other Android reader task builds on it. Add to `androidApp/build.gradle.kts` `implementation(projects.feature.reader)`, `implementation(projects.data.reader)` and `implementation(libs.androidx.recyclerview)` (the version line is in the catalog; if 1.4.0 does not resolve, bump that one line and say so in the report). Write in `reader/platform`: `ReaderImageLoader` (the reader's own Coil loader, derived from the app's with `newBuilder()` so it keeps the `ImageRef` mapping and the descramble fetcher: a memory cache of its own sized by `ReaderBudgets.imageCache(window, sharper)`, which the 96 MB cap of the covers cache in ADR 0011 would otherwise bound, and a disk cache of its own in `cache/reader_pages` of `ReaderBudgets.READING_CACHE_DEFAULT_BYTES`, because the 128 MB covers cache cannot hold a 200 page chapter and the claim that a warmed page is a disk hit would fail. The route does not make it directly: `ReaderLoaders`, the process scoped holder (a Koin `single` of `androidReaderModule`), hands it out. `ReaderLoaders.acquire(window, sharper)` returns a `ReaderLoaderLease` (`Closeable`, with `loader` and an idempotent `close()`): the first lease builds the loader with the budget of its window, a later one (a second window of the same process) shares it so memory stays at one budget, and the last `close()` clears the memory cache, shuts the loader down and forgets it, so the process returns to its idle level (ADR 0016, relation to ADR 0008); `current` is the loader of the readers that are open, or null. The memory cache is bounded in bytes only, because Coil's `MemoryCache` has no count limit (`ImageCacheBudget.count` is Apple's `NSCache` limit). `ReaderRoute` of the wiring task acquires a lease with `remember`, closes it in a `DisposableEffect` and provides `lease.loader` as `LocalReaderImageLoader`, which the comic body and the Pages grid read), `CoilPageWarmer` (the `PageWarmer`, bound once for the process: on every call it reads `ReaderLoaders.current` and makes one Coil request on that loader for the `ImageRef`, memory cache disabled both ways and a 1 by 1 pixel size, so the warm fills the disk cache entry in `cache/reader_pages` and keeps no picture and evicts none that is on screen, and reaching the page later is a disk hit; with no reader open it does nothing and returns `Outcome.Success(Unit)`, and it never builds a loader of its own; a scrambled reference is skipped the same way, `PageWindow.canWarm`, because its path writes nothing to the disk cache; a failure is `Outcome.Failure`), `ConnectivityNetworkClassSource` (`NetworkClassSource` over `ConnectivityManager` network callbacks; the capability to class mapping is a pure function), `AndroidReaderDevice` (`ReaderDevice`: tier Light on a low RAM class or Battery Saver, large window from the window size class, e-ink supported, rotation lock honoured, no pointer selection, `supportsVolumeKeys` true because Android is the one platform that can take the volume keys, `maxTextureSide` from `GlTextureLimit`), `GlTextureLimit` (reads `GL_MAX_TEXTURE_SIZE` once through a pbuffer EGL context off the main thread, caches it, falls back to 4096), `BatteryReader` (`BatteryManager`, level and charging, the give up after 3 failures and probe every 10 minutes rule of `BatteryProbe`), `ReaderWindowEffect` (a composable that applies the shared `WindowPlan` of `feature/reader/rules`, which decides the bars, the cutout, keep awake and the orientation for every platform: sticky immersive bars with transparent system bar colours and no navigation bar contrast scrim, the cutout mode, `FLAG_KEEP_SCREEN_ON` with owner tokens, and `requestedOrientation`; only the mapping of the plan to those constants is written here). It applies the plan again, bars and cutout, whenever the window regains focus (a `ViewTreeObserver.OnWindowFocusChangeListener` on the view, removed on dispose), on every `ON_RESUME` and once after the first frame, because OEM skins (the owner's Honor phone) drop sticky immersive mode on a transient focus loss such as the notification shade or a permission dialog and leave the status bar area a black gap, and Mihon reapplies from `onWindowFocusChanged` (the Flutter port is `android_window_focus.dart` and `installed_source_reader_screen.dart` lines 746 to 960). The shared `WindowReapply.shouldApply(trigger, plan)` of `feature/reader/rules` (baseline, tested by `WindowReapplyTest`) says which triggers reapply: a changed plan always, focus gained, resume and the first frame for an immersive plan, focus lost never; the effect only forwards each trigger to it; on dispose the effect restores what it changed. The module is `androidReaderModule` (Koin: binds the three seams over the shared defaults, listed after `readerFeatureModule`). In `reader/common`: `ReaderTags` (the tag helper and the names the benchmarks use, pinned by `ReaderTagsTest`), `ReaderPalette` (the chrome tone rule of the novel reader, light when the page luminance is above 0.35, Material 3 surfaces without glass; the comic chrome is always the dark tone), `ReaderStrings` (the enum to string resource mapping used by more than one screen; not named `ReaderLabels`, which is the shared label rules in `core.model.reader`), `ChapterPullHint` (the pill of the pull hint, drawn by the comic and the novel body from a `ChapterPullState`), `ReaderShare` (the constants and pure naming of the share card file: directory `reader_share` under the cache directory, authority `<applicationId>.reader.share`) and `strings_reader.xml` with the `reader_` prefix.

Tests: the capability mapping, the tier decision, the mapping of a `WindowPlan` to the inset, cutout, flag and orientation constants (the plan itself is the shared `WindowPlanTest`), the effect forwarding each trigger (focus gained, focus lost, resume, first frame, plan change) to `WindowReapply` and applying the plan only when it says so, against a fake window, the lease protocol of `ReaderLoaders` (the first acquire builds a loader with the budget of its window, a second shares it, closing one lease keeps it, the last close empties its memory cache and clears `current`, a lease closed twice releases once), `CoilPageWarmer` against a fake loader (it warms on `current`, does nothing and builds nothing with none open, skips a scrambled reference and leaves the memory cache empty), `AndroidReaderDevice` offering volume keys, the share file naming, the battery give up rule, the texture fallback.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done. Then once, the R8 check, because a dependency was added: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:minifyReleaseWithR8 under one acquire.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-comic`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-reader-foundation`, `reader-comic-input`, `reader-comic-flow`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/long_strip_offsets.dart`, `lib/services/page_rendering/border_crop_scanner.dart`, `lib/services/page_rendering/page_color_filter.dart`, `lib/services/page_rendering/webtoon_detector.dart`, `lib/screens/reader/page_flash_layer.dart`, `lib/screens/reader/reader_zoom_buttons.dart`, `lib/services/page_rendering/page_background_sampler.dart`, `lib/services/page_rendering/tiled_image_decoder.dart`
- Dart tests ported: `test/screens/reader/installed_source_reader_auto_crop_test.dart`, `test/screens/reader/long_strip_seam_test.dart`, `test/screens/reader/installed_source_reader_pages_test.dart`, `test/screens/reader/installed_source_reader_paged_test.dart`, `test/services/page_rendering/border_crop_scanner_test.dart`, `test/screens/reader/reader_zoom_buttons_test.dart`, `test/screens/reader/comic_page_rendering_test.dart`, `test/services/page_rendering/page_background_sampler_test.dart`

Build the comic body per ADR 0016 and section 6. `ComicReaderBody(book, settings, command, autoScroll, chromeVisible, onEvent, modifier)` (the signature of 17.8) hosts a `ComicRecyclerView` in an `AndroidView`. Long strip: `RecyclerView` plus `LinearLayoutManager`, `ListAdapter` keyed by chapter and page, page heights from the shared `StripGeometry` (feed it the learned aspects), `ZoomLayout` parent with a matrix (pinch to 4x, 0.8x floor unless Disable Zoom Out, double tap 2.5x with the animation speed setting, pan handoff to scroll when saturated, pinch locks list scroll), side padding and the tablet column, the divider and end-of-chapter blocks (End of chapter, Next card or End of series, pull hint), Infinite Scroll appending with `notifyItemRangeInserted`, scroll restore from the `ReaderLanding`. Paged: the same recycler with horizontal or vertical manager, `PagerSnapHelper`, reverse layout for right to left, one page or a spread per cell, wide page rotate and auto zoom, scale types via the shared `PagedFit`. `PageView`: one bitmap or 512 pixel tiles from `BitmapRegionDecoder` chosen by the shared `PageDecoding.plan` (the tile source is the encoded bytes of the page's disk cache entry; a scrambled page has none, because its path writes nothing to the disk cache (ADR 0016), so for a scrambled page this task calls `fetchDescrambled` itself and tiles from `BitmapRegionDecoder.newInstance(bytes)` over the descrambled bytes held in memory, counted in the page cache budget and dropped with the page, and coming back to it fetches and descrambles it again), Coil sized requests on the loader of the route's lease (`LocalReaderImageLoader` of the foundation; it keeps the `ImageRef` mapping, so scrambled pages take the descramble fetcher, and has the byte budget of `ReaderBudgets.imageCache`), states placeholder, progress ring with bytes, error with Retry. Image processing on small rasters: border crop scan and background sample to `PixelGrid` for the shared rules, color filter as one `ColorMatrixColorFilter` from `PageColorFilter`, dimmer and flash overlays, webtoon aspects reported with `PageDecoded`. Zoom buttons (`settings.zoomButtons`, paged comics): two 46 dp round Material buttons at the trailing edge, dimmed at the zoom limits (0.8, or 1 with Disable Zoom Out, and 4), at half opacity while `chromeVisible` is false because a Material surface may fade, calling the same zoom step as the `ZoomStep` command. They read the zoom this renderer holds, so they live here and not in the chrome. Pull hint: a drag past either end accumulates in the shared `PullToChange` (threshold from `settings.chapterNavigation`, neighbours from the book), draws the foundation's `ChapterPullHint`, gives the haptic tick when `PullToChange.ticks(...)` says so, and sends only `PullReleased` when the finger lifts. Events out: `ComicViewport` as geometry (cell and cell count, or extent and offset, and `lastPageDecoded`; never a share of the chapter, the holder derives it) at most once per frame and whenever `ViewportReport.comicDue` says so (a change of the offset alone waits for the 50 ms interval and a report with `settled = true` goes out when the scroll comes to rest, so a fling at 120 Hz does not cross into the holder every frame and the last offset is never dropped), which includes the first report of every chapter once its layout has settled and one after each layout pass that changes the extent, so a chapter that fits the viewport still reports (extent 0) and a one page chapter or a short strip, which never scrolls, is heard from twice: when it lays out and when its last page decodes; `PageDecoded`, `Tap` with fractions, `PagedOverscroll`, `PullReleased`, `TouchingPages`. Short content: the recycler keeps `overScrollMode` always, and the pull accumulator reads its `EdgeEffect` pulls, whenever `ChapterNavigationSettings.overscrollsShortContent(strip)` says so (Pull, Auto Advance and Infinite Scroll, a strip in every mode), so a one page chapter can still be pulled. `TurnPage(auto = true)` is dropped, and acknowledged, while the page is zoomed in or touched. A landing with a `page` shows that page (the cell of a paged layout, the top of the page in a strip), one with a `fraction` scrolls the strip to it. Commands in: `TurnPage`, `ScrollViewport`, `ShowPage`, `ScrollToFraction`, `ZoomStep`, `ResetZoom`, `ScrollLine`, `Flash`; each performed once and acknowledged with `CommandHandled`. Keep every pure part in its own file for the JVM tests: zoom gesture math over the shared `ZoomTransform`, tile planning, sample size, cell layout, command mapping.

Tests: those pure parts (including the zoom button limits and the hint text and tick rule, the report on a first layout and on a page decoding with nothing scrolling, the short content overscroll flag and the report throttle against a fake clock) plus the tag names. A device check list (pinch while flinging, pan handoff, zoom out below 1, a 900 by 16000 page, a scrambled chapter, 200 pages memory) goes in the report.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-chrome`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-reader-foundation`, `reader-session`
- Ports: `lib/screens/reader/reader_v4_chrome.dart`, `lib/screens/reader/reader_chrome_bar.dart`, `lib/screens/reader/reader_nav_capsule.dart`, `lib/screens/reader/reader_progress_scrubber.dart`, `lib/screens/reader/reader_info_bar.dart`, `lib/screens/reader/reader_status_footer.dart`, `lib/screens/reader/reader_floating_buttons.dart`, `lib/widgets/reader/reader_chapter_loading.dart`, `lib/widgets/reader/locked_chapter_countdown.dart`
- Dart tests ported: `test/screens/reader/reader_v4_dock_width_test.dart`, `test/screens/reader/reader_progress_scrubber_test.dart`, `test/screens/reader/reader_info_bar_test.dart`, `test/screens/reader/reader_info_bar_battery_test.dart`, `test/screens/reader/reader_status_footer_test.dart`, `test/screens/reader/reader_floating_buttons_test.dart`

Build the Compose Material 3 chrome of section 5.2 as leaf composables: `ReaderChrome(state, onEvent)` and `ReaderStateBody(state, onEvent)`. Top: a 46 dp round close button and the action capsule (for comics the reading mode cycle `CycleReadingMode` and the LTR/RTL text toggle `ToggleReadingDirection` for horizontal paged layouts; for novels the two font size buttons `StepFontSize(increase = false)` and `StepFontSize(increase = true)`, the Scroll or Paged toggle `ToggleNovelLayout`, the direction toggle `ToggleReadingDirection` while paged, Find, Bookmark and the marks sheet; quick settings and comments for both), the incognito banner. Bottom dock card (radius 30, at most 640 dp wide on large windows): title and uppercase subtitle that open the chapter sheet (the start label of a paged comic with more than one page sends `OpenJumpToPage`), the optional play/pause disc, the row previous, start label, scrubber, end label, next (mirrored for right to left), ticks when there are 80 pages or fewer, the bubble while dragging, label style from `ScrubberLabelStyle`, a paged chapter of one page drawing a full track while its progress stays 0; the right edge rail of the strip and novel scroll (38 dp rail with a groove, 24 dp thumb, 52 dp hit area, quarter marks, keyboard and wheel). The info bar and the novel status footer while the chrome is hidden (layout centered or split, outlined text or scrim, clock, battery from `BatteryReader`). Floating buttons (at most four, 46 dp, half opacity while the chrome is hidden because a Material surface may fade, labels optional). The zoom buttons and the pull hint are the comic body's, not the chrome's. Toast host (the symbol of `ReaderToast.icon` mapped to a Material icon). Visibility toggles only: no surface is under an alpha or fade animation, the content inside fades, the reveal slides 280 ms (dock 360 ms) ease out. State screens: opening (cover, title), failed with Retry and Close, blocked, source unavailable, chapter missing (an Open Series button that sends `OpenSeries`, and Close), body loading, body failed, locked countdown that sends `Unlocked`, empty chapter with Retry ("This chapter has no pages." for a comic, "This chapter has no text." for a novel). Every interactive element has a tag and a content description. Pure helpers in their own files for the JVM tests: scrubber value mapping, tick placement, dock width, label formatting over `ReaderLabels`, tone decision (page luminance for a novel; a comic is always the dark tone, as in the Flutter reader), countdown text.

Tests: those helpers and the tag names.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-settings`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-reader-foundation`, `reader-settings-vm`
- Ports: `lib/screens/settings/library/reading_settings_screen.dart`, `lib/screens/settings/library/reading_settings_comic_part.dart`, `lib/screens/settings/library/reading_settings_novel_part.dart`, `lib/widgets/settings/reading_setting_rows.dart`, `lib/widgets/settings/reader_color_filter_controls.dart`, `lib/widgets/settings/novel_reset_dialog.dart`, `lib/screens/settings/library/tap_grid_editor_screen.dart`
- Dart tests ported: `test/screens/settings/reading_settings_general_test.dart`, `test/screens/settings/reading_settings_rotation_test.dart`, `test/widgets/settings/reader_color_filter_controls_test.dart`, `test/widgets/settings/reader_quick_comic_controls_test.dart`

Build `ReadingSettingsRoute(kind, onBack)` (a holder made with `ReadingSettingsSurface.Page`) and the reusable `SettingsSectionList(state, onEvent)` that the quick sheet also uses (section 5.6; `state.surface` tells them apart). Four row composables draw every `SettingRow`: switch, slider with the value, picker (menu or radio sheet by option count), button (destructive ones confirm). Text comes from string resources by id with the `reader_settings_` prefix, `<id>` for the title and `<id>_summary` for the hint (or a toggle's `hintId` in place of it: the Incognito Mode row has `incognito_summary` and `incognito_always_summary`), option names `<id>_<option>`, a section's heading `section_<id>` (`rotation` and `privacy` among them); a test walks every id of `ComicSpecs` and `NovelSpecs` (through the holder's state, for the page and for the quick sheet, whose first two sections are Rotation and Privacy) and fails on a missing string. Editors: the custom tap grid (3 by 3 with tap and long tap action pickers, `SetTapGridCell`, use preset, Clear All with `ClearTapGrid` and Reset to Defaults, which asks first and sends `ResetTapGrid`), the floating button picker (four at most), the colour filter controls (brightness, contrast, saturation, tint blend, grayscale, invert, paper effect), the dimmer, the title filter count and Clear All Title Filters, Reset Novel Reader Settings with its dialog. A segmented Comics and Novels switch on the More page entry. Large windows use a readable width column. Tags and descriptions on every control.

Tests: the string coverage walk, the option label mapping, the grid cell state mapping, the slider value formatting and step snapping, tag names.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-sheets`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-reader-foundation`, `android-reader-settings`, `reader-sheets-vm`, `reader-novel-vm`, `reader-novel-marks`
- Ports: `lib/widgets/sheets/reader_chapter_sheet.dart`, `lib/widgets/sheets/reader_pages_grid.dart`, `lib/widgets/settings/reader_quick_settings_sheet.dart`, `lib/widgets/settings/reader_quick_comic_part.dart`, `lib/widgets/settings/reader_quick_novel_part.dart`, `lib/widgets/sheets/novel_marks_sheet.dart`, `lib/screens/reader/prose_find_bar.dart`
- Dart tests ported: `test/widgets/sheets/reader_chapter_sheet_test.dart`, `test/widgets/sheets/reader_chapter_sheet_pages_test.dart`, `test/widgets/sheets/reader_pages_grid_test.dart`, `test/widgets/sheets/reader_sheets_tablet_test.dart`, `test/widgets/settings/reader_quick_settings_sheet_test.dart`, `test/widgets/novel_marks_sheet_test.dart`, `test/screens/reader/prose_find_bar_test.dart`

Build `ReaderSheetHost(state, onEvent)` (section 5.5): the sheet named by `ReaderUiState.sheet`, as a Material 3 modal bottom sheet (side sheet on a large window), closing with `CloseSheet` and holding the chrome with `HoldChrome` while open. Chapter sheet: search field, Hide Read (`SheetHideRead`, the same switch as the series page's chapter list), order, rows (number, label, scanlator, time, read check, current marker, locked countdown), scroll to `currentRow`, long press for Mark Read Up To Here, the header actions Jump to Latest Chapter (`OpenChapterOf(latestChapterId)`) and Mark Read Up To Here for the chapter on screen (confirmed by an alert first, "Mark chapters read?"), and the Pages tab (`SheetTab`): a stepper with the previous and next listed chapter (`SheetStepPages`, "3 of 40", disabled at the ends), a thumbnail grid decoded at thumbnail size through Coil on `LocalReaderImageLoader` (lazy, keyed by page, the open page marked, tile width and ratio from `ChapterSheetState.thumbSize` and `thumbAspect`), the Size and Shape options as segmented controls (`SheetThumbSize`, `SheetThumbAspect`), and the states of `ChapterPagesState`: a progress indicator, "This chapter is text" with "Open it to read", "This chapter has no pages", "Locked, unlocks in ...", and "Could not load the pages" with Retry (`SheetRetryPages`); picking a page sends `OpenChapterOf(chapterId, page)`. The trailing download slot of a row is a later seam (deviation 27). Quick settings sheet: comic and novel sections over `SettingsSectionList` from `android-reader-settings`, its holder made with `ReadingSettingsSurface.QuickSheet(series)` (Koin `parametersOf(kind, surface)`), so the reading mode and colour filter rows apply to the title and the first sections are Rotation and Privacy (the Incognito Mode switch) from the holder, and an 'All reading settings' button sending `OpenReadingSettings`, shown when `state.surface` is the sheet. Jump to page dialog (number field and slider, clamped) for `ReaderSheet.JumpToPage`, sending `JumpToPage(page)`. Page actions sheet (Reload Chapter, Jump to Page, Share Page shown disabled with the later-slice hint). The selection offer for `ReaderSheet.SelectionOffer`: an alert "Highlight and Add Notes" with Turn On (`AcceptSelectionOffer`) and Not Now (`DeclineSelectionOffer`); back is Not Now. Novel Find bar (field, count, previous and next, closes on back) and the Marks sheet over `ReaderSheet.Marks(marks, chapters)`: tabs All, Highlights, Notes and Bookmarks, a By Chapter or Newest First switch and a search over the text, the note and the chapter name, the rows from `MarksArrangement.arrange` with a chapter header from `startsGroup` in By Chapter and the chapter label in the row in Newest First, "Chapter unavailable" and no jump for a mark whose chapter `MarksArrangement.chapterLabel` does not know, edit (a note dialog with the 5000 character limit; on a bookmark it names it), delete (asking "Delete Note" first when `deleteNeedsConfirm`), tap to jump (`JumpToMark`) and Share as Card on the rows `canShareCard` allows (`ShareAsCard(markId)`). The Share as Card editor is the novel task's `ShareCardEditor`, shown by the wiring task, so the host draws nothing for `ReaderSheet.ShareCard`. Every list item keyed with a content type. Pure helpers for the JVM tests: row formatting, thumbnail sizing and tile columns, page clamp, find count text, the pages stepper label.

Tests: those and tags.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-novel`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-reader-foundation`, `reader-novel-vm`, `reader-novel-marks`
- Ports: `lib/screens/reader/installed_source_prose_reader_screen.dart`, `lib/screens/reader/prose_pagination.dart`, `lib/screens/reader/prose_slice_view.dart`, `lib/screens/reader/prose_decorations.dart`, `lib/screens/reader/prose_selection_actions.dart`, `lib/screens/reader/prose_mark_editor.dart`, `lib/screens/reader/prose_indent.dart`, `lib/widgets/novel_excerpt_card.dart`, `lib/widgets/sheets/novel_excerpt_sheet.dart`
- Dart tests ported: `test/screens/reader/prose_pagination_test.dart`, `test/screens/reader/prose_layout_test.dart`, `test/screens/reader/prose_layout_screen_test.dart`, `test/screens/reader/installed_source_prose_reader_paged_test.dart`, `test/screens/reader/prose_spine_test.dart`, `test/screens/reader/prose_selection_actions_test.dart`, `test/widgets/novel_excerpt_card_test.dart`

Build `NovelReaderBody(text, settings, command, chromeVisible, onEvent, modifier)` (the signature of 17.8) per ADR 0017 and section 11. `StaticLayoutMeasurer` implements the shared `ParagraphMeasurer` (no hyphenation, the setting's line spacing and `fontSize * sizeScale`, inter word justification when on, per paragraph and width cache). Pagination runs off the main thread with the shared `ProsePagination.paginate` inside a `reader.novel.paginate` span (`TraceNames.READER_PAGINATE`, the app's tracer), in one pass from the first paragraph because a page break depends on the page before it, and cancels on a newer request. A page deep in the chapter appears when the pass reaches it: a first open shows the loading state until then and a reflow keeps the old page on screen until the new pagination is ready for it, then re-lands at the anchor after any change of font, size, margin, spacing or window (`reflowedPageIndex`). Scroll mode lays out the paragraphs near the viewport only. Paged mode: a `ProsePageView` per page (a `TextView` of the slices' text, laid out by the same function that builds the measurer's `StaticLayout`: simple break strategy, no hyphenation, the same width, size scale, spacing and justification, so it breaks lines where the paginator measured; the clip windows from the slice bleed only widen its visible bounds), horizontal paging with right to left, optional spread with spine and page edges, page curl later. Scroll mode: a `RecyclerView` of paragraph views. Selection: a custom `ActionMode.Callback` with Highlight, Note, Copy, Share Card (selection is one paragraph, sent as `Selection`), present only while `NovelSelection.selectable` says the text is selectable (Show Actions On Long Tap on; Android has no pointer exception); with it off the long press is reported as `Tap(longTap = true)`. Decorations: `ProseDecorations.runs` to spans for marks, note underlines, find hits and the current hit. Fonts: fourteen faces, the system face and thirteen bundled families, as `res/font` files, size scale applied. Lexend and Libre Baskerville are variable fonts and their `font-family` XML pins the weight with `android:fontVariationSettings="'wght' 400"`, as the Flutter app does with `FontVariation.weight(400)`, so they do not render at the heaviest instance. Text backgrounds from `TextBackground` with the auto dark page. Share as Card: `ShareCardEditor(request: ShareCardRequest, settings: NovelReaderSettings, onClose: () -> Unit)` is the editor sheet of the Flutter `NovelExcerptSheet`, shown by the wiring task for `ReaderSheet.ShareCard`: a live preview of the card at `ExcerptCard.WIDTH` (360 dp), the templates Plain, Margin and Folio (`ExcerptTemplate`), a horizontal list of the fourteen fonts, the page colours (`TextBackground`), a "Name on the card" field of at most `ExcerptCard.NAME_MAX` characters whose blank value prints `ExcerptCard.readerName`, and Share (Android has no Save); the template, font, page and name start from the reader's own font and page and are not kept. The card is drawn with `Canvas` from the cleaned quote (`ExcerptCard.quote`, sized by `ExcerptCard.quoteSize`), the title and the chapter label, rendered at `ExcerptCard.SHARE_SCALE` times its size, written as a PNG under `cacheDir/reader_share/` (older cards deleted first) and shared with `ACTION_SEND` through the FileProvider authority `<applicationId>.reader.share` and `FLAG_GRANT_READ_URI_PERMISSION`, using the names of `ReaderShare` from the foundation. The selection menu's Share Card sends `ShareAsCard()`. The provider and its path file are declared by `android-reader-wiring`, so the share itself is a device check until that task has merged; the file naming and the intent are built by pure functions and tested here. Pull hint: a drag past an edge in Scroll mode and a swipe past the first or last page in Paged mode accumulate in the shared `PullToChange`, draw the foundation's `ChapterPullHint` and send `PullReleased` or `PagedOverscroll`. E-ink: the flash command. Events out: `NovelViewport` (first visible paragraph and offset, fraction, page, and in scroll mode the extent and scroll offset) at most once per frame and whenever `ViewportReport.novelDue` says so (a change of the scroll offset alone waits for the 50 ms interval and a report with `settled = true` goes out when the scroll comes to rest), including the first report once layout has settled and after a layout pass that changes the extent, so text that fits one screen or one page still reports, `Tap`, `Selection`. The scroll `RecyclerView` and the page pager keep `overScrollMode` always when `ChapterNavigationSettings.overscrollsShortContent(false)` says so (Pull, Auto Advance and Infinite Scroll), so a one page chapter can still be pulled. Commands in: `TurnPage`, `ScrollViewport`, `ShowPage`, `ScrollToFraction`, `Flash`. Pure parts in their own files for the JVM tests: slice to span mapping, decoration merge use, font mapping, margin and column arithmetic, share card layout math and the editor's state mapping, the report throttle.

Tests: those and tags, the shared layout builder's parameters, the font family XML of the two variable faces pins the weight, and the count of font files is thirteen for the fourteen `NovelFont` entries. That a page's text lays out in the line count its slices measured needs a real `StaticLayout`, which a JVM test does not have: it is a device test in the report. The font files are the Flutter app's own: copy the thirteen families from `assets/fonts/novel` of a local checkout (font files named `novel_<family>_regular.ttf`, OpenDyslexic an OpenType file `novel_opendyslexic_regular.otf`, and a `font-family` XML per face named `novel_<family>.xml`, so a file and its family never share a resource name; `R.font.novel_<family>` is the family the code uses) and their thirteen texts from `assets/fonts/novel/licenses` into `res/raw/novel_licence_*.txt`; the licences are listed in the report.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-wiring`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-reader-foundation`, `android-reader-comic`, `android-reader-chrome`, `android-reader-settings`, `android-reader-sheets`, `android-reader-novel`, `android-shell`, `android-library`, `android-history`, `reading-history`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/installed_source_prose_reader_screen.dart`, `lib/navigation/app_router.dart`, `lib/navigation/resume_resolver.dart`, `lib/screens/settings/library/reading_settings_screen.dart`
- Dart tests ported: `test/widgets/continue_reading_button_test.dart`, `test/screens/reader/installed_source_reader_ipad_test.dart`, `test/screens/reader/installed_source_prose_reader_ipad_test.dart`

Make the reader reachable and complete (section 12 of the library design, ADR 0015). This task owns the whole `navigation/` folder, main and test, because `android-shell` rewrites it and may have moved or renamed the files named below: re-check the paths when starting. Add `ReaderDest(sourceId, mangaId, chapterId)` to `Routes.kt` and a `ReadingSettingsDest(kind)`; register both in `AppNavGraph.kt` as siblings of the tab scaffold so they cover the shell. `ShellActions.openChapter(ChapterRef)` pushes `ReaderDest`. Only the series page ends there today (`AppNavGraph` passes `actions::openChapter` to `SeriesRoute`); the other entries need the sanctioned edits of design 17.4 item 3, which this task makes: `LibraryRoute` and `HistoryRoute` gain an `onOpenChapter: (ChapterRef) -> Unit` parameter that their `NavRequestEffect` calls for `LibraryDestination.OpenChapter` and `HistoryDestination.OpenChapter` (dropped until now), `TabsScaffold` passes `actions::openChapter` to both, and `ShellRequestPerformer` maps `ShellDestination.OpenChapter` (the Continue Reading button and the `boundless://continue` link) to `navigator.open(ReaderDest(...))` instead of dropping it, its test case changing from 'leaves the stack as it was' to 'pushes the reader on top of whatever is there'. Search `OpenChapter` under `library/`, `history/` and `navigation/` in `androidApp/src/main` and `androidApp/src/test`, change that one mapping wherever it is, change every test case that expects the drop to expect the reader (the performer's is the known one), and list each file in the report. `ReaderRoute` acquires a `ReaderLoaders` lease with `remember` (it closes the lease in a `DisposableEffect` when the route leaves, which releases the memory half of the reader's cache, and `CoilPageWarmer` reaches the same loader through the holder, design 6.3) and provides its loader as `LocalReaderImageLoader`, obtains `ReaderViewModel` through Koin with `parametersOf(chapter)`, collects state with lifecycle, sends `ScreenStarted` on `ON_RESUME` and `ScreenStopped` on `ON_PAUSE` (a `LifecycleResumeEffect`; not STARTED and STOPPED, which a settings screen or another reader pushed over this entry leaves as they were, so the reading clock would keep running and the position would not be flushed), performs `NavRequest`s (`Close` pops, `OpenComments` and `OpenSeries` through the shell, `OpenSeries` popping the reader and showing the series page unless it is already the entry below, `ReadingSettings` pushes the settings route), shows messages with `MessageHost`, and composes `ReaderScreen`: the body switch (state screens, `ComicReaderBody`, `NovelReaderBody`, each given `state.chrome.visible` as `chromeVisible`), `ReaderChrome`, `ReaderSheetHost`, the novel task's `ShareCardEditor` for `ReaderSheet.ShareCard` (the sheet host draws nothing for it), `ReaderWindowEffect` over `WindowPlan.of(state, device)`, the back handler (closes a sheet first, then the reader). `ReaderKeys` maps Compose hardware key events, volume keys included, to `KeyPress` (the volume keys are consumed only while the setting is on). Add 'Reading' to the Settings (More) screen as a row that opens `ReadingSettingsDest(Comics)`. Process death: `ReaderRoute` keeps the chapter on screen in the entry's `SavedStateHandle` under `chapterId` whenever `state.chapter.id` differs from the route's, and makes the holder from that id when it is there, so a process death after stepping returns to the chapter reached and not the first one opened (the position comes from the history either way). `AndroidManifest.xml`, owned by `android-shell` and edited here after it merged: add `keyboard|navigation` to the activity's `configChanges`, so attaching a Bluetooth keyboard or a D-pad does not recreate the activity and drop the strip position, and declare `androidx.core.content.FileProvider` with the authority `${applicationId}.reader.share`, `exported=false` and `grantUriPermissions=true`, whose path file `res/xml/reader_share_paths.xml` holds `<cache-path name="reader_share" path="reader_share/"/>`, for the novel share card. Bind the Android seams in `BoundlessApplication` by listing `readerPreferencesModule`, `readerDataModule`, `readerFeatureModule` and `androidReaderModule` after the library modules.

Tests: `ShellRequestPerformer` pushes the reader for `OpenChapter` over a pushed screen and over the tabs; the saved chapter id wins over the route's on restore; the route's lease is closed when the route leaves, and while it is open `CoilPageWarmer` sees the route's loader; `ScreenStarted` goes out on resume and `ScreenStopped` on pause, so a screen pushed over the reader stops the clock; a guard test that reads the manifest for `keyboard|navigation` and the provider authority and the path file for `reader_share`; route argument round trip, the destination to navigation request mapping, key mapping for every key and the volume rule, the back handler order, and a Koin check that `ReaderViewModel` resolves in the app graph if the app has a graph test (add the reader modules to it). Leave a device check list in the report: opening from each entry, rotation, immersive mode, process death with the reader open.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles, its unit tests pass, both gates are clean, and the report lists what a device must still check.

**`android-reader-benchmarks`**

- Kind: android-ui. Modules: `:benchmark`
- Depends on: `android-reader-wiring`

Add the native benchmark entries of section 15 in the existing Macrobenchmark module, in new files so the shell's `Journeys.kt`, `Tags.kt` and `JourneyArguments.kt` stay untouched.

The fixture. The reader numbers must not depend on a remote source, so the module brings its own, generated and local. `FixtureServer.kt` starts a loopback HTTP server in the instrumentation process (a `ServerSocket` on 127.0.0.1, a free port) that serves a repository manifest, one source (`benchmark/src/main/assets/fixture/fixture-source.js`, a short extension whose manifest declares the host 127.0.0.1 so the engine's host policy and the image resolver allow it) and the pages. `FixtureData.kt` generates everything from a fixed seed: a comic 'Fixture Comic' with three chapters of 200 pages, drawn once per run with `Bitmap` and `Canvas` (the page number large in the middle, so a screenshot shows which page) and compressed to JPEG, where page index modulo 40 equal to 19 is a 900 by 16000 strip page, index modulo 33 equal to 7 a 2400 by 1200 wide spread and every other page 900 by 1300; and a novel 'Fixture Novel' with two chapters, the first of 200,000 characters of generated paragraphs from a fixed word list (about 700 paragraphs). Nothing here is shipped: the test APK declares the `INTERNET` permission in `benchmark/src/main/AndroidManifest.xml`, and the app side is the `benchmark` and `nonMinifiedRelease` build types only, never release: the overlay `androidApp/src/benchmark/AndroidManifest.xml` gains `android:networkSecurityConfig` pointing at `androidApp/src/benchmark/res/xml/benchmark_network_security_config.xml`, which permits cleartext to 127.0.0.1 and to nothing else. The journeys add `http://127.0.0.1:<port>/repo` as the repository and install 'Fixture' with a `JourneyArguments(repoUrl, SourceChoice.Named("Fixture"))` built by the new code, so no existing file changes. A run that passes another `repoUrl` uses that source and the report says that the 900 by 16000 page and the 200,000 character chapter are then not guaranteed.

The entries. `ReaderJourneys.kt` has `openFixtureComic` (series page, first `chapter_row_` node, wait for the reader's first page tag), `openFixtureNovel`, `resumeNovelAt(0.7)` (open the novel's first chapter, scrub to 70 percent, wait five seconds for the progress write, close the reader), `scrollStrip` (fling down a number of screens), `jumpToEnd`; `ReaderTags.kt` holds the string contract with the reader's tags (the names live in `reader/common/ReaderTags.kt` of the app, owned by `android-reader-foundation`, which also pins them with `ReaderTagsTest`; copy the benchmark ones and a rename changes both). `ReaderOpenBenchmark` measures `TraceSectionMetric("screen.reader.load")` (`TraceNames.SCREEN_READER`) and frames, cold and on a cached chapter. That span ends at the first decoded page picture (`PageDecoded`), not when the body is published, so decode and layout are inside the number: under 1.5 s cold and under 800 ms on a cached chapter. `ReaderNovelOpenBenchmark` is the novel entry: with the history at 70 percent of the 200,000 character chapter (`resumeNovelAt`), it opens the chapter in Paged mode cold and measures `TraceSectionMetric("screen.reader.load")`, which for a novel ends at the first `NovelViewport` once the pagination has reached the place, `TraceSectionMetric("reader.novel.paginate")` (the platform's measuring pass, one pass from the first paragraph, so a deep resume costs most of it) and `FrameTimingMetric`: the load under 1.5 s and the pagination span under 1.2 s on the reference phone, with no frame over the deadline of the display's refresh rate while it runs, because it is off the main thread; the first device run commits the baseline (design 15.1). `ReaderScrollBenchmark` measures `FrameTimingMetric` over a 200 page strip and asserts the 99th percentile of `frameDurationCpuMs` is at most 1000 divided by the display's refresh rate in milliseconds (16.7 at 60 Hz, 8.3 at 120 Hz, never a flat 16.7); `ReaderMemoryBenchmark` has two entries: reading a 200 page chapter to the end and back with the reader open (at most the byte budget of `ReaderBudgets.imageCache` plus 40 MB over the level at open), and then closing the reader and measuring again (back within 50 MB of the level before it opened, ADR 0008, because the reader's memory cache is released when the last `ReaderLoaders` lease closes); `ReaderPowerBenchmark` runs five minutes of auto scroll with `PowerMetric` on a device that supports it (the test skips, with a message, on one that does not). Write how to run them and how to read the results into `docs/performance/reader-android.md` with the budgets of ADR 0016 and ADR 0017 and what each number measures (its relation to ADR 0008). The task cannot run a device: it compiles the module (`:benchmark:compileBenchmarkKotlin` or the module's compile task named in `docs/performance/benchmarks.md`) and lists in the report what the orchestrator must run on a device, among them one run of the fixture server against the installed `benchmark` build, since the loopback address and the engine's host policy are only proven there.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (17.3), one acquire: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :benchmark:compileBenchmarkKotlin :androidApp:assembleBenchmark. The stability and lazy item gates do not apply to the benchmark module.
Done when the module compiles for the benchmark build type and the report lists the device runs the orchestrator must make.

**`apple-reader-bridge`**

- Kind: build-infra. Modules: `:shared`
- Depends on: `apple-library-background`
- Ports: `lib/services/reader/reader_status_service.dart`, `lib/services/reader/preload_gate.dart`, `lib/services/performance/device_profile.dart`, `lib/widgets/reader/chapter_pull_hint.dart`, `lib/services/page_rendering/gpu_texture_limit.dart`
- Dart tests ported: `test/services/reader/reader_status_service_test.dart`, `test/screens/reader/reader_wakelock_owners_test.dart`, `test/widgets/reader/chapter_pull_hint_test.dart`

First Apple reader task; every other Apple reader task builds on it. In `shared/build.gradle.kts` add `export(projects.feature.reader)` and `api(projects.feature.reader)` (so Swift sees `ReaderUiState`, `ReaderEvent` and the settings types) and `implementation(projects.data.reader)`. In `BoundlessApple.appleModules` list `readerPreferencesModule`, `readerDataModule`, `readerFeatureModule` and `readerBridgeModule` after the library modules. `Screens.reader(chapter: ChapterRef)` returns the `ScreenHolder<ReaderUiState, ReaderEvent>` (`parametersOf(chapter)`), `Screens.readingSettings(kind, surface)` the settings holder, the surface being a `ReadingSettingsSurface` (`Page`, or `QuickSheet(series)` for the sheet of a reader). Swift cannot implement a Kotlin interface with suspend functions or a `Flow`, so `ReaderBridge.kt` is the callback form, like `ImageRequestBridge`: `ReaderPlatformBridge` (`Services.readerPlatform()`) holds a `PageWarmDelegate` the Swift side sets once (`warm(url, sourceId, headers, scrambled, targetWidthPx, done)`; it is the process wide `SwiftPageWarmer` below, which finds the open reader's stack itself on every call, so two readers never share a delegate that belongs to one), adapts it to the suspend `PageWarmer` with cancellation, takes pushes of the network class (`setNetwork(wifi, cellular, constrained)`) into a `StateFlow` behind `NetworkClassSource`, and takes a `DeviceSnapshot` (tier, large window, rotation lock ignored, max texture side, selects with a pointer: true on the Mac, `supportsVolumeKeys`: false on every Apple device, because iOS has no public way to capture the volume keys and an `AVAudioSession` output volume observer would leave the system volume and its HUD changing and fire nothing at the ends of the range) behind `ReaderDevice`. `readerBridgeModule` binds the three seams to the bridge. Swift in `Features/Reader/Platform`, split by what each file may import, because `BoundlessMac` is a native macOS target (not Catalyst) that compiles all of `Shared/Sources` and has no UIKit (design section 6.2): a file that imports UIKit is wrapped whole in `#if canImport(UIKit)`, a file that imports AppKit in `#if os(macOS)`, and a file with neither compiles on both targets. The files that compile on both hold the logic: `ReaderPipelineStack` (the reader's own `ImagePipeline`, made from an `ImagePipelineConfiguration` with `memoryCostLimit` and a count limit from `ReaderBudgets.imageCache`, a `urlCacheDiskCapacity` of `READING_CACHE_DEFAULT_BYTES` and a `reader_pages` directory; dropping it frees its decoded pictures; the shared pipeline of ADR 0011 has a 128 MB decoded cap and a 256 MB `URLCache`, which would bound the reader below its budget and could not hold a long chapter), `ReaderPipelines` (the process scoped holder, made once by `ReaderPlatformInstaller.installOnce` and put in the environment as `\.readerPipelines`: `acquire(window:sharper:)` returns a `ReaderPipelineLease` whose `stack` the comic body and the Pages grid read as `\.readerPipeline`; the first lease makes the stack with the budget of its window, a lease from a second window (an iPad) shares it so memory stays at one budget, the last `release()` drops the stack and with it the decoded pictures, a lease released twice releases once; `current` is the stack of the readers that are open, or nil), `SwiftPageWarmer` (the one `PageWarmDelegate`, process wide: on every call it reads `ReaderPipelines.current` and fetches the page into that stack's disk cache with no decode, so reaching the page later is a disk hit; with no reader open it answers done without work and never makes a pipeline of its own; a scrambled reference is skipped, `PageWindow.canWarm`, because its path writes nothing to the disk cache), `PathNetworkMonitor` (`NWPathMonitor`), `AppleReaderDevice` (physical memory, Low Power Mode, idiom, Mac), `ChapterPullHint` (the SwiftUI pill of the pull hint, drawn by the comic and the novel bodies from a `ChapterPullState`), the protocols `ReaderBatterySource` and `ReaderWindowControlling` (`apply(plan:)` over the shared Kotlin `WindowPlan`, which already decides the bars, the cutout, keep awake and the orientation), the pure battery rounding, and `ReaderPlatformInstaller.installOnce(battery:window:)`, which takes the two so the wiring task gives it the UIKit pair on iOS and `apple-reader-mac` gives the Mac pair. The UIKit files, each wrapped in `#if canImport(UIKit)`: `UIKitReaderBattery` (`UIDevice` level in steps of 5, charging, the rounding mark when the level is a multiple of 5) and `UIKitWindowController` (idle timer with owner tokens, status bar and home indicator visibility, orientation request through `UIWindowScene.requestGeometryUpdate`, ignored on iPad). The Mac equivalents (IOKit battery, window, keep awake) are `apple-reader-mac`'s. Strings: `Features/Reader/Platform/ReaderPlatform.xcstrings`, read with `table: "ReaderPlatform"` (design 17.5).

Tests: Kotlin `ReaderBridgeTest` (forwarding, failure to `Outcome.Failure`, cancellation, network push, snapshot, with `supportsVolumeKeys` false) and `ReaderScreensTest` (both holders resolve in the Apple graph); Swift tests (iOS bundle) for the path to class mapping, the tier decision, the battery rounding, the hint text and its arrow, the numbers of the pipeline configuration, the lease protocol of `ReaderPipelines` (the first acquire makes a stack, a second shares it, the last release drops it and a weak reference to it goes nil, a lease released twice releases once, `current` follows) and `SwiftPageWarmer` against a fake pipeline (it warms on `current`, does nothing and makes nothing with none open, skips a scrambled reference); the window plan is the Kotlin `WindowPlanTest`. The Mac build of build line 3 is the check that no UIKit file escaped its guard.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (17.3), three separate acquires: (1) the native step, cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :shared:macosArm64Test; (2) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (3) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when all of that is green, `Screens.reader` and `Screens.readingSettings` open from the Apple graph, and the report lists what a simulator must still check.

**`apple-reader-comic`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `reader-comic-input`, `reader-comic-flow`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/long_strip_offsets.dart`, `lib/services/page_rendering/border_crop_scanner.dart`, `lib/services/page_rendering/page_color_filter.dart`, `lib/services/page_rendering/webtoon_detector.dart`, `lib/screens/reader/page_flash_layer.dart`, `lib/screens/reader/reader_zoom_buttons.dart`, `lib/services/page_rendering/page_background_sampler.dart`, `lib/services/page_rendering/tiled_image_decoder.dart`
- Dart tests ported: `test/screens/reader/installed_source_reader_auto_crop_test.dart`, `test/screens/reader/long_strip_seam_test.dart`, `test/screens/reader/installed_source_reader_pages_test.dart`, `test/screens/reader/installed_source_reader_paged_test.dart`, `test/services/page_rendering/border_crop_scanner_test.dart`, `test/screens/reader/reader_zoom_buttons_test.dart`, `test/screens/reader/comic_page_rendering_test.dart`, `test/services/page_rendering/page_background_sampler_test.dart`

Build the comic body for iPhone and iPad per ADR 0016 and section 6: `ComicReaderView(book:settings:command:autoScroll:chromeVisible:send:)`, a `UIViewControllerRepresentable` over `ComicReaderViewController`. File layout, because the Mac target compiles `Shared/Sources` without UIKit (design section 6.2): a file that imports UIKit is wrapped whole in `#if canImport(UIKit)`, a file that imports AppKit in `#if os(macOS)`, and a file with neither compiles on both targets: `Comic/Core/**` has no UIKit and holds what the Mac renderer of `apple-reader-mac` reuses (the decode and tile plans, zoom clamps, filter matrices, the command mapping, the coalescing rule, the lazily decoded `TiledImageSource`, page state, and the SwiftUI overlay of the zoom buttons and the pull hint), and `Comic/UIKit/**` wraps every file whole in `#if canImport(UIKit)`. Long strip: `UICollectionView` with a custom layout whose page heights come from the shared `StripGeometry` (one call per change of aspects), prefetching, a `ZoomContainerView` with an affine transform and pan recogniser (pinch to 4x with the 0.8x floor, double tap 2.5x with the animation speed setting, pan handoff to scroll, scroll by `dy / scale`), side padding and the tablet column, divider and end blocks (End of chapter, Next card or End of series, pull hint), Infinite Scroll section appends, scroll restore from the `ReaderLanding`. Paged: horizontal or vertical paging collection view, right to left by layout direction, a `UIScrollView` per cell for zoom, spreads and wide page rules, scale types via `PagedFit`; page curl and the spine overlay are later slices behind the same cell contract. Decoding through the stack of the screen's lease, `\.readerPipeline` of `apple-reader-bridge` (an `ImagePipeline` of its own with `DecodeTarget`: ImageIO downsampling at the shown pixel size, never enlarged, `NSCache` cost in bytes and its count limit from `ReaderBudgets.imageCache`, dropped when the last lease is released), scrambled references through its descramble path, a `TiledPageView` over a lazily decoded `CGImage` and `CATiledLayer` for pages the shared `PageDecoding.plan` marks `Tiles` (the tile source is the encoded file of the page's disk cache entry; a scrambled page has none, because its path writes nothing to the disk cache (ADR 0016), so its source is the descrambled bytes held in memory (`CGImageSourceCreateWithData`), counted in the page budget and dropped with the page, and coming back to it fetches and descrambles it again), states placeholder, progress ring, error with Retry. Image processing: crop scan and background sample from a small raster to `PixelGrid`, filters as `CIColorMatrix` and `CIColorControls` from `PageColorFilter`, dimmer and flash overlays, aspects reported with `PageDecoded`. Events out: `ComicViewport` as geometry (cell and cell count, or extent and offset, and `lastPageDecoded`; never a share of the chapter, the holder derives it) from a `CADisplayLink` or the scroll callback, at most once per frame and whenever `ViewportReport.comicDue` says so (a change of the offset alone waits for the 50 ms interval and a report with `settled = true` goes out when the scroll comes to rest, so a fling at 120 Hz does not cross into the holder every frame and the last offset is never dropped), which includes the first report of every chapter once its layout has settled and one after each layout pass that changes the extent, so a chapter that fits the viewport still reports (extent 0) and a one page chapter or a short strip, which never scrolls, is heard from twice: when it lays out and when its last page decodes; `PageDecoded`, `Tap`, `PagedOverscroll`, `PullReleased`, `TouchingPages`. Short content: the strip's collection view and the paged one set `alwaysBounceVertical` (and `alwaysBounceHorizontal` for a horizontal pager) whenever `ChapterNavigationSettings.overscrollsShortContent(strip)` says so (Pull, Auto Advance and Infinite Scroll, a strip in every mode), so a one page chapter can still be pulled. `TurnPage(auto = true)` is dropped, and acknowledged, while the page is zoomed in or touched. A landing with a `page` shows that page (the cell of a paged layout, the top of the page in a strip), one with a `fraction` scrolls the strip to it. Commands in as in the Android task. Zoom buttons and the pull hint are a SwiftUI overlay of `ComicReaderView`, not the chrome's: the zoom buttons (`settings.zoomButtons`, paged comics) are glass discs that stay opaque, dimmed at the zoom limits, with only their icons at half opacity while `chromeVisible` is false, calling the same zoom step as the `ZoomStep` command and reading the zoom this renderer holds; the pull hint is the `ChapterPullHint` pill of the bridge driven by the shared `PullToChange`, with the haptic tick when `PullToChange.ticks(...)` says so, and only `PullReleased` is sent when the finger lifts. An iPad with a pointer or a trackpad: the wheel scrolls, a pinch zooms, and a secondary click (`UIContextMenuInteraction`) sends `Tap(secondary: true)`. The Mac has its own renderer (`apple-reader-mac`). Strings: `Features/Reader/Comic/ReaderComic.xcstrings`, read with `table: "ReaderComic"` (design 17.5). Hosted tests drive the view controller with an in-memory loader: the report on a first layout and on a page decoding with nothing scrolling, the bounce flags for short content, layout offsets against `StripGeometry` vectors, zoom transform clamps, paged cell index for left to right and right to left, command handling and acknowledgement, the decode plan choice, filter matrices, coalescing and the report throttle against a fake clock.

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`apple-reader-chrome`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `reader-session`
- Ports: `lib/screens/reader/reader_v4_chrome.dart`, `lib/screens/reader/reader_chrome_bar.dart`, `lib/screens/reader/reader_nav_capsule.dart`, `lib/screens/reader/reader_progress_scrubber.dart`, `lib/screens/reader/reader_info_bar.dart`, `lib/screens/reader/reader_status_footer.dart`, `lib/screens/reader/reader_floating_buttons.dart`, `lib/widgets/reader/reader_chapter_loading.dart`, `lib/widgets/reader/locked_chapter_countdown.dart`
- Dart tests ported: `test/screens/reader/reader_v4_dock_width_test.dart`, `test/screens/reader/reader_progress_scrubber_test.dart`, `test/screens/reader/reader_info_bar_test.dart`, `test/screens/reader/reader_info_bar_battery_test.dart`, `test/screens/reader/reader_status_footer_test.dart`, `test/screens/reader/reader_floating_buttons_test.dart`

Build the SwiftUI chrome of section 5.2: `ReaderChromeView(state:send:)` and `ReaderStateView(state:send:)`. Real Liquid Glass (`GlassSurface` and `GlassGroup` of the design system), never a blur or a tint: the 46 pt round close button and the action capsule (for comics `CycleReadingMode` and `ToggleReadingDirection` for horizontal paged layouts; for novels the two font size buttons `StepFontSize`, the Scroll or Paged toggle `ToggleNovelLayout`, `ToggleReadingDirection` while paged, Find, Bookmark and the marks sheet; quick settings and comments for both), the incognito banner, the dock card (radius 30, at most 640 pt on iPad and Mac) with title and uppercase subtitle that open the chapter sheet (the start label of a paged comic with more than one page sends `OpenJumpToPage`), the play/pause disc, previous, labels, scrubber with ticks up to 80 pages and the drag bubble (a paged chapter of one page draws a full track while its progress stays 0), next, mirrored for right to left; the right edge rail; the info bar and the novel status footer while the chrome is hidden; floating buttons (glass discs that stay opaque: while the chrome is hidden only their icons and labels dim to half opacity); the toast host (the symbol of `ReaderToast.icon` as an SF Symbol; the zoom buttons and the pull hint are the comic body's); state screens (opening, failed, blocked, source unavailable, chapter missing with an Open Series button that sends `OpenSeries`, loading, locked countdown, empty with "This chapter has no pages." for a comic and "This chapter has no text." for a novel). Strings: `Features/Reader/Chrome/ReaderChrome.xcstrings`, read with `table: "ReaderChrome"` (design 17.5). Glass is never under an opacity modifier or a fade: the controls appear by `if visible` and a slide, only their content fades (design decisions, ADR 0009). VoiceOver: the scrubber is an adjustable element with the page value; every control labelled; Reduce Motion removes the slide. Mac: the toolbar-free top controls, hover to reveal. Accessibility identifiers on every control. The tone follows the page luminance for a novel and is always the dark tone for a comic, as in the Flutter reader. Everything here is SwiftUI and compiles on the iPhone, the iPad and the Mac; the few iOS only calls (`presentationDetents`, the status bar) sit in `#if os(iOS)`, and the Mac reveals the controls with `onContinuousHover` on the top and bottom edge bands (`HoverEdge`). Pure helpers in their own files for the tests: scrubber value mapping, tick layout, dock width, label formatting over `ReaderLabels`, tone decision.

Tests: those helpers, the identifiers, and view-model-free snapshots of the state to view mapping (for each `ReaderPhase` and `ReaderBody`).

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`apple-reader-settings`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `reader-settings-vm`
- Ports: `lib/screens/settings/library/reading_settings_screen.dart`, `lib/screens/settings/library/reading_settings_comic_part.dart`, `lib/screens/settings/library/reading_settings_novel_part.dart`, `lib/widgets/settings/reading_setting_rows.dart`, `lib/widgets/settings/reader_color_filter_controls.dart`, `lib/widgets/settings/novel_reset_dialog.dart`, `lib/screens/settings/library/tap_grid_editor_screen.dart`
- Dart tests ported: `test/screens/settings/reading_settings_general_test.dart`, `test/screens/settings/reading_settings_rotation_test.dart`, `test/widgets/settings/reader_color_filter_controls_test.dart`, `test/widgets/settings/reader_quick_comic_controls_test.dart`

Build `ReadingSettingsView(kind:)` (a holder made with `ReadingSettingsSurface.Page`) and the reusable `SettingsSectionList(state:send:)` the quick sheet also uses (section 5.6; `state.surface` tells them apart). SwiftUI only, so it compiles for the iPhone, the iPad and the Mac. Four row views draw every `SettingRow` (toggle, slider with value, picker as menu or inline, button with confirmation for destructive ones). Text comes from `String(localized:)` keys `reader.settings.<id>` and `reader.settings.<id>.summary` (a toggle with a `hintId` uses `reader.settings.hint.<hintId>` in place of it: the Incognito Mode row has `reader.settings.incognito.summary` and, while the source forces it, `reader.settings.hint.incognito_always_summary`), options `reader.settings.<id>.<option>`, a section's heading `reader.settings.section.<id>`, all in `Features/Reader/Settings/ReaderSettings.xcstrings` read with `table: "ReaderSettings"` (design 17.5); a test walks every id of the holder's state for both kinds, for the page and for the quick sheet (whose first two sections are Rotation and Privacy), and fails on a missing key. Editors: the custom tap grid (3 by 3, tap and long tap pickers, use preset, Clear All with `ClearTapGrid` and Reset to Defaults, which asks first and sends `ResetTapGrid`), the floating button picker (four at most), colour filter controls, the dimmer, the title filter count with Clear All Title Filters, Reset Novel Reader Settings with its dialog; a Comics and Novels segmented switch. iPad and Mac use a form in a readable width. Identifiers and labels on every control.

Tests: the key coverage walk, option label mapping, grid cell mapping, slider formatting and snapping.

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`apple-reader-sheets`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `apple-reader-settings`, `reader-sheets-vm`, `reader-novel-vm`, `reader-novel-marks`
- Ports: `lib/widgets/sheets/reader_chapter_sheet.dart`, `lib/widgets/sheets/reader_pages_grid.dart`, `lib/widgets/settings/reader_quick_settings_sheet.dart`, `lib/widgets/settings/reader_quick_comic_part.dart`, `lib/widgets/settings/reader_quick_novel_part.dart`, `lib/widgets/sheets/novel_marks_sheet.dart`, `lib/screens/reader/prose_find_bar.dart`
- Dart tests ported: `test/widgets/sheets/reader_chapter_sheet_test.dart`, `test/widgets/sheets/reader_chapter_sheet_pages_test.dart`, `test/widgets/sheets/reader_pages_grid_test.dart`, `test/widgets/sheets/reader_sheets_tablet_test.dart`, `test/widgets/settings/reader_quick_settings_sheet_test.dart`, `test/widgets/novel_marks_sheet_test.dart`, `test/screens/reader/prose_find_bar_test.dart`

Build `ReaderSheetsModifier(state:send:)` (section 5.5): the sheet named by `ReaderUiState.sheet` with detents on iPhone (medium and large, `presentationDetents` inside `#if os(iOS)` because the Mac target compiles this folder too), a popover or sidebar sheet on iPad and Mac, `CloseSheet` on dismiss and `HoldChrome` while open. Chapter sheet: search, Hide Read (`SheetHideRead`, the same switch as the series page's chapter list), order, rows, scroll to the current row, context menu with Mark Read Up To Here, the toolbar actions Jump to Latest Chapter (`OpenChapterOf(latestChapterId)`) and Mark Read Up To Here for the chapter on screen (confirmed by an alert first, "Mark chapters read?"), and the Pages tab (`SheetTab`): a stepper with the previous and next listed chapter (`SheetStepPages`, "3 of 40", disabled at the ends), a lazy thumbnail grid decoded at thumbnail size through the reader's pipeline from the environment (`\.readerPipeline`; keyed by page, the open page marked, tile width and ratio from `ChapterSheetState.thumbSize` and `thumbAspect`), the Size and Shape options as segmented pickers (`SheetThumbSize`, `SheetThumbAspect`), and the states of `ChapterPagesState`: a progress view, "This chapter is text" with "Open it to read", "This chapter has no pages", "Locked, unlocks in ...", and "Could not load the pages" with Retry (`SheetRetryPages`); picking a page sends `OpenChapterOf(chapterId, page)`. The trailing download slot of a row is a later seam (deviation 27). Quick settings over `SettingsSectionList` from `apple-reader-settings`, its holder made with `ReadingSettingsSurface.QuickSheet(series)`, with the title scoped rows, Rotation and Privacy (the Incognito Mode switch) as the first sections from the holder, and the 'All reading settings' button shown when `state.surface` is the sheet. Jump to page (`ReaderSheet.JumpToPage`, sending `JumpToPage(page)`), page actions (Reload Chapter, Jump to Page, Share Page shown disabled), the selection offer for `ReaderSheet.SelectionOffer` (an alert "Highlight and Add Notes" with Turn On sending `AcceptSelectionOffer` and Not Now sending `DeclineSelectionOffer`), the novel Find bar and the Marks sheet over `ReaderSheet.Marks(marks, chapters)`: tabs All, Highlights, Notes and Bookmarks, a By Chapter or Newest First switch and a search over the text, the note and the chapter name, the rows from `MarksArrangement.arrange` with a chapter header from `startsGroup` in By Chapter and the chapter label in the row in Newest First, "Chapter unavailable" and no jump for a mark whose chapter `MarksArrangement.chapterLabel` does not know, edit (a note editor with the 5000 character limit; on a bookmark it names it), delete (asking "Delete Note" first when `deleteNeedsConfirm`), tap to jump (`JumpToMark`) and Share as Card on the rows `canShareCard` allows (`ShareAsCard(markId)`). The Share as Card editor is the novel task's `ShareCardEditor`, shown by the wiring task, so the sheets modifier draws nothing for `ReaderSheet.ShareCard`. Lists keyed by stable ids. Strings: `Features/Reader/Sheets/ReaderSheets.xcstrings`, read with `table: "ReaderSheets"` (design 17.5). Pure helpers in their own files for the tests: row formatting, thumbnail sizing and tile columns, page clamp, find count text, the pages stepper label.

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`apple-reader-novel`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `reader-novel-vm`, `reader-novel-marks`
- Ports: `lib/screens/reader/installed_source_prose_reader_screen.dart`, `lib/screens/reader/prose_pagination.dart`, `lib/screens/reader/prose_slice_view.dart`, `lib/screens/reader/prose_decorations.dart`, `lib/screens/reader/prose_selection_actions.dart`, `lib/screens/reader/prose_mark_editor.dart`, `lib/screens/reader/prose_indent.dart`, `lib/widgets/novel_excerpt_card.dart`, `lib/widgets/sheets/novel_excerpt_sheet.dart`
- Dart tests ported: `test/screens/reader/prose_pagination_test.dart`, `test/screens/reader/prose_layout_test.dart`, `test/screens/reader/prose_layout_screen_test.dart`, `test/screens/reader/installed_source_prose_reader_paged_test.dart`, `test/screens/reader/prose_spine_test.dart`, `test/screens/reader/prose_selection_actions_test.dart`, `test/widgets/novel_excerpt_card_test.dart`

Build the novel body for iPhone and iPad, `NovelReaderView(text:settings:command:chromeVisible:send:)`, per ADR 0017 and section 11. File layout, because the Mac target compiles `Shared/Sources` without UIKit (design section 6.2): a file that imports UIKit is wrapped whole in `#if canImport(UIKit)`, a file that imports AppKit in `#if os(macOS)`, and a file with neither compiles on both targets: `Novel/Core/**` has no UIKit and holds what the Mac renderer of `apple-reader-mac` reuses (font registration, the font table with its weight variation, the slice and decoration to attribute run mapping that a platform file turns into `UIFont` or `NSFont` attributes, the share card layout, command handling), and `Novel/UIKit/**` wraps every file whole in `#if canImport(UIKit)`. `TextKitMeasurer` implements the shared `ParagraphMeasurer` through `NSTextLayoutManager` line fragments (line spacing, `fontSize * sizeScale`, justification, per paragraph and width cache). Pagination off the main thread with `ProsePagination.paginate` inside a `reader.novel.paginate` signpost (`TraceNames.READER_PAGINATE`, through the app's tracer), in one pass from the first paragraph because a page break depends on the page before it, cancelled by a newer request. A page deep in the chapter appears when the pass reaches it: a first open shows the loading state until then and a reflow keeps the old page on screen until the new pagination is ready for it, then re-lands at the anchor after any layout change. Scroll mode lays out the paragraphs near the viewport only. Paged: a `UIPageViewController` is not used; a paging collection view with a `UITextView` (TextKit 2) per page holding the slices' text, set up by the same function that builds the measurer's layout (the same width, font, size scale, spacing and justification, so it breaks lines where the paginator measured), clip windows from the slice bleed only widening its visible bounds, selectable exactly when `NovelSelection.selectable` says so, right to left, optional spread with spine and page edges, curl later. Scroll mode: a collection view of paragraph cells. Selection: an edit menu with Highlight, Note, Copy, Share Card (one paragraph, sent as `Selection`), present only while `NovelSelection.selectable` says the text is selectable (Show Actions On Long Tap on, or a pointer device); with it off the long press is reported as `Tap(longTap = true)`. Decorations from `ProseDecorations.runs` as attributes. Fonts: fourteen faces, the system face with its Dynamic Type base and thirteen bundled families (the Flutter app's own files from `assets/fonts/novel` of a local checkout copied to `Novel/Fonts` with their thirteen licence texts from `assets/fonts/novel/licenses`, registered on first use with `CTFontManagerRegisterFontsForURLs`; licences listed in the report). Lexend and Libre Baskerville are variable fonts: the font descriptor carries a CoreText variation for the weight axis at 400, as the Flutter app pins `FontVariation.weight(400)`, so they do not render at the heaviest instance. Text backgrounds and the auto dark page. Share as Card: `ShareCardEditor(request:settings:saveCard:onClose:)` in `Novel/Core` (SwiftUI, so the Mac compiles it too) is the editor sheet of the Flutter `NovelExcerptSheet`, shown by the wiring task for `ReaderSheet.ShareCard`: a live preview of the card at `ExcerptCard.WIDTH` (360 pt), the templates Plain, Margin and Folio (`ExcerptTemplate`), a horizontal list of the fourteen fonts, the page colours (`TextBackground`), a "Name on the card" field of at most `ExcerptCard.NAME_MAX` characters whose blank value prints `ExcerptCard.readerName`, and Share through the system share sheet, plus Save when `saveCard` is not nil (a `(Data) -> Void` closure that only the Mac passes, because its share menu cannot keep a file; the writer of the PNG is `apple-reader-mac`'s); the template, font, page and name start from the reader's own font and page and are not kept. The card is a SwiftUI view drawn from the cleaned quote (`ExcerptCard.quote`, sized by `ExcerptCard.quoteSize`), the title and the chapter label and rendered with `ImageRenderer` at `ExcerptCard.SHARE_SCALE` times its size. The edit menu's Share Card sends `ShareAsCard()`. E-ink flash. Events out: `NovelViewport` (with the extent and scroll offset in scroll mode) at most once per frame and whenever `ViewportReport.novelDue` says so (a change of the scroll offset alone waits for the 50 ms interval and a report with `settled = true` goes out when the scroll comes to rest), including the first report once layout has settled and after a layout pass that changes the extent, so text that fits one screen or one page still reports, `Tap`, `Selection`. The scroll collection view and the pager set `alwaysBounceVertical` and `alwaysBounceHorizontal` when `ChapterNavigationSettings.overscrollsShortContent(false)` says so (Pull, Auto Advance and Infinite Scroll), so a one page chapter can still be pulled. Commands in as in the Android task. Strings: `Features/Reader/Novel/ReaderNovel.xcstrings`, read with `table: "ReaderNovel"` (design 17.5). The pull hint is the `ChapterPullHint` pill of the bridge driven by the shared `PullToChange` (a drag past an edge in Scroll mode, a swipe past the first or last page in Paged mode), sending `PullReleased` or `PagedOverscroll`. Hosted tests: the measurer against known text widths, a page's text laid out in a view of the page width gives the line count its slices measured, pagination page counts for fixture chapters, reflow keeps the anchor and the old page stays until the new pagination is ready, the report throttle, the editor's state mapping, slice to attributed string mapping, font mapping and registration (fourteen `NovelFont` entries, thirteen files), the weight variation on the two variable faces, share card size.

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`apple-reader-mac`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `apple-reader-comic`, `apple-reader-novel`
- Ports: `lib/platform/macos/mac_reader_shortcuts.dart`, `lib/platform/macos/mac_hover_reveal.dart`, `lib/widgets/reader/reader_wheel_guard.dart`, `lib/services/reader/reader_status_service.dart`
- Dart tests ported: `test/platform/macos/mac_hover_reveal_test.dart`

Give the Mac its own readers. `BoundlessMac` is a native macOS target (not Catalyst) that compiles all of `Shared/Sources`, and UIKit does not exist there, so the iPhone and iPad renderers (inside `#if canImport(UIKit)`) are absent from it and this task supplies the AppKit ones behind the same events and commands (design section 6.2). Every file here that imports AppKit is wrapped whole in `#if os(macOS)`. The pure logic is in `Mac/Core/**`, which imports only Foundation and CoreGraphics, so the iOS test bundle compiles and tests it. The Mac has no test bundle: the AppKit views are compile checked by build line 3 and listed for the Mac device pass.

`Mac/Core` (tested): `MacKeyTable` (virtual key code and modifier flags to the shared `KeyPress`, a table of data), `WheelRules` (scroll deltas to line and page steps and to the overscroll distance a paged wheel reports as `PagedOverscroll`, with the wheel guard of `reader_wheel_guard.dart`, momentum ignored; the shared flow decides whether the wheel crosses the chapter edge, and the smooth wheel is a later slice), `MagnificationRules` (the 0.8 floor, or 1 with Disable Zoom Out, and the 4 ceiling, the 1.5 step that lands on 1 when it crosses it, smart magnify to 2.5 at a point, the Cmd plus, minus and zero results), `EdgeBands` (the hover band at each window edge for `HoverEdge`, from `mac_hover_reveal.dart`), `PowerSourceReading` (an IOPS description dictionary to level, charging and presence, rounded as the shared battery probe expects; a desktop Mac has no battery and the info bar leaves it out), `AssertionPolicy` (when to hold and release the display sleep assertion, from a `WindowPlan` and the window's visibility) and `ParagraphMap` (a text location to paragraph and offset and back, for the novel).

`Mac/Comic`: `ComicReaderMacView(book:settings:command:autoScroll:chromeVisible:send:)`, an `NSViewControllerRepresentable`. The long strip is an `NSScrollView` over an `NSCollectionView` with a custom layout whose heights are the shared `StripGeometry`; `allowsMagnification` with the limits above, trackpad pinch and smart magnify, double click zoom to 2.5 at the point with the animation speed setting. AppKit lays out only the items in the visible rect of a magnified document, so cell reuse survives zoom (verify on a device; the fallback is the zoom container of the iOS renderer). Paged mode is one zoomable page view (an `NSScrollView` with magnification, a spread later) turned by the `TurnPage` and `ShowPage` commands with a 200 ms slide (none with Reduce Motion), by a two finger horizontal swipe (scrollWheel phases, horizontal dominant) and by the arrow keys, mirrored for right to left, the neighbours decoded ahead by the shared page window. A page the shared `PageDecoding.plan` marks Tiles is drawn by a layer backed `CATiledLayer` view over the lazy `CGImage` of `Comic/Core`. Decoding goes through the reader's `ReaderPipelineStack` (ImageIO, never enlarged). Events out as on iOS: coalesced `ComicViewport` from the scroll view's bounds changes, `Tap` from a click recogniser with fractions, `Tap(secondary: true)` from the right click, `HoverEdge` from `NSTrackingArea` bands, `PagedOverscroll`, `PullReleased`, `TouchingPages` while a scroll gesture is between its began and ended phases, and `PageDecoded`. `ComicViewport` is geometry (cell and cell count, or extent and offset, and `lastPageDecoded`), sent at most once per frame and whenever `ViewportReport.comicDue` says so (a change of the offset alone waits for the 50 ms interval and a report with `settled = true` goes out when the scroll comes to rest), including the first report of every chapter once its layout has settled, so a chapter that fits the window still reports; the scroll views set `verticalScrollElasticity` (and the horizontal one for a pager) to allowed whenever `ChapterNavigationSettings.overscrollsShortContent(strip)` says so, so a one page chapter can still be pulled. `TurnPage(auto = true)` is dropped, and acknowledged, while the page is zoomed in. Strings: `Features/Reader/Mac/ReaderMac.xcstrings`, read with `table: "ReaderMac"` (design 17.5). The zoom buttons and the pull hint are the SwiftUI overlay of this view, built like the iOS one from the shared pieces.

`Mac/Novel`: `NovelReaderMacView(text:settings:command:chromeVisible:send:)` on TextKit 2 `NSTextView` (`NSTextLayoutManager`). `MacTextKitMeasurer` implements the shared `ParagraphMeasurer` with `NSFont` and line fragments, cached per paragraph and width; pagination, reflow and anchors are the shared functions. Paged mode is one selectable `NSTextView` per page in a paging container with the slice clip windows, mirrored for right to left; Scroll mode is one `NSTextView` over the whole chapter in an `NSScrollView` (TextKit 2 viewport layout keeps it light), with `ParagraphMap` giving the first visible paragraph and offset for `NovelViewport`, which follows the report rule of the comic (`ViewportReport.novelDue`, extent and scroll offset in scroll mode, a first report once layout has settled so text that fits still reports) and sets the scroll view's `verticalScrollElasticity` to allowed whenever `ChapterNavigationSettings.overscrollsShortContent(false)` says so. Selection is the native one clamped to one paragraph (`Selection`), always on because a mouse selects (`ReaderDevice.selectsWithPointer`, so `NovelSelection.selectable` is true and no long tap reaches the reader), with a context menu of Highlight, Note, Copy and Share Card (`ShareAsCard()`; the editor is the `ShareCardEditor` of `Novel/Core`, shown with a `saveCard` closure that this task supplies, an `NSSavePanel` that writes the PNG, since the Mac's share menu cannot keep a file, and Share goes through `NSSharingServicePicker`). Decorations are attributes from `ProseDecorations.runs`. Fonts are the registered bundled families of `Novel/Core` as `NSFont`, the two variable faces pinned to weight 400 by the CoreText variation.

`Mac/Window`: `MacWindowController` (a `ReaderWindowControlling`) applies the shared `WindowPlan`: `immersive` hides the menu bar and the Dock while the window is in native full screen (`presentationOptions`), the orientation is ignored, and `keepAwake` holds an `IOPMAssertionCreateWithName` display sleep assertion that is released on close and when the window leaves the screen; `MacBatteryReader` (a `ReaderBatterySource`) reads `IOPSCopyPowerSourcesInfo`. Keys arrive as `onKeyPress` in the wiring task's host; an `NSEvent` local monitor here only for a key SwiftUI does not deliver, which the report lists.

Tests (iOS bundle, `apple/Tests/ReaderMacTests`): the key table for every shared `ReaderKey` with and without Command and Shift, wheel rules, magnification rules including the step that crosses 1, edge bands, the power source parser (a battery, AC power with a full battery, no battery), the assertion policy, paragraph map round trips.

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a Mac must still check (the strip under magnification, the paged swipe, the right click, hover edges, full screen, the assertion, the novel selection menu and share card).

**`apple-reader-wiring`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: `apple-reader-bridge`, `apple-reader-comic`, `apple-reader-chrome`, `apple-reader-settings`, `apple-reader-sheets`, `apple-reader-novel`, `apple-reader-mac`, `apple-shell`, `apple-library`, `apple-history`, `apple-series-library`, `reading-history`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/installed_source_prose_reader_screen.dart`, `lib/navigation/app_router.dart`, `lib/navigation/resume_resolver.dart`, `lib/platform/macos/mac_reader_menu_registry.dart`, `lib/platform/macos/mac_reader_shortcuts.dart`, `lib/screens/settings/library/reading_settings_screen.dart`, `lib/platform/macos/mac_menu_bar.dart`
- Dart tests ported: `test/widgets/continue_reading_button_test.dart`, `test/screens/reader/installed_source_reader_ipad_test.dart`, `test/screens/reader/installed_source_prose_reader_ipad_test.dart`, `test/platform/macos/mac_reader_find_menu_test.dart`, `test/screens/reader/installed_source_reader_mac_keys_test.dart`, `test/platform/macos/mac_menu_bar_test.dart`

Make the reader reachable and complete. Add `AppRoute.reader(sourceId:mangaId:chapterId:)` and `.readingSettings(kind:)` to `Routes.swift`, their screens to `Destinations.swift`, and return the reader route from every place that maps an `OpenChapter` destination: `SeriesRoutes`, the Library and History `*Routes.swift` files and the shell's Continue Reading (`NavigationModel`); find them with a search for `OpenChapter` under `apple/Shared/Sources` and list each in the report. A mapping that sits in another file of `Features/Library`, `Features/History` or `Features/Series` is a sanctioned one line edit of this task (17.4); nothing else in those folders changes. The merged tests assert the opposite of what this task builds, so this task owns the edit of them too (17.4 item 3): search `OpenChapter` under `apple/Tests`, change each assertion that expects the drop to expect the reader route, and list each one in the report. The known ones are `SeriesActionsTests.testAnOpenChapterRequestOpensNothingYet` (`SeriesRoutes.route(for:)` is now the reader route and the tab's path holds it), `ShellRoutingTests.testOpeningAChapterIsAcknowledgedAndOpensNothing` (the message of its assertion, 'the reader slice returns a route here', is the cue) and the 'OpenChapter dropped' cases that `apple-shell` adds to `apple/Tests/ShellTests` and `apple/Tests/FoundationTests/NavigationModelTests.swift`; `testAnOpenChapterRequestIsStillAcknowledgedSoItCanNotRepeat` stays true and stays as it is, and so does every other line of those files. `ReaderScreen` creates the holder with `Screens.reader(chapter:)` through `ScreenModel`, acquires a `ReaderPipelines` lease (released when the screen goes; the stack is dropped with the last lease, and `SwiftPageWarmer` reaches the same stack through the holder, design 6.3) and puts its stack in the environment as `\.readerPipeline`, installs the platform seams once, sends `ScreenStarted` when the scene phase is active and the reader is the front screen and `ScreenStopped` when it is not (the scene leaves active, or another screen is pushed over the reader: `onDisappear` of the reader's own view, so a settings screen over it stops the clock), performs `NavRequest`s (`Close` pops, `ReadingSettings` pushes the settings route, `OpenSeries` pops the reader and shows the series page unless it is already the entry below, `OpenComments`), shows messages, and composes the body switch (state view and the renderer of the platform, `ReaderBodyView` in `Host/`: `ComicReaderView` and `NovelReaderView` under `#if canImport(UIKit)`, `ComicReaderMacView` and `NovelReaderMacView` of `apple-reader-mac` under `#if os(macOS)`), `ReaderChromeView`, `ReaderSheetsModifier` and the novel task's `ShareCardEditor` for `ReaderSheet.ShareCard` (which the sheets modifier draws nothing for; on the Mac it passes the `saveCard` closure of `apple-reader-mac`, elsewhere nil). It calls `ReaderPlatformInstaller.installOnce(battery:window:)` with the UIKit pair on iOS and the Mac pair on macOS, and applies the shared `WindowPlan` of the state through the window controller. Process death: `@SceneStorage` keyed by the route keeps the chapter on screen (`state.chapter.id`) when it differs from the route's, and the holder is made from it on restore, so a reader who stepped through five chapters returns to the fifth. The route covers the shell (tab bar and sidebar hidden, navigation bar hidden, home indicator and status bar by the Full Screen setting, idle timer by Keep Screen On, orientation by Rotation Lock except on iPad and Mac). `Host/` holds the key handling: `ReaderKeyMapping.swift` (SwiftUI `onKeyPress` to the shared `KeyPress`: arrows, space, page keys, Cmd arrows, Cmd plus and minus and zero, Home, End, Escape, Return; compiles on both targets), and `ReaderKeyCommands.swift` (`UIKeyCommand` for an iPad keyboard, wrapped in `#if canImport(UIKit)`). There is no volume key observer: the volume keys are Android only, as in the Flutter app, because iOS has no public way to capture them (an `AVAudioSession` output volume observer leaves the system volume and its HUD changing and fires nothing at the ends of the range, design 10.4), so the two rows are hidden through `supportsVolumeKeys` and Apple never sends `ReaderKey.VolumeUp` or `VolumeDown`. `ReadingSettingsRow` is the Reading entry of the More hub. `ReaderCommands` (`apple/macOS/ReaderCommands.swift`, the Mac target only) adds a Reader menu through focused scene values, attached in `BoundlessApp`, with the items of the Flutter `MacReaderMenuRegistry`: Next Page and Previous Page (`StepPage`, always forward or back whatever the key settings say), Next Chapter and Previous Chapter, Chapter List (`OpenChapterSheet`), Reader Settings (`OpenQuickSettings`), Find (`OpenFind`), Add Bookmark (`ToggleBookmark`), Marks (`OpenMarks`), Zoom In, Zoom Out and Actual Size (`Key` with Cmd plus, minus and zero), Show or Hide Controls (`ToggleChrome`) and Close (`Close`); an item is enabled only while a reader is focused and only the items its kind has (Find, Add Bookmark and Marks are the novel's). Hosted tests (iOS bundle): route round trips, every `OpenChapter` mapping, the key mapping table, the saved chapter id wins over the route's on restore, the scene phase and front screen to `ScreenStarted` and `ScreenStopped` mapping (a screen pushed over the reader stops the clock), the pipeline lease released when the screen goes and `SwiftPageWarmer` seeing the screen's stack while it is held, the menu item availability per reader kind as a pure function. The Mac has no test bundle: its menu and keys are compile checked by build line 3 and listed for the Mac device pass. Strings: `Features/Reader/Host/ReaderHost.xcstrings`, read with `table: "ReaderHost"` (design 17.5), also for `ReaderCommands`. Leave a simulator and device check list in the report.

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`apple-reader-perf`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `apple-reader-wiring`

Add the native performance entries of section 15 as XCTest `measure` tests in a new folder, so no shared test file changes. They run hosted in the signed iOS app on the simulator with an in-memory page loader and 200 generated pages of three sizes (a normal page, a 900 by 16000 strip page, a wide spread): `XCTClockMetric` and an `OSSignpostMetric` on the reader's `screen.reader.load` signpost for time to first page (the signpost ends at the first decoded page, not when the body is published, so decode and layout are inside the number: under 1.5 s cold and 800 ms on a cached chapter, with a simulator tolerance), `XCTOSSignpostMetric.scrollingAndDecelerationMetric` (hitches) for a strip scroll with the hitch time ratio at most 5 ms per second (Apple's good band, which allows a few late frames; it does not guarantee that no frame passes 8.3 ms at 120 Hz, so that deadline is read from an Instruments Animation Hitches trace on the device, which the document says how to take), `XCTMemoryMetric` after reading to the end and back with the reader open (at most the byte budget plus 40 MB over the level at open) and again after the reader is closed (within 50 MB of the level before it opened, ADR 0008: the reader's own `ImagePipeline` is dropped on close), `XCTCPUMetric` over a minute of auto scroll as the battery proxy (the document says how to take an Instruments Energy Log of a thirty minute session on a device), and a decode count assertion that the byte budget of `ReaderBudgets.imageCache` holds. The novel entry: a generated chapter of 200,000 characters (a fixed word list, about 700 paragraphs) opened Paged with the history at 70 percent, measuring `screen.reader.load` (for a novel it ends at the first `NovelViewport`, once the pagination has reached the place) and the `reader.novel.paginate` signpost with an `OSSignpostMetric`: the load under 1.5 s and the pagination under 1.2 s on the reference iPhone, and the hitch time ratio of the main thread within Apple's good band while it runs, because the pass is off the main thread; pagination is one pass from the first paragraph, so a deep resume costs most of it. Record the budgets of ADR 0016 and ADR 0017 as test constants with a tolerance for the simulator, and write how to run them on a device and read the results into `docs/performance/reader-apple.md`. The task cannot run on a device: it lists what the orchestrator must run. The Mac has no test bundle, so its numbers are taken by hand with Instruments (a strip session and a 200 page chapter on the Mac renderer, with the same budgets) and the document says how; the orchestrator runs it (design section 20).

Commands: light: xcrun swift-format over the Swift files with apple/.swift-format; cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call) if any Kotlin changed. Heavy (17.3), two separate acquires: (1) build line 3, the iOS build and the Mac build under one acquire: cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (2) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed: cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test.
Done when both builds are green, the Swift tests pass, and the report lists what a simulator or device must still check.

**`reader-integration`**

- Kind: shared. Modules: `:integration`, `:feature:reader`, `:data:reader`, `:core:model`, `:core:preferences`, `:core:database`
- Depends on: `library-integration`, `reader-source-gateway`, `reader-session`, `reader-comic-input`, `reader-comic-flow`, `reader-novel-vm`, `reader-novel-marks`, `reader-sheets-vm`, `reader-settings-vm`, `android-reader-foundation`, `android-reader-comic`, `android-reader-chrome`, `android-reader-settings`, `android-reader-sheets`, `android-reader-novel`, `android-reader-wiring`, `android-reader-benchmarks`, `apple-reader-bridge`, `apple-reader-comic`, `apple-reader-chrome`, `apple-reader-settings`, `apple-reader-sheets`, `apple-reader-novel`, `apple-reader-mac`, `apple-reader-wiring`, `apple-reader-perf`
- Ports: `lib/screens/reader/installed_source_reader_screen.dart`, `lib/screens/reader/installed_source_prose_reader_screen.dart`
- Dart tests ported: `test/screens/reader/comic_reader_history_test.dart`, `test/screens/reader/prose_reader_history_test.dart`, `test/screens/reader/prose_marks_reader_test.dart`

The last task (section 20). In `integration/.../reader` write flows over the real graph (real SQL, real QuickJS source from the integration fixtures, real stores): open a chapter from a series, pages arrive as `ImageRef`s, progress writes land in history and the read marks after the 4 second cadence, finishing a chapter marks it read and the next chapter resumes, incognito writes nothing, a scrambled source flags its references, the novel flow (open, paginate with a fake measurer, highlight, reflow, the mark follows, reopen restores the character fraction), settings written by the Reading screen reach an open reader, the reader's modules resolve in the full app graph (`FeatureGraphTest` pattern with the reader modules listed). A guard test counts the novel font files of both apps (the thirteen `novel_*_regular` files under `androidApp/src/main/res/font`, not their family XML, and the thirteen under `Novel/Fonts`) against the fourteen `NovelFont` entries. More flows: a one page chapter in Auto Advance opens the next chapter once its page has decoded and, as the last chapter, marks it read; a paged position written from a cell reopens on the same cell; the Incognito Mode row of the quick sheet pauses the history row of the open reader; the selection offer's Turn On switches Show Actions On Long Tap on in the stored document; Hide Read written by the reader's chapter sheet reaches the series page's chapter list through the shared `ChapterListPreferences`; a read that stops with `ScreenStopped` and an entry cleared at once still has its last position and reading time in the history (the destroy hook); a recorded history row of a Mature title carries Mature and the Library's hide rule then hides it in History too. Scale tests: a title with 2,000 chapters opens inside the budget, a 200 page chapter holds a bounded page window, a 200,000 character chapter paginates inside the budget with 5,000 marks placed. Add the reader to `integration/build.gradle.kts`. Final documents: `ARCHITECTURE.md` and `README.md` (the rows of the new modules and the carve out sentence for `data/testing` are already in the baseline; this task checks them against the final graph and adds the Koin lookups outside modules, if any), `docs/PORTING.md` rows set to their real status, `docs/performance/reader.md` (shared budgets and how they are tested, links to the two native documents), `docs/performance/benchmarks.md` (the new benchmark classes), `androidApp/proguard-rules.pro` only if R8 finds a missing rule. Full verification, each in its own acquire: all `jvmTest` of the reader modules, the native compile of every reader module, build lines 1, 3 and 4, an R8 release build. Report what remains for a device.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:model:jvmTest :core:preferences:jvmTest :core:database:jvmTest :core:database:verifySqlDelightMigration :data:reader:jvmTest :data:sources:jvmTest :data:testing:jvmTest :feature:reader:jvmTest :integration:jvmTest. Heavy (17.3), each in its own acquire: (1) the native step, cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:model:compileTestKotlinMacosArm64 :core:preferences:compileTestKotlinMacosArm64 :core:database:compileTestKotlinMacosArm64 :data:reader:compileTestKotlinMacosArm64 :data:sources:compileTestKotlinMacosArm64 :data:testing:compileTestKotlinMacosArm64 :feature:reader:compileTestKotlinMacosArm64 :shared:macosArm64Test; (2) build line 1, cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh; (3) build line 3, cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build && cd a local checkout && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build; (4) build line 4, cd a local checkout && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test; (5) the R8 check, cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:minifyReleaseWithR8.
Done when all of that is green, the documents are final, and the report lists the device checks of section 20 that remain.

### 17.8 The contracts between the UI tasks

The UI tasks of one platform are written one after the other and the wiring task composes them, so each leaf has a fixed
signature. The state types are the Kotlin ones (`ReaderUiState` and its parts); on Apple they arrive through the umbrella framework.

| Leaf | Android (`internal`, Compose) | Apple (SwiftUI) | Task |
| --- | --- | --- | --- |
| Comic body | `ComicReaderBody(book: ComicBook, settings: ComicReaderSettings, command: ReaderCommandRequest?, autoScroll: ReaderAutoScroll, chromeVisible: Boolean, onEvent: (ReaderEvent) -> Unit, modifier: Modifier)` | `ComicReaderView(book:settings:command:autoScroll:chromeVisible:send:)` for iPhone and iPad (`#if canImport(UIKit)`); `ComicReaderMacView(...)` with the same parameters for the Mac (`#if os(macOS)`) | comic / mac |
| Novel body | `NovelReaderBody(text: NovelText, settings: NovelReaderSettings, command: ReaderCommandRequest?, chromeVisible: Boolean, onEvent: (ReaderEvent) -> Unit, modifier: Modifier)` | `NovelReaderView(text:settings:command:chromeVisible:send:)` for iPhone and iPad; `NovelReaderMacView(...)` with the same parameters for the Mac | novel / mac |
| Chrome | `ReaderChrome(state: ReaderUiState, onEvent: (ReaderEvent) -> Unit, modifier: Modifier)` | `ReaderChromeView(state:send:)` | chrome |
| State screens | `ReaderStateBody(state: ReaderUiState, onEvent: (ReaderEvent) -> Unit, modifier: Modifier)` | `ReaderStateView(state:send:)` | chrome |
| Sheets | `ReaderSheetHost(state: ReaderUiState, onEvent: (ReaderEvent) -> Unit)`; draws nothing for `ReaderSheet.ShareCard` | `.readerSheets(state:send:)` view modifier; draws nothing for `ReaderSheet.ShareCard` | sheets |
| Share card editor | `ShareCardEditor(request: ShareCardRequest, settings: NovelReaderSettings, onClose: () -> Unit)`, shown by the wiring task for `ReaderSheet.ShareCard` | `ShareCardEditor(request:settings:saveCard:onClose:)` in `Novel/Core`, shown by the wiring task; `saveCard` is nil except on the Mac, whose task supplies the PNG writer | novel / mac |
| Settings screen | `ReadingSettingsRoute(kind: ReadingSettingsKind, onBack: () -> Unit)` | `ReadingSettingsView(kind:)` | settings |
| Settings rows | `SettingsSectionList(state: ReadingSettingsUiState, onEvent: (ReadingSettingsEvent) -> Unit, modifier: Modifier)` | `SettingsSectionList(state:send:)` | settings |
| Pull hint pill | `ChapterPullHint(state: ChapterPullState, label: String?, modifier: Modifier)` in `reader/common` | `ChapterPullHint(state:label:)` in `Features/Reader/Platform` | foundation / bridge |
| Window | `ReaderWindowEffect(plan: WindowPlan)`; the plan is the shared `WindowPlan.of(state, device)` of `feature/reader/rules` | `ReaderWindowControlling.apply(plan:)`: `UIKitWindowController` on iPhone and iPad, `MacWindowController` on the Mac | foundation / bridge / mac |
| Seams | `androidReaderModule` | `readerBridgeModule`, `Services.readerPlatform()`, `ReaderPlatformInstaller.installOnce(battery:window:)` | foundation / bridge |
| Reader image cache | `ReaderLoaders.acquire(window, sharper)` gives a `ReaderLoaderLease` (`loader`, `close()`), which `ReaderRoute` provides as `LocalReaderImageLoader`; `CoilPageWarmer` reads `ReaderLoaders.current` | `ReaderPipelines.acquire(window:sharper:)` gives a `ReaderPipelineLease` (`stack`, `release()`), whose stack `ReaderScreen` puts in the environment as `\.readerPipeline`; `SwiftPageWarmer` reads `ReaderPipelines.current` | foundation / bridge, wiring |
| Screen | `ReaderRoute(chapter)` and `ReaderScreen(state, onEvent)` | `ReaderScreen(chapter:)`, whose `ReaderBodyView` picks the renderer of the platform by `#if` | wiring |

A leaf holds no state holder of its own except `ReadingSettingsRoute` and `ReadingSettingsView`, which create a
`ReadingSettingsViewModel` (the page with `ReadingSettingsSurface.Page`, the quick sheet with `QuickSheet(series)`). The wiring task owns the one place where the pieces
meet, so a signature that must change is changed there and in its task, and noted in both reports.

### 17.9 Which controller answers which event

The holder answers its own events: the results a view hands back (`NavHandled`, `MessageShown`, `CommandHandled`, `ToastShown`),
`LandingHandled` (it clears the landing and calls `ProgressSink.landed()`), `Close` and `OpenSeries` (both write what is pending
through `onClosing` first, then ask the navigation layer), the chrome events (`ToggleChrome`, `ChromeActivity`, `HoldChrome`,
`HoverEdge`) and `Retry` while the reader is not open. It offers every other event to the
controllers in this order: session, comic input, comic flow, novel, novel marks, sheets; the first to return true ends it. Three
events are different: `ScreenStarted`, `ScreenStopped` and `CloseSheet` go to every controller whatever the first answered, because
several parts react to them. A controller returns false for what is not its own and for what is not its reader's kind. A new event
is one more row here. Opening a sheet that holds only ids (`PageActions`, `JumpToPage`) may be done with `host.update` by whoever
receives the gesture; a sheet with content is opened by its owner.

| Event | Answered by | Also acts, returning false |
| --- | --- | --- |
| `Close`, `OpenSeries`, the chrome events, `LandingHandled`, `Retry` before the reader is open | the holder | `Close` and `OpenSeries` call `onClosing` on every controller first |
| `Retry` (reader open), `Unlocked`, `NextChapter`, `PreviousChapter` | session | |
| `ScreenStarted`, `ScreenStopped` | every controller | session: reading clock, flush, presence; comic flow: opens and closes the preload gate; comic input and novel: auto scroll yields |
| `Tap`, `Key`, `StepPage`, `ScrubTo`, `JumpToPage`, `ToggleAutoScroll`, `TouchingPages` of a comic | comic input | |
| `RunFloating` Rotate Screen, Auto Scroll, Share Page, Download Chapter; `CycleReadingMode`; `ToggleReadingDirection` of a comic | comic input | |
| `RunFloating` Jump To Page and Reader Settings | sheets | comic input sees them first and returns false |
| `ComicViewport`, `PageDecoded`; `PullReleased` and `PagedOverscroll` of a comic | comic flow | |
| `Tap` (a long tap included: it stops auto scroll and opens the selection offer), `Key`, `StepPage`, `ScrubTo`, `JumpToPage`, `ToggleAutoScroll`, `TouchingPages` of a novel | novel | |
| `NovelViewport`, `PullReleased` and `PagedOverscroll` of a novel, `OpenFind`, `FindQuery`, `FindStep`, `StepFontSize`, `ToggleNovelLayout`, `ToggleReadingDirection` of a novel | novel | |
| `Selection`, `AddHighlight`, `AddNote`, `EditMark`, `RemoveMark`, `ToggleBookmark`, `OpenMarks`, `JumpToMark`, `ShareAsCard`, `AcceptSelectionOffer`, `DeclineSelectionOffer` | novel marks | |
| `OpenChapterSheet`, `SheetQuery`, `SheetHideRead`, `SheetTab`, `SheetStepPages`, `SheetRetryPages`, `SheetThumbSize`, `SheetThumbAspect`, `MarkReadUpTo`, `OpenChapterOf`, `ReloadChapter`, `OpenQuickSettings`, `OpenReadingSettings`, `OpenComments`, `OpenJumpToPage` | sheets | |
| `CloseSheet` | every controller | novel clears `NovelText.matches` when the Find sheet is the one closing; sheets clears the sheet |

The test of a controller sends its events through `ReaderFixture` (17.5), so the order above is part of what is tested; the
holder's routing itself (`Retry`, the broadcast events, `LandingHandled`, the chrome verbs) is tested in the baseline with
recording controllers.

## 18. Deviations from the Flutter app

Each is a decision, with the reason. Behavior not listed here is ported as it is.

1. **The destination carries no position.** The Flutter screens were given a chapter list, a start index and a start fraction by the
   caller. The Kotlin reader is opened with a `ChapterRef` alone and finds the list, the index and the position itself
   (`ReaderOpener`, `ReadingHistory.positionOf`, `ReaderOpening.landing`). One rule serves every entry, a link can open the reader,
   and the destination survives process death. Where the caller knew the position, the effect is the same: the Library, History
   and Continue resolve the chapter with `ResumeResolver`, and the reader resumes that chapter at its stored position. There are
   two cases where it is not, because the Flutter caller passed a fraction of 0 and the reader now restores whatever the history
   holds for the chapter it opens: **"Which chapter?"** (`chapterChoices`) opens the picked chapter from the top in the Flutter
   `installed_source_navigation.dart` (`startFraction = 0`), and here it resumes the picked chapter if it has a stored position
   (library design, History); and a **Resume that advances to the next chapter** starts it at 0 in the Flutter app even when the
   next chapter has an older history row, and here it restores that row. Both are the price of a destination with no position; a
   later change that adds an optional start fraction to `OpenChapter` would restore the Flutter behavior and is a tracker row.
2. **Tiled decoding is native.** The Flutter reader cut tall pictures into tiles to stay under the GPU texture limit (8192, or
   16384 on some devices). The native renderers tile with `BitmapRegionDecoder` and `CATiledLayer`, chosen by the shared
   `PageDecoding.plan`, and tile for the byte budget as well. `gpu_texture_limit.dart` (the probe) becomes
   `ReaderDevice.maxTextureSide` and `tiled_image_decoder.dart` the platform tiles, ported by the foundation and comic tasks.
3. **Preloading runs through a `PageWarmer`.** The Flutter `PreloadGate` called the Flutter image cache. The gate's rules (policy,
   in flight limit, deduplication, 45 s limit) are the same and shared; the fetch is the platform pipeline's, so a warmed page
   is a disk cache hit.
4. **Image analysis is native.** Crop scanning, background sampling and webtoon detection ran in Dart over decoded pictures. The
   platform now decodes a small raster and the shared rules decide (`PixelGrid`), which keeps full pictures out of Kotlin.
5. **Novel progress is a character fraction.** The Flutter prose reader wrote the scroll pixel share, or the page's trailing edge
   (`(page + 1) / pageCount`) in paged mode. A share of the characters does not move when the layout does. A row the Flutter app
   wrote reads as a character share, which lands within a page of the old place; `resumePage` is kept for the backup slice.
6. **Seams instead of features that belong to other slices.** Text replace rules (`ReaderReplace`, see text-replace.md), the safety reading lease
   and parental reading hours (a gate), the tracker progress push, the account progress push, auto delete of read chapters,
   Discord Rich Presence and Handoff (`ReadingPresence`, `HandoffPublisher`), Share Page, and the comments of a chapter (a
   destination). Each has a no-op default and a tracker row.
7. **Skip Filtered Chapters has no genre rule yet.** The Flutter rule hides chapters whose scanlator the content rules hide; the
   opener takes a `hidesScanlator` predicate, which is `false` until the content rules offer one.
8. **A volumes edition is a title of its own.** A source that lists a title's volumes hands the reader a `mangaId` and chapter ids
   like any other; the reader has no edition logic. The Chapters and Volumes switch is the series slice (the Volumes row is `todo`).
9. **The settings document is read leniently.** A wrong typed field is skipped and the rest of the document still reads; the
   Flutter store rebuilt the whole object or fell back to defaults. Writes are normalised, so a backup that carried a bad value
   comes back fixed.
10. **No periodic tickers.** The Flutter reader ran a four second timer for progress and polled for the battery. The Kotlin reader
    arms one delay when the position moves and probes the battery by the status rule only while the info bar can show it.
11. **One holder, one chrome.** The Flutter app has two screens (comic and prose) that copy the chrome code. Here both readers
    share `ReaderViewModel`, the chrome, the sheets and the progress rules; they differ in the body.
12. **The Mac menu registry becomes commands.** `mac_reader_menu_registry` registered menu items per screen; the Mac app declares
    View menu commands that read the focused reader's state.
13. **Glass is real on Apple and Material on Android.** The Flutter v4 chrome imitates glass with blur and tint. Apple uses Liquid
    Glass surfaces (never under fades); Android uses Material 3 surfaces with the same layout, sizes and behavior.
14. **Page curl, the spine overlay and the dual page spread are not in this slice.** The settings, the pairing rule and the
    cell contract exist; the cells do not (tracker rows).
15. **Strip offset memory.** The Flutter reader kept the strip offset per source, title and chapter with the column width. Here the
    position is the fraction saved to the history, restored by the same landing rule; a column width change keeps the place by
    fraction.
16. **Read marks in incognito.** As in Flutter, a finished chapter is marked read while incognito; only the history row, the
    reading time and the presence are suppressed. The tracker and account pushes are seams and will follow the incognito rule of
    their slices.
17. **Selection is one paragraph.** As in Flutter. The platform's selection handles are used inside a paragraph.
18. **The Mac has its own AppKit renderers.** Flutter drew the same widgets on every platform. The Apple target for the Mac is
    native macOS with no UIKit, so it gets `NSScrollView`, `NSCollectionView` and `NSTextView` renderers behind the same events
    (section 6.2), and the Apple files are split by the framework they import.
19. **The zoom buttons and the pull hint belong to the renderer.** The Flutter screens kept both beside the pages in one widget
    tree. The scale and the drag change every frame, so the renderer draws them and sends the holder only a release or a step.
20. **Downloaded pages arrive through a seam.** The Flutter loader read the downloads store directly; `DownloadedPages` is bound by
    the Downloads slice and defaults to nothing.
21. **The reader has its own image caches.** The covers' caches of ADR 0011 are too small for chapters and are never given back;
    the reader derives its own and releases the memory half on close (section 6.3).
22. **One shared window decision.** The Flutter screens each set the system chrome, the orientation and the wake lock; `WindowPlan`
    is one pure function for the three platforms.
23. **Renderers report geometry, not a share.** The Flutter screens computed their own fraction. `ComicViewport` carries cell and
    cell count, extent and offset, and the holder derives the progress (`ViewportProgress`), so the paged position is one rule
    (`cell / (cells - 1)`) on both platforms. A paged chapter of one page keeps 0 in the history, as the Flutter writes, and its
    scrubber is drawn full, as the v4 dock draws it.
24. **The selection offer is a sheet.** The Flutter `_offerTextSelection` is a dialog the screen awaits; here it is
    `ReaderSheet.SelectionOffer` with two answer events, so the holder tests it and both platforms show the same alert. A long tap
    with Tap To Pause Instead Of Hold on does not stop auto scroll (the Flutter prose code does; its setting text and the comic
    reader do not).
25. **The strip zoom on Apple is a transformed container, not a `UIScrollView` zoom.** The owner named a `UIScrollView` zoom; a
    zoom around a collection view would give it the whole zoomed height and defeat cell reuse (ADR 0016). The first device pass
    checks pan handoff and fling under the transform; the fallback is in 19.2.
26. **The scrambled path is the one place picture bytes enter Kotlin.** The owner's decision is that image bytes never pass through
    Kotlin (ADR 0008, 0011). On the scrambled path the loader reads the page's body into memory (Android caps it at 64 MB),
    `ImageDescrambleGateway.descramble(bytes, headers)` is a Kotlin interface that takes and returns a `ByteArray`, and the result
    is decoded and dropped. ADR 0011 records this as the one extended exception to ADR 0008 and ADR 0016 states it for the reader:
    bounded, off the main thread, traced `image.descramble`, and taken only by a reference marked `scrambled`. Its consequences are
    designed in: that path writes nothing to the disk cache, so a scrambled page is never warmed (`PageWindow.canWarm`), a page
    that is tiled has its tile source in memory (the descrambled bytes, counted in the page budget), and going back to a page whose
    picture left the memory cache fetches and descrambles it again. No active source sets the flag today.
27. **The chapter sheet's download slot is a later seam.** The Flutter rows end in a download state and action. The Downloads
    slice adds them; the sheet's rows have no field for it yet, and a tracker row waits on that slice.
28. **A share card always names the novel.** The Flutter sheet had the title only for a novel that is saved in the library
    (`excerptTitleFor`). The reader knows the title it is reading, so the card carries it for any novel.

### 18.1 Dart tests without a counterpart, and the cases that are ported

| Dart test | Counterpart |
| --- | --- |
| Widget tests that pump a screen (`installed_source_reader_*_test`, `installed_source_prose_reader_*_test`, `prose_layout_screen_test`, `reader_sheets_tablet_test`) | The behavior is ported as holder tests over `ReaderFixture`; the layout facts become pure helper tests in the UI tasks and the device checks of section 20. |
| `reader_v4_dock_width_test`, `reader_info_bar_test`, `reader_status_footer_test`, `reader_progress_scrubber_test` | Pure helper tests in the chrome tasks (dock width, labels, scrubber mapping), against `ReaderLabels`. |
| `reader_wakelock_owners_test` | The owner token rule is a pure function in the platform tasks, tested there. |
| `prose_spine_test`, `prose_text_replace_test`, `comic_spine_test`, `book_spine_test`, `book_spine_preview_test`, `spread_spine_test`, `spread_spine_curl_test`, `spine_curl_frames_test`, `page_curl_geometry_test`, `page_curl_view_test`, `fold_spread_test` | Later slices (the spine overlay, page curl, the dual page spread and its foldable detection): tracker rows; the settings and the seams have default tests. |
| `prose_reader_discord_test`, `discord_reading_ipc_test` | The presence seam call and its incognito skip, in `reader-session`; the IPC itself belongs to the Discord slice. |
| `reader_status_service_test` | The battery probe cases of `ReaderStateRulesTest` and the platform battery readers. |
| `long_strip_smooth_wheel_test`, `smooth_wheel_scroll_test`, `smooth_wheel_scroll.dart` | Later slice (smooth wheel). |
| `chapter_bookmarks_store_test` | Not the reader's: the starred chapters belong to the series page (the chapter bookmarks of the series slice). It is not in a reader task's list. |
| `novel_marks_sheet_test`, `novel_excerpt_card_test` | `MarksArrangementTest` and `ExcerptCardTest` (the `arrangeMarks` cases and the quote group); the sheet and the card widget cases are the sheets and novel tasks' helper tests and device checks, and the Share as Card editor's states are `reader-novel-marks` holder tests. |
| `reader_chapter_sheet_pages_test` | `reader-sheets-vm`: the Pages tab's states, stepping, Retry, the stale answer, the thumbnail options and the shared Hide Read. |
| `tap_grid_editor_test`, `tap_grid_editor_screen.dart` | `reader-settings-vm` (the editor's rules), `android-reader-settings` and `apple-reader-settings` (the screens). |
| `chapter_chooser_sheet_test` | Not the reader's: the "Which chapter?" question (`chapterChoices`) belongs to the Library, History and series slices. |
| `reader_sheet_incognito_lease_test` | The session switch cases are `ReadingSettingsViewModelTest` (the Incognito Mode row writes `IncognitoSession`, locks for Always Incognito, follows the banner). The lease cases ("On for this title because ...", opting out for one title) are the safety slice's: a tracker row on "App lock, parental controls, incognito". |
| `preload_gate_test` | `PreloadGateTest`. |
| `webtoon_detector_test`, `border_crop_scanner_test`, `page_background_sampler_test`, the page colour filter tests | `PageAnalysisTest` and `ReaderMiscTest`; the comic leaf tasks add the helper tests of the rasters they read. |
| `comic_page_rendering_test` | Which colour filter and background a title gets is `ReaderSettings.comicsFor` (holder tests); the layer itself is a helper test in the comic leaf tasks. |
| `installed_source_reader_status_test` | The information bar rules are the chrome helper tests over `ReaderLabels`; the page flash and the e-ink rules are `ComicInputController` tests; the chapter change toast is the session's. |
| `reader_tap_grid_test`, `reader_key_direction_test`, `reader_floating_button_test`, `reader_keyboard_shortcuts_test` (the key resolution) | `TapZoneTest`, `ReaderRulesTest`, `ReaderKeysTest`. |
| `chapter_navigation_settings_test`, `reader_chapter_list_test`, `reader_progress_cadence_test` | `ChapterNavigationSettingsTest`, `ReaderChapterListTest`, `ReaderRulesTest`, `ReaderNavigationRulesTest`. |
| `prose_pagination_test`, `prose_resume_page_test`, `prose_reflow_test`, `prose_indent_test` | `ProsePaginationTest`, `ProseTextTest`. |
| `prose_find_test`, `prose_decorations_test`, `novel_marks_anchor_test`, `novel_marks_store_test`, `novel_marks_bookmark_test` | `MarkAnchorsTest`, `SqlNovelMarksTest`, `FakeReaderTest`. |
| `novel_reader_settings_test`, `reading_preferences_store` tests, `comic_spread_default_test`, `novel_input_eink_settings_test`, `novel_marks_settings_test`, the state `comic_status_loading_settings_test` and `spine_settings_test` | `ReaderSettingsJsonTest`, `ReaderPreferencesTest` (defaults, old saves, round trips, unknown names, the spread pick). The phone or tablet default of the spread is the dual page slice. |
| `comic_controls_settings_test`, `comic_page_rendering_settings_test`, `comic_status_loading_settings_test`, `hardware_keys_settings_test`, `spine_settings_test`, `tap_grid_editor_test` (screens), `title_color_filter_test` | `reader-settings-vm`, which lists them: the row tables, the enabled and hidden rules, the editors, Clear All and Reset to Defaults (`ClearTapGrid`, `ResetTapGrid`), Clear All Title Filters. The platform settings tasks add the string walk. |
| `comic_settings_copywith_test` | None needed: `copy` of a Kotlin data class is generated. |
| `title_override_store_test` | Not the reader's: the title display and rating overrides belong to the series page slice. |
| `resume_resolver_test`, `read_chapters_store_test`, `reading_session_log_store_test` | The library slice (`ResumeResolverTest`, the read marks and history tests); the reader asks the position of the one chapter it opens. |
| `reader_text_scale_test` | Not needed: the Flutter route restores the OS text scaler it had replaced; native text follows the system's. |
| `chapter_pages_loader_test` | `ReaderViewModelTest` (the downloaded chapter and the fallback to the source), over the baseline `ChapterPagesLoader` and `DownloadedPages` seam. |
| `device_profile_test`, `budget_wiring_test` | `ReaderMiscTest` (the budgets are `ReaderBudgets`). |
| `reading_cache_budget_test` | The Storage slice. The Reading Cache limit (100 MB to 10 GB or unrestricted, default 1 GB; a least recently used trim over page images, chapter text, upscaled images and saved series) is a user facing Storage setting, not a reader file. The reader starts at `ReaderBudgets.READING_CACHE_DEFAULT_BYTES` for its own disk cache (section 6.3). No reader task lists the file. |
| `mac_menu_bar_test`, `mac_reader_find_menu_test`, `installed_source_reader_mac_keys_test` | `apple-reader-wiring` (the Reader menu items and their availability), `reader-comic-input` (the Mac key actions); the Mac views themselves are the device pass. |

## 19. Risks and open questions

1. **Nothing has compiled natively or on Android.** The design phase ran JVM tasks only. The pre flight of 17.2 finds a JVM only
   API in a `commonMain` or `commonTest` file before two worktrees do.
2. **The zoom container on Apple.** A transform on a `UICollectionView` plus a pan recogniser is not a `UIScrollView` zoom. The scroll
   feel (deceleration, the vertical pan scaled by `1 / scale`) and the hit testing of cells under a transform need a device run. The
   fallback is a `UIScrollView` zoom over a manually windowed content view. This differs from the `UIScrollView` zoom the owner
   named (deviation 25), so the first device pass covers pan handoff and fling under the transform.
3. **The lazily decoded `CGImage` under `CATiledLayer`.** The system decides how much decoded data it keeps. The Apple performance task
   measures a 900 by 16000 page; if memory does not hold the budget, the fallback is band decoding with
   `CGImageSourceCreateIncremental` or `vImage`.
4. **`RecyclerView` inside Compose.** An `AndroidView` has its own touch dispatch; chrome overlays, the system back gesture and edge
   rails must not fight the zoom layer. The wiring task lists the cases it tried.
5. **Volume keys on Android.** Compose key events receive them only while the reader has focus. If a device routes them to the
   activity first, a small key mailbox in `MainActivity` (owned by `android-shell`) is the fix; the orchestrator adds it. The keys
   are Android only (10.4): the owner's wish for volume keys on an iPhone cannot be met with a public API.
6. **Text selection in a list of paragraphs.** Android selection handles inside a `RecyclerView` row and the custom action mode on
   dark pages need a device pass. One paragraph selection is deliberate.
7. **Bundled font weight.** Thirteen families (fourteen faces with the system face, 2.4 MB of files) ship in each app. The Flutter assets are the size they are; if an APK size budget
   appears, the rarely used faces become on demand downloads, which the `NovelFont` fallback to the system face already allows.
8. **Imported novel positions.** History rows carry no marker of which app wrote them, so a Flutter page share is read as a character
   share. If that lands visibly off, the backup slice flags imported rows and applies `resumePage`.
9. **Infinite Scroll memory.** Stitched chapters keep their `ImageRef` lists (small); decoded pictures are bounded by the page
   budget. Dropping chapters far above the viewport is not done; a 30 chapter binge keeps 30 lists and one unbroken scroll offset.
10. **The libraries.** `androidx.recyclerview` 1.4.0 is the one new Android library; the version line may need a bump when it first
    resolves. No new Apple dependency.
11. **Contention with the library slice.** Both slices use the heavy lock and the master branch. The reader tasks that name a library
    task wait for it; the library's wave 11 shells are the last dependency of both wiring tasks.
12. **Heat and battery on a long session.** Auto scroll and the display clock are the only continuous work. A device check watches
    the thermal state of a 30 minute strip session on both phones (ADR 0008).
13. **The Mac strip under magnification.** Zoom in `NSScrollView` is expected to keep cell reuse because AppKit asks for the items of the
    visible rect; if a device shows the whole document being laid out, the fallback is the zoom container of the iOS renderer. The
    paged swipe, the right click and the hover bands have only compile checks until a Mac device pass.
14. **The scrambled flag is new extension API and unreachable until a source sets it.** `scrambled` is a key the Flutter reader never
    read, and the Flutter reader never descrambles a page. No active Inkstone extension returns the key (the one that called
    `App.descrambleImage`, comix, is archived as dropped, and it descrambled inside its own script), so the descramble path of the
    platform loader is built and tested and has no caller in production until an Inkstone source sets the flag (the owner's side,
    in a local checkout).
15. **Downloaded pages are references the resolver cannot yet load.** Rule 2 of ADR 0011 gives a non http address a placeholder; the
    `DownloadedPages` seam has no binding until the Downloads slice, which must teach the resolver and the loaders a `file` branch.
16. **Share as card on Android needs the provider.** An image `ACTION_SEND` needs a content URI, so the card works only once
    `android-reader-wiring` has declared the `FileProvider`; between the novel task and the wiring task it is a device check.
17. **Apple's scrambled path has no body cap.** `ImagePipeline.swift` reads the whole scrambled body before it calls the descrambler,
    as Android did before `MAX_SCRAMBLED_BODY_BYTES` (64 MB). A source picks the address, so the same cap belongs on Apple. The file
    is the catalog slice's, not the reader's: the orchestrator adds the cap before a source sets the flag.
18. **The Android fixture source is unproven until a device run.** The loopback server, the cleartext allowance of the `benchmark`
    build and the engine's host policy for 127.0.0.1 are designed, not run; the first device run of `android-reader-benchmarks`
    proves them, and until then the 900 by 16000 page and the 200,000 character chapter are not measured on Android.

## 20. Integration checklist (orchestrator, after the tasks)

Nothing moves to `done` in `docs/PORTING.md` until these pass.

1. **Pre flight and merges.** The pre flight of 17.2 passes; every task merged in wave order; the tree is clean.
2. **Automated.** `jvmTest` of `core:model`, `core:preferences`, `core:database` (with `verifySqlDelightMigration`), `data:reader`, `data:sources`,
   `data:testing`, `feature:reader`, `integration`; the native compile of each; build lines 1, 3 and 4; the stability and lazy item
   gates; an R8 release build of the Android app; the Apple Mac and iOS builds.
3. **Android phone (the Honor daily phone is never uninstalled).** Open a chapter from the series page, the Library, History and
   Continue. Long strip over 200 pages: smooth scrolling, pinch, double tap, pan handoff, zoom out below 1, a 900 by 16000 page, a
   scrambled chapter, a page that fails and Retry. Paged LTR, RTL and vertical with every tap zone preset and a custom grid. Volume
   keys on and off (Android only), a hardware keyboard (attach one with the strip open: the activity must not restart), rotation lock, immersive mode and
   a cutout, Keep Screen On, the four navigation modes, a one page chapter in Auto Advance, Infinite Scroll and Pull (and as the last chapter), Skip Read Chapters, incognito (from the quick sheet too), step through several chapters, kill the app with
   the reader open and reopen it (it returns to the chapter reached), pull the notification shade down in immersive mode and see the
   bars stay hidden after it closes (no black gap), close the reader and see the memory return to within 50 MB of
   the level before it opened.
4. **Android tablet or fold and e-ink.** The strip column, the dock width, the chapter sheet as a side sheet, the flash on a
   page turn.
5. **iPhone.** The same list without the volume keys (iOS cannot capture them, and the two rows are hidden), plus the Dynamic Island, the home indicator, Low Power Mode, orientation, Handoff (seam: nothing yet),
   and the strip under the zoom container: pan handoff to the scroll and fling under the transform (ADR 0016).
6. **iPad.** Stage Manager and split view resizing with the reader open, the keyboard shortcuts, the sheets as popovers.
7. **Mac** (the AppKit renderers have no test bundle, so this is the whole check). The Reader menu items and their enabled state per
   reader kind, trackpad pinch and smart magnify, the long strip under magnification (cell reuse, memory), the paged swipe and arrow
   keys, the wheel, right click page actions, hover edges for the chrome, Cmd keys, native full screen hiding the menu bar and the
   Dock, the display sleep assertion held and released, the battery on a laptop and none on a desktop, the novel selection menu and
   share card, the Discord seam doing nothing, the memory back near its start after closing.
8. **Novels.** Scroll and paged, every font, size and margin change keeping the place, a rotation, highlight, note, bookmark,
   find, share as card, the auto dark page, e-ink, resume across devices.
9. **Settings.** Every row round trips; a Flutter `reading_preferences_store_v1` document imported by hand reads as the same
   settings and writes back the same keys.
10. **Performance.** Run the Macrobenchmark entries and the Apple performance tests on the reference devices, commit the baseline,
    and read Instruments for the strip session (allocations, hitches, thermal), including the memory entry after the reader is
    closed; take the same numbers on the Mac by hand.
11. **Tracker.** Move the Reader rows of `docs/PORTING.md` to `partial` when the code compiles and to `done` after items 3 to 10.
