# Error Log

What the app records when something goes wrong, kept so a reader can send it to support. Settings, Support, Error Log.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| `ErrorLog` (contract), `LogLevel` | `core/common` | `record(message, level)`; levels Info, Warning, Error, Crash. `NoErrorLog` is the silent default for tests |
| `JournalErrorLog`, `ErrorJournal`, `ErrorEntry`, `ErrorReport` | `core/diagnostics` | the real log, the page's read side, the report text |
| `diagnosticsModule` | `core/diagnostics` | binds the journal over `NoErrorLog`; listed right after `commonModule` in both roots |
| `ReportHeader` | `core/diagnostics` platform modules | app id and build, OS, device, screen, WebView, locale |
| `installCrashHook` | `core/diagnostics` platform sources | default uncaught handler (Android, JVM), unhandled exception hook (Kotlin/Native) |
| `ErrorLogViewModel` | `feature/settings/errorlog` | entries, open entries, the clear question, the report to share or copy |
| `ErrorLogRoute`, `ErrorLogLabels`/`ErrorLogView` | `androidApp/.../settings/errorlog`, `apple/.../Features/Settings/ErrorLog` | the pages |

## Rules

- One JSON object a line in `error_log.jsonl` under the app's private files (Android `filesDir/logs`, Apple Application Support/logs).
  The same message again within a minute folds into one entry with a count and a last seen time, so a loop does not fill the log.
- Kept 7 days and at most 400 entries, a message at most 20 000 characters. Load drops the old and rewrites the file; the file is also
  rewritten compact after 500 appends. A line that does not parse is skipped.
- Writes go through one coroutine on the io dispatcher, so `record` never blocks the caller. A crash is the exception: `recordCrash`
  appends under the lock before returning, because the process ends a moment later.
- Nothing here throws. A journal that cannot be written still keeps this run's entries in memory.
- The report is built when asked (Share, Copy): header lines, an installed sources line, then every entry newest first, as the
  Flutter report does. Android shares it as a text file in `cacheDir/error-log-share` through the existing `FileProvider`, so a large
  report is not squeezed through the binder; Apple writes it under the temporary directory and offers the share sheet.
- Clear asks first and is not offered on an empty log.
- An entry that came from an installed source carries `source` (the source id, JSON field `o`) and is tagged on both pages with
  "Source <id>" and the note that it is not a problem with Boundless. Tagged at the call sites where the source is at fault: the
  engine's load and call failures, a source's console warnings, unreadable answers, a source stopping a library update check or
  an auto-download listing. The engine's own host side failures are not tagged. The same message from another source does not fold
  into one entry. The report marks such entries `[source id]` and says what the mark means.

## Deviations from Flutter

- No installation id in the header (a random id per install adds storage for little use).
- Crashes are captured where Kotlin sees them (uncaught exceptions on Android, Kotlin/Native unhandled exceptions). A native Swift
  crash is the system's crash report, not an entry here.
- The Error Log row sits in Support on the More hub, not under an Advanced group.
