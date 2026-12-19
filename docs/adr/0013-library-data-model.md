# 0013. Library data model

Status: accepted

## Context

The Flutter app keeps the library, the categories, the read chapters and the history as four JSON blobs that are rewritten
whole on every change. Its backup file is the same four lists. A 10,000 title library with 500 chapters read in each is five
million chapter ids in memory, and a progress tick every few seconds re-encodes history. The rebuild needs lists that page,
counts that never scan, bulk edits that are one write, and a stored shape that a later importer maps from a backup record
without a redesign (ADR 0003, ADR 0008).

## Decision

**Keys are the Flutter keys, unchanged.** A title is `sourceId` plus `mangaId` (the Flutter `extensionId` and `mangaId`), a
chapter adds `chapterId`, a category is a client generated uuid. Nothing is normalized or renumbered, so one backup record is one
row. The Library's list key is `sourceId:mangaId`, split on the first colon.

**Eight tables in migration 3** (design section 7):

| Table | One row per | Flutter source |
| --- | --- | --- |
| `libraryEntryEntity` | saved title | `LibraryItem` |
| `libraryCategoryEntity` | shelf | `Category` |
| `libraryEntryCategoryEntity` | title on a shelf, with its place in the shelf's own order | `LibraryItem.categoryIds`, `Category.manualOrder` |
| `readChapterEntity` | finished chapter of any title | `readChapters` |
| `readingHistoryEntity` | opened chapter, capped at 3000 | `HistoryEntry` |
| `historyBankEntity` | at most one row, the reading time of removed rows | `HistoryStore._evictedTimeMs` |
| `releaseEstimateEntity` | saved title with a cadence estimate | `ReleaseCadenceEstimate` |
| `libraryUpdateStatusEntity` | the last update check (one row) | `LibraryUpdateStatusStore` |

**Counts are maintained, never aggregated.** The entry row carries `readCount`, `unreadCount`, `lastReadAtEpochMillis` and
`progressPermille`. The code that writes a read mark, a history row or a chapter total refreshes them in the same transaction
(`SeriesStats`), so a list query reads a column and no query counts read marks. The pure rules that compute them are in
`core/model` (`LibraryStats`, `ChapterCounts`) and are the only place they are written down.

**Read marks are one row per chapter**, not a list per title. Marking a chapter writes one row, reading a series is a range of
the primary key, and the cost of an operation is proportional to the series, never to the library. Alternatives considered: a
JSON array per title (a read modify write of up to 500 ids on every chapter, and no way to count without parsing) and keeping
the Flutter map in memory (about 350 MB at the stated size). A mark has a read time, zero for a mark that was imported.

**Every sort is an index; pages are keyset pages.** Eight composite indexes end in the tie break `(titleKey, sourceId, mangaId)`,
so a page is one range scan of one index in either direction. Columns an index sorts on are never NULL (the chapter total is
-1 until a source reports one, the tracker score -1, a time 0), because a comparison with NULL ends a keyset page. A page is
built by `LibraryPageSql` from closed enums, because a SQLDelight `.sq` file cannot choose its `ORDER BY`; every identifier in
the text comes from an enum and every value is bound. Pinned titles come from a partial index and lead the first page. An
ordering with no index (random, reading progress with unknown totals sunk, a shelf's own order) is made in memory from a light
key list and paged by position. Ties break in the direction of the sort so that one index serves both directions.

**Hard deletes now.** Removing a title or a category deletes its rows and its children in one transaction. Account sync
needs tombstones, and that slice adds its own table for them; the clocks it compares (`updatedAtEpochMillis`) are already here.

**Foreign keys are declared and never relied on.** A platform that turns `PRAGMA foreign_keys` on catches a bug as a refused
write; no code needs a cascade, so a platform that leaves them off behaves the same. Journal mode `WAL` and `synchronous=NORMAL`
(ADR 0008) are applied by the platform drivers and checked by a test (task `storage-setup`).

## Consequences

- The importer of the backup slice is a mapping: the table in design section 7.6 gives every field. What is not stored (custom
  covers, linked sources, imported chapter numbers, tags, safety levels) comes with the slice that owns it, as a new migration.
- Ten thousand titles with the read marks of a heavy reader cost a few hundred megabytes of disk and a few kilobytes of memory.
  Disk is the price of the speed, as it is in Mihon, whose chapters table holds every chapter of the library.
- Eight sort indexes make a write that moves a sort column cost eight index updates. The history tick, the one write that
  repeats, moves one (`lastRead`; progress has no index).
- A write path that forgets `SeriesStats.refresh` leaves a stale count. Every writer is in `data/library`, and the budget and
  consistency tests recompute from the marks and compare.
- Category names are unique ignoring case by a unique index on `nameKey`, as the Flutter store enforced in code.
- The database failures a screen can see are `AppError.Storage`, the nearest kind; its sentence is written for the reader.
