# Servers (Komga, Kavita, OPDS; Suwayomi later)

The reader can read from a server the reader hosts. The app talks straight from the device to that server. There is no relay, no
proxy, no table of ours, no built in or suggested server.

## Rules
- Login (API key, or username and password) lives in `SecretStore` under `server/<id>/secret` and nowhere else: not in SQLite, not in
  a cover or page header that is stored (catalogue headers, library entries, chapter content, download manifests), not in a backup,
  not in the cloud library sync, not in Supabase. A title or chapter of a server carries no header at all.
- The saved list (`ServerConfig`: id, kind, address, label, auth kind, user name, sync switch, pinned certificate, library names) is one
  JSON value in the app preferences (`servers_v1`). A backup may keep address and label; the reader signs in again after a restore.
- Titles of a server never reach ours. Source ids are `server:<id>` (`ServerSourceIds`). Excluded: title shares, comments, tracker links
  in the cloud, cloud library, history and read marks (`staysOnDevice`), Handoff.
- A `ServerKind` is Komga, Kavita or Opds. Opds may have no login at all (`ServerAuthKind.None`: nothing is saved in the secret store).
- Plain http works on the home network (private ranges, `.local`) and, with a warning at add time, remotely.

## Module `:data:servers`
- `ServerRepository`: add (only with a successful `ServerTestResult.Connected`), list, update, remove (clears the login).
- `KomgaApi` over `ServerTransport` (own Ktor client per server): 45 s timeouts, 32 MB JSON cap, redirects only inside the origin
  (a hop to another origin ends with a sentence; http to https says "use https://host"), 401 and 403 are `AppError.Http`.
- `KomgaSourceClient : SourceClient`: feeds Latest, New, Updated, On Deck, All Series and one per library; search by `search=`;
  cursor is `{"page":N}` (0 based); chapters are books; DIVINA pages are `/books/{id}/pages/{n}` (1 based, `convert=jpeg` for avif and
  other formats); EPUB and PDF go through the `book` path at `/books/{id}/file`; a series of only EPUBs is a novel; `pagesCount` 0 is a
  source error telling the reader to analyse the book in Komga.
