# Downloads

Saving chapters on the device for offline reading, the queue that fetches them, and the rules that decide when it may run. Android,
iPhone, iPad and Mac share one engine; each platform supplies a page fetcher, a link class and a way to keep the process alive.

Reference: the Flutter app in a local checkout: `lib/state/library/downloads_store.dart`, the download services, and
`lib/screens/settings/downloads`. Conventions of [the catalog design](catalog-browse-series.md) hold unchanged.

## 1. Modules

| Module | Holds |
| --- | --- |
| `core/model/downloads` | `DownloadRecord`, `DownloadSettings`, `DownloadPolicy` (the gates), `DownloadPaths` |
| `core/database` | Migration 8, `downloadEntity`, the Pause All row; migration 16, the retry columns |
| `core/preferences` | `DownloadPreferences`, the backup blob |
| `data/downloads` | `DownloadStore`, `DownloadFiles`, `DownloadedChapters`, `DownloadQueue`, the `PageFetcher` and `DownloadNetwork` ports |
| `feature/downloads` | `DownloadEngine`, the two screen state holders |
| `feature/reader` | `DownloadedPages`, `DownloadAhead`, `DownloadNow`, `AutoDeleteSink` seams |
| `feature/library`, `feature/series` | The badge, the overlay of row state, the row and header actions |

## 2. Storage

One folder per chapter below the downloads root: `<source>/<series>/<chapter>/<page index>`. A page is written to `.part` and renamed,
so a page is either whole or absent and a resume is a directory listing. Saved pages are always plain pictures: a scrambled page is
put back in order at download time, with the response headers, so the reader never descrambles a saved page.

The reader asks `DownloadedChapters` before it asks the source. A saved page is the reference `file://` plus the absolute path, not
URL encoded. Android's loader and the Swift pipeline both read it in place.

## 3. The engine

One thread of the default dispatcher, plain fields, no locks. One chapter per series at a time, `maxActiveSeries` series at once, `pageThreads`
pages at once inside a chapter. A pacer spaces requests to one source. A page retries `retryCount` times with a doubling delay, and a
`Retry-After` wins. A challenge page holds the source for five minutes. Three transport failures in a row pause the queue with a notice.

Gates, in order: Pause All, the cellular policy (Allow, Ask, Never), Wi-Fi Only for automatic downloads, the session override.
Download Ahead and Auto-Download New Chapters queue with `autoDownload`, which the Wi-Fi gate applies to; a hand queued chapter does not.

A page worker takes its index after its last suspension point. Checking the cursor before the pause check and using it after
let two workers claim the last page and run off the end (fixed, with a test whose store suspends on the pause check).

### Automatic retry

A chapter that still fails on the network (no response, a timeout, a 408, a 429 or a 5xx, after the page retries) is tried again by itself
while Retry Failed Downloads Automatically is on (default on, Attempts 1 to 10, default 3; both are Boundless only and stay out of a
backup). Anything else is permanent and only a tap on Retry tries it again: other 4xx, an empty or unscrambleable page, a chapter with
no pages, a source that is not installed, a full disk.

The chapter stays `Failed` with its message while it waits. `downloadEntity` keeps `failureKind` (`network` or `permanent`, NULL for a
failure from before), `attemptCount` (the retry that waits, or the retries spent when it gave up) and `nextRetryAtEpochMillis`
(migration 16), so a relaunch still knows. Retry n waits 1 min, 5 min, 15 min, 1 h, 3 h, then 6 h (`DownloadPolicy.autoRetryDelay`);
retry 1 follows the first failure, and after the last attempt fails the chapter stays failed and the row says it gave up.

`wake()` is the sweep: it puts every failed chapter whose time has passed back in the queue (`requeueForRetry`, which keeps the count),
so the cellular and Wi-Fi gates hold it like any queued chapter. Neither a gate nor a missing link spends an attempt: with no link the
chapter waits and the link coming back wakes the queue (the network watch runs whenever a chapter waits), and a failure that happens with
no link does not count either. A tap on Retry or Retry Failed resets the count; a finished chapter, a removed record and a new request for
the chapter clear it; turning the setting off drops the retries that wait. The sweep runs from the launch wake, the foreground wake, the
link change and a timer in the process. Android also schedules one WorkManager job (`RetryScheduler`, unique work `download_retry`) for
the earliest due time, on any link or an unmetered one when no waiting chapter may use mobile data. The engine asks while the queue is
idle, so a job that woke the app is not replaced under the downloads it holds the process for; the job calls `runUntilIdle`.

Only a failure that will not be tried again counts toward the pause after three network failures in a row, so a flaky link does not
pause the queue that the retries are about to fix; chapters that gave up still do.

No link means `NetworkClass.None`. Android reports it. On Apple the reader still reads an offline device as an unknown link (every
gate allows it), but `PathNetworkMonitor` also pushes whether the path is reachable, and only the download queue reads that: offline
reads as `None` there (`downloadNetworkClass`), so a retry that comes due offline waits for the link and spends no attempt. Treat This
Device as Online turns it off.

## 4. Platforms

Android: `OkHttpPageFetcher` streams to the file, `AndroidDownloadNetwork` reads the link, `DownloadService` is a foreground service that
holds the process and shows the notification with Pause All. `WorkManagerRetryScheduler` and `DownloadRetryWorker` wake the engine for a
retry that comes due while the app is closed.

