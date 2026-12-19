# Page curl

The Page Curl setting of the comic and the novel pagers: a horizontal paged turn follows the finger like paper and rolls over a cylinder whose axis is the fold. Ported from the Flutter `PageCurlView` and `page_curl.frag`.

## Shared rules (`core/model/reader/curl`)

`SheetCurl.poseAt` (fold, direction, radius, shadow for a progress 0 to 1, a size, a reading direction and a tilt), `CurlGesture` (the drag state machine: begin, move, release, edge), `CurlSpring` (closed form critically damped settle), `Easing`. Pure Kotlin with tests in `PageCurlTest`; every platform calls the same rules, only the picture and the drawing differ.

## How a turn runs

1. A drag (or a key, a tap, a wheel notch) picks a direction. The sheet is the page showing going forward, the one before it going back.
2. A picture of the sheet is taken. The pager is moved to the page the turn reveals, under an overlay that draws the picture through the curl shader.
3. The finger moves the progress; on release a spring finishes or undoes it (a timed 520 ms run for keys and taps).
4. The pager is put where the turn ended while the overlay still covers it, then the overlay goes. Viewport reports are held from the start of a turn to the end, so the holder hears one settled move.

Only the page itself rolls. The host reports where the turning page is drawn in its cell (`curlPage`, from `PageView.pictureBounds`), the shared rules size the roll by that rectangle (`SheetCurl.poseAt(t, page, ...)`, `SpineGeometry.page`) and the shader keeps the backdrop around it still, so black bars never curl.

## Spreads

Between two spread cells one leaf lifts at the spine, like a book. Both spreads are pictured; the leaf is the second page of the spread the turn leaves (the right one going left to right, the left one going right to left) and rolls toward the spine. Its back shows the first page of the spread the turn reaches, with the front's ink bleeding through, the half that stays takes a soft shadow past the lifted edge, and where the leaf has lifted the live pager shows the page after it. Progress 0 is the lower spread, 1 the upper; a back turn runs the same pair backward. Drawn by the AGSL shader on Android (`CurlShader.SPINE_SOURCE`, checked on the Honor in both directions and in portrait and landscape) and by `spine_fragment` of the Metal renderer on iOS, iPadOS and the Mac (`PageCurlCoordinator`, `MacPageCurl`; the source compiles on the Mac GPU, an offscreen render of it shows the same book turn as Android, and the app builds; not yet seen by finger). The roll's light is one ramp (`rollLight`) from the flat back through the crest into the shadow, so no band stands out.

The novel pager's two column screens are spreads too: the leaf is the whole half of the screen (margin and gutter included, so no page rectangle is given), the back shows the next screen, and the host lays the text of a screen out before a picture is taken of it (`ProsePageView.ensureLaidOut`), because TextKit 2 lays out lazily and a leaf photographed too early had no text on its back. The picture is taken on the page's own colour, never on black.

A finger turn tracks the finger over the leaf's width (the half of the screen), not the whole screen, so the fold stays under the finger from the outer edge to the spine. A leaf settles on `SpineSpring` (stiffness 75, about three quarters of a second) and a timed turn of a spread runs `AUTO_SPINE_MILLIS` (780), both slower than a sheet, so a page of a book does not snap shut.

A page that is not drawn yet, a zoomed in page, a page drawn from tiles (Mac) or a failed picture makes the turn a plain one, by the same rule as the curl.

## Platforms

| | Picture | Drawing | Input |
|---|---|---|---|
| iOS, iPadOS | `drawHierarchy` of the collection view | Metal, source compiled at runtime, `CAMetalLayer` overlay | pan recogniser |
| Android 13+ | render node into an image reader (pages are hardware bitmaps) | AGSL `RuntimeShader` view | `ZoomLayout` and `NovelRootView` intercept |
| macOS | `cacheDisplay` of the pager | same Metal renderer, `MacCurlOverlayView` | two finger swipe, keys, wheel notch, click zones |

Older Android turns plain. The row is offered where `ReaderDevice.supportsPageCurl` is true. Reduce Motion, animators off and e-ink turn it off.

## Not built

Seeing the spine curl by finger on the Mac, a mouse drag on the Mac, vertical paging.

A drag past the first or last page does not turn anything: the host reads `CurlGesture.edgeDrag()` after each move and shows the chapter pull hint, and the chapter opens when the finger lifts, judged by the reader's own Pull threshold (see `chapter-continuation.md`).
