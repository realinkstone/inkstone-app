# Backup and import

How a reader exports the app's data to a file, restores it, keeps automatic backups and snapshots, and brings a library over from
Mihon, Paperback or the old React Native app (Boundless 2), on Android, iPhone, iPad and Mac. The file is the Flutter app's own
format, so a backup made by either app restores in the other. This is the design, the contracts the code must meet and the split
of the work.

Reference: the Flutter app in a local checkout (master): `lib/services/backup` (`backup_service.dart`,
`backup_sections.dart`, `auto_backup.dart`), `lib/state/preferences/backup_schedule_store.dart` and `preference_store_registry.dart`,
`lib/screens/settings/downloads/backup_screen.dart` and `backup_restore_sections_dialog.dart`, `lib/services/foreign_import`,
`lib/services/rn_import`, and the tests under `test/services/backup`, `foreign_import` and `rn_import`. The release worktree
`boundless-wt/onboarding` has the same backup code plus an import planner (placeholders, a placed map, undo) that this slice does
not port (section 8, question 2). Decision records: [ADR 0003](../adr/0003-storage.md), [ADR 0008](../adr/0008-performance.md),
[ADR 0013](../adr/0013-library-data-model.md), [ADR 0014](../adr/0014-library-background-work.md) (the shape of background work
this slice copies). The conventions of [the catalog design](catalog-browse-series.md) hold unchanged (one state per screen,
outcomes, `NavRequest`, `UserMessage`, the gates, the heavy build lock). [The library design](library-history.md) section 7.6 is
the library mapping and is cited as "library 7.6". Sections of this document are cited as "backup 6.3".

## 1. What is built and what is not

| Piece | State |
| --- | --- |
| `core/model/library`: `LibraryEntry`, `Category`, `HistoryRecord`, `StoredNames`, `CategorySortMode`, `CategoryNames` | Built. These are the shape of a backup record (library 7.6) |
| `core/database`: library, shelf, membership, read mark, history, history bank, novel mark, saved repo and installed source tables (migrations 1 to 4, schema 5) | Built. No table for tracker links or imported chapter numbers |
| `core/preferences`: stores for library, history, update check, search, navigation, content, chapter list, and the reader document (`reading_preferences_store_v1`, byte compatible) | Built. No backup schedule store, no blob adapters |
| `data/library` repositories and `SqlReadMarks`; `TitleMarks.tracked` | Built. `tracked()` is a no-op seam. No bulk merge path |
| `data/sources`: `SavedRepoRepository`, `SourceInstaller`, `SourceCatalogRepository`; `data/reader`: `NovelMarks` | Built |
| `integration`: `DartBackup` and `FlutterBackupMappingTest` | Built. They prove library 7.6 is a mapping with a mapper written in the test. The fixture says `"version": 3` and carries a `stores.history_store_v1` key; the real writer does neither (section 13) |
| Everything else of this slice | Not built |

**Scope.** The four tracker rows of the Backup area: Backup and restore, Auto backup (the iCloud half is the payload builder only),
Import from Mihon and Paperback, Import from the old React Native app.

**Not in this slice, each with a seam.** iCloud container IO and Account sync (`BackupSets.IcloudSnapshot` exists so that slice
can ask the exporter for its payload). Per source settings, logins, cookies and tracker accounts (never in a backup, section 12).
`linkedSources` and custom covers (read and dropped: the merge and cover slices). The on device read of the React Native sandbox
(impossible under another bundle id, section 8.4). The planner, placed map and undo of the Flutter release branch (wait for the
Migrate slice). A "restore from a backup" step in onboarding (a link into this flow, owned by that slice).

## 2. Decisions at a glance

| Question | Decision |
| --- | --- |
| File format | The Flutter format, unchanged: `version` 1 and the same keys. Kotlin never writes a version above 1 (Flutter refuses it). What Kotlin adds goes under one top level key `boundlessKmp`, plus the `readChapters` and `readNumbers` keys Flutter already reads (3.6) |
| One canonical form | Every input (own file, encrypted, legacy JSON, Mihon, Paperback, Boundless 2) becomes the same plain JSON payload read as a stream. Foreign converters write that payload to a temp file; preview and restore never know the origin (8.1) |
| Reading | A pull tokenizer over an Okio source: one record in memory at a time, never a JSON tree of the file. The open step reads the whole file once (an inventory pass), the preview once more, and the restore again, so a damaged file fails before any write |
| Modules | `data/backup` (format, codec, importers; no database) and `feature/backup` (use cases and state holders), as ADR 0014 places a use case that joins data modules. Each data module owns the port that reads and merges its own tables (7.3) |
| Restore semantics | Data merges, settings replace, nothing is ever deleted. Each section is atomic (one SQLite transaction or one DataStore edit) and independent. The preview and the merge share their rules and a property test holds their counts equal |
| Unknown data | A store key with no Kotlin owner is kept as a retained blob and written back on export, so a file survives a trip through the Kotlin app (4.3) |
| Encryption | The Flutter container, behind a `BackupCipher` seam: JCA on Android, CryptoKit in Swift. No new dependency |
| Compression | Okio `GzipSource`, `GzipSink` and `openZip`. Checked: the 3.18.2 macOS klib holds `GzipSink`, `GzipSource`, `InflaterSource`, `DeflaterSink` and `ZipFileSystem` |
| Files | A picker copies the file into the app's cache and hands shared code an `okio.Path`; export writes a path and the platform shares or copies it out. Shared code never sees a content URI or a security scoped URL |
| Auto backup | Shared rule and runner, WorkManager periodic work on Android, `BGProcessingTask` on iOS, launch check everywhere, never encrypted, atomic write (9) |
| Foreign imports | Three converters behind one `ForeignImporter`, three tasks. Titles stay on `mihon-*`, `paperback-*` placeholder sources until the Migrate slice exists (8.2) |
| Read marks | A Flutter file has none (3.6). Kotlin writes them and reads them; it never invents them from history |
| Work split | 18 tasks in 10 waves of at most two, each in its own worktree (14) |

## 3. The Flutter backup file

### 3.1 Containers

`parseBackupBytes` decides what a file is from its first bytes, in this order. Kotlin reads by content, never by extension.

| Test | What it is | Next step |
| --- | --- | --- |
| first byte `0xE1` | This app's encrypted container | Ask for the password, decrypt to the gzip bytes, continue at the gzip row |
| `PK\x03\x04` | A Paperback archive (`.pas4`) | Paperback converter |
| `1F 8B` | gzip | Inflate, continue on the inflated bytes |
| first byte after an optional UTF-8 BOM, spaces, tabs and CR is not `{` or `[` | A Mihon protobuf (`.tachibk`, inflated) | Mihon converter. A newline is not skipped: `0x0A` is also the tag of Mihon's first manga |
| JSON text | Own payload, legacy `.json`, or a Boundless 2 backup | `isRnBackup` first, else the version check (6.5) |

