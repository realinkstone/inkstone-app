# 0011. Image pipeline

Status: accepted

## Context

A cover grid shows dozens of pictures at once and a feed has thousands. ADR 0008 says image bytes never pass through Kotlin
and that each platform decodes and caches downsampled to the size shown. Sources add three complications the Flutter app
met one by one: a picture may need a `Referer` or a token (declared by the source, or learned from the headers that worked
for the site), a site behind a security check needs the cookie and user agent of the saved session, and one source
scrambles its pages so the picture must be put back in order before it can be decoded (ADR 0010 allows a source to bring
image bytes into Kotlin on that single path; this ADR extends the scope to the platform loader, below).

## Decision

**A screen holds a reference, never bytes.** `core/images` defines `ImageRef(url, sourceId, headers, scrambled)`. States hold
these by the thousand, so it is small, immutable and declared stable to the Compose compiler.

**A resolver turns a reference into a request at the moment of loading.** `ImageRequestResolver.resolve(ref)` returns
`ImageRequest(url, headers, descramble, cacheKey)`. It lives in `data/sources` because only that layer knows the engine's
headers and the sessions. It runs when the picture is requested, not when the state is built, so a security check solved a
second ago applies to the next picture. It never fails: when nothing better is known the request carries the declared
headers. Its rules:

1. Start from the headers the reference declares. The engine has already folded the headers that worked for the image's
   origin into the title and chapter models when it mapped them, so they are in the reference.
2. An address that is not http or https gets no headers and shows a placeholder.
3. The resolver decides once whether the source may reach the image: the reference names a source and
   `HostPolicy.checkAddress(sourceId, url)` says `Allowed` for it (that check honors `allowAllHosts` and an empty hosts
   list). `Authorization`, `Proxy-Authorization` and `Cookie` declared by a source are kept only when it does. Image loading
   does not go through the engine's host checks, and this keeps a source from sending its token to a host of its choosing.
4. The saved session for the **image's own origin** supplies `Cookie` and, when not blank, `User-Agent`, **only when the same
   check allows it**. A reference with no `sourceId`, or one whose host the source may not reach, gets no session `Cookie`
   and no session `User-Agent`, and the session store need not be asked. The allowlist governs sessions as it governs declared
   credentials: without that, a source could put a cover URL on a site it may not reach and make the app send an
   authenticated request there with the reader's saved login or solved security check (a blind request forgery through an
   image). It is the bar the engine already holds: `verifiedChallengeOrigin` accepts an origin only when `checkAddress` allows
   it for the source, and the source HTTP client attaches a session only after the handler's allowlist check. One site's
   cookies still never go to another host.
