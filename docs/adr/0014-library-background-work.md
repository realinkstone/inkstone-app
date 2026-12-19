# 0014. Library background work

Status: accepted

## Context

The Flutter app checks the library for new chapters in four ways: pull to refresh, a button, a check a few seconds after launch,
and a periodic job (workmanager on Android and iOS). The job and the foreground check share most of their rules but are two code
paths. The check needs the library and the sources, which in this codebase are two data modules, and a data module may not use
another (ARCHITECTURE.md). Android and iOS schedule work differently and both are strict about battery.

## Decision

**One use case.** `LibraryUpdateRunner` is a contract in `data/library` and is implemented in `feature/library`, the one layer
that may use both `data/library` and `data/sources`. It is the only code that finds new chapters. Its input is a
`LibraryUpdateRequest` (a trigger, the device conditions, an optional time budget); its output is a `LibraryUpdateReport`
that also carries the notification to post. It never throws: a failure is an `Outcome`, and a check that does not start is a
success whose report says why (`NotRunReason`).

**Triggers differ in rules, not in code.** `Manual` (pull to refresh, Check for Updates, Update All) asks every title whose
source is installed and enabled. `Launch` does the same, ten seconds after start, only when automatic checks are on and the last
check is older than the interval. `Background` additionally applies the skip rules of the settings (completed titles, titles
never opened, Smart Skip, shelves left out, Uncategorized) and a time budget. `UpdateSchedule` (core/model) holds the rule for
whether a check may start; it is pure and both platforms and the runner use the same one.

**Rate lanes are respected, not bypassed.** A check asks a source through the same `SourceRuntime` every screen uses, so its
requests are paced by the source's own lane. On top of that it keeps at most four titles in flight (six on a Mac), two per
source, one per source until the source's engine is loaded and for a source whose lane is paced (`RateLaneStatus.isPaced`), and
it does not start a title of a source whose lane is paused until the pause ends. A title has a 20 second timeout, and three
failures in a row from one source cut the rest of that source for this check.

**Titles rotate by when they were last asked.** `lastCheckedAtEpochMillis` is indexed, and a check takes titles oldest first, so
a background check cut short by its budget continues where it stopped. This replaces the Flutter cursor.

**Results are applied in batches** of eight titles or half a second, one transaction each, so a check of 10,000 titles is not
10,000 writes and a cancelled check keeps what it had applied.

**Platform schedulers are UI layer code.** Android registers a unique periodic WorkManager job (`androidx.work` 2.12.0) from
`UpdateSchedule.plan`, with the unmetered constraint when asked, and its worker asks the runner. iOS submits a
`BGAppRefreshTaskRequest` and its handler asks the runner with a 25 second budget, then submits the next. macOS has no
background job and checks only at launch. Both skip while Battery Saver or Low Power Mode is on: the worker or handler reads
the flag into `DeviceConditions` and the rule returns `PowerSaving`. A skipped run is a success, because the next period tries
again.

**Notification content is shared, posting is not.** `NewChaptersNotification` is built by pure rules in `feature/library`
(per title banners up to five when asked, else one grouped summary naming up to eight titles; Hide Notification Content names
nothing; a title the Library hides never appears; a blurred one is named generically and marked secret). The platform turns the
content into a system notification and owns the channel, the ids and the permission. The text is English and not localized,
the stated exception of design section 4.

## Consequences

- A fake source runtime and a fake clock test the whole check on the JVM: lanes, breaker, deadline, batching, rotation,
  notification content. Only the thin platform shells (a worker, a task handler, a notification poster) are not JVM tested.
- Android and iOS run a scheduled check in the app process, so the dependency graph must be started first: both application
  entry points already start it before anything else runs.
- WorkManager builds the Android worker itself, so the worker is one more caller of Koin outside a module definition: it asks for
  the `LibraryUpdateRunner` contract and the `ErrorLog`. The composition root hands everything else to the scheduling code, and
  Apple reaches the runner through `Services`. ARCHITECTURE.md lists the worker beside the other callers.
- The interval is a minimum. Android can run later in Doze and iOS decides for itself whether to run at all; the Library Updates
  page says so, as the Flutter page did.
- There is no Recent Updates feed and no per title arrival log in this slice. The report lists the arrivals, so that slice can
  keep them without a change here.
- `androidx.work` 2.12.0 brings Room and its own `androidx.tracing`; task `android-library-background` resolves them against
  the catalog's pins and reports.
