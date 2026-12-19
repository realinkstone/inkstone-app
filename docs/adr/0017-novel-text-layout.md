# 0017. Novel text layout

Status: accepted

## Context

The Flutter novel reader lays text out with Flutter's own paragraph engine, paginates by measuring each paragraph with a
`TextPainter`, remembers where the reader was as a page number plus a share of the page, and anchors highlights, notes and
bookmarks by their text. Pages, positions and marks are three places where a change of font, size, margin or window could lose the
reader's place. The native rebuild has no Flutter paragraph engine: Apple lays text out with TextKit 2 and Android with
`StaticLayout`, and shared Kotlin cannot measure text at all. Everything that decides where a page ends, what a resume position is
and where a mark sits still has to be the same on both platforms, because the backup of the Flutter app and the account carry
positions and marks between them.

## Decision

**Text is measured natively and decided in shared Kotlin, through one narrow interface.** The platform implements
`ParagraphMeasurer.lines(text, width)`, which returns a `LineMetric` per laid out line: its first and last character offset, its
height with line spacing, and how far glyphs reach above and below the line box (tall accents, descenders). It is TextKit 2
(`NSTextLayoutManager`, line fragments) on Apple, `UITextView` on iPhone and iPad and `NSTextView` on the Mac, and `StaticLayout.Builder` (no hyphenation, the setting's line spacing, inter
word justification when Justify is on) on Android. The shared `ProsePagination.paginate` takes the paragraphs, the measurer, the
text area and the paragraph spacing and returns pages of `ProseSlice` values: a paragraph, a character range, the vertical range of
the lines, and the clip window that keeps glyph bleed from being cut. A line never splits across pages, a lone first line is not
left at the foot of a page and a lone last line takes one more line along. The platform draws a page as one text view holding the
text of its slices, laid out with exactly the settings the measurer used (the same width, font, size scale, line spacing and
justification, simple line breaking, no hyphenation), so it breaks lines where the paginator measured: the pixels are the
platform's and the page breaks are shared and tested. A slice's vertical range is the paginator's arithmetic and not a rectangle the
platform clips to; the clip window only widens the view's visible bounds so glyph bleed is not cut. Each platform builds the
measurer's layout and the page's from one function, and a test checks that a page's text lays out in the line count its slices
measured.

**Positions are character offsets, never pixels or page numbers.** A place in a chapter is a `ProseAnchor` (paragraph, offset in
the paragraph). The page of an anchor (`pageOf`), the anchor at the top of a page (`anchorAt`) and the page to restore after a
reflow (`reflowedPageIndex`, `resumePage`) are shared functions. When the reader changes font, size, margin or rotates, the app
paginates again, takes the anchor of the page it was on, and shows the page that contains it. A resume from the history or the
account is a fraction, converted by `ProseDocument.anchorAt(fraction)` with the same arithmetic on both platforms. A row the
Flutter app wrote holds the pixel share of a scroll or a page's trailing edge, `(page + 1) / pageCount`; `resumePage` is the
rule that snaps such a share to a page, kept for the backup slice. Rows this app writes are character shares.

**Reading progress is a share of the characters of the chapter**, not a page index. It does not change when the layout does, it is
what the history stores (`fraction`), and a position written on a phone lands on the same sentence on a tablet.

**Marks are anchored by text.** A highlight, a note or a bookmark stores the quoted text, the text before it, which occurrence of
that text in its paragraph, the paragraph index, and the chapter fraction (`NovelMark`). `MarkAnchors.place` finds the quote again
after the chapter text changed or reflowed: first at the stored paragraph with the prefix, then by occurrence, then anywhere in
the chapter, with whitespace and quote characters normalised on both sides. A mark whose text can no longer be found is kept and
listed, and not drawn. Nothing about a mark depends on the font or the window. The store is `NovelMarks` (SQLite, migration 4).

