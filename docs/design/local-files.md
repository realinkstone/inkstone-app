# Local Files

Read comics and books the reader brings as files: import from Settings, Library, Local Files. An imported title is a title of the
source `local`, so the series page, the Library, History and the readers treat it like any other.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| Formats | `data/local/format` | natural sort, magic byte detection, a tolerant markup reader, `EpubReader`, `MobiReader`, `PlainText`, `ComicInfoReader`; plain Kotlin over bytes |
| Tables | `core/database` migration 9 | `importedSeriesEntity`, `importedChapterEntity`; no page list is stored |
| `LocalLibrary`, `SqlLocalLibrary` | `data/local` | titles and chapters, with chapter counts and a has-titles flow |
| `LocalFiles`, `LocalFilesRoot` | `data/local` | the folder layout `<root>/<series>/<chapter>/...`, page listing, `file://` addresses |
| `LocalImporter` | `data/local` | picked files to chapters of one title; reports skipped files and why |
| `LocalCovers` | `data/local` | a cover from the pictures a title already has |
| `LocalSourceClient`, `LocalBuiltInSource` | `data/local` | the `SourceClient` for `local`; the built in source record |
| `BuiltInSources`, `BuiltInAwareRepository` | `data/sources` | how a source that is part of the app joins the installed list and the runtime |
| `LocalFilesViewModel` | `feature/settings/local` | the page: titles, pick, choose where files go, run, result, rename, delete |
| `androidLocalModule`, `AndroidPdfRasterizer` | `androidApp/.../local` | the folder under `filesDir`, PDFs drawn by `PdfRenderer` |
| `appleLocalModule`, `LocalPlatformBridge`, `SwiftPdfReader` | `shared/appleMain`, `apple/.../Features/Local` | the folder under Application Support (out of backup), PDFs read with PDFKit through a Swift delegate |

## Rules

- A file's kind is its bytes, not its name: zip (an EPUB has `META-INF/container.xml`, any other zip is a CBZ), PDF, RAR, MOBI
  (`BOOKMOBI` at offset 60), pictures, and text by extension. Comics and prose cannot be mixed in one import or added to a title
  of the other medium.
- Files are numbered in natural name order after the title's last chapter. A file that cannot be imported is skipped and listed;
  only a pick with nothing importable fails whole. A copy the platform made (`temporary`) is deleted when the importer is done.
- A book (EPUB, MOBI) is a whole title, not a chapter of one. Two or more books picked together, or in a folder, become one title each,
  named by the book (its own title, else its file name), and the sheet asks for no name; any other file picked with them (a text file)
  shares the title the reader typed. Picked into a title the reader already has, every file goes into it, books included. One book that
  cannot be read (copy protected, damaged) is listed as skipped and the others still go in.
- A CBZ is unpacked below its chapter folder; entries are checked for `..` and absolute names, and hidden files and `__MACOSX` are
  not written. The pages are the picture files found in the folder (folders inside count), sorted by their path. An EPUB or an MOBI
  becomes one prose chapter for each chapter the book has (see below), numbered in reading order, and its cover is kept beside the
  first. A text or Markdown file is one chapter. A picture is a one page chapter. A PDF keeps its original and draws each page the first time it is opened.
- The cover is the first file that really is a picture among: a sidecar, the EPUB or MOBI cover, the page ComicInfo calls the front
  cover, a page named like a cover, then the first pages. It is copied as `cover.<ext>`; no re-encoding.
- Addresses are `file://` and the absolute path, never URL encoded, as the downloads are.
- A built in source appears in the installed list with `builtIn` set, and only once something is imported. Browse, Search, the
  Sources list, Source Safety, the sources backup and the library update check skip it; gating, History and the Library do not.

## EPUB chapters

`EpubChapterDetector` trusts the author's own structure first: the table of contents (the EPUB 3 navigation document, else the EPUB 2
NCX), including entries that point into the middle of one big file (`doc.xhtml#id`); else one chapter per spine document, a document
under 120 characters folded into its neighbour; else the headings (`h1` to `h3`) of a book that is one document; else paragraphs that
read like "Chapter 12", "Prologue" or "第一章". Text before the first contents entry is a chapter of its own ("Front Matter") when it is
200 characters or more, and part of the first chapter when it is shorter. Two entries at one place name the chapter after the deeper
one. A book with one chapter takes the book's own name. The navigation document is not part of the text when it lists chapters.
A contents of 4 entries or more is trusted. One of 2 or 3 entries is kept unless an entry is 30,000 characters or longer and a finer
split (spine, headings, lines) finds at least 4 chapters and twice as many. A page with no heading is named from its first lines when
they read like "Chapter 12" (a short line after it is the subtitle), and unnamed pages at the very start (up to 6,000 characters
together) are "Front Matter".