The encrypted container is `E1 | salt 16 | nonce 12 | ciphertext | tag 16`. The plaintext is the gzip bytes of the payload. The key
is PBKDF2 with HMAC SHA 256 over the UTF-8 bytes of the password (no normalization), the 16 byte salt, 100,000 iterations and a 32
byte output. The cipher is AES 256 GCM with a 12 byte nonce, a 128 bit tag appended to the ciphertext and no associated data (this
is what `encrypt` 5.0.3 with pointycastle's `GCMBlockCipher` does). A wrong password and a damaged file both fail the tag check
and are one error: "Wrong password, or this backup file is corrupted." The file extension is `.boundlessbk` and the export name
`boundless-backup-YYYY-MM-DD.boundlessbk` (the local date). The import picker offers `boundlessbk`, `json`, `tachibk`, `gz`, `pas4`;
Android offers any file, because its picker filters by MIME type and would grey out three of the five.

### 3.2 The payload

Flutter writes these keys in this order (a reader must accept any order and ignore the keys it does not know). The text is UTF-8
JSON, indented two spaces by Flutter and compact when Kotlin writes it.

| Key | Type | Written when | Notes |
| --- | --- | --- | --- |
| `version` | int | always | 1. Anything else (missing, not an int, below 1, above 1) is refused (6.5) |
| `exportedAt` | ISO 8601 text | always | Local time without a zone, `DateTime.now().toIso8601String()` |
| `stores` | object, store key to object | always | May be empty. 3.4 |
| `library` | array of library records | Library and Categories | 3.3 |
| `categories` | array of category records | Library and Categories | |
| `history` | array of history records | History | |
| `downloads` | array of `{extensionId, mangaId, chapterId, downloadedAt}` | Downloaded Chapters | Completed downloads only. Metadata, no page bytes |
| `extensionIds` | array of text | Extensions and Repos | The ids of installed sources |
| `repos` | array of `{url, name}` | Extensions and Repos | |
| `trackingLinks` | array of `{extensionId, mangaId, tracker, trackerMediaId}` | Tracker Links | `tracker` is `anilist`, `mal`, `kitsu`, `shikimori`, `bangumi`, `mangaupdates` or `mangabaka`; `trackerMediaId` is text |
| `importSource`, `importNotes` | text; array of text | foreign imports only | The app a payload was converted from; what the converter left out |
| `readChapters`, `readNumbers` | object `"ext\|manga"` to array of chapter ids; to array of int | foreign imports only (3.6) | A number is a chapter number in thousandths, `round(n * 1000)`, only for n > 0 |
| `boundlessKmp` | object | Kotlin only | `{ "format": 1, "historyBankedMs": int }`. Flutter ignores it |

### 3.3 The records

A Dart `fromJson` that meets a wrong type throws and `restoreBackup` skips that record, so every type below is a hard contract for
a writer. In particular an `int` field written as `120000.0` is a cast error in Dart: Kotlin writes integers without a fraction.

| Record | Fields (required text is a non null string) |
| --- | --- |
| Library | `extensionId`*, `mangaId`*, `sourceLabel`*, `title`*, `subtitle` text or null, `coverUrl` text or null, `imageHeaders` object of text or null, `genres` array of text, `contentRating` (`unknown`, `mature`, `restricted`) or null, `status` text or null, `knownChapterCount` int or null, `newChapterCount` int, `categoryIds` array of text, `pinned` bool, `linkedSources` array of `{extensionId, mangaId, sourceLabel}`, `trackerScore` number or null, `latestChapterAt` ISO or null, `originalCoverUrl` text or null, `hasCustomCover` bool, `addedAt` ISO, `updatedAt` ISO |
| Category | `id`*, `name`*, `sortOrder` int, `deleted` bool, `updatedAt` ISO, `trackUpdates` bool (default true), `sortMode` text (`libraryDefault`, `customOrder` or a sort name), `sortDescending` bool, `showInLibrary` bool (default true), `manualOrder` array of `ext:manga` keys |
| History | `extensionId`*, `mangaId`*, `sourceLabel`*, `title`*, `subtitle` (non null in Dart), `chapterIndex` int, `chapterId` text or null, `chapterNumber` number or null, `progressFraction` number, `timeReadMs` int, `isNovel` bool, `timestamp` ISO, `coverUrl` text or null, `updatedAt` ISO |

Kotlin reads more leniently than Dart in exactly two places and tests pin both: a missing history `subtitle` is `""` and a
number where Dart wants an int is truncated. A record that still cannot be read is skipped and counted (6.6).

### 3.4 The `stores` map

Each entry is the `toPersistedJson` blob of a Flutter preference store, under its persistence key. The registry gives each store a
flag (the export checkbox that includes it) and a policy: `included` (the blob replaces the store), `mergeById` (the store merges
the blob in by id and timestamp), `deviceLocal` (never in a file). `AppTheme` is wired by hand under `appearance`.
`backup_schedule_store_v1` is not registered, so a schedule never travels.

| Flag, section | Store keys (policy) |
| --- | --- |
| libraryAndCategories | `chapter_bookmarks_store_v1` (mergeById) |
| libraryPreferences | `library_preferences_store_v1`, `chapter_list_preferences_store_v1`, `library_browsing_preferences_store_v1`, `history_preferences_store_v1`, `migration_preferences_store_v1`, `statistics_preferences_store_v1`, `search_preferences_store_v1` |
| appearance | `app_theme_store_v1`, `glass_tuning_store_v1`, `background_artwork_store_v1` |
| readingPreferences | `reading_preferences_store_v1`, `text_replace_rules_store_v1` (mergeById), `novel_marks_store_v1` (mergeById) |
| contentRatingRules | `content_settings_store_v1`, `source_safety_preferences_store_v1` |
| parentalControls, appLock | `parental_controls_store_v1`, `app_lock_store_v1` (never a PIN hash; `needsNewPin` marks a PIN to set again) |
| downloadPreferences | `download_preferences_store_v1` |
| libraryUpdateSettings | `library_update_preferences_store_v1`, `updates_feed_preferences_store_v1` |
| extraPreferences (always on in a file, no checkbox) | `series_page_store_v1`, `cover_panorama_store_v1`, `nav_layout_store_v1`, `title_override_store_v1` (mergeById) |

Device local and never written: the reading session log, the updates feed, the title safety index, search history, network
preferences, the category store (categories travel as records), solved checks and saved logins. The Flutter restore dialog gives each
section one store key (Library Preferences owns only `library_preferences_store_v1`), so every other known store lands in Other
Settings: six more library preference stores, the bookmarks, replace rules, novel marks, source safety, the updates feed settings,
glass tuning, background artwork and the four extra stores. Kotlin assigns every known key to exactly one section (the table above,
`extraPreferences` becoming Other Settings) so the export and restore groups match (15, deviation 5).

### 3.5 Times and numbers

Dart writes `toIso8601String()`: `2026-02-10T18:45:30.250Z` for a UTC value and `2026-02-10T18:45:30.250` (no zone, the device's
local time) for a local one, with three or six fractional digits. `DateTime.tryParse` reads a text without a zone as local time and
also accepts a space for the `T`. Kotlin's `FlutterTime.parse` accepts the extended form with `T` or a space, 0 to 9 fractional
digits and `Z`, `+hh:mm`, `+hhmm` or nothing (local, the device's zone), and returns epoch milliseconds, or null for text it cannot
read (a missing time falls back as Dart does: now for a history timestamp, the other time for `updatedAt`). Kotlin writes UTC with
`Z` and milliseconds. A number field is read from an int or a double; a double with no fraction is a whole number.

### 3.6 What a Flutter file lacks

`buildBackupPayload` never writes `readChapters` or `readNumbers`: the `ReadChaptersStore` is in no registry entry and no payload
key. Only imports carry read marks, and `restoreBackup` already merges them. So a Flutter backup restored anywhere has no read
marks (the iCloud snapshot is built by the same function). Kotlin therefore does three things: it writes both keys, it reads them,
and it does not derive marks from history progress (a guess about what finished). It also does not read the history bank, because
the Flutter writer does not write it; Kotlin's own files carry it under `boundlessKmp.historyBankedMs`. Question 1 asks the owner to
fix the Flutter writer too.

## 4. Mapping to Kotlin

### 4.1 Tables and ids

Library 7.6 is the mapping for library records, categories, history rows and read chapters, and it stands. This slice adds:

| Backup data | Stored as |
| --- | --- |
| Category `id` | Kept when it is uuid shaped and unused, else a fresh uuid (Flutter always mints one). `deleted` records are dropped. `sortOrder` is not copied: new shelves are appended in file order after a stable sort by the file's `sortOrder`, as `createCategory` does |
| `manualOrder` | `position` on the memberships of a shelf this restore creates, members only, in list order. A shelf that already exists keeps its own order |
| `medium` (not in the file) | The engine resolves it before the port sees the record: the installed source's medium, else `novel` when a history row of the title says `isNovel`, else null. After the sources section the engine fills the titles still null (`LibraryBackup.fillMedium`) |
| History rows | Library 7.6, plus the cap and bank rules of 6.3 |
| `boundlessKmp.historyBankedMs` | `historyBankEntity`, set to the larger of the two values |
| `readChapters` | `readChapterEntity` through `ReadMarks.markRead(..., ReadOrigin.Backfill)` semantics: time 0, titles that are not saved included |
| `readNumbers` | New table `importedChapterNumberEntity (sourceId, mangaId, numberKey)`, primary key all three. The Migrate slice reads it |
| `trackingLinks` | New table `trackingLinkEntity (sourceId, mangaId, tracker, trackerMediaId, createdAtEpochMillis)`, primary key `(sourceId, mangaId, tracker)`. `TitleMarks.tracked()` becomes a real query over it. Stored whether or not a tracker is signed in (Flutter skips a link of a tracker with no account because it has no token to act with; Kotlin has no tracker slice yet and the link is only a pointer) |
| `repos` | `savedRepoEntity` through `SavedRepoRepository.save`, URL normalized by `normalizeRepoUrl` and kept only if `isValidRepoUrl` |
| `extensionIds` | Installed through `SourceInstaller` (6.3) |
| `downloads`, `linkedSources`, `hasCustomCover`, `originalCoverUrl` | Counted and dropped. The reader keeps the raw `linkedSources` JSON of each record in its output so the merge slice can store it without a format change (question 6) |

The migration is `5.sqm` (schema 6) with the two tables; the orchestrator pins the number when the task merges, because another
slice may take 5 first. SQLite 3.18 on Android 8 has no UPSERT, so every write is `INSERT OR IGNORE` or `INSERT OR REPLACE` as in
the existing `.sq` files.

### 4.2 Preference stores

An adapter is a `PreferenceBlob` in `core/preferences`: a Flutter key, its section, `read(): JsonObject?` and
`write(JsonObject)`. It maps the fields Kotlin has and keeps the rest in the retained blob (4.3). Enum names are mapped by name,
with the default for a name this build does not know; the task lists each enum pair.

| Flutter key | Kotlin owner | Mapped fields |
| --- | --- | --- |
| `library_preferences_store_v1` | `LibraryPreferences` | `sortBy`, `descending`, `displayMode`, `gridDensity`, the five `show*Badge`, `progressReadout`. Kept in the blob: `upscaleCovers`, `chapterGrid`, `gridExtentDp`, `gridColumns`, `browseGridScale`, `progressStyle`, `badgeCorners`, `showTrackerScoreBadge`, `showSourceBadge`, `showInLibraryBadge`, `showExtraCardInfo` (the card appearance row is still `todo`). Not exported: `showFilterChips`, `contentType`, `showContinueRail`, `showAllTab` |
| `history_preferences_store_v1` | `HistoryPreferences` | `sortOrder`, `groupByDate`. Kept: `openDownloadedWhenOffline` |
| `library_update_preferences_store_v1` | `LibraryUpdatePreferences` | all eleven fields |
| `search_preferences_store_v1` | `SearchPreferences` | all five fields |
| `nav_layout_store_v1` | `NavLayoutPreferences` | `tabOrder`, `hiddenTabs`, `hideBarOnScroll`, `continueButton`, `confirmExit` (`settings` is More's stored name) |
| `chapter_list_preferences_store_v1` | `ChapterListPreferences` | `hideReadChapters`, `mergeDuplicateChapters`, `pageThumbSize`, `pageThumbAspect` |
| `content_settings_store_v1` | `ContentPreferences`, `LibraryContentPreferences` | `browseRatingActions`, `libraryRatingActions`, `showAdultSources` (only while restricted content is unlocked here). Never read: `unrestrictedUnlocked` (12). Kept: `genreRules`, `similarTagMatching`, `highlightWarningTags` |
| `reading_preferences_store_v1` | `ReaderPreferences` | The whole document. It is byte compatible, so the blob is the document |
| `novel_marks_store_v1` | `NovelMarks` (`novelMarkEntity`) | `titles` (`"ext\|manga"` to marks) merged by id, the newer `updatedAt` wins; `removed` ignored (removals are hard deletes here) |
| every other key | retained blob | Section by the table in 3.4 |

### 4.3 Retained blobs

`RetainedBlobs` is one DataStore string preference (`backup_retained_stores_v1`) holding a JSON object, store key to blob, a few
kilobytes. Restore stores the unmapped part of every blob it meets, and the whole blob of a key with no adapter; a `mergeById`
store with no adapter keeps the blob of the newer `exportedAt`. Export asks each adapter for its fields and lays them over the
retained blob, so a field Kotlin does not know goes back out untouched. When a later slice adds an adapter it reads the retained
blob once through the same `write`. The sanitizing rules of the Flutter registry move with the stores: an App Lock or Parental
Controls blob is forced to disabled when this device has no PIN, and `failedAttempts` and `lockedUntilMillis` are never restored
(12). A retained blob is never applied to anything by this slice.

## 5. Export

`BackupService.export(ExportRequest)` where the request is a set of sections (`BackupSets.Full`, the 13 checkboxes, or
`BackupSets.IcloudSnapshot`: library, categories, history and the user data under the library flag), an optional password and
a destination kind (share, save as, snapshot). Steps:

1. Plan: ask each port for its count (progress needs totals) and the adapters for their blobs.
2. Open `cache/backup/export-<id>.tmp` and write through `GzipSink`: `version`, `exportedAt`, `stores`, then `library`,
   `categories`, `history`, `readChapters`, `readNumbers`, `extensionIds`, `repos`, `trackingLinks`, `boundlessKmp`. Library is
   read from the database in keyset pages of 500 by primary key with the shelves of each page joined in one query; history in
   one pass (at most 3,000 rows); nothing larger than a page is held.
3. With a password, the cipher seals the finished gzip file into a second temp file (the one place a whole file is in memory,
   bounded by the cap in 11).
4. The file is renamed to its final name in the cache and handed to the platform as a path (7.5). A snapshot is written into the
   snapshot directory the same way.
5. Cancelling or failing deletes every temp file. Temp files older than a day are swept at start.

Every section can be written. The state holder tells the reader which groups were written.

## 6. Restore

### 6.1 Sections

The restore dialog lists the 14 sections of the Flutter enum in the Flutter order: Library and Categories, History and Read
Chapters, Extensions and Repos, Downloaded Chapters, Tracker Links, Library Preferences, Appearance, Reading Preferences, Content
Rating Rules, Parental Controls, App Lock, Download Preferences, Library Update Settings, Other Settings. A section is present when
its payload keys hold a non empty array or object, or one of its store keys holds an object; Other Settings is present when the file
has one of the four extra stores or a store key no section owns. A section the file lacks is shown disabled ("Not in this file"). A section this build cannot
apply would be shown disabled ("Not available yet") and never selected; none is that now. The dialog starts with every usable
present section checked and an Everything in this file checkbox, as Flutter does. Choosing sections only narrows a restore.

### 6.2 Order and atomicity

| Step | Section | Unit of atomicity |
| --- | --- | --- |
| 1 | Library and Categories: categories, library, memberships, orders | One SQLite transaction |
| 2 | History and Read Chapters: history, cap and bank, read marks, imported numbers | One SQLite transaction |
| 3 | Tracker Links | One transaction |
| 4 | Every preference section, store by store, then novel marks | One DataStore edit per store, one transaction for the marks |
| 5 | Extensions and Repos: repos in one transaction, then one install per id | Each install is atomic in the installer. Network bound, so last and best effort |
| 6 | Medium fix up for titles still without one | One transaction |

Sections are independent: a section that fails does not stop the next, and the summary lists each result. A transaction that
fails rolls back and its section reports `Failed` with an `AppError.Storage`. There is no rollback across sections; the safety
snapshot (6.8) is the recovery. A SQLDelight transaction is blocking, so a port reads its records as a `Sequence` from the
blocking Okio reader inside the transaction on the io dispatcher, checks cancellation every 500 records, and a cancelled
transaction rolls back.

### 6.3 Conflict rules

Merge, never replace, never delete. A settings blob replaces its store.

| Data | Rule |
| --- | --- |
| Category | Matched by `CategoryNames` (ignoring case and surrounding spaces). A match is only an id remap and changes nothing; no match creates the shelf with its options. A repeated name in the file maps to the first |
| Library title | Key `(sourceId, mangaId)`. Missing: inserted exactly as the file says (added and updated times, pinned, scores, counts), with the maintained columns computed by `SeriesStats.compute`. Present: nothing changes except that the remapped shelves are added to its memberships (never removed), and when that adds one the title's `updatedAt` moves to now. A repeated title in the file behaves as present |
| History row | Key `(sourceId, mangaId, chapterId)`; a row without `chapterId` is skipped. Missing: inserted. Present and the file's `timestamp` is strictly newer: the labels, title, subtitle, chapter number, progress, `isNovel`, `timestamp` and `updatedAt` come from the file, `timeReadMs` is the larger of the two, the local cover and chapter index stay. Otherwise nothing |
| History cap | The table holds at most 3,000 rows, newest first. A local row pushed out by an incoming newer one is banked, as the recorder does. An incoming row that does not make the cap is dropped and not banked, so restoring the same file twice changes nothing (a property test holds this) |
| Read marks, imported numbers | Union |
| Tracking link | Key `(sourceId, mangaId, tracker)`. Missing: inserted. Present: kept, even with another media id |
| Repo | Key the normalized URL. Missing: saved. Present: kept |
| Extension id | Not installed: look through the saved repos, the file's first, for a listing with that id and install it through `SourceInstaller.install`, which applies the host allowlist, the restricted content gate and the checksum. Not found, refused by the gate or failed: counted, each apart |
| Novel mark | Key mark id. Missing: inserted. Present: replaced when the file's `updatedAt` is larger |
| Settings blob | `included`: the mapped fields replace the store and the rest replace the retained blob. `mergeById` with an adapter: merged by that store's rule. Sanitized as in 4.3 and 12 |

### 6.4 Preview and dry run

`BackupService.preview(opened, selection)` is read only and returns a `SectionPreview` per section: `toAdd`, `toUpdate`,
`unchanged`, `unreadable` and a flag for unsupported. It is the pass the dialog's counts come from. The inventory pass of the open step has already
read the whole file, so the gzip trailer and the tokenizer have reached the end. A restore refuses to start on a file whose open or
preview failed. Each port implements `preview` and `merge` from one shared predicate (the key lookups of 6.3), and a property test over
random files and databases asserts that the preview counts equal what `merge` reports and that `merge` then `preview` reports
nothing left to add. The counts are numbers; the sentences ("12 titles, 2 categories to add") are the platform's.

### 6.5 Versions and migration

`version` must be the int 1, as Flutter checks; anything else is refused with "This backup is from a version of Boundless this
build doesn't understand (version N)." (a missing version prints `null`). A Boundless 2 JSON is recognized before this test: its
`version` is 1 to 3, it has no `stores` and no `extensionIds`, and it has a `library` object, a `settings`, `preferences` or
`extensions` object, or history rows with a `manga` object (`isRnBackup`). Shapes older than the current Flutter writer are read
as Dart reads them: integer category ids (before uuids) make the category records unreadable and are skipped, integer `categoryIds`
on a title are dropped, absent fields take their defaults. Kotlin's own evolution is additive under `boundlessKmp.format`
(1 today); a reader ignores unknown keys, so no later Kotlin change needs a new `version`. The SQLite schema has its own numbered
migrations and does not appear in the file.

### 6.6 Partial failure

A record that cannot be read is skipped and counted per section with the first reason; it never aborts the section. The counts
go to the summary and to the `ErrorLog` ("Restore skipped 3 records in library that could not be read. The first problem was
..."), as the release branch does. A storage failure fails the section (6.2). A cancelled restore keeps the sections that finished
and reports the others as not started. A file that is not a backup is `AppError.InvalidInput` with the Flutter sentences: "That
file is not valid JSON.", "That file is not a Boundless backup.", "That file is not a Boundless, Mihon or Paperback backup.".

### 6.7 Progress

`restore(...)` returns a `Flow<RestoreProgress>`: `SectionStarted(id, total)`, `SectionProgress(id, done)` at most every 100 ms,
`SectionFinished(id, SectionResult)` and `Finished(RestoreSummary)`. The state holder turns them into the running sheet of 10.
On cancellation a database section rolls back and the network step stops between installs.

### 6.8 Safety snapshot

Before a restore, when the setting is on (default on), the engine writes a full snapshot (9). If the write fails the flow stops in
`SnapshotFailed` and the reader chooses Continue Anyway or Cancel, exactly as Flutter's dialog. The snapshot is a recovery file
for settings and data, not an undo: titles and history the restore added stay. Snapshots count toward the keep limit and are
pruned even when automatic backup is off.

## 7. Modules and API

### 7.1 Layout

```
core/model         + backup/ (BackupSectionId, BackupSection, BackupSections, BackupSets, BackupOrigin, BackupHeader, BackupCategory,
                   TrackingLink, ReadMarkGroup, SectionPreview, RestorePreview, SectionResult, RestoreSummary, RestoreProgress,
                   BackupScheduleSettings, BackupSchedule, SnapshotNames, FlutterTime)
core/database      + migrations/5.sqm (trackingLinkEntity, importedChapterNumberEntity) and their .sq files
core/preferences   + PreferenceBlob and PreferenceBlobs (adapters), RetainedBlobs, BackupSchedulePreferences
core/tracing       + spans backup.export, backup.preview, backup.restore, backup.auto, backup.import
data/backup  (new) BackupOpener, OpenedBackup, BackupReader, BackupWriter, BackupCipher, ForeignImporter, importers/, json/ (tokenizer)
data/library       + LibraryBackup, HistoryBackup, TrackingLinks (contracts and SQL)
data/sources       + SourcesBackup
data/reader        + NovelMarksBackup
data/testing       + FakeLibraryBackup, FakeHistoryBackup, FakeSourcesBackup, FakePreferenceBlobs, FakeBackupCipher
feature/backup (new) BackupService, AutoBackupRunner, SnapshotStore, BackupViewModel, BackupDirectories
feature/settings   + SettingsRow.Backup, SettingsDestination.Backup
shared             + the new holders in Screens and Services, BackupCipherDelegate bridge, the auto backup bridge
androidApp         + backup/ (screens, pickers, share, worker), strings_backup.xml
apple/Shared/Sources + Features/Backup, Backup/ (cipher, scheduler, pickers)
```

New edges, all downward. `data/backup` uses `core/model`, `core/common`, the JSON library and Okio, and nothing in `data/*`.
`feature/backup` uses `data/backup`, `data/library`, `data/sources`, `data/reader`, `core/preferences`, `core/tracing` and `core/model`;
a feature never uses another feature and a data module never uses another, so this is the one layer that may join them (ADR 0014
placed the update check in `feature/library` for the same reason). `data/testing` keeps its carve out.

### 7.2 `data/backup` (public)

| Contract | Purpose |
| --- | --- |
| `BackupOpener.open(file: Path, password: String?): Outcome<OpenResult>` | Sniffs (3.1), decrypts, converts a foreign file, and returns `Opened(OpenedBackup)` or `PasswordRequired`. A wrong password is `Failure(InvalidInput)` |
| `OpenedBackup` | `origin: BackupOrigin`, `header`, `notes: List<String>`, `inventory(): BackupInventory` (which sections, how many records, found by one skipping pass), `reader(): BackupReader`, `close()` |
| `BackupReader` | Each call starts a fresh pass over the canonical stream: `categories(): List<BackupCategory>`, `library(): Sequence<LibraryEntry>`, `history(): Sequence<HistoryRecord>`, `readMarks(): Sequence<ReadMarkGroup>`, `importedNumbers()`, `trackingLinks()`, `repos(): List<SavedRepo>`, `extensionIds()`, `stores(): Map<String, JsonObject>`, `historyBankedMs()`, `downloadCount()`. A `ReadReport` counts what it skipped |
| `BackupWriter` | `create(target: Path, cipher: BackupCipher?, password: String?)`, then `header`, `stores`, one method per section taking a `Sequence`, `finish()`. Writes the key order of 5. Foreign converters use it too |
| `BackupCipher` | `seal(plain: Path, target: Path, password: String): Outcome<Unit>` and `open(file: Path, target: Path, password: String): Outcome<Unit>`. File to file, so Swift does not copy byte arrays through the bridge |
| `ForeignImporter` | `origin`, `claims(probe: ImportProbe): Boolean`, `convert(input: ImportInput, out: BackupWriter, report: ImportReport): Outcome<Unit>`. 8.1 |

The pull tokenizer (`json/`) is common code over `BufferedSource`: `kotlinx-serialization-json-okio` only streams a top level array,
and the payload is an object of arrays, so a tokenizer of about 250 lines is written and tested against `parseToJsonElement` on
random documents. It yields one `JsonElement` per array element and skips what a pass does not want without building it.

### 7.3 Ports in the data modules

Names are fixed, parameters indicative. Each returns `Outcome`, never throws, rethrows `CancellationException`.

| Port | Owner | Methods |
| --- | --- | --- |
| `LibraryBackup` | `data/library` | `export(): Flow<List<BackupLibraryPage>>` (entries with their shelf ids, categories with `manualOrder`), `preview(categories, library: Sequence<LibraryEntry>)`, `merge(categories, library, onProgress): LibraryMerge` (counts, id remap), `fillMedium(Map<String, SourceMedium>)` |
| `HistoryBackup` | `data/library` | `export`, `preview`, `merge(history, readMarks, importedNumbers, bankedMs)` with the rules of 6.3, `bankedMs()` |
| `TrackingLinks` | `data/library` | `observe`, `forTitle`, `export`, `preview`, `merge`; backs `TitleMarks.tracked()` |
| `SourcesBackup` | `data/sources` | `snapshot(): (repos, installedIds)`, `preview(repos, ids)`, `restoreRepos(repos)`, `install(ids, onProgress): InstallCounts` |
| `NovelMarksBackup` | `data/reader` | `export(): Sequence<NovelMarkRecord>`, `merge(marks)` by id and `updatedAt` |
| `PreferenceBlobs` | `core/preferences` | `all(): List<PreferenceBlob>`, `blobFor(key)`, `RetainedBlobs` |

### 7.4 `feature/backup`

`BackupService` (public): `export`, `open`, `preview`, `restore`, and the `SectionHandler`s (internal) that wrap the ports and
apply 6.2. `SnapshotStore` lists, reads, deletes and prunes the snapshot directory. `AutoBackupRunner.runIfDue()` and
`runNow()` write a snapshot and prune. `BackupViewModel` is the state holder of the page (10). `BackupDirectories(cache, snapshots)`
is bound by each platform module. The restore engine never knows a platform.

### 7.5 Platform seams

| Seam | Shared side | Android | Apple |
| --- | --- | --- | --- |
| Pick a file to import | The view copies the pick to `cache/backup/in-<id>` and sends `FilePicked(path)` | `OpenDocument` (any MIME), copy through `ContentResolver` | `UIDocumentPickerViewController` with `asCopy: true`; `NSOpenPanel` then copy |
| Save or share an export | State field `request = SaveFile(path, name)` or `ShareFile(path)`, cleared by `RequestHandled(id)` | `CreateDocument` then copy out; `ACTION_SEND` through a `FileProvider` | `fileExporter` or `UIActivityViewController` (iPad popover anchored to the row); `NSSavePanel`, `NSSharingServicePicker` |
| Cipher | `BackupCipher` | JCA: `PBKDF2WithHmacSHA256` (API 26, the minimum) and `AES/GCM/NoPadding`, in Kotlin | `BackupCipherDelegate` (callbacks, paths) implemented in Swift with CommonCrypto PBKDF2 and CryptoKit `AES.GCM`, handed to `BoundlessApple.start` |
| Background | `BackupSchedule.plan`, `AutoBackupRunner` | Unique periodic WorkManager work `auto-backup` | `BGProcessingTaskRequest` `moe.boundless.kmp.auto-backup`; Mac: launch only |
| Failure notice | `ErrorLog` and a `UserMessage` | A notification on the existing updates channel module | `UNUserNotificationCenter` |
| Directories | `BackupDirectories` | `cacheDir`, `filesDir/AutoBackups` | caches directory, `Application Support/AutoBackups` |

### 7.6 Koin

`backupDataModule` (data/backup) and `backupFeatureModule` (feature/backup) are listed after the library modules in both roots. Each
importer has its own module file included by `backupDataModule`, and each port its own file included by its data module's, one
owner each. The platform modules bind `BackupCipher` and `BackupDirectories`. The Android worker is built by WorkManager, so it
asks Koin for `AutoBackupRunner` and the `ErrorLog`: one more named caller of Koin outside a module definition, listed in
ARCHITECTURE.md by the integration task. Apple reaches the runner through `Services`.

## 8. Foreign imports

### 8.1 One interface, one canonical file

A `ForeignImporter` reads its input and writes the canonical payload (3.2) through `BackupWriter` into a temp file, then
`BackupOpener` returns that file as an ordinary opened backup with `origin` and `importSource` set. The sections dialog, the
preview, the restore rules, the cap and the summary are therefore identical for every origin, and a converter test is a golden JSON
comparison. A converter streams its input but holds its output records (a foreign library is tens of thousands at most, about
15 MB per 10,000 titles) and writes at the end. `notes` carry what the file held that has no home here ("12 bookmarked chapters"),
shown on the result sheet and logged at info level. A converter never touches the database.

Titles are filed under placeholder sources no installed source has: `mihon-<64 bit id>` and `paperback-<lower cased source id>`
(characters outside `a-z0-9._-` become `_`). The Library shows them, the update check counts them as skipped (source missing), and
a title opens only after the Migrate slice moves it. The import screen says so in one sentence.

### 8.2 Mihon (`.tachibk`, task `import-mihon`)

Gzipped protobuf `Backup`. A streaming wire reader replaces `proto_reader.dart`: varint, fixed32, fixed64 and length delimited
fields, last value wins for scalars, repeated fields in wire order, packed and unpacked varints, nested messages parsed on demand,
"not a backup" as a `FormatException`-equivalent. Because Mihon writes manga (field 1) before categories (2) and sources (101), the
converter makes two passes over the inflated stream: categories and sources first (`order` keys the category a title is in), then
one manga message at a time. Field numbers and the defaults (a missing `favorite` is true) follow Mihon's models as in the Dart
file: manga source 1, url 2, title 3, artist 4, author 5, genres 7, status 8, thumbnail 9, date added 13, chapters 16, category
orders 17, tracking 18, favorite 100, history 104; chapter url 1, name 2, read 4, bookmark 5, last page 6, number 9 (float);
tracker 1, media id 3 or 100. It keeps the Dart rules: the Local source skipped, a title listed twice merged, cleared history time
moved onto the newest remaining row, tracker links only for known trackers, a note per thing dropped (bookmarks, page positions,
extension repos, app and source preferences). It does not produce the release branch's import hints.

### 8.3 Paperback (`.pas4`, task `import-paperback`)

A ZIP of JSON dictionaries read with `FileSystem.openZip`, one entry at a time, never the archive as bytes. The entries are
`__LIBRARY_MANGA_V4`, `__SOURCE_MANGA_V4`, `__MANGA_INFO_V4`, `__CHAPTER_V4` and `__CHAPTER_PROGRESS_MARKER_V4-N` shards, times in
seconds since 2001-01-01 UTC. The chapter entry (about 10 MB in a real archive) is streamed with the tokenizer and reduced to
the three fields a marker needs (`chapterId`, `chapNum`, `name` and the owning title), so memory is a compact table and not a tree.
An entry over 256 MB expanded is refused. The Dart rules are kept: one history row per title (the chapter read last), hidden markers
stay read but leave history, `hentai` becomes `restricted`, genre tag groups `genres`, `tags` and `content`, secondary sources
become `linkedSources` (written to the file, dropped by restore), tabs become categories `paperback-tab-<id>` ordered by `sortOrder`.

### 8.4 Boundless 2 (React Native) (tasks `import-rn`, `import-rn-settings`)

Two file inputs: a Boundless 2 backup JSON (versions 1 to 3) and its iCloud `library-snapshot.json` (version 1, no `exportedAt`,
brought to backup layout by `rnSnapshotToBackup`). Both are read as a JSON tree under a 64 MB cap: Boundless 2 wrote them from
memory. The converter ports `convertRnBackup`: categories `rn-<id>`, library entries, history, progress as read chapters, repos
and extension ids (its bundled Komga maps to the `boundless.moe/repo` repository when it was used), downloads, tracker links, and
the settings it turns into the Flutter blobs of 3.4. The second task owns the settings half (about 300 lines of enum and default
mapping) so each task is one session. The Flutter `RnImporter` also reads the old app's sandbox (its SQLite file, AsyncStorage
and Keychain) on the first launch after an in place update. That cannot happen here: the Kotlin apps are `moe.boundless.kmp` and
cannot see another bundle id's container. If the Kotlin app ever ships over the Flutter bundle id, that reader is an Apple only
task on top of `convertRnBackup`.

## 9. Auto backup and snapshots

`BackupScheduleSettings` (core/model, kept by `BackupSchedulePreferences`): `enabled` (false), `intervalHours` (24; offered 6, 12,
24, 48, 72, 168, 720), `keepCount` (5; offered 3, 5, 10, 20, 30 and 0 for unlimited), `safetySnapshot` (true), `lastAtEpochMillis`.
A stored value outside the offered lists stays selectable. `BackupSchedule` (core/model, pure) holds `isDue` (enabled and never
run, or the last run at least the interval ago, or the clock moved back) and `plan(settings)` (a `SchedulePlan` with no network or
unmetered constraint).

A snapshot is a full backup (every section), never encrypted (nobody is there to type a password and a stored one defeats it),
named `boundless-auto-backup-<UTC yyyy-MM-ddTHH-mm-ss-SSS>.boundlessbk`, written to a temp name and renamed so a crash leaves no
truncated snapshot. Flutter's pattern is the same without the zone; UTC keeps the name order chronological across a clock change.
`SnapshotNames.filesToPrune(names, keep)` is the Dart `filesToPrune`: only own files count, the oldest beyond `keep` go, 0 prunes
nothing. The directory is app private. A failed write goes to the `ErrorLog`, posts "Automatic Backup Failed" and is tried again at
the next due check.

Triggers: the launch check (15 seconds after start, when `isDue`), the Android periodic work (`requiresBatteryNotLow` and
`requiresStorageNotLow`, not network), the iOS processing task (no external power requirement, rescheduled by its own handler). It
does not stop for Battery Saver or Low Power Mode: it is local file work of a second or two. The three triggers share the runner,
which takes a lock so two never write at once.

## 10. Screens

One page, **More > Backup and restore** (`SettingsRow.Backup`, `SettingsDestination.Backup`), one holder (`BackupViewModel`) with
one state: `schedule`, `snapshots` (loading, empty, list), `flow` (a sealed state of the current operation), `request` (a platform
request) and `message`. The sentences the holder authors are `UserMessage` English, like the update check; every other string is a
platform resource.

| Screen | Content and events |
| --- | --- |
| Backup page | Section Backup: Export Backup, Import Backup (subtitle: Boundless, Mihon, Paperback), Save to Files. Section Automatic Backups: Auto Backup switch, Back Up Every, Backups Kept, Last Backup, Safety Snapshot Before Restore. Section Snapshot History: the newest first with date and size, tap restores, long press deletes (confirm). Footnotes of the Flutter screen, adjusted to this build |
| Export dialog | A checkbox per group (13) and Everything; Export is disabled with none; then "Password Protect This Backup?" with an optional field (empty means no password), Cancel and Continue |
| Password prompt (decrypt) | "Enter Backup Password", a field, Cancel and Unlock. Derivation runs off the main thread with a spinner. A wrong password keeps the prompt open with the Flutter sentence |
| Restore sections dialog | The 14 sections with live counts, disabled when absent or unavailable, Everything checkbox, the merge note and (when on) the snapshot note, Cancel and Import or Restore. The title says "Import from Mihon" when `importSource` is set |
| Running and result sheet | A row per section with a spinner, a check or a warning, a Cancel button, then the summary: counts added, failed records, installs, skipped notes. Replaces Flutter's busy spinner and snackbar |

**Compose.** The page is a `LazyColumn` with stable keys (`row:<id>`, `snapshot:<fileName>`) and content types; the dialogs are
`AlertDialog`s reading the state; the pickers are `rememberLauncherForActivityResult` calls the page makes when `request` is set and
clears with `RequestHandled`; long press is `combinedClickable`. Every interactive element has a `Modifier.tag` in `BackupTags.kt`.

**SwiftUI.** A `List` in the Settings stack with `Section`s, `.alert` for confirmations, `.sheet` for the sections dialog and the
running sheet, `.fileExporter` and `.fileImporter` (or the UIKit controllers where `asCopy` is needed) driven by `request`, a
`contextMenu` and a swipe action for delete. Liquid Glass only through the DesignSystem helpers. Every control has an
accessibility identifier in `BackupTags.swift`. On the Mac the page is a pushed settings page with the same sheets.

## 11. Performance and memory

Sizes are estimates until the scale test measures them: a library record is about 600 bytes of indented JSON, a history record
about 500, so 10,000 titles and 3,000 history rows are about 7.5 MB of text, about 1 MB gzipped.

| What | Budget (JVM host, scaled for a phone by `scaledBudget`) | How |
| --- | --- | --- |
| Export, 10,000 titles and 3,000 history rows | 1.5 s, peak extra heap under 24 MB | Pages of 500, `GzipSink`, no tree |
| Preview of the same file | 1 s | One pass, key lookups from one `savedKeys` set (about 1 MB) |
| Restore into an empty database | 3 s | One transaction per section, 500 record batches |
| Restore of a file already present | 1.5 s | The same, all lookups hit |
| Mihon backup, 3,000 titles, 240,000 chapters | 10 s, heap under 48 MB | One manga message at a time, two passes |
| Paperback archive, 30 MB of JSON | 8 s, heap under 64 MB | One entry at a time, compact chapter table |
| Password derivation | Off the main thread | PBKDF2 at 100,000 rounds is 100 to 400 ms on a phone |

Rules: no `String` of the whole payload, no `ByteArray` of a whole file except the cipher's, bounded by a 256 MB container cap and a
256 MB expanded cap, a 250,000 record cap per array, a 1 MB cap per string; progress is throttled to 100 ms; all file and database
work runs on `DispatcherProvider.io` and parsing on `default`; a restore holds one write transaction per section, so readers (the
Library tab) are not blocked in WAL mode. A pull tokenizer pass of 8 MB costs about 100 to 200 ms, so reading the file three times
(inventory, preview, restore) is about half a second and buys the early failure.

## 12. Security

- **A backup holds no secret.** The payload has the library, history, settings blobs, repo URLs and source ids. Tracker tokens
  live in Supabase in Flutter (`tracker_accounts`) and in the `SecretStore` here; source logins, cookies and per source settings
  (a Komga server and its credentials) are never exported, and the app lock and parental PIN hashes are not in their blobs. A
  restored Komga source needs its settings entered again; the summary says so.
- **A backup file is untrusted input.** It may come from anyone. Size caps and the early failure above bound a hostile file.
  Repos it lists are added as URLs; sources are installed only through `SourceInstaller`, so the allowlist, the restricted content
  gate and the checksum apply, and the dialog names how many repositories and sources a restore will fetch before the reader
  confirms. No code in a backup is ever run.
- **A backup cannot unlock anything.** `unrestrictedUnlocked` is an entitlement of the account and is never read from a file;
  `showAdultSources` applies only while it is unlocked here. App Lock and Parental Controls are forced off without a local PIN
  (as Flutter), and `failedAttempts` and `lockedUntilMillis` are never restored, so a file cannot lock a reader out or leave a
  lockout timer behind.
- **Encryption** is the Flutter container (3.1). The 100,000 PBKDF2 rounds are below today's advice but the container has no
  field to say otherwise, so they stay for compatibility. Snapshots and share temp files are in app private storage; share files
  are deleted after the share completes and swept at start. The password is never stored or logged.
- **Privacy.** A backup holds reading history, which is personal. Nothing leaves the device except through the share sheet or a
  folder the reader chose, and the only network use is installing sources.

## 13. Test plan

All shared tests are `kotlin.test` with fakes, run on the JVM and (common ones) natively; SQL backed tests are `jvmTest`; the
gates are the CONTEXT-PACK ones. A test name is plain words.

**Ported Dart tests.** `backup_service_test` (container round trip, gzip magic, legacy JSON, encrypt and decrypt, wrong password,
truncated file, unencrypted never read as encrypted, preview skips malformed records), `backup_sections_test` (`sectionsPresent`,
filtering, unknown keys in Other, no mutation), `backup_category_options_test`, `auto_backup_prune_test`,
`foreign_backup_test`, `foreign_import_restore_test`, `mihon_backup_converter_test`, `paperback_archive_converter_test`,
`proto_reader_test`, `rn_backup_converter_test`.

**Golden files from the real Flutter format.** The owner generates them once; nobody runs the Flutter app in this slice. A Dart
test `test/golden/generate_backup_goldens_test.dart` (tagged `golden`, in the Flutter repo, run by the owner with `flutter test`
selecting that tag) does:

1. Seed the singletons with one deterministic fixture of 12 titles: colons in a manga id, null optionals, a pinned title, three
   categories (one with `manualOrder`, one `deleted`), history with a null `chapterId`, a novel, UTC and local timestamps with
   three and six fractional digits, titles with emoji, CJK, right to left text and U+2028.
2. Call `buildBackupPayload(include: const BackupIncludeOptions(), appTheme: AppTheme())`, set `exportedAt` to a constant, and
   write `full.boundlessbk` (`encodeBackupPayload`), `legacy.json` (plain `jsonEncode`), `icloud.json` (the
   `icloudSnapshot` options) and `encrypted.boundlessbk` (`encryptBackupPayloadBytes` over the same gzip bytes, password
   `correct horse battery staple`), plus `encrypted.gz` (the gzip bytes it must decrypt to).
3. Build the foreign inputs from one logical fixture with the existing test helpers (`proto_writer.dart` for `.tachibk`, the
   `archive` package for `.pas4`, a literal for Boundless 2 v3 and its snapshot) and write them with the converter outputs
   (`expected-mihon.json`, `expected-paperback.json`, `expected-rn.json`, `exportedAt` blanked).
4. `scripts/golden-to-kotlin.sh` turns each file into a base64 constant in `data/backup/src/commonTest/.../GoldenFiles.kt`, so
   every target reads them without resources. Regenerate only when the Flutter format changes.

Kotlin asserts for each golden: the reader yields the fixture's counts and every field; the container sniffer names the origin;
`encrypted.boundlessbk` decrypts to the bytes of `encrypted.gz`; each converter's output equals its `expected-*.json` after key
sorting; and the Kotlin writer's output has, for every record, the same key set and JSON kind per key as the golden record (the
shape Dart's `fromJson` needs). The reverse direction is a second owner step: the integration task writes
`build/golden-out/kmp-export.boundlessbk` and `kmp-export-encrypted.boundlessbk`, and a Dart test
`test/golden/restore_kmp_export_test.dart` runs `parseBackupBytes` and `restoreBackup` over them and checks the counts. Until the
goldens exist the tasks use a hand written provisional fixture with the same shape (version 1), and the integration task swaps in
the real ones. The existing `DartBackup` fixture is corrected the same way and `FlutterBackupMappingTest` is re-pointed to the
production importer.

**Property tests** (seeded `kotlin.random.Random`, 200 iterations, the seed printed on failure, no new dependency):

1. Tokenizer: for random JSON (unicode, escapes, deep nesting, long strings, numbers), the tokenizer's tree equals `parseToJsonElement`.
2. Writer then reader is the identity on random documents (null placement, 6 digit times, integer fields, `Long` extremes).
3. Seal then open is the identity; a wrong password and any flipped bit fail; the sniffer never calls a gzip or JSON file encrypted.
4. Export, restore into an empty database, export again: equal documents apart from `exportedAt`.
5. Restore twice equals restore once, for library, categories, history, bank, marks and links.
6. Preview counts equal the counts `merge` reports, and a preview after a merge reports nothing to add.
7. History merge is order independent for rows with distinct timestamps; restoring A then B equals B then A.
8. Restoring a subset of sections and then the rest equals restoring all.
9. Damage a valid file (drop a field, change a type, truncate, null a required text): nothing throws, the damaged records are
   counted and the others restore.
10. A snapshot name list: pruning never selects a file that is not own and always keeps the newest `keep`.

**Over the real graph** (`integration`): export from a seeded graph and restore into an empty one, compared through the
repositories; 10,000 titles and 3,000 history rows against the budgets of 11 with a counting driver; a restore that is cancelled
half way leaves each section whole or untouched; a failing section does not stop the next.

## 14. The work

### 14.1 The tasks

Eighteen tasks, each owning disjoint paths. `Review` is `yes` where the task writes shared logic (the orchestrator reviews it
before the merge) and `no` where it is mechanical. The frozen files are the same as library 17.1 and change only by the orchestrator
or the skeleton task. Every wiring file a task fills exists, empty, from `backup-skeleton`. Dart paths are relative to
a local checkout. The briefs are in a local checkout.

| Id | Task | Kind | Depends on | Review |
| --- | --- | --- | --- | --- |
| `backup-skeleton` | Modules `data/backup` and `feature/backup`, build files, `settings.gradle.kts`, spans, empty Koin module files, `BackupDirectories` | shared | none | no |
| `backup-model` | `core/model/backup`: sections registry, records, results, schedule rule, snapshot names, `FlutterTime` | shared | skeleton | yes |
| `backup-container` | Sniffing, gzip, the encrypted container, `BackupCipher` seam, the Android and JVM cipher, test vectors from Dart | shared | skeleton | yes |
| `backup-json` | The pull tokenizer, `BackupReader`, `BackupWriter`, record mapping with Dart's strictness | shared | model | yes |
| `library-backup-library` | `LibraryBackup`: categories and library export, preview, merge, medium fill up | shared | model | yes |
| `library-backup-history` | Migration 5, `HistoryBackup`, `TrackingLinks`, real `TitleMarks.tracked` | shared | library-backup-library | yes |
| `sources-backup` | `SourcesBackup`: repos, installed ids, install through the installer | shared | model | yes |
| `stores-backup` | `PreferenceBlobs` adapters, `RetainedBlobs`, `BackupSchedulePreferences`, `NovelMarksBackup` | shared | model | yes |
| `backup-engine` | `BackupService`: export, open, preview, restore, sections, safety snapshot, progress | shared | json, container, library-backup-library, library-backup-history, sources-backup, stores-backup | yes |
| `backup-auto` | `SnapshotStore`, `AutoBackupRunner`, prune, lock, failure path | shared | engine | yes |
| `backup-screen-state` | `BackupViewModel`, state, events, the More hub row, Koin | shared | engine, auto | yes |
| `import-mihon` | Protobuf wire reader and the Mihon converter | shared | json, container | yes |
| `import-paperback` | Zip entries, streaming chapter table, the Paperback converter | shared | json, container | yes |
| `import-rn` | Boundless 2 backup and snapshot detection and the library half of the converter | shared | json | yes |
| `import-rn-settings` | The settings half of the Boundless 2 converter | shared | import-rn, stores-backup | yes |
| `android-backup` | Compose screens, pickers, share, WorkManager worker, launch check, manifest provider | android-ui | screen-state, auto, container | no |
| `apple-backup` | SwiftUI screens, pickers, CryptoKit cipher, BGProcessingTask, `project.yml`, bridges | apple-ui | screen-state, auto, container | no |
| `backup-integration` | Real graph flows, scale test, goldens, corrected fixture, docs, proguard | shared | all | no |

### 14.2 Waves

At most two worktrees at a time, for the reason of library 17.2 (16 GB of RAM, one Gradle process per worktree). The baseline
commit, the worktree commands, the Gradle prefix and the heavy build lock are library 17.2 and 17.3 unchanged. Rules every task
follows are library 17.5, plus: a port task writes its own fake in `data/testing` (a new file, existing fakes untouched), and a
task that needs a frozen file asks the orchestrator.

| Wave | Tasks | Why together |
| --- | --- | --- |
| 1 | `backup-skeleton` | Everything needs the modules |
| 2 | `backup-model`, `backup-container` | Pure types and the container, independent |
| 3 | `backup-json`, `library-backup-library` | The codec and the first port, independent |
| 4 | `library-backup-history`, `sources-backup` | History and links over the library port; sources |
| 5 | `stores-backup`, `import-mihon` | Preferences and the first importer |
| 6 | `backup-engine`, `import-paperback` | The engine needs waves 2 to 5 |
| 7 | `backup-auto`, `import-rn` | Snapshots over the engine; the RN library half |
| 8 | `backup-screen-state`, `import-rn-settings` | The holder; the RN settings half |
| 9 | `android-backup`, `apple-backup` | The screens, after the holder is merged |
| 10 | `backup-integration` | Flows, scale, goldens, documents |

`apple-backup` builds the umbrella framework and the app (library 17.3 lines 3 and 4); `android-backup` runs the heavy compile with
`-PcomposeReports=true` and both gate scripts. The orchestrator tests devices.

## 15. Deviations from the Flutter app

1. **Read marks are exported** (`readChapters`, `readNumbers`). Flutter reads them and never writes them (3.6).
2. **A new shelf keeps the file's id** when it is uuid shaped; Flutter mints a new one.
3. **A `deleted` category is dropped**; Flutter would create it.
4. **A restore section is atomic**; Flutter only skips bad records. Failures are counted and logged (as the release branch does).
5. **Every known store belongs to one section**, so the export groups and the restore sections match; Flutter files most
   preference stores under Other Settings on restore.
6. **The preview counts distinct titles**; Flutter counts a title listed twice twice.
7. **Tracking links are stored without a signed in tracker** and restored with the local sections; Flutter skips them and restores them after the network steps.
8. **`unrestrictedUnlocked` is never restored; `failedAttempts` and `lockedUntilMillis` are never restored.**
9. **Snapshots are atomic, UTC named and app private**, and run in the background as well as at launch; Flutter writes at launch,
   into Documents, with a local time name.
10. **The history cap does not double count on a second restore** (6.3).
11. **Downloads are restored by queuing them again**, as Flutter does; a chapter of a source that is not installed is skipped.
12. **The file is compact JSON with UTC times**; Flutter indents and writes local times without a zone. Both read.
13. **A running sheet and a result sheet** replace the busy spinner and the snackbar.
14. **Import hints, the placed map, twins, import undo and linked source folding** of the release branch are not ported.

## 16. Open questions

1. **Flutter never exports read marks (3.6).** A Flutter backup restored in Kotlin has no read marks, and restored in Flutter
   neither. *Recommended:* the owner adds a `readChapters` block to `buildBackupPayload` in the Flutter app (the restore side is
   there), and Kotlin does not guess marks from history. Until then migrating readers lose read state, which cloud sync may still hold.
2. **Which Flutter tree is the reference for imports?** Master has plain converters; the release worktree adds a planner, a placed
   map, undo and id repair. *Recommended:* port master's converters now. The planner feeds Library Migration, which is `todo`;
   port it with that slice.
3. **Boundless 2's sandbox cannot be read** by `moe.boundless.kmp`. *Recommended:* file based import only (8.4).
4. **Password normalization.** Flutter derives from the raw UTF-8 bytes; a composed and a decomposed character differ. *Recommended:*
   try as typed, then once more NFC normalized if that differs, which is harmless and recovers a mismatch between keyboards.
5. **PBKDF2 at 100,000 rounds** cannot be raised without a field the container lacks. *Recommended:* keep; revisit only with a new
   container Flutter also reads.
6. **`linkedSources`.** Dropping them loses the alternative sources of a merged title on a Flutter to Kotlin to Flutter trip.
   *Recommended:* the merge slice adds a nullable `linkedSourcesJson` column and the importer stores the raw JSON the reader
   already keeps.
7. **Open a `.boundlessbk` from the Files app or a mail attachment** (an exported UTI, an intent filter). *Recommended:* later, as a
   link into the same `FilePicked` event; this slice only registers the type for the picker's filter.
8. **Retained `mergeById` blobs** keep the newer file's copy, which can drop an older file's entries. *Recommended:* accept until
   the owning slice lands; those stores hold bookmarks, replace rules and title overrides.

## 17. Integration checklist (orchestrator, after the tasks)

1. `./gradlew check` for every module touched, the Android host tests, `:shared:macosArm64Test`, and the Swift tests.
2. A backup the owner made with the Flutter app (plain and encrypted) restores in Kotlin on the Honor phone and the iPhone simulator
   with the counts the Flutter preview showed; a Kotlin export restores in Flutter, plain and encrypted (the Dart test of 13).
3. The two real foreign files the owner keeps in Downloads (a Mihon `.tachibk`, a Paperback `.pas4`) import, with times and memory
   read on the Honor phone.
4. 10,000 titles: export, preview and restore times and peak memory on the Honor phone and an iPhone, against 11.
5. A truncated file, a wrong password, a file from a newer version, a text file renamed `.boundlessbk`, a 300 MB file: each is a
   clear message and writes nothing.
6. Auto backup: the Android periodic work run from the system's job tools, the iOS processing task from Xcode's simulate command, the
   launch check, pruning to the keep count, a full disk (the failure notice), and a restore from a snapshot.
7. Share and Save to Files on Android (a cloud provider as the target), iPhone, iPad (the popover anchor) and Mac.
8. The restore dialog with VoiceOver and TalkBack, Dynamic Type at the largest size and a narrow window.