- `ServerAuth` seam (`data/sources`): `headersFor(sourceId, url)` gives the login only for the server's own origin and `transportFor`
  the server's transport. The image request resolver (which feeds Android, desktop and the Swift image loader through the bridge), the
  download fetcher (it takes the resolver's request) and `DefaultBookResolver` ask it at fetch time.
- Built ins: `BuiltInSourcePart` (Local Files and servers) joined by `CompositeBuiltInSources`, bound as the one `BuiltInSources`.

## Self signed certificates
The test connection returns the leaf SHA-256 and subject when validation fails (a probe that sends no login). The reader trusts it
and the fingerprint is saved per server. JVM and Android: an OkHttp `X509TrustManager` that accepts exactly that leaf and validates
normally otherwise. Apple: Darwin challenge handler. Only the server client uses it; script sources never do.

## Progress sync (two way, per server switch, default on)
`ServerSyncCoordinator`: `ReadMarks.changes` for server series are queued on the device, debounced 3 s, sent as PATCH read-progress
(`completed: true`) or DELETE (unread); the reader's page goes through `SourceProgressSink` (every 20 s at most, PATCH `page`); retries
back off from 30 s to 15 min; a refused login waits, a missing book is dropped. Opening a series brings the finished books and applies
them with `ReadMarks.applyRemote`; a mark still waiting to be sent beats a pulled one, otherwise the later time wins (the read marks
keep the newer).

## Kavita (checked against the 0.9.1 OpenAPI file and a real Kavita 0.9.1.4)
- Sign in: an API key (user settings, Manage Auth Keys) is exchanged with `POST /api/Plugin/authenticate?apiKey=&pluginName=Boundless`, a name and
  password with `POST /api/Account/login`; both answer a user with `token`, `refreshToken`, `apiKey`. The JWT is a Bearer header on every call and
  lives in memory (`KavitaSessions`, never saved). A 401 refreshes once (`POST /api/Account/refresh-token`, else a new sign in) and retries once;
  a JWT within a minute of its `exp` is renewed first.
- Feeds: Latest (`recently-added-v2`), Updated (`recently-updated-series`), On Deck (`on-deck`), All Series (`all-v2`) and one per library
  (`all-v2` with the Libraries filter). All are POST, `PageNumber` (1 based) and `PageSize` in the query, the cursor is `{"page":N}` (0 based);
  the last page is read from the `Pagination` header, else a short page. Search is `GET /api/Search/search`. Series detail is `/api/Series/{id}`,
  `/api/Series/metadata` and `/api/Series/volumes`.
- Chapters come from the volumes: real volumes first, then loose chapters, then specials (number 0). A volume only book is "Volume N".
- Pages are `/api/Reader/image?chapterId=&page=` (0 based) after `chapter-info`; EPUB and PDF are `/api/Download/chapter` through the `book` path.
  Covers are `/api/Image/series-cover`. None of these addresses holds a key. `ServerAuth.headersFor` gives the Bearer header and
  `ServerAuth.urlFor` adds `apiKey` to the query of the picture and file endpoints (`/api/Image/`, `/api/Reader/image`, `/api/Reader/pdf`) at fetch
  time, for the server's own origin only (older Kavita versions need it, newer ones ignore it). The image resolver, the download fetcher and the
  book resolver all ask `urlFor`.
- Progress: pushed as `Reader/progress` (page 0 based), `mark-chapter-read` and `mark-multiple-unread`; a chapter is looked up once with
  `chapter-info` for its series, volume and library. Pulled from the volumes (`pagesRead >= pages`).

### Confirmed on a real Kavita 0.9.1.4 (live tests)
- `Pagination` header: `{"currentPage":1,"itemsPerPage":50,"totalItems":46,"totalPages":1}` (page 1 based). `Access-Control-Expose-Headers: Pagination`.
- Volumes: a loose chapter series has one volume named and numbered `-100000`; specials and a book file that is not part of a volume sit in a
  volume `100000` (the chapter has `isSpecial: true`, `number` `-100000`, `range` the file name). A file `Name Vol.1.cbz` is volume 1 with one
  chapter numbered `-100000` (its `title` is `-100000` too). The API lists the loose volume first, real volumes next, specials last.
- Reader page base is 0: `Reader/image?page=0` is the first picture, a page past the end answers the last one. `Reader/progress` `pageNum` is
  kept as sent (0 based): reader page 3 of 5 is sent as 2 and `Reader/get-progress` and `pagesRead` say 2.
- Login on pictures: `Reader/image` and `Reader/pdf` do NOT take the Bearer header (400, `apiKey` required): the key must be in the query. `Image/series-cover`
  and `Download/chapter` work with the Bearer header or with `apiKey`, and `Image/series-cover` without any login is 401. `Download/chapter` returns
  the file itself for a single file chapter (CBZ, EPUB, PDF).
- The `apiKey` of `Account/login` and `Account/register` is the first of the user's Auth Keys (named `opds`); a password login and an API key login both load
  pictures. `Plugin/authenticate` with a wrong key is 401, `Account/login` with a wrong password is 401. `Account/refresh-token` takes `{token, refreshToken}`
  and answers `{token, refreshToken}`.
- `Library/create` of 0.9.1.4 also needs `fileGroupTypes`, `excludePatterns` and `metadataProvider` (3); a Book library must list the epub and pdf types (2 and 3).

## Live tests (opt in)
`data/servers/src/jvmTest/.../live` runs the real clients, the real JVM transport, the auth seam and the real book resolver against servers you
start yourself, and does nothing when the variables are missing (the normal `:data:servers:jvmTest` stays hermetic). Gradle does not track
environment variables, so add `--rerun`. Variables: `BOUNDLESS_KOMGA_URL`, `_KEY` (API key), `_USER`, `_PASS` (Komga needs the library `Test Lib`
and `Bulk`); `BOUNDLESS_KAVITA_URL`, `_KEY`, `_USER`, `_PASS`; `BOUNDLESS_OPDS_URL`, `_USER`, `_PASS` (Komga's own OPDS 1.2 catalog; the 2.0 one is derived);
`BOUNDLESS_KOMGA_TLS_URL` and `BOUNDLESS_TLS_SHA256` for a self signed certificate in front of Komga. The fixtures (CBZ, EPUB, PDF, 40 one page series,
a title with `&`, `#` and `%`) are made by a small Python script with no packages. Calibre-Web was not covered: its image ships no `metadata.db`.
The Docker VM needs about 1.5 GB for Komga (heap 400 MB) and Kavita together.

## OPDS (read only, any catalog)
- OPDS 1.2 Atom (parsed with ksoup's XML parser) and 2.0 JSON, told by the first character. Login: none or Basic. `Accept` asks for JSON first.
- The sections of the catalog's first page are saved as the server's `libraries` at test time (`ServerLibrary(id = address, name)`) and are the
  feeds; the first is the default. An entry that holds a book is a title; an entry that leads to another page (a series, an author) is a title whose
  chapters are the books on that page (a section of sections is followed one level, 6 pages and 400 books at most). Paging follows `rel="next"`;
  the cursor is `{"next":url}`.
- The catalog has no address for one entry, so a title id is the entry itself (`OpdsRef`: title, summary, picture links, acquisition and stream links
  as base64url JSON). A book has one chapter per readable format (pages stream, CBZ, EPUB, MOBI, PDF); CBR and others are reported by name.
- Reading: OPDS-PSE (`rel` `http://vaemendis.net/opds-pse/stream`, `{pageNumber}` 0 based, `pse:count` or `numberOfItems`) gives picture pages;
  EPUB, MOBI, PDF and CBZ go through the `book` path (CBZ is read as its pictures in natural order by `DefaultBookResolver`).
- Search: the root's `rel="search"` link, an OpenSearch description (`Url` template with `{searchTerms}`) or a template (`{?query}`); found once and kept.
- No progress sync for a catalog (the switch is hidden and `syncProgress` is false). Pictures and files get the Basic header at fetch time only for
  the catalog's origin.
- Kavita's own OPDS address holds the key in its path, so it would sit in the saved address; use the Kavita kind for Kavita.

## Later
Suwayomi (GraphQL) as another `ServerKind` behind the same repository, auth seam and settings screen.
