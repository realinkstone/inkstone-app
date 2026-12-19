# 0016. Comics renderer technology

Status: accepted

## Context

The Flutter comic reader draws everything itself: one `ListView` for the long strip, one `PageView` for paged mode, a
`Transform` for zoom, the Dart codec for decoding, and a tiling workaround for pictures taller than the GPU texture limit. It
works, but it is one widget tree on one raster thread, its decoded pages live in Flutter's image cache with a screen based
budget, and a long press on a 16000 pixel page is a layout of a 16000 pixel box. The rebuild is native (ADR 0001) and has
budgets (ADR 0008): time to first page, a frame rate while scrolling a strip, bounded decoded bytes, and the memory after a 200
page chapter. Picture bytes never pass through Kotlin (ADR 0008, ADR 0011), so the renderer cannot be shared code.

## Decision

**The renderer is native and thin. The shared holder decides, the renderer scrolls.** `ReaderViewModel` (with its controllers)
owns the chrome, the tap zone, the key, the chapter step, the prefetch, the completion and the progress decisions. A renderer
owns scroll offsets, zoom, decoding and drawing, and tells the holder where it is with one coalesced `ComicViewport` event per
display frame at most, sent whenever the page, the cell, the extent, the offset or the decoding of the last page changed, and once
after the layout of each chapter has settled, so a chapter that fits the viewport and never scrolls still reports. The event is
geometry (cell and cell count, extent and offset), never a share of the chapter: the holder derives the progress, so the paged
position is one rule on both platforms. It receives instructions as
`ReaderCommand` values (turn a page, scroll a viewport share, zoom step, show page) and performs each once.

**iPhone and iPad: UIKit hosted in SwiftUI.** A `UIViewControllerRepresentable` hosts one `ComicReaderViewController`; the chrome
around it is SwiftUI with Liquid Glass. Every UIKit file is wrapped whole in `#if canImport(UIKit)`, because the Mac target compiles
the same sources and has no UIKit.

- The long strip is a `UICollectionView` with one section per chapter and one item per page, a custom layout whose heights come
  from `StripGeometry` (the shared arithmetic, called once per change of aspects with the whole array), `isPrefetchingEnabled`
  and a `UICollectionViewDataSourcePrefetching` that starts and cancels loads. Zoom is a container: the collection view sits in
  a view with an affine transform and a pan recogniser, because a `UIScrollView` zoom around a collection view would give the
  collection view the whole zoomed content height and defeat cell reuse. Vertical pans scroll the collection view by `dy / scale`,
  horizontal pans move the container, and a saturated pan hands over to the scroll (the Flutter pan to scroll handoff).
- Paged mode is a horizontal (or vertical) `UICollectionView` with paging enabled and one cell per page or spread. Each cell holds
  a `UIScrollView` with a zoom range of 0.8 to 4 and `zoom(to:)` for the double tap. `UIPageViewController` is not used: it asks
  for a view controller per page, has no prefetch hook, and makes right to left and vertical paging a second code path.
- Decoding is ImageIO. A page is decoded at the pixel size it is shown at, never larger than its own size, with
  `kCGImageSourceCreateThumbnailFromImageAlways`, `kCGImageSourceCreateThumbnailWithTransform` and
  `kCGImageSourceShouldCacheImmediately`, on a background queue, through an `ImagePipeline` of the reader's own: the type that serves the covers
  (`apple/Shared/Sources/Images`), configured for chapters (see "The reader owns its image caches"). The decoded pictures sit in
  that pipeline's `NSCache` with a cost in bytes, limited to `ReaderBudgets.imageCache(window pixels)`, and go when the reader
  closes.
- A page the shared `PageDecoding.plan` marks `Tiles` (decoded size over `maxDirectPageBytes` or a side over the texture limit)
  is drawn by a `CATiledLayer` view over a lazily decoded `CGImage` (created without `ShouldCacheImmediately`, so ImageIO decodes
  only the rows a tile draw touches), tiles of 512 points, levels of detail up to the 4x zoom.
