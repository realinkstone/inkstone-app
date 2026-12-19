# Tracking novels

The trackers that hold light novels and web novels next to comics are the ones the app already has, so a novel title is linked and
tracked the same way as a comic. The series page shows the tracking card for every title, and nothing in linking, refreshing, marking
read or the tracking links of a backup reads the medium.

## What a search does

Every adapter now reports what each result is in `TrackSearchResult.format`, read the one way by `TrackFormats.label`: AniList `format`,
MyAnimeList `media_type` (`light_novel` is Light Novel), Kitsu `subtype`, MangaUpdates `type`, Bangumi `platform` (小说 is Novel, 漫画
is Manga), MangaBaka `type`. The result list already shows the format. AniList used to ask for `format_not_in: [NOVEL]`, which hid
every novel; it now asks for everything.

The series page tells the card the title is a novel (`TrackCardEvent.Chapters.novel`, from the series medium) and the card view model
lists the results of the title's own kind first (`TrackFormats.ordered`, a stable partition), so a novel's search starts with the novel
and a comic's keeps novels last. Nothing is dropped: a manga adaptation can still be linked from a novel's list.

## Bangumi search was broken

Bangumi's v0 search is a POST with a JSON body (`{"keyword", "filter": {"type": [1]}}`) and answers under `data`. The adapter sent a GET
to the same path, which is a 404, and read `list`, so a Bangumi search found nothing. It now posts and reads `data` (type 1 is the book
bucket and holds comics and novels both).

## Limits

- Progress is chapters only. AniList and MyAnimeList also count volumes for a light novel; the app does not send them.
- Shikimori is left out for novels: its user rates API accepts Anime and Manga as target types only, so a ranobe cannot be tracked.
- A novel from a source with no chapter numbers tracks only as well as its chapter list is numbered.
- Checked against the live public search of AniList, Kitsu, MangaUpdates and Bangumi for the field names (2026-10-27); MyAnimeList and
  MangaBaka are read from their documentation and the existing adapters, no sign in call was made. Unit tests with a fake transport only.

## Hardcover

Hardcover (hardcover.app) is a book shelf, added as the eighth tracker (`HardcoverTracker`, `TrackerId.Hardcover`, stored name
`hardcover`). It has OAuth for apps, so it signs in like MangaBaka: a public native client (Boundless is app 327 on the owner's account,
client id in `HARDCOVER_CLIENT_ID`), the code flow with PKCE S256, the redirect `boundless://auth/hardcover`, the `iss` of the redirect
checked against `https://api.hardcover.app`, an access token that lasts a week and a refresh token that rotates on every use (a spent
one is dead, so the newest is always kept). Scopes asked: `read:me read:library write:library read:catalog:search offline_access`.

The API is GraphQL at `api.hardcover.app/v1/graphql`: `search` (Typesense, `results.hits[].document`), `user_books` for an entry,
`insert_user_book`, `update_user_book`, `delete_user_book`. Status ids are 1 want to read, 2 reading, 3 read, 4 paused, 5 did not finish;
a re-read is Reading again. A rating is 0.5 to 5 stars, held as half stars 1 to 10 and shown out of 5.

Hardcover counts pages of an edition, the app counts chapters, so no progress is kept: an entry always reads as progress 0, the card
hides the chapter count and the stepper (`TrackerId.savesProgress`), and only a changed status or rating is written. Each top level
field is one request against 5,000 a day, 60 a minute and a burst of 10, shared with every other app and the reader's own keys.
A book opens at `hardcover.app/id/book/<id>`, which sends on to the current page.

Server: both tracking tables check the tracker name, so `20261027000001_tracking_hardcover.sql` (in boundless-web) adds `hardcover` to
the two lists. It has to be applied before a Hardcover account or link can be saved.

Verified by unit tests with a fake transport, the live consent screen (Hardcover shows the Boundless name and the five scopes for the
request the app builds; nothing was approved), and a signed iOS build. Not verified: a real sign in, search or write, which needs the
reader to sign in once.

## Not built

- Hardcover progress in pages or as a percentage.
- Shikimori, Novel Updates and RanobeDB for novels (see Limits).
