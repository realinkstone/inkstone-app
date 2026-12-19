# Library Migration

Moving saved titles to another installed source's copy of them (the Flutter `SourceMigrationScreen`, `SourceMigrationController` and
`MigrationCarryOver`). The reader picks titles in the Library (the selection bar's More menu on Android, the selection menu and the
cover menu on Apple), picks a source in the "Migrate to" sheet, and watches the migration page search it.

| Piece | Where | What it holds |
| --- | --- | --- |
| `MigrationMatching`, `MigrationCarry`, `MigrationOptions`, `MigrationSummary` | `core/model/migration` | title similarity (Dice over bigrams), Deep Search phrases, name keys, chapter number keys, what a move carries; pure |
| `MigrationPreferences` + blob | `core/preferences` | Deep Search and the three carry switches, `migration_preferences_store_v1` (`carryCustomCover` is kept in the file as it came: this build has no custom covers) |
| `LibraryMigration`, `SqlLibraryMigration` | `data/library` | `gather`, `move`, `carry`, each one transaction |
| `MigrationRun`, `MigrationViewModel`, `MigrationSetupViewModel` | `feature/library/migration` | the search, the three lists, the move; the target sheet |
| `MigrationTargetSheet`, `MigrationRoute` | Android `library/migration/` | the sheet and the page |
| `MigrationTargetSheet`, `MigrationView` | Apple `Features/Migration` | the same |

## Rules

- A result scores 0.82 or more: Found, pre-checked. 0.4 to 0.82: Review, unchecked. Below 0.4, or no result, or a failed search: Not Found, which
  cannot be included. Three searches run at once. Deep Search retries a title that scored under 0.4 with up to six shorter phrases.
- Leaving while the search runs asks first and stops it; titles not reached stay where they are.
- Move: the old row goes (its removal is recorded so it syncs) and the new row keeps the shelves with their places, the pin, the date added,
  the tracker score, the latest chapter date and the new chapter count. If the target is already saved, only the old row goes.
- Carry over, as the options allow, for each moved title: the old read chapters map to the new list by chapter number (thousandths; 0 never maps;
  a repeated number marks every copy) and are stored as backfill, the furthest history row is found again by number with its progress and the old
  time, the tracker links are copied (a tracker that is not signed in still gets its link, as restore does). Reading time stays on the old row.
  The old title's marks, history and links are never deleted, so moving back undoes it.
- The old chapter list comes from the old source when it still answers (20 s), else the history rows and the numbers an import knew are all there is.
  The new list is fetched only when something is carried (30 s); a title whose fetch fails still moves, and the summary says progress was not carried.

## Library health banner and the single title entry

The Library shows a banner when saved titles come from sources that are not installed ("3 titles come from sources that are not installed", with
Migrate and Dismiss). `LibraryModel.health()` finds them from the source pills and the installed list; the built in Local source is never missing.
Dismiss stores the set of missing source ids (`LibrarySettings.dismissedHealthKey`), so the banner returns only when the set changes. Migrate
reads every saved title of those sources page by page and opens the "Migrate to" sheet with `matchTarget` on: once a source is picked, the move
narrows to the titles whose own source goes by that source's name (`MigrationMatching.sourceMatchesLabel`), and to all of them when none does,
which is the ordinary move off a source that no longer exists.

The series page's More menu has Migrate, for a saved title that is not an imported file. It opens the same sheet for that one title.

Custom covers do not exist in this build, so there is no Carry Over Custom Cover switch.