- Page curl, the spine overlay and the dual page spread are later slices; the paged collection view is built so a spread cell and
  a `UIPageViewController` curl host can replace it behind the same event contract.

**Mac: AppKit hosted in SwiftUI.** `BoundlessMac` is a native macOS target (`platform: macOS`, not Catalyst) that compiles all of
`apple/Shared/Sources`, so the UIKit renderer cannot be shared and the Mac gets its own behind the same events and commands (task
`apple-reader-mac`). A comic is an `NSViewControllerRepresentable` over an `NSScrollView`.

- The long strip is an `NSCollectionView` with a custom layout from the same `StripGeometry` and `allowsMagnification` between 0.8
  and 4 (trackpad pinch, smart magnify, double click to 2.5x). AppKit asks a collection view for the items of the visible rect
  only, so cell reuse survives a magnified document, which a `UIScrollView` zoom around a collection view does not give. A device
  pass confirms it; the zoom container of the iOS renderer is the fallback.
- Paged mode is one zoomable page view (an `NSScrollView` with magnification) turned by the shared commands, a two finger swipe and
  the arrow keys, mirrored for right to left, with the neighbours decoded ahead by the shared page window. Tiles are the same
  layer backed `CATiledLayer` over the lazily decoded `CGImage`.
- A novel is a TextKit 2 `NSTextView`: one per page in paged mode, one over the chapter in scroll mode (TextKit 2 lays out the
  viewport only), measured through `ParagraphMeasurer` over `NSFont` (ADR 0017).
- The window is the shared `WindowPlan` applied by a Mac controller: native full screen hides the menu bar and the Dock for an
  immersive plan, the orientation is ignored, and keep awake is an `IOPMAssertionCreateWithName` display sleep assertion. The
  battery is read from the IOKit power sources, and a desktop Mac has none. Keys are `onKeyPress` and the Reader menu.
- The Mac has no test bundle. Its pure logic (key table, wheel and magnification rules, hover bands, the power source parser, the
  assertion policy, the paragraph map) is in files that import only Foundation and CoreGraphics, so the iOS bundle tests it; the
  AppKit views are compile checked by the Mac build every Apple UI task runs, and the Mac device pass covers the rest.

**Android: a purpose built view stack, Compose for the chrome only.** The reader body is an `AndroidView` hosting views, because
a 400 page strip with 4x zoom and tall pages needs recycling, prefetch and a view cache we control, and Compose lazy lists give
neither a prefetch strategy we can tune nor a stable measurement of unknown heights.

- The long strip is a `RecyclerView` with a `LinearLayoutManager`, `setItemViewCacheSize` set from the tier, a
  `ListAdapter` keyed by chapter and page, and a `ZoomLayout` parent that scales and translates the list with a matrix, the way
  Mihon's webtoon reader does. Heights come from `StripGeometry`. The next chapter of Infinite Scroll is appended with
  `notifyItemRangeInserted`, with no recomposition.
- Paged mode is the same `RecyclerView` with a horizontal or vertical manager and a `PagerSnapHelper`, reverse layout for right to
  left. One adapter and one page view serve both modes. `ViewPager2` is not used: it is this same `RecyclerView` with a
  second set of rules for offscreen pages and nested scrolling that the zoom layer would fight.
- A page view is a `PageView` (a `View`, not an `ImageView`) that owns either one bitmap or a set of tiles, draws them under the
  zoom matrix, and reports its decoded aspect once.
- Decoding goes through Coil with sized requests (`size(Size(widthPx, Dimension.Undefined))`, `allowHardware(true)`, the
  `ImageRef` mapping that already exists in `ui/images`), so a page decodes at the width it is shown at and `inSampleSize` is a
  power of two from `PageDecoding.sampleSize`. Memory is the memory cache of the reader's own loader (see "The reader owns its image caches"), with a byte budget from
  `ReaderBudgets.imageCache`.
