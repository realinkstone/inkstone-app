# Merged Catalogue

Plan, 2026-11-25, for 3.6.0. One view over the titles every installed source offers, with the same work from several sources shown
once, and a title page that shows the other sources holding it and, on request, the chapters of all of them.

## 1. Limits that shape it

- A source cannot list its whole catalogue in one call. It has feeds (recent, popular, latest...) with a cursor and a search. The
  catalogue is therefore what the app has read: pages of feeds a background crawl walks to their end, search results, browse pages
  the reader scrolled. Counts are "titles seen", never claimed to be the source's total.
- Every request goes through the source's rate lane and the 6 engine cap. The crawl never bypasses a paused lane, runs at most 2
  sources at a time, waits at least 1.2 s between a source's pages, and runs only while the app is in front: an activity is started
  on Android, a scene is not in the background on Apple (inactive counts: Control Center, a Face ID prompt), the window is not
  minimized on Desktop. A process started for a download, a push or a background task has no screen and builds nothing. A failing
  source is retried later (1 min, 5, 30, 2 h, 12 h) and never dropped.
- Ids are per source and opaque. Matching is by title only. A false merge (two works shown as one) is worse than a missed one (one
  work shown twice), so matching uses the strict `sameBook` rule of Merge Duplicates: same folded words, same sequel, numbers,
  editions and novel tag, at least 3 code points. Fuzzy scores (`titleSimilarity`) are never used to merge.
- Content rules apply per source and per title before merging. A locked source is never fetched or shown; a hidden title is left out;
  a blurred one stays blurred.

## 2. Data

`catalogTitleEntity` (migration 18), a cache, not backed up and not synced:

| column | |
| --- | --- |
| sourceId, mangaId | primary key |
| title, image, headersJson | the card |
| medium | 'comics', 'novel' or NULL when the source holds both and the title did not say |
| chapterCount, status, contentRating, tagsJson | as the source gave them |
| groupKey | the match key (section 3); indexed, and with sourceId |
| sortKey | folded title for A to Z |
| latestRank, popularRank | position in the source's latest or lead feed when last fetched, NULL otherwise |
| seenAtEpochMillis | last time any page returned it |

Migration 19 adds two tables:

- `catalogTagEntity` (sourceId, mangaId, tag, label): one row per tag of a title, written in the transaction of the title and
  replaced with it. `tag` is folded for matching, `label` is the spelling shown. Genre rows and genre pages join it instead of
  decoding `tagsJson` and scanning with LIKE. Titles saved before it are read into it once, the first time the store opens.
