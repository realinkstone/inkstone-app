# Tracking

Seven trackers (AniList, MyAnimeList, Kitsu, Shikimori, Bangumi, MangaUpdates, MangaBaka) keep the reader's progress, status, score and dates in step with the library. A Boundless account is required: the tracker accounts and the title links live on the Boundless Server (`tracking_accounts`, `tracking_links`), so a connection made on one device is on every device.

## Where it lives

- `data/tracking`: one `TrackerAdapter` per tracker over `HttpTransport`. An adapter only talks to its tracker with the token it is given.
- `data/account` `TrackingCloud`: the account and link rows.
- `feature/tracking` `DefaultTrackingService`: joins adapters, cloud, read marks and the Library score cache. Every edit of one title at one tracker runs in turn.

## MangaBaka change feed

MangaBaka has a dedicated library sync API (`GET https://api.mangabaka.org/v2/my/library/changes`, scope `library.read`). **It is beta (v2).** The adapter uses it only to read; every write and every single title read before a write stays on v1 (stable): create, `PATCH`, `DELETE`, and the `findEntry` that `bind`, `update`, `remove` and `chapterFinished` run first, because those need the live entry.

### What it replaces

`refreshAllScores` (after sign in and whenever the Tracking page loads) and `refresh(series)` (opening a title) used to call `findEntry` once per linked title, so a reader with 300 linked titles made 300 requests. A tracker whose adapter says `hasLibraryChanges` is now read in one walk of its feed, about one request for a library of up to a thousand titles.

### How a pass works

1. No replica yet: **bootstrap**. Request with no cursor and follow `pagination.more` (never the page length) until it is false. Pages are collected in a staging map and swapped in only when the last page is in, so a walk that stops leaves no half list. Every linked title is then settled from it: an entry is its snapshot and score, a title the list lacks is "not on the list", the same as `findEntry` returning null.
2. A delta pass runs at once from the end cursor, for changes made while the list was being read.
3. Replica present: **incremental**. Request with the saved cursor. Each page is applied (replica, then the snapshots and cached score of the linked titles it names) and only then is its cursor kept. A page that stops partway leaves the cursor of the last page applied.
4. An upsert replaces the entry by `series_id`. A delete removes it, and a linked title then reads as no longer on the list. Lists, and any `type` or `action` this build does not know, are ignored. Titles that are not linked are never added to the app: the replica holds the reader's whole list in memory so a title linked later answers at once, and nothing else reads it.
5. An empty page is a normal answer (200, no data, same cursor kept).

### Where the cursor lives

**In memory, per device, next to the replica it belongs to, keyed by the tracker account.** Not in `TrackingCloud`: that row is shared by every device, and MangaBaka says a cursor must never go to another replica, so device B would resume from device A's cursor with an empty replica. Not in preferences or the secret store either: the replica is the snapshot map in `TrackingState`, which is in memory only, and a cursor that outlives its replica silently skips every title that did not change. A normal library bootstraps in one 1000 entry request, so keeping it across launches would save nothing. A replica is dropped on sign out, on disconnecting the tracker, and when the tracker account's user id differs. If a persisted snapshot store is ever built, the cursor moves into the same store and is written in the same transaction as the page.

### Falling back

| Answer | What happens |
| --- | --- |
| Network error, 5xx, unreadable page, unsupported | Read title by title as before. Logged once until the feed works again. |
| 400 on a request that carried a cursor | The cursor is refused: drop the replica and bootstrap again. |
| 429 | No fallback (it would only add refused requests). The adapter waits out a `Retry-After` up to 30 seconds and retries twice; a longer one goes up as `AppError.Http.retryAfterSeconds` and the service sends no feed request until it has passed (60 seconds when none was sent). |
| 401 | The account is flagged for reconnecting, as for any call. No fallback. |

Losing access sends no deletes, so a refused token never empties the replica.

### Polling

There is no background timer. The automatic pass (`load()`) skips the feed when the last walk ended less than 15 minutes ago. Opening a title asks again at most once a minute per tracker; a forced refresh always asks. Empty polls count against MangaBaka's rate limit, which is why the floors exist. A future background poller must use 15 minutes or more plus jitter.

### A write of ours is newer than the feed

After a v1 write the replica is older than the entry. The service remembers when it last wrote each title; a title written after the covering walk began is read live with `findEntry` instead of from the replica, and a page never overwrites its snapshot. The feed then delivers the write on a later pass.

### Verification

Unit tests only, against fake transports and a fake adapter: `AdaptersTest` (the feed request, parsing, cursor encoding, deletes, unknown items, malformed pages, 400 and 401, `Retry-After`) and `LibraryChangeFeedTest` (bootstrap, incremental, empty page, multi page, delete, rejected cursor, failures, 429, 401, floors, cursor kept only after apply). No live MangaBaka feed call has been made, because that needs the owner signed in to MangaBaka. The v2 endpoint is beta and its shape may change.

### Not built

The cursor and replica are not persisted. `refresh(series)` still reads a title live after a write of ours. Reading entry fields the feed carries but the app has no use for (notes, rereads, lists, privacy) is not done. The app-discovery endpoint (`/v2/my/apps/{clientId}/library/changes`) is for servers and is not used.