5. A `User-Agent` still missing is the one the reference's source last declared for the image's own origin
   (`ImageAgentMemory`), and only then the device web view's, the same order as the source HTTP client. This fallback applies
   whether or not a session was attached. Pictures drawn from what was saved carry no headers of their own: a title saved before
   its source declared an agent, and every History row, which keeps none at all. A host that turns a browser agent away
   (MangaDex's covers answer one with a redirect to its security check) would fail every such picture while the same
   picture in a search grid, which comes from a fresh result, loads. So the agent a source declares is learned, from the
   titles it returns (`InstalledSourceClient`) and from a reference that declares one, kept in `sourceImageAgentEntity`
   (migration 15, one row per source and origin), and used only when the same host check as rule 3 allows the origin. It is
   the `User-Agent` alone: it holds no credential, and a `Referer` or another header may differ from one title to the next, so
   none is carried over. A result that declares none for a host unlearns it, and removing the source forgets it.
6. `descramble` is `ref.scrambled`.

**The cache key is a pure rule in `core/images`**, so both platforms file a picture under the same name and a test pins it:
`img1|<sourceId>|<normalized url>|<p or s>`, plus `@<size bucket>` for a decoded size. The URL is normalized (lower case scheme
and host, no default port, no credentials, no fragment). Headers are not in the key: a cookie changes how a picture is
fetched, not which one it is. Sizes round **up** on a fixed ladder (64 to 4096), so nearby sizes share an entry and a cached
picture is never softer than asked.

**Android: Coil 3 on OkHttp.** An `Interceptor` resolves an `ImageRef` into a network request with the resolved headers and
sets the memory and disk cache keys from `ImageCacheKey`. Requests are size constrained to the cell. The memory cache is 15
percent of the app's memory class capped at 96 MB; the disk cache is 128 MB. No animated decoder is registered, so an
animated image shows its first frame. A decode failure removes that disk entry; a network failure keeps it. A scrambled
reference is handled by one `Fetcher`: it reads the body with the response headers, calls `ImageDescrambleGateway` on the
default dispatcher, and decodes the bytes it returns. Nothing else touches the gateway.

**Apple: ImageIO over URLSession.** An actor (`ImagePipeline`) resolves the request through `ImageRequestBridge` (the same
contracts as callbacks, so Swift needs no coroutines), fetches with a `URLSession` that has its own `URLCache` (20 MB memory,
256 MB disk) and no cookie storage, and decodes with `CGImageSourceCreateThumbnailAtIndex` at the cell's pixel size on a
background task, first frame only. Decoded pictures sit in an `NSCache` (15 percent of physical memory capped at 128 MB,
emptied on a memory warning) under the shared key. Concurrent requests for one key share one task, and the task is cancelled
when its last waiter goes. The scrambled path is a separate function that fetches the bytes, calls
`ImageRequestBridge.descramble`, and downsamples what comes back.

**A picture is kept whatever its server says about caching.** Covers rarely change under one address, and an image proxy or a
hotlink guard often answers `no-cache`, `no-store` or `max-age=0`, which would have every cover fetched again each time it
scrolls back into view. On Android a Coil `CacheStrategy` (`CoverCacheStrategy`) files every 2xx on disk and uses it as it is for
30 days, after which the default strategy decides. On Apple a kept 200 is always read from the `URLCache` first, and a 200 the
session did not keep (a `no-store`) is filed by the pipeline itself with the headers that describe its transfer left out. Size
limits, not expiry, let a picture go. This is a clarification of the two caches above, not a change of decision.

**This ADR extends the scope of ADR 0010's exception.** ADR 0010 allows image bytes into Kotlin only for a source that opts
in through `App.descrambleImage`, and says the reader's own image loading never goes through that path. This ADR adds a second
caller of the same descrambler: the platform image loader, which for a reference marked `scrambled` hands the fetched bytes to
`ImageDescrambleGateway`. The scope stays narrow: only a reference with `scrambled` set takes that path, it runs on the
default dispatcher and is traced, and the bytes it returns are decoded and dropped. ADR 0010 is an accepted record and is not
edited; read it together with this paragraph.

**The descramble path is explicit.** `ImageDescrambleGateway` is called only for a reference marked `scrambled`, always off
the main thread, and traced as `image.descramble`. Today no screen marks a reference scrambled (the page flag arrives with the
reader), so the path is built and tested now and has no caller in the first slice.

## Consequences

- ADR 0008 holds: bytes stay out of Kotlin except on the one opt-in path ADR 0010 records.
- A state holder never builds a request, so it needs no network knowledge and is tested with plain references.
- Two image stacks to maintain. Both are small, and the part that must agree (the key, the size ladder, the resolution of
  headers) is shared code with tests.
- A source that served covers from a host it did not declare loses the token it declared and the saved session (a solved
  security check, a login) on that host. Both were leaks, the session the worse one. The fix is for the source to declare the
  host, or for the reader to allow all hosts for that source.
- Animated covers do not animate, as in the Flutter app.
- The pipeline can serve the reader later: it needs only larger size buckets and the scrambled flag set per page.

## Relation to earlier ADRs

- **ADR 0008, "one shared HTTP client per process", and ADR 0010, "image loading keeps the shared client".** Images are an
  exception to both. Coil's OkHttp client with its own disk cache on Android, and a dedicated `URLSession` with its own
  `URLCache` and no cookie storage on Apple, carry the headers this ADR resolves and keep the lifetimes above, so a cover
  neither shares a connection pool, a cookie jar nor a cache with the source transport or the app's other fetches. The rest of
  ADR 0008 (HTTP/2, pooling, compression, an on disk cache) holds for these two stacks. ADR 0010 is not edited; read its
  sentence together with this one.
- **ADR 0008 and ADR 0009 were edited in place** to add a detail that changes no decision: the `app.start` signpost name, and
  `GlassGroup` beside `glassSurface` as the one use of `GlassEffectContainer`. These are clarifications, which CONTRIBUTING
  allows. A change of decision, as this ADR's exceptions are, gets a new record.