- A page marked `Tiles` is drawn from `BitmapRegionDecoder` tiles of 512 pixels, only those that intersect the zoomed
  viewport, decoded on a bounded executor, kept in a small `LruCache`, and recycled when they leave the viewport.
- `androidx.recyclerview` is the one new Android library.

**Scrambled pages go through the descrambler gateway, and that path is the one exception to "bytes never pass through Kotlin".**
A source that marks its chapter `scrambled` (`ChapterContent.scrambled`) makes every `ImageRef` of it `scrambled = true`. The
platform loader then fetches the page itself and reads the whole body into memory (Android caps it at 64 MB,
`MAX_SCRAMBLED_BODY_BYTES`), passes the bytes and the response headers to `ImageDescrambleGateway.descramble(bytes, headers):
Outcome<ByteArray>`, and decodes the bytes it returns. The gateway is a Kotlin interface, so on this path the page's bytes do cross
into Kotlin and back: bounded by the cap, on the default dispatcher and never on the main thread, traced as `image.descramble`,
and only for a reference marked `scrambled`; a plain page never takes it. ADR 0011 records it as the one extended exception to
ADR 0008, and this paragraph states it for the reader. A scrambled page has its own cache key, so a plain and a scrambled copy never
collide, and a failed descramble is a page error with Retry. The path caches nothing on disk: the result is decoded and dropped. Two
things follow, and the design plans for both:

- **A scrambled page cannot be warmed.** A warm is "a disk cache hit when reached", and there is no disk entry to hit. Cache Ahead
  skips a scrambled page (`PageWindow.canWarm`), and going back to one whose decoded picture left the memory cache fetches and
  descrambles it again.
- **A scrambled page has no encoded file to tile from.** `BitmapRegionDecoder` and `CATiledLayer` read the encoded bytes of a cache
  entry for a plain page. For a scrambled page the tile source is the descrambled bytes held in memory (`BitmapRegionDecoder.newInstance`
  on the array, `CGImageSourceCreateWithData`), counted in the page cache budget and dropped with the page.

**Image analysis is native and the rules are shared.** Border crop scanning, page background sampling and webtoon detection
need pixels, so the platform reads them from a small raster it already holds (a 256 pixel thumbnail for the crop scan, a 48 by 48
ring for the background, four page aspects for webtoon detection) and passes a `PixelGrid`, or the aspects, to the shared
`BorderCrop`, `PageBackgroundSample` and `WebtoonDetection`. The shared code never sees a full picture. Colour filters are the
shared `PageColorFilter` stages applied by `CIColorMatrix` and `CIColorControls` on Apple and by one `ColorMatrixColorFilter` on
Android, the same four stages in the same order.

**Preloading is one shared gate.** `PreloadGate` (shared, coroutine based) decides what to fetch, how many at once (4, or 2 on
the Light tier), which network classes allow it (`NetworkGate`) and the 45 second job limit. It calls the platform `PageWarmer`
once per page. A warm fetches the page into the reader's own disk cache and does not decode it or touch the memory cache, so a
warmed page is a disk cache hit when reached and a warm never evicts a page on screen. The platform decodes only near the
viewport. The warmer is bound once for the process while the reader's loader or pipeline is made per route, so a process scoped
holder connects them (next paragraph).

