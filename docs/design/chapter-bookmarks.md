# Chapter bookmarks (starred chapters)

The reader stars the chapters they want to find again, and the Library can show only the titles that have one (the Flutter
`ChapterBookmarksStore`, the star on `_ChapterRow` and the Bookmarked filter of `library_filters.dart`). This is not the position
bookmark inside a novel chapter, which is part of the reader's notes and highlights.

## Model (`core/model/library/ChapterStars`)

Immutable: per title (`sourceId|mangaId`) the set of starred chapter ids, a time per title, and a record of titles that lost all
their stars. `toggle` and `setStarred` return a new value and take the time they happened at; `merge` is the Flutter merge, so a
restore or an iCloud pull never undoes a star made since the other side was written. The same instance comes back when nothing
changed. The record of removals is capped at 2000 entries, the oldest go first.

## Storage (`core/preferences`)

`ChapterBookmarks` (interface: `stars` flow and `update`) over the DataStore key `chapter_bookmarks_store_v1`, in the Flutter shape
(a title key to a list of ids, `_stamps`, `_removed`), also the older list-only shape. `ChapterBookmarksBlob` is the backup adapter
and merges. Stars that a restore left in the retained blobs before this store existed are taken over at the first read.
Because the document is keyed by title, the generic "unknown field survives" blob test skips it.

## Series page (`feature/series`)

`ChapterRow.isStarred` and `SeriesEvent.SetChapterStarred(chapterId, starred)`. `SeriesViewModel` follows the document for the title,
so a star made anywhere shows at once. Rows show a gold star (`0xFFF5C451`, the Flutter gold) beside the name, and the row menu has
Star Chapter or Remove Star after Mark Read Up to Here, on a long press (Android) and the context menu (Apple). VoiceOver and
TalkBack get the star as a value and as an action.

## Library (`core/model`, `data/library`, `feature/library`)

`LibraryFilters.bookmarkedOnly` is one more facet (it counts on the Filters button and Clear Filters resets it). Its titles are a
fact of the preferences, so the SQL pages ask `TitleMarks.bookmarked()` for the keys, the way the Downloaded and Tracked chips do,
and the chip and the filter together keep the titles in both. The host binds `BookmarkedTitles` over `ChapterBookmarks`.
`LibraryViewModel` re-asks the list when the set of starred titles changes while the filter is on. Android has a Bookmarked chip in
the Filters sheet, Apple a Bookmarks section in the Filters popover.

## Not done

- Selecting several chapters to star at once: Flutter has it in its selection bar, this app has no chapter selection yet.
- The Flutter Boundless 2 device import carried the old app's stars; the file import here has no such input. The Mihon import
  still only notes how many bookmarked chapters it left out, as the Flutter converter did.
- Not seen on a screen yet.
