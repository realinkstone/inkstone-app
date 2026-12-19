# Tracker Library, Auto Link and Auto Update Status

The Flutter app followed the reader's reading at a tracker but had no way to see the list there, link titles by itself or move the
status by itself. This adds the tracker experience of Mihon and Dantotsu on top of the existing tracking slice (`tracking.md`).

## What the reader gets

- **Auto Link** (per tracker, off by default): a Library title with exactly one perfect match at the tracker is linked. A match is a
  title that reads the same once case and punctuation are dropped (`TrackTitleMatch`); two different entries with the same name are no
  match. The reader's own list at the tracker is read once and searched first, so no request is needed for a title already on it;
  a title not on it is searched, 20 searches a sweep, and one that found nothing is not asked again for a week.
- **Auto Update Status** (per tracker, off by default): `TrackStatusRules.decide` picks the status from how far the reader is.
  Nothing read changes nothing. Every chapter read is Completed when the source says the title finished and Reading while it runs, and
  a Completed entry is never taken back down for that. Chapters left and no reading for Drop After days (30 by default, 0 for never)
  is Dropped, but only from Reading or Plan to Read, so a status set by hand (On Hold, Completed, Dropped) is not touched by the clock.
  Otherwise a title being read is Reading. With the switch on, a finished chapter pushes progress only and leaves the status to the rules.
- **Tracker Library** (a page per connected tracker, from the Tracking page): the whole list by status with counts, a search that also
  reads the other names of a title, which entries are linked ("In Library" opens the title), **Find in Sources** (leaves the name for
  the Search tab, which looks it up in every source) and **Link Library Titles** (links every Library title that matches an entry).
- **Check Now** runs both over the whole Library; the page shows what the last sweep did.

## Where it runs

`DefaultTrackAutomation` (`feature/tracking`) is started by `TrackingStarter`. It sweeps when signed in with something on and when the
options change, at most every six hours; between sweeps it follows one title as the reader finishes a chapter (`ReadMarks.changes`) and
links a title as it is added (`LibraryRepository.observeSavedKeys`). A tracker that refuses is logged and left; progress is never lowered.
The facts come from the Library row (`readCount`, `knownChapterCount`, `lastReadAtEpochMillis`, the source's status), so a sweep reads no
chapter list from a source. A new link's progress is the furthest chapter number in History, not a count of read marks.

## Reading a list (`TrackerAdapter.listLibrary`)

One call per page, a cursor the adapter makes up: AniList `MediaListCollection` chunks, MyAnimeList `/users/@me/mangalist` (with
`nsfw=true`), Kitsu `library.all`, Shikimori `/users/{id}/manga_rates`, Bangumi `/v0/users/{name}/collections?subject_type=1`
(the name from `/v0/me`), MangaUpdates `POST /lists/{id}/search` over its five lists, MangaBaka `/v1/my/library`, Hardcover `user_books`.
`TrackingService.remoteLibrary` reads every page (at most 100) and keeps the result ten minutes.

## Storage

`TrackAutomationSettings` in DataStore (`track_auto_link`, `track_auto_status`, `track_drop_after_days`), in backups as
`tracking_automation_store_v1` (a new key: the Flutter app had none; filed under Other Settings).

## Not verified

The adapter calls are tested against recorded shapes only. AniList's collection arguments, MangaUpdates' list search and Bangumi's
collection list were checked against their published specs; Kitsu's `library.all` query is written from its search query and
MangaBaka's `/v1/my/library` is parsed defensively because its published schema does not show the series object (a page without one is
refused). Neither UI has been seen on a screen.