An MOBI has no contents the reader can trust, so the same detector runs over the text split at its `mbp:pagebreak` marks. The MOBI
reader strips the trailing data every text record carries (the extra flags at offset 0xF2 of record 0: multibyte overlap and the
backwards varint entries) before it decompresses, since left in they garble the text and a back reference of distance zero crashed it.
`BlockText.extract` reads the same text as `BlockText.of` and notes where each wanted id and heading starts, so the cuts fall on them.

A book is refused whole only when it is copy protected: an `encryption.xml` that declares anything but the two font scrambling methods
(IDPF and Adobe), or declares nothing it can be read by. A book that only scrambles its fonts imports. A watched folder keeps one file
as one chapter (the folder's layout makes the title), so `importChapter` joins a book's chapters into one body.

### Picture EPUBs (manga)

An EPUB whose pages are pictures is a comic, not a book of text. `EpubReader.pictures` calls it that when its pages (spine documents
that show a raster picture and hold under 120 characters of text) number at least 2 and the text documents are no more than a
quarter of them, or when the package says the layout is fixed (`rendition:layout` pre-paginated, or the Kindle `fixed-layout` flag),
whatever text rides on the pages. A book with more than 12 text pages is dropped from the test early, so a long novel costs little to
ask about. A picture is an `img`, an SVG `image` (a `.svg` picture is not a page), or the background picture of an element: its style
attribute, a `style` block or a linked style sheet, matched by class, id or tag (the last part of a selector; pseudo elements,
attribute tests and `*` paint no page; `@media` rules count). One document may hold every page, as a strip does; the pictures are
taken in document order. The book stays a book to pick (two picked together are a title each, named by the book) but its medium is
Comics, so it cannot be mixed with prose. Its chapters are comic pages copied out as numbered files (format Image, so the page list
and cover are the CBZ ones). They are the contents' entries, down to the picture a `doc#id` link points at, with the cover, credits and
the like folded away: a chapter under 3 pages joins the next one, a short last one joins the one before, a contents with more than one
entry for every 3 pages lists pages and is ignored, and fewer than two left means one chapter named for the book.

The importer reports which picked files are picture books (`pictureBooks`, `FolderPreview.pictureBooks`) so the sheet offers comic
titles for them. A watched folder sorts files by extension in the pure planner, so the scanner opens each new EPUB once
(`ChapterImporter.pictureBook`) and plans again with the ones that are pictures (`pictureBooks` of `FolderPlanner.plan`); an EPUB
already imported is known by the comics title it sits in and is never opened again. There a picture EPUB is one chapter, the volume,
named for its file, as a CBZ is. One an older version refused ("is a comic but its folder holds novels") is tried again.

Limits: reading direction is one global setting (`readingMode`), so a right to left book (`page-progression-direction`) is read in
the mode the reader chose; a title has no direction of its own. A file at the same path that changes from a text book to a picture book
(or back) is not moved to the other medium's title; it fails as a mismatch.

## Folders

A picked folder is copied into the cache with its structure (only pictures, books and archives are kept) and scanned by `FolderScan`:
every folder of pictures is a chapter named for the folder, every book or archive file is a chapter, and chapters run in natural order
of their paths. Loose pictures beside chapters are a cover (`cover`, `folder`, `poster`, `front` or `thumb`) or extras, never pages.
Hidden entries and `__MACOSX` are skipped; a file of a type we do not read is passed over without being reported. The choice sheet
lists the chapters it found, and the same rules as files hold after that (one medium per import, new title or an existing one, books
a title each).
Android walks the tree through `DocumentsContract`, Apple copies with `FileManager`.

## Storage

The Local Files page opens the Storage page: what the app keeps by kind (downloads, imported titles, page and cover images, the log
and automatic backups), the Reading Cache limit (100 MB, 500 MB, 1 GB by default, 3 GB, 10 GB or unrestricted) and Clear Reading
Cache. The limit sizes the readers' own disk cache when a reader opens (`ReaderCacheSpec`, `ReaderStackSpec`); the covers cache keeps
its own size. `StorageProbe` is the platform seam that measures and empties the caches.

## Left out on purpose

- Backing up imported titles: the Flutter backup does not hold them either, and the files stay on the device they were imported on.
- Cover reconcile after the container moves: the cover is stored as a file name inside the title's folder, not a path.

## Watched folders

Settings, Local Files, Library Folders: a folder the reader picks once is kept in step with the imported titles. The files in it are
never changed. A scan copies what is new or changed into app storage, flags what disappeared, and never deletes a title or chapter the
reader can see.

| Piece | Where | What it holds |
| --- | --- | --- |
| `FolderPlanner` | `data/local/folders` | pure: a directory listing becomes titles and chapters (a top level file is its own title, a top folder is a title, a folder of pictures is a chapter, a `cover`, `folder` or `poster` picture is the title's cover), then is diffed against what an earlier scan imported |
| `WatchedFolders`, `SqlWatchedFolders` | `data/local/folders` | the folders (`watchedFolderEntity`, migration 10); what a scan skipped and its last report are JSON in the row; the id of a removed folder is remembered by its identity so adding it again keeps every title id |
| `FolderBackend`, `FolderAccess`, `PathFolderAccess` | `data/local/folders` | the platform seam: open a grant, list below it, make one file readable. `PathFolderAccess` lists plain files with okio |
| `FolderScanner` | `data/local/folders` | one scan at a time, the same folder joins a scan already running; progress per folder; the launch scan (5 s after start) and the scan when the app comes back (a folder not scanned for 15 minutes) |
| `ChapterImporter` | `data/local` | `DefaultLocalImporter` importing one chapter under ids the scan chose |
| `LibraryFoldersViewModel` | `feature/settings/local/folders` | the section: rows with health, counts, progress and the last report; add, reconnect, rescan, auto scan, remove (keep or delete the copies), remove chapters whose file is gone, restore deleted titles |
| `SafFolderBackend` | `androidApp/.../local` | a Storage Access Framework tree with a persisted read grant, listed through `DocumentsContract`, a file copied to the cache to be read |
| `SwiftFolderAccess`, `AppleFolderBackend` | `apple/.../Local/Folders`, `shared/appleMain` | a security scoped bookmark resolved by Swift (made again when stale), after which the folder is plain files for okio |

Rules worth knowing:

- Ids are stable: a title is `lf-<folder>-<hash of its path and medium>` and a chapter `c-<hash of its path>`, so a rescan finds what it
  already imported. Comics and novels in one folder are two titles (`Name` and `Name (Novels)`).
- A changed file (size or date) is imported beside the old copy and swapped in, so a failed import leaves the old copy. The id and the
  number stay, which keeps reading progress.
- A file that moved inside the folder with the same size and date keeps its chapter. A file that is gone is flagged missing and kept; it
  comes back when the file does. An empty listing of a folder that had content, a listing cut at 20,000 entries, or a subfolder that
  could not be read proves nothing about absence, so nothing is flagged.
- A file that failed is not tried again at the same size and date unless the reader rescans by hand. A title the reader deleted by hand
  is remembered and not brought back until Restore Deleted Titles.
- A folder whose grant was revoked needs Reconnect, a folder that is gone can be retried or located again (Link a different folder?
  asks when the pick is not the same place). Its imported titles stay either way.
- The Mac App Store build gets the user selected files read entitlement and the app scope bookmarks entitlement.

Not built: a folder on a network share that needs credentials, and a Mac direct build that has no bookmark falls back to the plain path.

## CBR
A CBR (RAR 3 or RAR 5) is unpacked below its chapter folder like a CBZ: the same page rules, ComicInfo and reading order. The unpacking is the
platform's, through `RarExtractor` (`data/local`), because no shared code can: Android uses libarchive (`LibarchiveRarExtractor`, the
`me.zhanghai.android.libarchive` port, which reads RAR 5 where JUnRar cannot), Apple uses the system libarchive through the `CLibArchive`
module map (`apple/Shared/LibArchive`, the SDK ships the library but not its header) in `SwiftRarExtractor`. Each file is streamed to disk.
`RarEntries.target` decides where an entry goes and refuses one that climbs out of the folder, so the rule is one rule on both platforms.
A password protected archive says so and is skipped; the rest of the pick still goes in. Without an extractor a CBR is reported as not
importable yet. Not verified on a device: there was no RAR file to try.