- `catalogCrawlEntity` (sourceId, feedId, cursor, pages, exhausted, passStartedAt, lastPageAt, failures, retryAt): where the crawl
  of each feed stands, so a restart resumes. `feedId` carries a medium suffix for a source that holds both kinds, and `@first` stands
  for the first pages of the latest and lead feeds (when they were last fetched, and the source's own backoff).

Rows of a removed source are deleted with it, tags and crawl rows included. The table is capped at 300,000 rows. The cap is checked
every 25 recorded pages, not on each, and trims down to 90 percent in this order: titles of sources no longer installed, titles in
no feed's first page (found by search or a deep page) oldest seen first, then anything oldest seen first. Clear Merged Catalogue in
Storage empties all three tables and tells the crawl to begin again, since it keeps where it stands in memory too.

**The crawl** (`CatalogCrawler`, app scoped, only while the app is in front). Phase 1 takes the first page of every enabled, unlocked
source's latest feed and lead feed, and again once they are 30 minutes old (kept across restarts). Phase 2, when Build Whole
Catalogue (Storage, on by default) is on, pages each source's feeds to their end by the cursor each page gives: a feed that looks
like a full listing first, then the latest feed, the lead feed and the rest. A feed ends when a page has no cursor, is empty, brings
nothing new twice in a row, or at 500 pages; a pass starts again 7 days later. A feed a source stops declaring is marked finished and
stamped again each week, so it never keeps the crawl busy. A source gets a turn of up to 8 pages back to back, two sources at a
time. A source installed or switched on later goes to the front.

## 3. Matching

`catalogGroupKey(title)` in `core/model/catalog`: from `normalizeTitle`, `compact|sequel|numbers|editions|novelTag`. Two titles
share a key exactly when `sameBook` says they are one book, so grouping is a plain SQL GROUP BY and pages stay cheap. A title under 3
code points gets a key of its own (`solo:` plus its source and id) and never merges. Comics and novels with the same key are split
into two entries when both kinds are known; a title of unknown kind joins the larger.

**Alternate titles** (migration 20, `CatalogIdentity`). Titles alone cannot join "Omniscient Reader" and "Omniscient Reader's
Viewpoint", so the titles on show are asked of the title databases (`MetadataRepository`: MangaBaka, then AniList), one at a time,
1.5 s apart, only while the app is in front and Match Alternate Titles (Appearance, on by default) is on. A database answers a name
only when a record carries it exactly (case and punctuation folded), as the series page already requires. The record's first name is
the name it is best known by; the title's words are renamed to it in the group key, and only the words: the sequel, numbers, editions
and novel tag stay, so a colored edition of one name still joins the colored edition of the other and never the plain work.
`catalogAliasEntity` keeps the renames (a comic's and a novel's apart), `catalogAskedEntity` what was asked: a known name is never
asked again, an unknown one again after 30 days, a failure is not kept and three in a row wait 10 minutes. Only the asked name is
renamed, never the other names of a record, so a synonym two works share cannot join them. An alias is learned once; one that would
go in a circle, or a name that already has one, changes nothing. The catalogue's own rows are regrouped in one UPDATE, and the grid
reads what is loaded again in place. The renames survive Clear Merged Catalogue. The titles sent are the face titles of the rows and
grid pages the reader looks at, nothing else.

The entry's face (cover, title, kind) is the copy from the first source in the reader's source order, preferring a copy saved in
the library. Its chapter count is the largest any copy gave.

## 4. Screens

**Browse, All Sources.** The Browse home gets a top segment: All Sources (merged) and Sources (today's list). All Sources shows,
under the segment, a quiet line such as "48,210 titles · 391 of 412 sources · building" (idle: titles and sources), then:

1. Latest: merged first pages of each source's latest feed, newest first, deduplicated. Count of entries seen. Equal ranks (every
   source has a rank 0 title) order by newest seen, then a stable hash of the group key, never by title.
2. Popular: merged lead feeds (the feed Search shelves use).
3. Your Catalogue: every entry seen, with a count; See All opens a grid with search, kind filter (All, Comics, Novels), sort
   (Latest, Popular, A to Z, Most chapters) and a source count badge on each card.
4. Genres: the six largest tags, each a row with its count; See All opens the grid filtered by that tag.
5. Browse by Source: the source list, unchanged.

The page does not fetch. Opening it asks the crawl for the first pages (those older than 30 minutes) and paints from the stored
catalogue at once; pull to refresh asks for every source's first pages now. It reads the store again as the crawl writes, at most
every 3 seconds while building and at once when idle. Every feed page or search result any screen loads (the search fan-out, the
source shelves, source browse, and Find on a title page) is written to the catalogue as well.

**Title page, Also Available From.** A row of the other copies of the title: source name, language and chapter count, tap to open
that copy. It reads the catalogue by group key at once, then asks each other enabled source's search for the title (at most 3 at a
time, 20 s each, paused lanes skipped) and adds copies that pass `sameBook`. Linked sources (the Sources sheet) count as copies too.

**Title page, All Sources chapters.** With at least one other copy, the chapter list gets a switch: This Source and All Sources. All
Sources fetches each copy's chapter list (cached snapshots first) and merges them by chapter number (`chapterNumberKey`): one row per
number, from this source when it has it, else from the first source in order that does; a row lists the other sources that hold it.
Chapters without a number are kept per source at the end. A number read on any copy shows as read. Opening a row opens that source's
chapter in the reader. Read marks stay keyed per source, so nothing stored changes.

## 5. Module placement

- `core/model/catalog`: group key, entry folding, chapter merge. Pure, tested.
- `core/database`: `18.sqm`, `19.sqm`, `CatalogTitleEntity.sq`, `CatalogTagEntity.sq`, `CatalogCrawlEntity.sq`.
- `data/sources/catalog`: `CatalogStore` (record, page, count, copies of a key, tags, crawl state, delete for source, trim) and `CatalogCrawler`.
- `feature/browse`: `MergedCatalogueViewModel` (the All Sources home) and `CatalogueGridViewModel` (See All). Browse, source browse
  and the search fan-out write the titles they load to the store.
- `feature/series`: `AlsoAvailableViewModel` and `MergedChaptersViewModel`.
- UIs: Android, desktop, Apple, each with the segment, the grid, the row and the switch. Comics and novels alike.

## 6. Later

Reader stepping from a chapter of one source to the next chapter of another; crawling while charging with the app closed; alt
titles from metadata as a second match key.