**The reader owns its image caches.** ADR 0011 sizes the covers' caches for covers (Android: a Coil memory cache of 15 percent of
the memory class capped at 96 MB and a 128 MB disk cache; Apple: an `NSCache` of at most 128 MB and a `URLCache` of 256 MB). A
Standard window holds up to 300 MB of decoded pages (600 MB with Sharper Pages), a 200 page chapter is 200 to 600 MB on disk, and
the reader has to give its memory back when it closes. So the reader derives its own and ADR 0011 is not edited. On Android
`ReaderImageLoader` is the app loader's `newBuilder()` with a `MemoryCache` of `ReaderBudgets.imageCache(...)` bytes and a
`DiskCache` in `cache/reader_pages` of `ReaderBudgets.READING_CACHE_DEFAULT_BYTES` (1 GB, the Flutter Reading Cache default; the
user facing limit is a Storage slice setting). On Apple `ReaderPipelineStack` makes an `ImagePipeline` from an
`ImagePipelineConfiguration` with `memoryCostLimit` from the same budget and a `urlCacheDiskCapacity` of the same default. Both
are made when a reader opens and released when it closes: the memory half is cleared (Android shuts the loader down, Apple drops
the pipeline), the disk half stays so a chapter read before is served without the network. The claim that a warmed page is a disk
hit and that going back does not refetch holds only because this disk cache is its own and larger than the covers cache, and it
holds for a plain page only (see the scrambled path above).

**One holder per process connects the route to the warmer.** The route does not make the loader or the pipeline itself and the
warmer does not build one: a process scoped holder (`ReaderLoaders` on Android, `ReaderPipelines` on Apple) hands out leases. The
route acquires a lease when it opens and releases it when it closes; the first lease builds the loader or pipeline with the budget
of its window, a later lease (a second window) shares it so memory stays at one budget, and the last release frees the memory half.
The warmer reads the holder's `current` on every call and does nothing when no reader is open. Without this the warm would land in
the covers' cache or nowhere, and two windows would share a delegate that belongs to one.

**Zoom and the pull hint stay in the renderer.** The zoom scale and the live pull distance change every frame while a finger moves.
The renderer draws the zoom buttons (dimmed at the limits) and the pull hint pill from the shared `ZoomTransform` and
`PullToChange`, gives the one haptic tick, and sends the holder only what it must decide: a `PullReleased`, a tap, a key.

**Chrome: glass is allowed, fades are not.** The chrome is SwiftUI with Liquid Glass on Apple and Compose Material 3 on Android.
A glass surface is never put under an opacity or fade animation; the controls appear and disappear by a visibility toggle and a
slide, and only their content fades (ADR 0009, and the Flutter v4 chrome it follows).

## Budgets

| Budget | Value | Held by |
| --- | --- | --- |
| Decoded bytes of the page cache | 12 screens (Standard) or 7 (Light), capped at 300 MB or 160 MB; Sharper Pages 20 or 10 screens | `ReaderBudgets.imageCache`, enforced by the platform cache |
| One page decoded whole | 32 MB (Standard), 20 MB (Light), side at most the texture limit | `PageDecoding.plan` |
| Time to first page | under 800 ms from the tap on a cached chapter, under 1.5 s on a cold one. The `screen.reader.load` span ends at the first decoded page, not when the body is published | Macrobenchmark and the Apple signpost test |
| First page of a novel | a 200,000 character chapter resumed at 70 percent: `screen.reader.load` (it ends at the first `NovelViewport`, once the pagination has reached the place) under 1.5 s and the `reader.novel.paginate` pass under 1.2 s, off the main thread (ADR 0017) | `ReaderNovelOpenBenchmark` and the Apple novel entry; the first device run commits the baseline |
| Strip scroll | the 99th percentile of the frame duration is at most 1 / the display's refresh rate (16.7 ms at 60 Hz, 8.3 ms at 120 Hz) on the reference devices, so a 120 Hz device keeps its rate | Macrobenchmark `FrameTimingMetric` (P99 of `frameDurationCpuMs` against the refresh rate read from the device), Instruments hitches |
| Memory with a 200 page chapter open | after reading it to the end and back, within the byte budget plus 40 MB of the level at open | Android memory metric, Instruments allocations |
| Memory after the reader closes | back within 50 MB of the level before it opened (ADR 0008) | the same benchmarks close the reader and measure again |
| Reader disk cache | `ReaderBudgets.READING_CACHE_DEFAULT_BYTES`, 1 GB, until the Storage slice makes it a setting | `ReaderMiscTest`, the native cache tests |
| Background fetches | 4 at once (2 Light) | `PreloadGate` |
| Idle cost | nothing runs per frame or per second while the reader is still; the only timers are single delayed tasks (the progress write, the chrome hide, the reading time credit every 2 minutes, the info bar clock at the minute while it shows) | `ProgressTracker` and `ChromeAutoHide` arm one delay on movement |