**The page is a text view of one page.** In paged mode a page is one non editable text view holding the attributed
text of its slices, laid out as the measurer was (above), which is selectable while selection is on (TextKit 2 `UITextView` on
iPhone and iPad, `NSTextView` on the Mac, a `TextView` with a custom selection action mode on Android), so the
platform's own selection handles, magnifier and accessibility work. Text is selectable only while Show Actions On Long Tap is on,
or on the Mac, where a mouse selects (`NovelSelection.selectable`); with it off the long press belongs to the reader, which uses it
to stop auto scroll and to offer turning selection on once. In scroll mode the chapter is a list of paragraph views, one
per paragraph, recycled, each laid out by the same engine at the same width; the visible first line gives the `NovelViewport`.
Selection is within one paragraph in both modes, which is what the `Selection` event carries. Highlights, note underlines, find
hits and the current hit are drawn as attributes from `ProseDecorations.runs`, merged by the shared code so overlapping marks
resolve the same way on both platforms.

**Fonts.** `NovelFont` names fourteen faces: the system face, and thirteen bundled families (thirteen files and thirteen licence
texts; OpenDyslexic is an OpenType file, the rest TrueType). A face has a `sizeScale` measured from
the font files so that "100%" looks the same size across faces, and the layout uses `fontSize * sizeScale`. The bundled font files
ship in the native resources (Android `res/font`, Apple the asset bundle registered at launch) by the platform text tasks; the
system face uses the system's dynamic type base. Libre Baskerville and Lexend are variable fonts and the Flutter app pins them to weight 400 so they do not render at their heaviest
instance; Android pins it in the `font-family` XML (`android:fontVariationSettings`) and Apple with a CoreText variation on the font
descriptor. A missing face falls back to the system face and the layout is measured with the
face actually used. First Line Indent is text, not layout: `ProseText.indentParagraphs` prefixes an ideographic or four space
indent, so the measurer sees it.

**Find, share and e-ink are seams on top.** Find in Chapter is `ProseFind` over the paragraphs (case insensitive, at most 2000 hits,
character ranges), and the page of a hit is `ProseFind.pageOf` over the same pagination. Share as Card is an editor (template,
font, page colours, a name, a preview) that renders a quote onto a card bitmap with the platform's drawing code, on demand, and shares
an image; the text on the card is cut by the shared `ExcerptCard.quote`, so both platforms print the same words. On Android the card is a PNG in the cache
directory shared through a `FileProvider`, because an image `ACTION_SEND` needs a content URI. The e-ink refresh uses the shared
`EinkRefresh` and `FlashCounter` rules and a flash command.

**Cost is bounded and cached.** Measuring is the expensive step. The measurer is called once per paragraph and width and its answer
is cached by the platform for the session, so a rotation back to a known width, a resume, and a mark placement repeat no layout.
Pagination of a 200,000 character chapter runs off the main thread and is cancelled by a newer request; the shared function itself
is budgeted at 50 ms for the arithmetic over measured lines. The measurer's own time is on top and is a native benchmark: both
platforms' benchmark tasks have a novel entry (a 200,000 character chapter, resumed deep) that reads the two spans above.
Pagination is one pass from the first paragraph, because a page break depends on the page before it and `pageOf`, `anchorAt` and
`reflowedPageIndex` need every page; there is no incremental API. So a page deep in the chapter appears when the pass reaches it: a
first open shows the loading state until then, and a reflow keeps the old page on screen until the new pagination is ready for it.
A deep resume therefore costs most of the pass, which is budgeted and measured, not hidden: a 200,000 character chapter resumed at
70 percent shows its first page within 1.5 s (the `screen.reader.load` span, which for a novel ends at the first `NovelViewport`),
and the pass itself (`reader.novel.paginate`) takes under 1.2 s, off the main thread. Scroll mode lays out only the paragraphs near
the viewport.

## Consequences

- Two layout engines will break a few lines differently (hyphenation is off, but kerning and Unicode line breaking differ at the
  edges). That is accepted: page boundaries need not match across platforms, only a position must, and a position is an offset.
- A position written by the Flutter app is a scroll share or a page share, not a character share. Read as a character share it
  lands within a page of where the reader was, because text is spread evenly; the backup slice may refine it with `resumePage`
  once history rows say which app wrote them (design section 19).
- Marks survive reflow and edits to the chapter text at the cost of a text search per mark when a chapter opens; a title is capped at
  5000 marks and the search is linear in the chapter, so the work is bounded and is covered by a budget test.
- Cross paragraph selection is not offered, as in the Flutter reader.
- The two bundled font sets must stay the same thirteen families. A new face is added to `NovelFont` at the end, and an older build
  reading its name falls back to the system face.
