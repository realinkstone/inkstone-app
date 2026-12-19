# Edit Details and custom covers

The Flutter `EditTitleDetailsSheet`, `TitleOverrideStore` and `CustomCoverService`: the reader gives a title their own display title,
raises its content rating, and picks their own cover. All of it stays on this device, the title as the source calls it is never
changed, and it works for a title that is not saved (the title and the rating; a cover is for a saved title, as in Flutter).

## Model (`core/model/library`)

- `TitleOverride` (title, rating, updatedAt) and `TitleOverrides`, the immutable document keyed by `sourceId:mangaId` (`libraryKey`).
  `setDetails` cleans the title (trim, 120 characters counted as code points, blank is none) and takes Mature or Restricted only;
  both empty removes the override; the same instance comes back when nothing changed. `merge` is the Flutter restore rule: an
  incoming override goes in only when this device has none for the title or an older one. `keysMatching(needle)` names the titles
  whose own display title holds a search text.
- `TitleDetails` is what the sheet starts from; `TitleOverrides.ratingChoices` lists the ratings after Default: Mature, and
  Unrestricted only when unlocked or already chosen. Default is not in the list (a Kotlin `List<ContentRating?>` exports to Swift with
  `NSNull` members).

## Storage (`core/preferences`)

- `TitleOverrideStore` over the DataStore key `title_override_store_v1`, in the Flutter shape (`{"titles": {key: {title, rating,
  updatedAt}}}`, rating `mature` or `restricted`), with a backup adapter that merges and a takeover of what a restore left in the
  retained blobs. The key is filed under Other Settings, so it travels in file backups and not in the iCloud snapshot.
- `CustomCovers` over a folder (`custom_covers/` next to the preferences) and `custom_covers_store_v1`, which keeps which file is
  whose. A cover file is named for the title and the time, a new name each time, so the image caches of both platforms let go of
  the old picture; `adopt` moves a JPEG the platform prepared into place and deletes the old file; `reset` deletes; `carry` copies a
  cover to another title (Library Migration). It is device only and not in any backup, as in Flutter, where the backup carried
  `hasCustomCover` and the original address.

## Where it shows

- Series page: `SeriesUiState.details` and `customCover`; the header, banner and panorama take the display title and the cover;
  events `SaveTitleDetails`, `SetCustomCover(path)`, `ResetCover`, `CoverPictureFailed`. Overflow menu: Edit Details, Cover.
- Library: cards and Continue cards take the title and cover when the state is built (a card the reader changed nothing for is the
  same card). The search finds a renamed title by its new name and by the original (`LibraryQuery.alsoMatching` joins the title keys
  with `titleKey LIKE`). The selection menu and the cover context menu (Apple) have Edit Details for one title; the sheet is state
  (`LibraryUiState.details`, `EditDetails`, `SaveDetails`, `DismissDetails`).
- History: rows take the title and cover, and the search finds both names.
- Content rules: `ContentRules.titleRatings` rides with the rules (`DefaultContentAccess` combines it from the store), and
  `actionFor(series, source, declared)`, `safetyOf(series, ...)` and `SafetyLens` raise the declared rating by the title's own, as
  by the source's floor (the higher wins; nothing here lowers a rating or lifts a Parental Controls block). Applied in the Library
  gate and cover marks, History and Continue, the home widget, Discord presence, update notifications, the series page and every
  open of a chapter.
- Android: `EditDetailsSheet`, `CoverSheet` (photo picker, camera, file, reset), `CoverPicture` (1200 px wide, upright by EXIF, JPEG
  90). Apple: `EditDetailsSheet`, `CoverSheet` (PhotosPicker, camera on iPhone and iPad, file importer), `CoverPictures` (ImageIO).

## Not done

- Choose Source (another source's cover for the title) and Save Cover (share the cover as an image).
- Sorting the Library by title still uses the original title; so do Browse and Search results, which mark a saved title.
- The rating a reader raises is not applied to Browse and Search result gating, where a title is known by its source's listing.
- Not seen on a screen yet.