## Consequences

- Three renderers (Android, iPhone and iPad, Mac), three sets of scroll and zoom code. The decisions that make them behave the same are shared and tested on the
  JVM: tap zones, key maps, the paged step, chapter stepping, pull thresholds, progress cadence, the strip geometry, the zoom
  arithmetic, the decode plan and the preload gate. Anything a renderer decides alone is limited to pixels.
- The zoom layer on each platform is custom code with the usual edge cases (pinch while flinging, pan handoff, zoom out below 1).
  Those are covered by on device checks listed in the design, because they cannot be unit tested.
- The lazily decoded `CGImage` behind `CATiledLayer` leaves some decode caching to the system. The Apple performance test
  measures a 900 by 16000 page and the budget above holds it to account. The benchmarks use generated pages and text (Android a
  local fixture source, Apple pages made in memory), never a remote repository.
- The scrambled path holds a page's bytes in Kotlin and in memory, writes nothing to disk, is never warmed and tiles from memory.
  It is rare (no active source sets the flag), and the cost is a repeated fetch when the reader goes back.
- The Mac renderer cannot be unit tested on the Mac itself (no test bundle); its logic is written as Foundation only files the iOS
  bundle tests, and its views are covered by the compile check and a device pass.
- `androidx.recyclerview` is added to the version catalog and to the Android build by the reader build task.
- The Flutter tiling workaround is not ported; it existed for Flutter's texture limit and is replaced by the tiles above.

## Relation to earlier ADRs

- **ADR 0008, "Memory after reading a 200 page chapter: back to within 50 MB of the start".** This ADR does not replace it. The
  two numbers measure different moments. "The byte budget plus 40 MB" is the reader while it is open, at the end of a 200 page
  chapter and back near the start: the decoded page cache at its ceiling plus everything else the reader holds (up to 300 MB plus
  40 MB on a Standard window, about 125 MB plus 40 MB on a phone). "Within 50 MB of the start" is the process after the reader is
  closed, measured against the level before it opened: the reader's own memory cache is released on close (see "The reader owns
  its image caches"), so only the covers' caches, at their ADR 0011 sizes, remain and the figure holds (the Flutter app lowered one shared cache from the
  reader budget back to its idle size on close; two caches make that a release instead). Both are measured by the same benchmark,
  the second after it closes the reader.
- **ADR 0008, "every frame at the display rate".** Stated as a test: the 99th percentile of the frame duration is at most 1 / the
  display's refresh rate, which is 16.7 ms at 60 Hz and 8.3 ms at 120 Hz.
- **ADR 0011, the sizes of the image caches.** They are the covers' and stay as they are. The reader derives its own memory and
  disk caches with the sizes above, inside its own folders, so the covers keep their limits and the reader gives its memory back
  on close.
- **ADR 0011, rule 2 of the resolver (an address that is not http or https gets a placeholder).** The `file` references a completed
  download will produce need a `file` branch in the resolver and the loaders. That belongs to the Downloads slice; the reader
  asks for downloaded pages through the `DownloadedPages` seam, which has no binding until then.
- **ADR 0010 and ADR 0011, the descrambler.** The `scrambled` flag of a chapter's pages is new extension API: no active Inkstone
  extension sets it yet, so the platform descramble path is built and tested and unreachable in production until one does.