Apple: `UrlSessionPageFetcher` (a download task, moved into place inside its completion handler), `PushedDownloadNetwork` over the link
Swift already pushes for the reader, and `DownloadScheduling`, which starts the engine and holds a background task while a chapter
transfers. The system ends that task after about half a minute in the background; the requests then fail and retry, and the queue repairs
at the next launch. A longer background run would use `BGContinuedProcessingTask` (iOS 26), which is not built.

Windows: the engine is the shared one, started by `DesktopDownloadService` at launch (its queue is the database, so it survives a close of
the app, and `resumeAfterLaunch` picks it up). `JavaPageFetcher` streams to the file with the JDK client. `DesktopDownloadNetwork` reads the
adapters of the PC (a wired link, Wi-Fi, a cellular modem, or none) for the same cellular and Wi-Fi rules as the phones, so a PC with no
modem is never held. The stand-in for the foreground service is the notification area: while a chapter moves the icon is there with the
chapter in its tooltip, a queue that paused itself and the end of a run are said as messages, and the icon goes a few seconds later. A click
on it or on a message opens the Downloads page (`boundless://downloads`), and its menu has Pause All. The Artifact dialog saves the finished files
with the system file dialog (one file) or a folder (several), and a WebP page is re-encoded with Skia for an EPUB or a PDF.

## 5. Backup and queue order

A backup lists the completed chapters as `{extensionId, mangaId, chapterId, downloadedAt}`, metadata only. Restore queues them again with the
chapter button's rules (the Flutter restore does the same): a chapter the store already knows in any state is left alone, one whose
source is not installed is skipped and counted in the result, the title and cover come from the library when it holds the title,
and the label is "Chapter" and the chapter id until the series page refreshes it. The Downloads section restores after Extensions and Repos so
the sources it needs are there.

The Download Queue reorders by dragging a row (Android: the handle, shared with Manage Categories; Apple: a long press and a drop on
another row) and by Move to Top. Both end in `DownloadEngine.reorder`, which the store accepts only when the keys are exactly the queue.

## 6. Artifacts (export)

An artifact turns a title's saved chapters into a file for other readers, or a library novel into one (the Flutter export sheet, renamed
Artifact in the UI; the code still says Export). The series page's More menu (Create Artifact) and the Downloads page (a button on every
downloaded title, and Artifact from a Novel) open the same sheet.

| Piece | Where | What it holds |
| --- | --- | --- |
| `ExportNames`, `ExportMarkup`, `NovelDocuments`, `ImageKind`, `ExportJob` | `core/model/export` | file names, chapter order, ComicInfo, the EPUB package, nav, NCX and page documents, a novel as one HTML page or text file; pure |
| `ZipWriter`, `PdfWriter`, `PdfImages`, `ImageProbe`, `ExportWriter` | `data/downloads/export` | stored-entry zip (zip64 past 65535 entries or 4 GiB), a streaming PDF writer, JPEG/PNG sizes and PDF forms from headers, one writer for each format |
| `EpubImageTranscoder` | `data/downloads/export`, platform | WebP, AVIF and bitmap pages become JPEG (PNG with transparency) for an EPUB, and always an opaque JPEG for a PDF; Android `BitmapFactory`, Apple ImageIO |
| `ExportService`, `ExportViewModel` | `feature/downloads/export` | collects pages or chapter text, details, language, reading direction and cover; the sheet's state |
| `ExportSheet` | Android `export/`, Apple `Features/Export` | format, chapter picks, progress, Cancel, then Share (Android opens the chooser by itself) or Save to Folder (Mac) |

Comic formats: Single CBZ (one folder per chapter), One CBZ per Chapter, a fixed layout EPUB (the first page stands in as the cover, a
right to left title gets `page-progression-direction`), a PDF and a Zip of Pictures (the CBZ layout with no ComicInfo). ComicInfo.xml
follows the Include Metadata setting. Novel formats: a reflowable EPUB (one page per chapter in the source's order), a Web Page (one
HTML file with the cover inline, a contents list and a light and dark style, which a browser prints to PDF) and Plain Text. Each chapter
is loaded with one fresh retry. The cover comes from the library or the page; no cover is fine. The sheet opens on the format used last
(`exportFormat` for comics, `novelExportFormat` for novels, the latter kept out of the Flutter named backup blob). Files are written
below `boundless_export/<id>` in the temporary folder, which the next export clears; closing the sheet cancels a running export and
deletes the folder, and the share is read before that.

The PDF holds each page picture as it is, so nothing is decoded or enlarged: a JPEG goes in with the DCT filter, and a PNG without an
alpha channel or interlacing goes in as its own zlib data (Flate, predictor 15), palettes included. Any other page (WebP, AVIF, a PNG
with transparency, a CMYK JPEG) is re-encoded by the platform as a JPEG on white and skipped when it cannot be read; a PDF with no page
left is an error. A page is the size of its picture in points (a longer side past 14000 is scaled down, which Acrobat needs for a long
strip), each chapter is a bookmark when there is more than one, and a right to left title sets the viewer's direction. Title, author
and summary are in the document details (hex UTF-16 when they are not ASCII). It was read back with poppler (`pdfinfo`, `pdftoppm`).

## 7. Not built

The chapter sheet actions inside the reader. Local imported novels that are not in the library are not offered by Artifact from a Novel. MOBI is left out on purpose: Amazon stopped taking it in 2022 and Kindles read EPUB. A PDF of a novel needs text layout and fonts and is not built; the Web Page prints to one.
