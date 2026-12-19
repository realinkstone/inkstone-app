# Library, history, navigation and search

How a reader saves a title, opens the Library tab, files titles on shelves, marks chapters read, continues where they stopped,
sees what they read and when, and how the app finds new chapters for the library, on Android, iPhone, iPad and Mac. It also
holds the navigation of the whole app, which follows the Flutter app (five tabs, the Sources pages under More, a layout the
reader edits, the sidebar, links and shortcuts: section 12), and the Search tab (section 5.6). This is the design, the contracts
that are already in the code, and the split of the work.

Reference: the Flutter app in `boundless-wt/onboarding`: `lib/state/library`, `lib/services/library`,
`lib/services/library_update_service.dart`, `lib/services/library_update`, `lib/services/release_prediction`,
`lib/screens/library_screen.dart`, `lib/screens/library`, `lib/screens/history_screen.dart`, `lib/navigation/resume_resolver.dart`,
`lib/services/backup`, for navigation and search `lib/navigation`, `lib/platform/macos`, `lib/widgets/chrome`,
`lib/utils/adaptive_layout.dart`, `lib/state/preferences/nav_layout_store.dart`, `lib/state/preferences/search_preferences_store.dart`,
`lib/screens/search_screen.dart` and `lib/screens/settings_screen.dart`, and the tests under `test` for those.
Decision records: [ADR 0003](../adr/0003-storage.md) (storage), [ADR 0008](../adr/0008-performance.md) (performance),
[ADR 0012](../adr/0012-navigation.md) (the old three tabs, superseded), [ADR 0013](../adr/0013-library-data-model.md) (the library
data model), [ADR 0014](../adr/0014-library-background-work.md) (background work) and
[ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md) (navigation follows the Flutter app). Rules this design obeys:
[ARCHITECTURE.md](../../ARCHITECTURE.md), [ADR 0004](../adr/0004-state-and-presentation.md),
[ADR 0009](../adr/0009-design-system-and-liquid-glass.md). The conventions of
[the catalog design](catalog-browse-series.md) (one state per screen, outcomes, `NavRequest`, `UserMessage`, the worktree and
heavy build lock rules, the gates) hold here unchanged; this document says where it adds to them. Its section numbers are
cited as "catalog 16.3" and so on.

## 1. What is built and what is not

| Piece | State |
| --- | --- |
| `core/model/library`: `LibraryEntry`, `NewLibraryEntry`, `LibraryRow`, `Category`, `LibraryQuery` and its parts, `LibraryOrdering` (the reference sort and filter), `LibraryStats`, `ChapterCounts`, `ResumeResolver`, `StatusNames`, `StoredNames`, `HistoryRecord` and its parts, update request, report and status, `UpdateSchedule`, the settings value types | Built, tested on the JVM (ports of `library_query_test`, `library_filters_test` and `resume_resolver_test` among them) |
| `core/database`: migration 3 (schema version 4), eight `.sq` files, the tests of the tables and of the notifications a write sends, the upgrade path, every query plan (the filtered shapes included) and the 10,000 title page, filtered page and saved keys budgets | Built and tested. `verifySqlDelightMigration` is green |
| `core/preferences`: `LibraryPreferences`, `HistoryPreferences`, `LibraryUpdatePreferences`, `LibraryContentPreferences` | Contracts only. The DataStore stores are task `storage-setup` |
| `data/library`: the contracts `LibraryRepository` (with `observeSavedKeys`), `LibraryPages`, `CategoryRepository`, `ReadMarks`, `ReadingHistory`, `ReadingRecorder`, `IncognitoSession`, `TitleMarks`, `LibraryUpdateRunner`, `LibraryUpdateStatusStore` | Built |
| `data/library`: `SqlReadMarks` and `SeriesStats`, bound by `libraryModule` in place of the no-op marks | Built and tested over the production schema, with the read marks budget test |
| `data/library`: the other implementations | Not built. Tasks `library-store`, `library-pages`, `reading-history`, `library-update` |
| `data/testing`: `FakeLibrary` (entries, pages and categories in one object, in four files over one store, with a `scanLimit` that makes a hiding rule give short pages), `FakeReadMarks`, `FakeReadingHistory`, `FakeLibraryUpdateRunner`, `FakeRateLaneStatuses` (a paced or paused lane, for the update check and the search fan out), the preference fakes, fixtures | Built, tested |
| `feature/library` (new): the state, event and destination types of the Library tab, Manage Categories, the assignment sheet and the Library Updates page, with skeleton state holders | Built. The state holders are tasks `library-vm` and `library-update` |
| `feature/history` (new): the types of the History tab, with a skeleton state holder | Built. The state holder is task `history-vm` |
| `feature/series`: `SeriesLibraryState`, the chapter progress, the chooser and the new events | Types built, the existing tests green. Behavior is task `series-library` |
| `core/tracing`: span names of the library, the update check, the shell and the search | Built |
| `core/model/navigation`: `AppTab`, `NavLayout` (with its normalization), `ShellTabs`, `SidebarPreference`, `SidebarLayout` and `ShellChrome` (the chrome rule), `AppLink`, `AppLinkParser`, `LinkRouter`, `RootBackPolicy`, `ContinueReading` | Built, tested on the JVM (ports of `nav_layout_shell_test`, `deep_link_handler_test`, `root_shell_sidebar_test` and `root_shell_behavior_test` among them) |
| `core/model/search`: `SearchSettings`, `SearchMatching`, `RecentSearches` | Built, tested (ports of the `matchesSearchQuery`, `sourcesToSearch` and recent search cases) |
| `core/preferences`: `NavLayoutPreferences`, `SidebarPreferences`, `SearchPreferences`, `SearchHistory` | Built over DataStore, bound in `preferencesModule`, tested over the real keys (the library stores are task `storage-setup`) |
| `data/testing`: `FakeNavLayoutPreferences`, `FakeSidebarPreferences`, `FakeSearchPreferences`, `FakeSearchHistory` | Built, tested |
| `feature/shell` (new): the state, events and destinations, `TabSwitchRequests`, `AppLinkRequests`, `ShellViewModel`, `NavigationSettingsViewModel` | Built and tested, except the Continue Reading button, the resume link and the Mac sidebar sections, which are task `shell-vm` |
| `feature/search` (new): the types of the Search tab, with a skeleton state holder | Built. The state holder is task `search-vm` |
| `feature/settings`: the More hub rows (`SettingsRow`, `SettingsDestination`) | Built, tested |
| Compose and SwiftUI screens, the shells, the schedulers | Not built. Tasks in section 17 |

**Scope.** The six areas of the tracker rows Library, Continue reading, Categories and filters, Update checks and new chapter
notifications, Reading history, and Read marks and progress, plus the Series seams (save and remove, read marks, resume).
Not in this slice, each with a seam: downloads (`TitleMarks.downloaded`), the readers (`ReadingRecorder`, `ReadMarks.markRead`
with `ReadOrigin.Reader`, `ReadingHistory.positionOf`, `IncognitoSession`), tracking (`TitleMarks.tracked`, the
`trackerScore` column), migration between sources and duplicate merging (no linked sources: a title is one source and one id),
backup and sync (section 7.6 is the mapping the importer needs), statistics (`readAtEpochMillis`, the history bank).

The slice also carries the navigation of the whole app and the Search tab, by the owner's decision that the Kotlin apps follow
the Flutter navigation ([ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md)). Not in it, each with a seam: the reader
(`OpenChapter` is accepted and dropped), the profile and comment screens (their links fall back to the More tab or are dropped),
tracker sign in (`TrackerCallback` is logged), Downloads, Statistics and Recent Updates (their links are dropped), and the Mac
icon rail.

## 2. Decisions at a glance

| Question | Decision |
| --- | --- |
| State holders | One `ScreenViewModel<UiState, Event>` per screen in `feature/library` (Library, Manage Categories, the assignment sheet, Library Updates) and `feature/history` (History). The series page's holder gains the library and read mark events |
| Tabs | Library, Browse, Search, History, More, in that order, Library first (ADR 0015). Sources is a set of pages under More, not a tab (section 12.1) |
| Navigation | Follows the Flutter app: the reader reorders and hides tabs (`NavLayout`), one rule decides tab bar, docked sidebar or drawer from the window (`ShellChrome`), every pushed screen covers the shell, back is the root guard (`RootBackPolicy`), links are `AppLinkParser` and `LinkRouter`, shortcuts per tab (section 12) |
| Search | A tab: one query asked of every installed source four at a time, never past a paused lane, grouped per source (section 5.6) |
| Keys | A title is `sourceId` plus `mangaId`, a chapter adds `chapterId`, a category is a uuid: the Flutter keys, so a backup record is one row (ADR 0013). A list is keyed by `sourceId:mangaId` |
| Storage | Migration 3: eight tables, eight sort indexes, a partial index for pinned titles, WAL and `synchronous=NORMAL` set by the platform drivers (section 7) |
| Counts | Maintained in the entry row by the code that writes their inputs, in the same transaction. No list query counts read marks |
| Paging | Keyset pages of 60 over one index per sort, built by `LibraryPageSql` from closed enums. Pinned titles are the first page's head. An ordering with no index is made in memory from a light key list. A filter is a residual predicate on the sort's index, never an index of its own (section 7.2) |
| Refresh | `LibraryPages.changes` ticks after every write of the entry, shelf and membership tables and deduplicates nothing. A holder collects store flows and refreshes only while its screen is started, at most once per 500 ms, with one `page` call for the whole loaded prefix (section 4) |
| Which titles are saved | `LibraryRepository.observeSavedKeys()`: the keys of every saved title from one covering index scan, emitted when the set changes. History asks it once and never a question per title |
| Ratings in History | A history row stores the rating of its title (`contentRating`, nullable, not in the Flutter record). An unsaved title is judged by that rating and the source's floor, an imported row by the floor alone (section 5.3) |
| Read marks | One row per finished chapter. A mark costs one row, a series is a range scan, and nothing scales with the library (section 8) |
| Resume | `ResumeResolver` (port of `resume_resolver.dart`) resolves the saved position in the live chapter list: by id, then number, then label, advancing past a finished chapter. A question "Which chapter?" when it cannot decide |
| History | One row per opened chapter, capped at 3000 with the removed time banked. The tab reads all rows in one query and groups them by title, as the Flutter tab does |
| Update check | One use case, `LibraryUpdateRunner`, implemented in `feature/library` over the sources runtime. Lanes, breaker, timeout, batches, deadline, rotation by last asked (section 11) |
| Scheduling | Android WorkManager periodic work, iOS `BGAppRefreshTask`, none on macOS. Battery Saver and Low Power Mode skip a background check. Platform UI tasks, separate from the shared use case |
| Notifications | Content (per title or grouped) is shared and pure; posting, channels, ids and permission are the platform's |
| Content rules | The Library surface has its own three actions (`LibraryContentPreferences`) over the same floors as browsing; a hidden title is dropped by a visibility rule the page applies |
| Images | A cover is an `ImageRef` built from the row, sized to the cell, through the existing pipeline (ADR 0011). A blurred cover is blurred by the view |
| Work split | 23 tasks in 12 waves of at most two, each in its own git worktree |

## 3. Module layout

```
core/model        + library/ (LibraryEntry, LibraryRow, Category, LibraryQuery, LibraryOrdering, LibraryStats, ChapterCounts,
                  ResumeResolver, StatusNames, StoredNames, HistoryRecord, LibraryUpdate, UpdateSchedule, LibrarySettings,
                  ChapterChoices), navigation/ (AppTab, NavLayout, ShellTabs, SidebarLayout, ShellChrome, AppLink,
                  AppLinkParser, LinkRouter, RootBackPolicy, ContinueReading) and search/ (SearchSettings, SearchMatching,
                  RecentSearches)
core/database     + migrations/3.sqm and eight .sq files
core/preferences  + LibraryPreferences, HistoryPreferences, LibraryUpdatePreferences, LibraryContentPreferences (contracts),
                  NavLayoutPreferences, SidebarPreferences, SearchPreferences, SearchHistory (built over DataStore)
core/tracing      + span names: screen.library.load, screen.library.page, screen.history.load, library.update,
                  screen.shell.load, screen.search.run
data/library      + LibraryRepository, LibraryPages, CategoryRepository, ReadingHistory, ReadingRecorder, IncognitoSession,
                  TitleMarks, LibraryUpdateRunner, LibraryUpdateStatusStore; sql/ (SqlReadMarks, SeriesStats); one module per area
data/testing      + FakeLibrary, FakeReadMarks, FakeReadingHistory, FakeLibraryUpdateRunner, FakeRateLaneStatuses, preference
                  fakes (the navigation and search ones included), fixtures
feature/library  (new) LibraryViewModel, CategoriesViewModel, CategoryAssignViewModel, LibraryUpdatesViewModel, update/
feature/history  (new) HistoryViewModel
feature/shell    (new) ShellViewModel, NavigationSettingsViewModel, TabSwitchRequests, AppLinkRequests
feature/search   (new) SearchViewModel
feature/settings  + the More hub rows
feature/series    + library state, read mark events, chooser (types)
shared            + the new holders in Screens, the update bridge
androidApp        + library/, history/, search/, updates/, navsettings/, shortcuts/, the library edits of series/, and the new shell in navigation/ and settings/
apple/Shared/Sources + Features/Library, Features/History, Features/Search, Features/NavigationSettings, Updates/, the library edits of Features/Series, and the new shell in Navigation/ and Features/Settings
```

New edges, all downward:

- `data/library` uses `core/database` (it was a seam module with no storage before) and the kotlinx.serialization JSON library.
- `feature/library` and `feature/history` use `data/sources` (the runtime, the installed list, the rate lane statuses),
  `data/content`, `data/library`, `core/images`, `core/preferences` and `core/tracing`. `feature/history` also uses kotlinx-datetime
  for calendar days. A feature never uses another feature, so the bulk and resume logic that History and Library both need is
  written twice, on purpose and small (section 9).
- `LibraryUpdateRunner` is a contract in `data/library` and an implementation in `feature/library`, because it joins the
  library with the sources, which no data module may do. Apple reaches it through `Services`, as a screen reaches its holder.
  The Android worker is built by WorkManager and not by Koin, so it asks Koin for the runner contract and for the `ErrorLog`
  (the composition root hands `LibraryUpdateScheduling.install` everything else it reads). That is a further caller of Koin
  outside a module definition, besides the composition roots and the screen entry points, and ARCHITECTURE.md lists it (ADR 0014).
- `feature/shell` and `feature/search` use `data/sources`, `data/content`, `data/library`, `core/images`, `core/preferences` and
  `core/tracing`. The title resume logic is written a third time in `feature/shell` (section 12.4), on purpose, because a feature
  never uses another feature.
- The two mailboxes of `feature/shell` (`TabSwitchRequests`, `AppLinkRequests`) are Koin singles that the Android activity and the
  Apple link and shortcut handlers (through `Services`) ask for by type: a further caller of Koin outside a module definition
  (ADR 0015).
- `data/testing` stays the one data module that uses the others.

### Koin modules and their names

| Module value | Where | Listed by the app roots |
| --- | --- | --- |
| `libraryModule` | `data/library`: includes `readMarksModule` (bound), `libraryEntriesModule`, `libraryPagesModule`, `categoriesModule`, `readingHistoryModule`, `libraryUpdateStatusModule` (one file each, empty until their task) | yes (already) |
| `libraryFeatureModule` | `feature/library`: includes `libraryScreensModule` and `libraryUpdateModule` | new |
| `historyFeatureModule` | `feature/history` | new |
| `searchFeatureModule` | `feature/search` | new |
| `shellFeatureModule` | `feature/shell`: the two mailboxes as singles, `ShellViewModel` (`parametersOf(isMac)`), `NavigationSettingsViewModel` | new |
| `preferencesModule` | binds the four navigation and search stores (built); task `storage-setup` binds the four library stores beside them | yes (already) |

The roots add the four feature modules (`libraryFeatureModule`, `historyFeatureModule`, `searchFeatureModule`, `shellFeatureModule`) after `seriesFeatureModule`. `CategoryAssignViewModel` is a Koin `factory` with the
titles it files as its parameter (`parametersOf(listOfSeriesRefs)`); Android asks for it inside the sheet composable with
`koinViewModel(key = ...)`, Apple asks `Screens.categoryAssign(series)`.

## 4. Presentation conventions

Section 4 of the catalog design holds. What is added:

- **The list a screen publishes is a prefix.** `LibraryUiState.cards` holds the pages loaded so far, pinned titles first, and
  `paging.hasMore` says another exists. The state holder asks for the next page on `LoadMore` and refreshes the loaded
  prefix (not the first page alone) when the library changes: one `page(query, null, limit = unpinned cards held)` call, then
  the ask-again rule of section 6 if that page is short, and the whole prefix is published once. It is one call and not chunks
  because an order made in memory (Progress, Random, Custom) reads and sorts the whole key list on every call, and 50 chunks
  of 200 at 10,000 cards would do it 50 times. A holder never holds more than 10,000 cards (about 3 MB); the Swift copy of a
  list per `body` is the cost catalog 6.1 accepted, and the same fix (a chunked state) applies if a `body` passes 4 ms.
- **A holder works only while its screen is started.** A screen with another pushed over it (the reader over History, a series
  page over the Library) keeps its state holder alive on both platforms, and the reader writes a place every few seconds. So
  the Library and History holders take `ScreenStarted` and `ScreenStopped` events (Android: `LifecycleStartEffect`; Apple:
  `onAppear`, `onDisappear` and the scene phase). A holder is started from its creation. While stopped it collects none of the
  store flows (`LibraryPages.changes`, the shelf summaries, `ReadingHistory.records`, `observeSavedKeys`), and when it starts
  again it reads once. While started a change refreshes the list at once, and further changes within 500 ms give one more
  refresh at the end of that window.
- **A tab keeps its holder while another is in front.** Switching tabs does not clear a holder: Android scopes each tab's holder to
  the entry of the tab scaffold and saves its scroll state, Apple keeps the tab's stack and screens alive (section 12.4). So a
  tab that is not in front must not work: the Library and History holders stop on `ScreenStopped`, and the shell, not the tab,
  turns on the Continue Reading collection only while the button can show.
- **Selection is a set of keys in the state.** `LibrarySelection.keys` holds the `LibraryCard.key` of each picked title. A cell
  reads whether its key is in it; the list of cards does not change when a title is picked, so only the cells whose
  membership changed redraw.
- **Cursors are opaque.** `LibraryCursor` is handed back untouched. The fake pages by an index and the database by a keyset;
  a state holder must not read a field of it.
- **A visibility rule, not a filter in the holder.** The content rules that hide a title are a `LibraryVisibility` passed to
  `page`, so the database is asked again when a page comes back short (section 7.4). The holder maps hidden and blurred
  titles from the same rule object.
- **Work that must finish is not cancelled with the screen.** Removing titles, marking read or unread, filing on shelves and
  pinning run inside `withContext(NonCancellable)` and publish their message only while the scope is active (catalog 4).
- **Keyed lists have unique ids.** A card is keyed by the primary key of its row, so duplicates cannot occur; History rows are
  keyed by the title, and two rows of one title are one entry before the list is built. A holder test with a fixture that
  repeats a title covers History.
- **Text in state.** The English sentences a holder authors are the messages (`UserMessage`), the update report text, the
  notification content, and "Chapter N" for an unnamed chapter. Not localized, a stated exception as in catalog 4. Every other
  string a view shows is in the platform's resources.

## 5. Screens

For each screen: what it does, its state and events (the types are in the code, this is the behavior), and what each platform
shows. "Rules" means `ContentRules.forLibrary` (section 10).

### 5.1 Library (`LibraryViewModel`)

**Does.** Lists the saved titles as a grid or a list of covers with unread and new badges, a rail of shelves, quick chips,
filters, a sort, a search, a Continue Reading row, selection with bulk actions, and pull to refresh that checks for new
chapters.

**State.** `phase`, `tabs`, `selectedTabId`, `sort`, `look`, `narrowing`, `sourcePills`, `cards`, `paging`,
`totalTitles`, `continueReading`, `selection`, `update`, `bulk`, `emptyReason`, `error`, `chapterChoices`, `message`, `navRequest`.

**Rules.**
- **The rail.** `all`, then `uncategorized` when some saved title is on no shelf and a shelf exists, then the shelves whose
  `showInLibrary` is on, in their order. With no shelf shown there is only All. `showAllTab` off drops All when another tab is
  shown. A selected tab the rail no longer offers resets to the first (the Flutter `resolveCategoryFilter`). Each tab carries its
  title count from the summaries. The rail is shown only while `look.showFilterChips` is on and some shelf is shown.
- **The query.** The tab gives the scope. The order is `LibraryOrder.resolve(librarySort, shelfOrNull, seed)`: a shelf with its
  own sort uses it, anything else is the Library's sort. A shelf on `customOrder` (nothing in this slice lets a reader arrange
  titles, so only an imported shelf has it, deviation 18) lists its placed titles in the stored order and the rest by title.
  The seed of a shuffle is drawn once when the screen opens. The chip, the Filters sheet (sources, statuses, Type) and the search narrow it. The Type
  filter is saved; the others last for the visit. Downloaded and Tracked read `TitleMarks`, which are empty until the downloads
  and tracking slices, so those chips match nothing and give an empty last page at once (section 7.4).
- **Sorting.** `SetSort(key)` follows the Flutter `setSortBy`: a new key starts ascending, the key already in force reverses,
  random has no direction. The choice is saved. A shelf's own sort wins on that shelf and the sheet says so.
- **Paging.** The first page is `page(query, null, 60, visibility)`. A change of tab, sort, chip, facet or search starts again
  and drops the answer of the one in flight (a generation). `LoadMore` asks for the next page while none is in flight and
  `hasMore`. A short page is not the end (section 6): the holder asks again while the page is short and `hasMore`, at most 4
  times in a row, and without that limit while `cards` is empty, because an empty list is never near its end and `LoadMore`
  would never be sent. Every ask reads a bounded number of rows and moves the cursor on, so the loop ends at the table's end
  (a cursor equal to the one sent ends it too); the phase stays `Loading` (after the first load, `paging.isLoadingMore` stays
  true) and no empty reason is set until a last page has been read. A tick of `LibraryPages.changes` refreshes the prefix by
  the rule of section 4. The first page is traced `screen.library.load`, the others `screen.library.page`.
- **The Continue row.** `continueReading(12, visibility)`: titles with a history row or a read chapter, not finished, most
  recently read first; a title with read chapters and no history goes last. The row is shown while `look.showContinueRail` is
  on, on the All tab, with no narrowing. `Resume(key)` opens the chapter to continue at (section 9). A title with no history row
  opens its page.
- **Hide and blur.** The visibility rule is `rules.actionFor(source, row.contentRating) != Hide` where `source` is the
  installed source of the row, if any. `Blur` sets `coverBlurred` until `RevealCover(key)`, which lasts for the screen. A
  change of the rules or of the installed list refreshes the prefix. A title whose source is not installed has no source rating
  floor and is judged by its own rating.
- **Empty states.** Decided only when a last page (`next == null`) has been read. `NoTitles` when nothing is saved, `TabEmpty`
  for a shelf or Uncategorized with nothing on it, `NoMatches` when the chip, a facet or the search narrows to nothing (with
  Clear Filters), `AllHidden` when titles exist and the rules hide every one. A view shows a progress indicator while `cards`
  is empty, no reason is set and there is no error, and never a blank. The first page failing with nothing kept is `error` with Retry (`Retry`); a later page failing is
  `paging.error` above the kept cards.
- **Selection.** `StartSelection` (long press, and Command click on a Mac) enters selection mode with that title picked;
  `ToggleSelected`, `SelectAll` (every card loaded so far, not the whole filtered list: deviation 18), `InvertSelection` and `ClearSelection` edit
  it. Leaving selection mode is `ClearSelection`, and it is what back does on Android before it does anything else except put
  away a summoned sidebar (section 12.6). The same event is sent by the close icon of the contextual bar on Android, by the
  Cancel button on Apple (the Flutter selection bar has a Cancel) and by Escape on a keyboard.
- **Bulk actions.** `RemoveSelected` removes the picked titles (the view confirms first) in one transaction and leaves selection
  mode. `MoveSelectedToCategory` requests `AssignCategories(series)`. `MarkSelectedRead` fetches each title's chapter list
  through the runtime, three titles at a time and one per source, skipping a title whose source is gone or whose fetch fails, and
  marks its chapters read (`ReadOrigin.Manual`); the message says how many chapters across how many titles, or "Nothing to mark as
  read". `MarkSelectedUnread` needs no fetch: `markAllUnread`. `TogglePinSelected` pins every picked title, or unpins them when
  all are pinned. While a bulk action runs `bulk` carries its action and how many titles are done of the total (Mark Read
  climbs title by title, the others jump from 0 to the total), the selection bar is disabled and a second bulk event is ignored.
  Selection mode is left when the action succeeds; a failure keeps the selection and shows an error message.
- **Refresh.** `Refresh` (pull to refresh) starts a manual check and lets go of the spinner after 2.5 seconds while the check
  carries on and `update` shows its progress. `CheckForUpdates` waits for the check and reports a message: counts of updated,
  failed and skipped titles, or the reason it did not run. A second request while one runs joins it.
- **Header.** N is the selected tab's `titleCount`. The header reads "N titles" while nothing narrows the list, and "M of N"
  when something does, with M the number of `cards` and a "+" after it while `paging.hasMore`: the exact size of a narrowed
  list is known only when its last page has been read, because the content rules are applied row by row (deviation 18). While a
  check runs it shows `update.done` of `update.total`.

**Android.** A `Scaffold` with a top bar (title and count, a search action, a sort and display sheet, a filters sheet, an overflow
menu with Manage categories, Library updates and Check for updates; in selection mode a contextual bar with the count and the
bulk actions). Below it a `PrimaryScrollableTabRow` for the rail, a `LazyRow` of `FilterChip`s for the chips, the Continue row as a
`LazyRow`, then a `LazyVerticalGrid` with `AdaptiveGridCells` (`key = card.key`, `contentType` "card") or a `LazyColumn` for the two
list modes inside a `PullToRefreshBox`. Density sets the maximum tile width: 100, 130 (180 from 600 dp) and 160 (220). A cell is
`CoverImage` sized to the cell, the badges as opaque tinted shapes, a progress bar or a ring by the readout, and a check circle
while selecting. A snapshot flow on `(lastVisibleIndex, cards.size)` sends `LoadMore` (`NearEnd`). The chapter question is an
`AlertDialog`. The header count follows the rule above and a thin `LinearProgressIndicator` under the top bar shows `bulk`. While
`cards` is empty with no reason and no error the grid area shows a progress indicator. `LifecycleStartEffect` sends
`ScreenStarted` and `ScreenStopped`. A long press starts selection and the contextual bar carries the actions, with a close icon at
its start; Android has no context menu. `LibraryRoute` registers a `BackHandler` that sends `ClearSelection` while titles are
selected and the sidebar is not open (`LibraryBackRule.enabled`, section 12.6).

**Apple.** A `ScrollView` with a `LazyVGrid` (or a `List` for the list modes), `.searchable` with `.onSubmit(of: .search)`,
`.refreshable`, a toolbar with a sort `Menu`, a filters button (popover on iPad and Mac, sheet on iPhone) and a More menu, the
rail as a chip strip in a `.safeAreaInset(edge: .top)` strip so the bar's glass sits over the content, selection through
`EditMode`-like state of the screen model with a bottom toolbar of the bulk actions and a Cancel button in the navigation bar
(`ClearSelection`, also on Escape), a cell that appears evaluating
`NearEnd.isNearEnd(index, cardCount)`. On a Mac, Command A selects all, Escape leaves selection, Delete removes, Command R
refreshes and Command F focuses the search. `onAppear`, `onDisappear` and the scene phase send `ScreenStarted` and
`ScreenStopped`. Liquid Glass: the system bars and sheets only, plus the chip strip as the catalog design does (catalog 9);
covers and badges are opaque.

**The Apple context menu.** A cover has a context menu: a Mac right click, a pointer secondary click on iPad, a long press on a
touch screen. It offers Open (one title), Select or Deselect, Pin to Top or Unpin, Add to Category, Mark as Read, Mark as Unread
and, set apart and destructive, Remove from Library; with several titles it drops Open and names the count. The targets are the
clicked title alone outside selection mode and the whole selection plus the clicked title inside it. The menu is built from
what the holder already has and needs no code of its own there: an action first picks the clicked title when it is not picked
(`StartSelection`, which enters selection mode or picks the title) and then sends the existing bulk event (`TogglePinSelected`,
`MoveSelectedToCategory`, `MarkSelectedRead`, `MarkSelectedUnread`, `RemoveSelected`, the last confirmed). The items and the
targets are two pure Swift functions, the ports of `libraryMenuItems` and `menuTargetIds` of `library_context_menu.dart`, with
the Dart test as their Swift test. Download, Edit Details and Migrate are not in it (they need other slices).

### 5.2 Categories (`CategoriesViewModel`, `CategoryAssignViewModel`)

**Manage Categories** lists the shelves in rail order with their title counts, and creates, renames, deletes (the view confirms)
and reorders them. Each row has the options that stay on the device: include in update checks, show in the Library, and the
shelf's own sort. The sort dialog offers `CategorySortMode.offered`, which leaves out Custom Order: nothing in this slice lets a
reader arrange the titles of a shelf (deviation 18), so a shelf has it only when an import brought it, and then it keeps
working; `SetSort` ignores it for any other shelf. A switch for the All tab sits above the list. Names are unique ignoring case; an empty or a duplicate name is
`inputError` with the sentence of the Flutter store (`CategoryNames`). Uncategorized is shown as a row with its count and no
actions. A shelf deleted while it is the selected Library tab resets that tab to All.

**The assignment sheet** opens for one title (from the series page) or a selection (from the Library). Each shelf is a row with
a tri state: none, some or all of the titles are on it now (`CategoryMembership`). Tapping a row makes none or some into all and
all into none (`AssignRow.target`); a row not tapped is left as it is. `CreateAndTick(name)` creates a shelf and ticks it. `Save`
files and unfiles in one transaction and sets `done`. A title that is not saved is skipped.

**Android.** A `LazyColumn` of rows with a drag handle and Move up and Move down actions (so a screen reader and a keyboard can
reorder), an overflow menu per row, switches, a dialog for the sort. The sheet is a `ModalBottomSheet` of `TriStateCheckbox`
rows with a new shelf field and a Save button. **Apple.** A `List` with `.onMove` and the same actions as context menu items, a
`Form` for the options; the sheet is a `.sheet` with a `List` of tri state rows.

### 5.3 History (`HistoryViewModel`)

**Does.** Lists what the reader opened, one row per title, grouped by day, and resumes or removes it.

**State.** `phase`, `sections`, `titleCount`, `sortOrder`, `groupByDate`, `search`, `filters`, `sourcePills`, `facetCounts`,
`emptyReason`, `undo`, `chapterChoices`, `error`, `message`, `navRequest`. A row also carries `inLibrary` and `coverBlurred`.

**Rules.** The port of `groupHistoryByRecency` and its helpers, in the tab's own package so they are pure and tested:
- **One row per title, keyed by source and manga id.** The Flutter code grouped by title text, which merged two sources' copies of
  one name; the Kotlin tab does not (deviation 18). The row shows the furthest chapter the reader opened (highest chapter number,
  the newest of equals, the newest when no row has a number), and that row's time buckets and orders the title.
- **Buckets.** Today, Yesterday, This Week and Last Week by real ISO week, This Month, Last Month, then a month name with the year
  when it is not the current one. Days are local calendar days (kotlinx-datetime). Only the two date orders are headed, and only
  while `groupByDate` is on; every other order is one headerless section.
- **Orders.** Last read, oldest read, title A to Z and Z to A (ignoring case), progress (the furthest along first, the newest
  breaking ties). The order and Group by Date are saved in `HistoryPreferences`.
- **Narrowing.** The search matches the title and the chapter label ignoring case. Facets: Library (any, in the library, not in
  it), Type (comics, novels), sources (one pill per source), and
  Downloaded (`TitleMarks`, empty until the downloads slice). A title is in the library when its key is in
  `LibraryRepository.observeSavedKeys()`, one set for every row, so `HistoryRow.inLibrary` and the two Library pill counts cost
  a lookup per title and no query. Counts per pill count a title once, over the titles the rules show.
- **Content rules.** The rules of the History surface are the Library's (`forLibrary`). A title is judged by
  `actionFor(source, rating)` with `source` the installed source of the row, if any, and `rating` the `contentRating` stored on
  the row shown for the title (the reader hands over the rating of the title it opened). A row with no rating, an imported row
  or a reader that did not know it, is judged by the source's floor and the account floors alone. `Hide` drops the title from
  the list, the pills and the counts and never deletes it; `Blur` sets `coverBlurred` until `RevealCover(key)`, for the screen.
  So a title that was read and never saved is hidden for a signed out reader exactly when the Library would hide it.
- **Shown progress.** `ResumeResolver.shownProgress(fraction, markedRead)`: a finished chapter reads 1000 whatever was saved.
- **Open and Resume.** `Open(key)` opens the row's chapter exactly as saved (`ResumeResolver.openTarget`); `OpenChapter(key,
  chapterId)` does so for one of the other chapters (listed when the row is expanded); `Resume(key)` is the Continue action and
  opens the chapter after a finished one (`resumeTarget`). Each fetches the title's live chapter list through the runtime, honors
  the content rules (a hidden title is not opened: a message), and asks "Which chapter?" (`chapterChoices`) when the resolver
  cannot decide. The reader slice restores the position inside the chapter from `ReadingHistory.positionOf`.
- **Removal and Undo.** `RemoveChapter` removes one row, `RemoveTitle` every row of a title, `Clear(range)` the last two hours,
  today, titles not in the library, or everything (the view confirms). Each returns a `HistoryRemoval`; the holder keeps the last
  one and offers `undo` once. `UndoRemoval(id)` restores the rows, stamped as touched now, and a chapter read again since keeps
  its new row; `UndoDismissed(id)` forgets the removal. The reading time of removed rows moves into the bank, so the total never
  drops; clearing everything zeroes the bank, and Undo gives it back.
- **Two reads.** The table is capped at 3000 rows, so the tab reads all of it in one query (`records`), takes the saved keys from
  one more (`observeSavedKeys`, a covering index scan of at most 10,000 keys, budget 15 ms) and groups on the default dispatcher;
  budget 15 ms for 3000 rows with 3000 saved keys and the rules applied. Both flows are collected only while the screen is
  started (section 4): a reader that writes a row every few seconds must not regroup a History nobody sees. Keyset paging would
  need a per title summary table kept in step for no gain.
- Incognito is the recorder's: nothing here records. The Flutter "start on Downloaded when offline" is not built (no downloads).

**Android.** A `LazyColumn` with sticky section headers (`stickyHeader` with `contentType` "header"), a 58 dp cover, the title,
the chapter label, the time, a progress bar, an expand toggle, swipe to remove with an Undo snackbar, a top bar with search, a
sort and filter sheet and a Clear history menu, a blurred cover that a tap reveals, and `LifecycleStartEffect` for `ScreenStarted`
and `ScreenStopped`. **Apple.** A `List` with `Section`s, swipe actions, a `.searchable` field, a
toolbar `Menu`, a confirmation dialog for Clear, the undo as an alert-free banner (`UserMessage`-like) with a button, a blurred cover that a tap
reveals, and `onAppear`, `onDisappear` and the scene phase for `ScreenStarted` and `ScreenStopped`.

### 5.4 The series page additions (`SeriesViewModel`)

**Save and remove.** `ToggleLibrary` saves the title from the details the page holds (`NewLibraryEntry`: title, cover and
headers, genres, rating, the source's raw status text, the medium, `knownChapterCount` = `ChapterListState.total`, the count the source listed before the
filters and Merge Duplicates, the same number `noteViewed` gets: a filtered count would make the first update check report
arrivals that are not new) or removes it
(no confirmation: the Flutter heart removed at once). The state's `library.inLibrary` follows `observeSaved`. While the call runs
`isBusy` is set and a second tap is ignored. Saving does not file on a shelf; the overflow action "Categories" opens the assignment
sheet. The Flutter duplicate warning (the same title saved from another source) is the merge slice's.

**New chapters.** When the chapter list of a saved title has loaded, the page tells the library (`noteViewed(series, count)`),
which raises the stored total, never reports an arrival, and clears the new chapter count, and prunes read marks of chapters the
source no longer lists (`ReadMarks.prune`; an empty list prunes nothing). Browse and search no longer feed chapter counts
(deviation 18).

**Read marks.** `SetChapterRead(chapterId, read)`, `MarkReadUpTo(chapterId)` (this chapter and every chapter before it in reading
order, by chapter number, ties in the source's order), `MarkAllRead` and `MarkAllUnread`. A row shows `isRead` and, for a chapter
opened and not finished, `progressFraction` from `ReadState.inProgress`.

**Resume.** The Continue button resolves `ReadState.anchor` against the live list with `ResumeResolver.resumeTarget`
(section 9): "Continue" at the resolved chapter, with the saved position as a percent; "Start reading" at the lowest numbered chapter
when the reader has not started; `chapterChoices` when the resolver cannot decide. The resume chapter of the hide read and merge
filters is the resolved one, as before.

**Android.** A heart `IconToggleButton` beside the title, a Categories action in the overflow menu opening the sheet, a context
menu on a chapter row (mark read or unread, mark up to here), a thin progress bar under a chapter in progress, the percent on
the Continue button, an `AlertDialog` for the chapter question. **Apple.** The same as toolbar items, a context menu and swipe
actions on rows, a `confirmationDialog` for the question.

### 5.5 Library Updates (`LibraryUpdatesViewModel`)

The settings page of the Flutter app without its Recent Updates row: Auto-Check for Updates, Check Every (1, 3, 6, 12 or 24
hours: a minimum, not a promise), Notify on New Chapters, One Notification Per Title, Hide Notification Content, Skip Completed
Titles, Skip Unread Titles, Wi-Fi Only, Unmetered Only, Smart Skip, Exclude Uncategorized, the shelves to check (a row per
shelf and Uncategorized, with a summary "All" or "N of M"), the last check (when, how many were checked, updated, failed and
skipped, how long, and the sources that were slow or cut), and Update All. `UpdateNow` runs a manual check and reports a message.
Turning Auto-Check on asks the platform for the notification permission once (Android 13 and later, iOS); a refusal leaves the
checks on and the notifications off, and the page says so. The page is pushed over the shell from the Library tab's menu and from the
More tab, where the Flutter Settings has it under Library.

### 5.6 Search (`SearchViewModel`)

**Does.** Asks every installed source one query and groups what comes back per source, each with its own loading, empty and
error state (the Flutter `SearchScreen`). The search inside one source's browse screen stays (catalog 5.5); this is the tab.

**State.** `query`, `searchedQuery`, `phase`, `sections`, `pendingSourceNames`, `failures`, `emptyReason`, `recent`,
`librarySuggestions`, `options`, `message`, `navRequest`.

**Rules.**
- **Which sources.** The installed sources that are switched on, that the content rules do not lock, that the reader did not
  switch off for search, and that are of the kind the Type option names (`SearchSettings.sourcesToSearch`). Comics is everything
  that is not a novel, and Novels includes a source that offers both. A source left out is never asked.
- **The fan out** (`SearchFanOut`). At most four searches in flight, in the order of the Sources page. A source whose rate lane is
  paused (`RateLaneStatus.pausedUntil` in the future) is passed over until the pause ends: the others go first, and when only
  paused ones remain the run waits for the earliest end. A paced source takes a slot like any other, because its own lane spaces
  its requests. A source that does not answer in 20 seconds fails and frees its slot. Each answer is published the moment it
  lands, so a fast source shows at once. A new query, Refresh or leaving the screen cancels the run, and the answer of an older run is dropped.
- **What a source's answer is cut down to** (`SearchMatching.matches`). Only results that really match the query in their title or
  author, title matches first: a source's own search can be fuzzy and return unrelated titles. The match scope narrows it (Title,
  Author) or moves titles with a matching tag first (Tag). Then the content rules: Hide drops a title, Blur blurs its cover until
  `RevealCover`, for the screen only.
- **Typing.** `QueryChanged` starts a search 400 ms after the last change. `Submit` (the keyboard's search key, a recent search) starts
  one at once. A blank field clears the results and shows the recent searches.
- **Recent searches** (`RecentSearches`). Newest first, copies that differ only in case replaced, sixteen at most, a blank query
  ignored. A submitted query is saved whether or not it finds anything. A search the debounce started is saved only if it found
  something, and a word typed slowly leaves one entry, because a query that extends the newest entry replaces it. Nothing is saved
  while incognito is on or Save Search History is off. The list is device local and never in a backup.
- **Library suggestions.** While the field has text, up to five saved titles whose name contains it, the ones that start with it
  first (`SearchMatching.suggestions` over the first 60 matches of `LibraryPages` whose action is Show), so a title the Library hides
  or blurs is never suggested (the Flutter `librarySuggestions` never names what the Library would not show plainly). They show
  above the results as well as instead of them.
- **Empty states.** `NoSourcesInstalled` (Go to Sources), `NoSourcesToSearch` (Search Options), `NoResults`, `AllSourcesFailed`
  (Retry). A failing source does not hide the others: the rest stand and a notice names the failed ones. With Hide Sources With No
  Results off, a source with no match is listed with "No results".
- **Options** (the Flutter Search Options sheet): Save Search History, Clear Search History, Match In, Type, Hide Sources With No
  Results and a switch per source. A change that widens or narrows what is asked runs the submitted query again.
- **Refresh** (Command R, pull to refresh) invalidates the response cache of the sources asked and runs the query again.

**Android.** A `Scaffold` with the field and the options button, the Recent and library panels, then one `LazyVerticalGrid`
whose items are a source header and its cards, keyed `h:<sourceId>` and `c:<sourceId>:<mangaId>`. **Apple.** `.searchable` with
`.searchSuggestions` for the recent searches and the library rows, a `LazyVGrid` with pinned section headers, an options popover
or sheet.

## 6. Paging, ordering and refresh rules

| Rule | Value |
| --- | --- |
| Page size of the Library | 60 titles |
| The first page also carries every pinned title | yes, so it can be longer than 60 |
| Refresh of the loaded prefix | one `page(query, null, limit = unpinned cards held)` call, then the ask-again rule if it is short, published once |
| Ticks of `changes` | acted on only while the screen is started: the first at once, then at most one refresh per 500 ms (one trailing refresh at the end of the window) |
| Rows read to fill a page against the visibility rule | batches of `max(limit * 2, 120)`, at most 8 batches per call, then a short page with a cursor |
| A short page is not the end | only `next == null` is the end; the holder asks again while the page is short and `hasMore`, at most 4 times in a row, then waits for `LoadMore`. While `cards` is empty it keeps asking, with no limit: every ask moves the cursor, so it ends at the table's end (about 11 asks for 10,000 hidden titles) |
| The empty reason | decided only when a last page has been read; until then the view shows progress, never a blank |
| Continue row | at most 12 |
| Search | trimmed, matched ignoring case against the lower case title key, `%`, `_` and `\` escaped |
| Sources in a filter | at most 200 (SQLite binds 999 variables on Android 8) |
| In flight | one page at a time per screen; an answer of an older generation is dropped |
| Reading progress, random, custom order, the Downloaded and Tracked chips | ordered in memory from a light key list of the scope, paged by position, rows fetched by primary key. An empty mark set is an empty last page without a query |

## 7. Data model

The decision is [ADR 0013](../adr/0013-library-data-model.md). This section is the detail.

### 7.1 Tables

All times are epoch milliseconds, all booleans 0 or 1. A column an index sorts on is never NULL. The schema is the migration file
`core/database/src/commonMain/sqldelight/migrations/3.sqm`; the file name is the version it migrates from, so the schema version
is 4 and an install at version 3 runs `3.sqm`.

| Table | Key | Holds |
| --- | --- | --- |
| `libraryEntryEntity` | `(sourceId, mangaId)` | The saved title: label, title and `titleKey`, subtitle, cover and headers (JSON), genres (JSON), rating, raw status, medium, `knownChapterCount` (-1 unknown), `newChapterCount`, `pinned`, `trackerScore` (-1 none), `latestChapterAtEpochMillis` (0 none), `addedAtEpochMillis`, `updatedAtEpochMillis`, the maintained columns, `lastCheckedAtEpochMillis`, `trackerStatus` and `trackerStatusAtEpochMillis` (what a tracker or database last said about the publication, a `MangaStatus` name, and when; null none; migration 17) |
| `libraryCategoryEntity` | `id` (uuid) | Name and `nameKey` (unique), `sortOrder`, `updatedAtEpochMillis`, `trackUpdates`, `sortMode` (the Flutter strings), `sortDescending`, `showInLibrary` |
| `libraryEntryCategoryEntity` | `(categoryId, sourceId, mangaId)` | A title on a shelf, and `position` in the shelf's own order (NULL: not placed) |
| `readChapterEntity` | `(sourceId, mangaId, chapterId)` | A finished chapter, and `readAtEpochMillis` (0: imported or backfilled) |
| `readingHistoryEntity` | `(sourceId, mangaId, chapterId)` | The Flutter `HistoryEntry`: labels, title, chapter label, index, number, progress, reading time, `isNovel`, `timestampEpochMillis`, `updatedAtEpochMillis`, cover, and the nullable `contentRating` of the title (not in the Flutter record: the reader hands it over so History can hide what the Library hides) |
| `historyBankEntity` | `id = 0` | Reading time of removed or trimmed rows. No row until the first banking |
| `releaseEstimateEntity` | `(sourceId, mangaId)` | Interval, next expected date, sample size, confidence |
| `libraryUpdateStatusEntity` | `id = 0` | The last check, device local |

The maintained columns of an entry, and who writes them: `readCount`, `unreadCount`, `lastReadAtEpochMillis` and
`progressPermille`, by `SeriesStats.refresh`, called in the transaction of every write of read marks, history rows and chapter
totals, and computed by `SeriesStats.compute` when a title is added; `unreadCount` and `progressPermille` also by an update
check or a viewed list, which change the total. No other code writes them. `LibraryStats` (core/model) holds the formulas.

### 7.2 Indexes

| Index | Columns | Serves |
| --- | --- | --- |
| `libraryByTitle` | `titleKey, sourceId, mangaId` | title sort; search |
| `libraryByAdded` | `addedAtEpochMillis, titleKey, sourceId, mangaId` | date added |
| `libraryByLastRead` | `lastReadAtEpochMillis, titleKey, sourceId, mangaId` | last read; the Continue row |
| `libraryByUpdated` | `latestChapterAtEpochMillis, titleKey, sourceId, mangaId` | latest updated |
| `libraryByUnread` | `unreadCount, titleKey, sourceId, mangaId` | unread count |
| `libraryByNew` | `newChapterCount, titleKey, sourceId, mangaId` | new chapters |
| `libraryByChapters` | `knownChapterCount, titleKey, sourceId, mangaId` | chapter count |
| `libraryByScore` | `trackerScore, titleKey, sourceId, mangaId` | tracker score |
| `libraryPinnedOnly` | `sourceId, mangaId` where `pinned = 1` | the pinned titles |
| `libraryBySource` | `sourceId, sourceLabel` | source pills; counts |
| `libraryByChecked` | `lastCheckedAtEpochMillis, sourceId, mangaId` | update check order |
| `libraryCategoryByName` (unique), `libraryCategoryByOrder` | `nameKey`; `sortOrder, id` | names; the rail |
| `libraryMembershipByTitle`, `libraryMembershipByPosition` | `sourceId, mangaId`; `categoryId, position, sourceId, mangaId` | a title's shelves; a shelf's own order |
| `readingHistoryRecent`, `readingHistoryBySeries` | `timestampEpochMillis DESC, ...`; `sourceId, mangaId, timestampEpochMillis DESC` | the tab; a title's rows |

Reading progress has no index: unknown totals must sink below known ones in both directions, which a keyset cannot express.
Ties break in the direction of the sort (deviation 18), so one index serves ascending and descending.

**Filters are residual predicates.** No index serves a filter, because an index for each pair of a filter and a sort cannot be
kept (eight sorts times the chips, statuses and Types). A filtered page walks the index of its sort in its order and tests the
row at each step: the progress chips (`readCount`, `knownChapterCount`), the status filter (the shown status, below), the Type filter
(`medium`) and the search (`titleKey LIKE`). Its plan keeps the sort's index and never sorts. What it costs depends on how many
rows it reads before it has a page, and a filter that matches few titles reads the whole index, 10,000 rows: that is the case the
budget names (section 7.5). The source filter is the one exception: the planner reads the members of the picked sources from
`libraryBySource` and sorts only those (a top N sort, 1.8 ms for all 10,000 titles on the JVM). The unfiltered shapes never sort,
and `LibraryQueryPlanTest` holds every shape to this, filtered ones included.

### 7.3 The foreign keys and the pragmas

Foreign keys are declared (memberships and estimates reference their title, memberships reference their shelf) and never relied
on: every delete removes children first, in one transaction. Task `storage-setup` makes the platform drivers set
`journal_mode=WAL`, `synchronous=NORMAL` and `foreign_keys=ON` (ADR 0008 asks for them; neither the Android nor the Apple driver
set them before) and tests that they are on. The JVM file driver gets the same, as connection properties: a `PRAGMA` run through
`execute` did not stick there, because the JDBC driver opens connections as it needs them. `LibrarySchemaUnderPragmasTest` holds
the schema, a keyset page and the declared keys to working on a file database under all three settings. Nothing in this slice
depends on the result.

### 7.4 Pages

`LibraryPageSql` (task `library-pages`) builds each statement from closed enums; every identifier in its text comes from an enum
and every value is bound. A `.sq` file cannot do this because it cannot choose its `ORDER BY`; a sort in each of sixteen
statements, times the scopes, would be four hundred lines of the same text. Its tests hold it to the reference.

| Statement | Shape |
| --- | --- |
| Pinned titles (first page only) | `WHERE pinned = 1 AND <filters>` from the partial index, ordered in memory by `LibraryOrdering` |
| An indexed page | `WHERE pinned = 0 AND <filters> AND (<key>, titleKey, sourceId, mangaId) > (?, ?, ?, ?) ORDER BY <key>, titleKey, sourceId, mangaId LIMIT ?` (`<` and `DESC` for descending) |
| A shelf | `FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e ... WHERE m.categoryId = ? AND e.pinned = 0 AND <filters> ... ORDER BY ... LIMIT ?`: it starts from the shelf's members and sorts only those |
| Uncategorized | an indexed page plus `AND NOT EXISTS (SELECT 1 FROM libraryEntryCategoryEntity m WHERE m.sourceId = e.sourceId AND m.mangaId = e.mangaId)` |
| A shelf's own order | members by `position` (NULL last), the unplaced then by title |
| Reading progress, random, a shelf's custom order, the Downloaded and Tracked chips | `SELECT` the light columns of the scope, keep the keys in the chip's set, order in memory, page by position, fetch rows by primary key. An empty set is an empty last page without a query |
| The Continue row | `WHERE (lastReadAtEpochMillis > 0 OR readCount > 0) AND NOT (knownChapterCount > 0 AND readCount >= knownChapterCount)` walking `libraryByLastRead` backwards, `LIMIT 12`, plus the refine batches |
| Source pills | the generated `selectSourceOptions`, a covering index scan |

`<filters>` are: the chip (`readCount = 0`; `knownChapterCount >= 0 AND readCount > 0 AND readCount < knownChapterCount`;
`knownChapterCount > 0 AND readCount = knownChapterCount`; Downloaded and Tracked are a key set from `TitleMarks`, handled
by the in memory row above and not by the query),
`sourceId IN (...)`, the shown status `IN (...)` of the picked status names (`StatusSql.shown`: the raw text read through the
`StatusNames` lists, then `libraryStatus` against `trackerStatus`, so the filter finds what the badge says), the Type
(`medium IS NOT 'novel'`, or `medium IN ('novel', 'both')`) and the search
(`titleKey LIKE ? ESCAPE '\'`). All of them are residual predicates (section 7.2).

**The keyset form adapts.** The row value comparison `(a, b, c) > (?, ?, ?)` is one index range on a current SQLite and, on some
versions, a range on the first column plus a sort. At the first page of a process the builder explains the unfiltered title shape; if the
plan sorts, it uses the portable form (`a >= ? AND (a > ? OR (a = ? AND ...))`). Both forms are tested to give the same pages.
Android 8 ships SQLite 3.18, which no unit test runs, so a device check reads the time of a deep page (section 20).

**Short pages.** When `visibility` drops rows the builder reads the next batch from the last row it scanned, until the page is
full or the table ends, at most eight batches, and returns the cursor of the last row scanned. Mature titles are hidden for a
signed out reader (catalog 7), so a library of mature titles is the expensive case: a batch is 120 rows and a call reads at most
eight, 960 rows, then returns a short page, possibly empty, with a cursor. Every call moves the cursor on. The holder asks again
at most four times in a row while it has cards, and without that limit while it has none (section 6), so the loop ends at the
table's end and a call stays bounded.

### 7.5 Plans and budgets

Verified at design time on the JVM (SQLite 3.53) with 10,000 titles; the written procedure of section 20 item 4 repeats them on
a device.

| What | Budget (ADR 0008, mid-range phone) | Measured on the JVM |
| --- | --- | --- |
| An indexed page, any of the eight sorts, deep into the table | 5 ms p95 | 0.05 to 0.06 ms |
| The first page and the pinned titles | 5 ms | 0.07 ms and 0.02 ms |
| The Continue row; the source pills | 5 ms | 0.02 to 0.22 ms |
| A text search; Uncategorized; a shelf of 2,000 sorted by title | 25 ms (each tests every title or sorts a shelf) | 0.08 to 1.1 ms |
| A filtered page: each progress chip, a rare status, the unknown status, each Type, a source filter (one source up to all of them), a filtered shelf; the selective ones walk the whole sort index | 25 ms (each tests the rows it walks, or sorts a source's members) | 0.04 to 1.8 ms |
| The saved keys of 10,000 titles (`observeSavedKeys`: the scan and the set) | 15 ms | 4.5 ms |
| Reading progress, random, a shelf's own order (key list and in memory order) | 50 ms | measured by `library-pages` |
| Refreshing the counts of 1,000 titles in one transaction | 250 ms | 7 ms |
| All update candidates (10,000 rows with their shelves) | 50 ms | measured by `library-store` |

The plan tests (`LibraryQueryPlanTest`) fail when a sort stops using its index, when an unfiltered keyset page sorts, when a
filtered one stops using the index of its sort (the source filter excepted: it may sort its members), when a fixed query scans.
Each filter has a plan case on every sort and both directions and a budget case in `LibraryPageBudgetTest`.

### 7.6 The Flutter backup mapping

What the importer of the backup slice needs. Every row is a mapping, and what is not stored is named.

| Backup record (Flutter) | Stored as |
| --- | --- |
| `library[]`: `extensionId`, `mangaId` | `libraryEntryEntity.sourceId`, `mangaId` |
| `sourceLabel`, `title`, `subtitle`, `coverUrl`, `status`, `genres`, `addedAt`, `updatedAt` | the same-named columns (`genres` as JSON, times as epoch milliseconds) |
| `imageHeaders` | `imageHeadersJson` |
| `contentRating` (Dart's `name`: `unknown`, `mature`, `restricted`) | `contentRating` text holding the lower case name, so the importer copies the text; every writer and reader goes through `StoredNames`, which the `library-store` row mapper test pins; null stays NULL |
| `knownChapterCount` (null) | `knownChapterCount` (-1) |
| `newChapterCount`, `pinned` | same-named columns |
| `trackerScore` (null), `latestChapterAt` (null) | `trackerScore` (-1), `latestChapterAtEpochMillis` (0) |
| `categoryIds` (uuids, remapped by name on import) | rows of `libraryEntryCategoryEntity` |
| `hasCustomCover`, `originalCoverUrl` | not stored: the importer uses `originalCoverUrl` as the cover when a custom cover was set |
| `linkedSources` | not stored: the merge slice |
| (not in the file) medium | derived from the installed source, else from the history's `isNovel`, else NULL; stored as `comics`, `novel` or `both` through `StoredNames` |
| `categories[]`: `id`, `name`, `sortOrder`, `updatedAt`, `trackUpdates`, `sortMode`, `sortDescending`, `showInLibrary` | `libraryCategoryEntity`, `nameKey` = lower case name; a record with `deleted` is dropped |
| `categories[].manualOrder` (`ext:manga` ids) | `libraryEntryCategoryEntity.position` = index in the list, for members only |
| `history[]`: `extensionId`, `mangaId`, `chapterId`, `sourceLabel`, `title`, `subtitle`, `chapterIndex`, `chapterNumber`, `progressFraction`, `timeReadMs`, `isNovel`, `timestamp`, `updatedAt`, `coverUrl` | `readingHistoryEntity`, `subtitle` as `subtitle`; a record without `chapterId` is dropped |
| (not in the file) the rating of a history row | `readingHistoryEntity.contentRating`, left NULL by the importer: the source's floor judges the row alone (section 5.3) |
| `readChapters{"ext|manga": [chapterId]}` | `readChapterEntity` rows with `readAtEpochMillis` = 0 |
| `readNumbers` | not stored: the importer slice adds a table with its own migration |
| the history total and its banked time | `historyBankEntity` |

Account sync will add a tombstone table; the clocks it compares (`updatedAtEpochMillis` on entries, categories and history
rows) are already stored.

## 8. Read marks

`ReadMarks` (the contract that replaces the no-op seam of the catalog slice; `SqlReadMarks` is bound by `libraryModule`).

- **Marking.** `markRead(series, chapterIds, origin)` inserts the rows that are not there and returns how many were new;
  `markUnread` deletes and returns how many were read; `markAllUnread(series)` clears whole titles in one transaction;
  `prune(series, live)` drops marks of chapters a source no longer lists and does nothing for an empty list. Each refreshes the
  maintained columns of a saved title in the same transaction and returns an `Outcome`. A title that is not saved can be read.
- **Origins.** `Reader` and `Manual` store the time, `Backfill` (a backup, a tracker, another device) stores 0, so the statistics slice never counts
  an imported mark toward a goal. Incognito never gates a mark (the Flutter reader marks a finished chapter whatever incognito
  says); it gates history.
- **Observing.** `observe(series)` joins the series' marks with its history rows, and publishes a `ReadState`: the read ids, the
  anchor (the furthest chapter opened, with where the reader stopped, rounded to a percent), `resumeChapterId`, and `inProgress`,
  the chapters opened and not finished by percent (so a reader that saves its place every few seconds wakes the chapter list at
  most a hundred times a chapter). `distinctUntilChanged` holds equal states back.
- **Budget** (`ReadMarksBudgetTest`, seeded with 10,000 saved titles and 500,000 marks): marking one chapter 5 ms (0.24 ms
  measured), reading the marks of a 500 chapter series 20 ms (3.7 ms), marking all 500 chapters 100 ms (4.3 ms), marking 100
  series of 500 chapters unread in one transaction 1.5 s (27 ms); the cost of one mark in a table ten times larger is the same.
  Memory is the series: a `ReadState` holds at most its own chapters, and no screen holds the read marks of another title. At the
  stated size (5,000,000 marks) the table is about 350 MB of disk and nothing in memory.

## 9. Resume and opening a chapter

`ResumeResolver` is the port of `resume_resolver.dart`: `resolve` finds the saved chapter in the live list by id, then number
(duplicate numbers: the same label, else the last release), then a unique label (which does not keep the saved position), and
reports the closest by number when nothing matches; `resumeTarget` moves past a finished chapter to the next higher number;
`openTarget` opens exactly the saved chapter. A row recorded without a chapter id is not stored (the importer drops it), so the
raw index is never trusted.

| Caller | Anchor | Function | When it cannot decide |
| --- | --- | --- | --- |
| Series page, Continue | `ReadState.anchor` (furthest chapter) | `resumeTarget`; with no anchor, the lowest numbered chapter, "Start reading" | `chapterChoices` |
| Library, Continue row | the newest row of the title (`recordsFor(series).first()`) | `resumeTarget` | `chapterChoices` |
| History, row and other chapters | the row | `openTarget` | `chapterChoices` |
| History, Resume | the row | `resumeTarget` | `chapterChoices` |

Opening needs the live chapter list, so the Library and History holders fetch it through the runtime (`chapters` and `details`
together), check the content rules (`Hide` is a message, not an open), run the resolver, and request `OpenChapter(ChapterRef)`.
The destination carries no position: the reader asks `ReadingHistory.positionOf`. A source that is gone, disabled or locked is
a message. `ChapterChoices` lists the candidates (or the whole list when nothing matched, the closest highlighted); the view
shows it and sends `ChooseChapter(chapterId)`, which opens that chapter from the top.

The fetch-resolve-gate sequence is about 40 lines and both holders need it. A feature may not use another feature and no data
module may join sources and library, so it is written twice (`TitleOpener` in each), each with its own tests; the pure rules are
shared in `core/model`.

## 10. Content rules and incognito

**The Library surface.** `ContentRules.forLibrary(LibraryContentSettings)` swaps the three configured actions (unknown, mature,
restricted) for the library ones, keeping the two floors (a restricted title is hidden until unlocked, a mature title until
signed in) and the source floor. `LibraryContentPreferences` stores them as `library_*_action` beside the `browse_*` ones, with
the same defaults, but no Settings row edits them, so the app binds `FollowingLibraryContentPreferences`: the Library reads the
choices of the Content settings page, and the stored set is kept only so a backup restores both. Before that the Library was stuck
on Blur for mature and Hide for restricted whatever the page said (deviation 18). Hidden titles are dropped from the Library, the Continue row,
History and notifications, never deleted; a blurred title's cover is blurred and its notification text generic and marked secret.
History judges a title by the rating stored on its newest row and the source's floor (section 5.3): a title read and never saved
is hidden for a signed out reader exactly when the Library would hide it, and an imported row with no rating is judged by the
floor alone.

**Incognito.** `shouldRecordHistory(sessionActive, sourceAlwaysIncognito)` is the rule; `ReadingRecorder.record` applies it and
returns `RecordResult.Incognito`. `IncognitoSession` is the session switch (off at every start), flipped by the reader's UI in
the reader slice. Reading time is dropped while incognito. Read marks and the library are unaffected.

## 11. The library update check

The decision is [ADR 0014](../adr/0014-library-background-work.md).

**The algorithm** (`DefaultLibraryUpdateRunner`, one at a time: a second caller joins the running check):

1. `UpdateSchedule.reasonNotToRun(trigger, settings, conditions, lastCheck, now)`. A reason is a success with `notRun` set. A manual
   check runs whatever the conditions say. An empty library is `EmptyLibrary`.
2. `updateCandidates()`: every saved title as a few columns, the one checked longest ago first (`libraryByChecked`).
3. **Partition.** A title whose source is not installed counts as skipped (missing), one on a disabled source or a source closed by
   the restricted lock as skipped (disabled). For a `Background` check only, the skip rules then apply in the Flutter order (source
   missing, category excluded, completed, never opened, Smart Skip): shelves left out (a title is left out when every shelf it
   is on is off; a title on none only when Exclude Uncategorized is on), completed titles, titles never opened, Smart Skip (the
   next expected date is still ahead). The rest are put in one queue per source.
4. **Lanes.** At most `UpdateLimits.global` titles in flight (4; 6 on a Mac), `perSource` per source (2), and 1 per source until its
   engine has loaded (the first call loads it, and only then is its rate limit known) and for a source whose lane reports
   `isPaced`. Sources are served round robin, so a slow source cannot hold the others up. A source whose lane is paused
   (`pausedUntil` in the future) is passed over until the pause ends; when every lane is paused the check waits for the earliest end,
   unless its deadline comes first.
5. **A title.** `clientFor(source)`, then `chapters(mangaId)`, inside a 20 second timeout. A success gives an observation: the
   number of chapters, the newest chapter time, and `ReleaseCadence.estimate` of the same list. A failure counts the title as
   failed, still records that it was asked (so rotation moves on), and adds one to its source's run of failures; three in a row
   cut the rest of that source for this check (skipped as unreachable). Any success resets the run. A cancelled title is neither.
6. **Batches.** Observations are applied with `applyObservations` every eight titles or 500 ms, so the library gets one write for
   a batch, not for a title, and a check cut short keeps what it had. The arrivals (a title and how many chapters it gained)
   accumulate; a first total is a quiet baseline and is never an arrival.
7. **The deadline.** A budget stops the check from picking up titles when it passes; those in flight finish inside their
   timeouts. The titles it did not reach are the oldest checked, so the next check takes them first.
8. **The end.** The pending batch is applied (also when the caller cancelled: inside `NonCancellable`), the status is recorded
   (`LibraryUpdateStatusStore`), and the report carries the counts, the per source figures, the arrivals and, for a `Background`
   check only, the notification.

Spans: `library.update` around the whole check. A fake clock and a fake source runtime test every step.

**Notification content** (`NewChaptersNotifications`, port of `planLibraryUpdateNotifications`, `notificationContentFor` and
`groupedNotificationContentFor`): nothing when notifications are off or nothing arrived. With One Notification Per Title on and
at most five titles, one banner each, titled with the title and saying "N new chapters" (singular for one). Otherwise one grouped
summary: "N new chapters across M titles" with the titles the most new chapters first, then by name, each as `Title +N` on one line
(line breaks inside a title collapsed), eight lines at most and then "and K more titles". Hide Notification Content names nothing:
a generic title and body, not secret. A title the Library hides is not counted at all; a blurred title is counted but never
named, and makes the notification secret. The ids are the Flutter ones: 9101 for the summary and 9110 plus a hash of the
title's key for a banner, so a later check updates its own banner.

**Scheduling** (platform tasks). Android: a unique periodic job `library-update`, `UpdateSchedule.plan(settings)` as its period,
the unmetered constraint when asked, `ExistingPeriodicWorkPolicy.UPDATE`, cancelled when auto-check is off; the worker reads the
conditions (Battery Saver, the network), runs the check with a nine minute budget and posts the notification. iOS: a
`BGAppRefreshTaskRequest` with `earliestBeginDate` = now plus the period, registered at launch, whose handler runs the check with
a 25 second budget (the system kills a longer one), posts the notification and submits the next request. macOS: no background job,
the launch check only. All three run the launch check ten seconds after start when `UpdateSchedule.launchDue`.

## 12. Navigation

The decision is [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md): the navigation of the Kotlin apps follows the
Flutter app, and it supersedes ADR 0012. The reference is `lib/navigation/root_shell.dart`, `shell_tabs.dart`,
`app_router.dart`, `deep_link_handler.dart`, `quick_actions_service.dart`, `lib/state/preferences/nav_layout_store.dart`,
`lib/platform/macos/mac_root_shell.dart` and `mac_sidebar.dart`, `lib/widgets/chrome/boundless_tab_bar.dart`,
`sidebar_drawer.dart` and `continue_reading_button.dart`, `lib/utils/adaptive_layout.dart`, and the tests under `test/navigation`.
What is built is in section 1. This section is the behavior, and the split of the work between the shared holder and the two
shells. The Search tab is section 5.6.

### 12.1 The five tabs, and what moved under More

| Tab | Stored name | State holder | Flutter screen |
| --- | --- | --- | --- |
| Library | `library` | `LibraryViewModel` | `LibraryScreen` |
| Browse | `browse` | `BrowseHomeViewModel` | `BrowseScreen` |
| Search | `search` | `SearchViewModel` | `SearchScreen` |
| History | `history` | `HistoryViewModel` | `HistoryScreen` |
| More | `settings` | `SettingsViewModel` | `SettingsScreen` |

That is the default order, and Library is where the app lands wherever the reader moves it. More is the Settings hub: the Mac
sidebar and its menu call it Settings, a phone calls it More. The stored name of More is `settings`, the Flutter name, so a
layout in a backup is a plain copy.

**Sources is not a tab.** The installed sources, the repository catalog and the per source settings are pages reached from
More, as the Flutter routes `/settings/sources`, `/settings/sources/browse-repo` and `/settings/sources/:id` are. The screens and
state holders the catalog slice built are unchanged; only where they are reached from changes. The Settings screen gains the
rows (`SettingsRow`, `SettingsDestination`, built): Sources, Navigation and Library Updates, beside the Content and Sources
preference groups it has. A row for a slice that is not built is not drawn.

Every page below is pushed over the whole shell (section 12.5).

| Page | Flutter route | Android route | Apple route | Opened from |
| --- | --- | --- | --- | --- |
| A title | `/series` | `SeriesDest(sourceId, mangaId)` | `.series` | Library, Browse feed, Search, History, a link, a notification |
| A source's feed | `/browse/feed` | `SourceBrowseDest(sourceId)` | `.source` | Browse tile, a Search source header |
| Manage Categories | `/library/categories` | `CategoriesDest` | `.categories` | the Library menu |
| Library Updates | `/settings/library-updates` | `LibraryUpdatesDest` | `.libraryUpdates` | the Library menu, the More row |
| Sources | `/settings/sources` | `SourcesDest(prefillRepoUrl)` | `.sources(prefillRepoUrl:)` | the More row, an empty Browse or Search, `boundless://addrepo` |
| A repository catalog | `/settings/sources/browse-repo` | `RepoCatalogDest(url)` | `.repoCatalog` | a repository row |
| A source's settings | `/settings/sources/:id` | `SourceSettingsDest(sourceId)` | `.sourceSettings` | an installed source row |
| Navigation | Settings, Appearance, Navigation | `NavigationSettingsDest` | `.navigationSettings` | the More row, the sidebar's collapse notice |
| The reader, a profile, comments, Downloads, Statistics, Recent Updates | `/reader`, `/profile/:username`, `/comments`, `/settings/downloads`, `/settings/statistics` | their slices | their slices | `OpenChapter` and the links that name them are accepted and dropped until their slice ships |

### 12.2 The layout, and the page that edits it

`NavLayout` (`core/model/navigation`, built, tested) is the Flutter `NavLayoutStore` as a value: the tab order, the hidden tabs,
and three switches. The rules are the Flutter ones: every tab appears once, a tab missing from a stored order is appended in
its default place, a name this build does not know is dropped, Library and More can never be hidden whatever is stored, a move
is `removeAt(old)` then insert at `new` clamped to the list. `NavLayoutPreferences` stores it in DataStore (built, tested:
keys `nav_tab_order`, `nav_hidden_tabs`, `nav_hide_bar_on_scroll`, `nav_continue_button`, `nav_confirm_exit`), and
`SidebarPreferences` stores the sidebar choice and whether the reader ever summoned the sidebar (the Flutter
`SidebarHintStore`, which stops the edge hint at launch).

The page is More, Navigation (`NavigationSettingsViewModel`, built, tested). The Flutter page is Settings, Appearance,
Navigation; there is no Appearance page yet, so the row sits in More (deviation 18). Its sections, and which platform shows
each:

| Section | Control | Shown on |
| --- | --- | --- |
| Tabs | A reorderable list of all five tabs, each with a switch (off for Library and More, labeled "Always shown") and a drag handle, plus Move Up and Move Down actions so a screen reader and a keyboard can reorder. "Restore Default Tabs" while the layout is custom | all |
| Tab Bar | Hide Tab Bar While Scrolling | not the Mac; no effect where the window shows a sidebar and no bar (12.3); on Apple only from iOS 26, where the system bar can minimize (risk 17), and not drawn before it |
| Library | Continue Reading Button | not the Mac; drawn only beside a tab bar or a collapsed sidebar, never beside a docked one |
| Exit | Confirm Before Exiting | Android |
| Sidebar | Automatic, Always, Never | a tablet class window: an iPad, an Android window at least 600 wide on its shortest side |

On Apple the page puts a footer under the two switches: they apply while the window shows a tab bar. A tablet window that shows
the sidebar has none to hide (12.3).

A tab the reader hides leaves the bar, the sidebar, the Dock and menu bar of the Mac, the Command digits and the home screen
shortcuts at once. Hiding the tab in front shows Library. A link or a shortcut for a hidden tab shows Library too (the owner's rule; the Flutter
`_handleTabSwitchRequest` drops a shortcut request for a hidden tab).

### 12.3 One rule decides the chrome

`SidebarLayout.mode(preference, isMac, width, height)` and `ShellChrome.of(...)` (`core/model/navigation`, built, tested)
answer, from the window in dp or points: is there a tab bar, is the sidebar docked, can it be summoned, does the bar hide while
scrolling, does the Continue button show. `ShellViewModel` exposes the answer as `state.chrome`; the views are sent the window
size (`WindowResized`) and draw what it says.

| Window | Automatic | Always | Never |
| --- | --- | --- | --- |
| A phone, upright or turned (402 by 874, 956 by 440) | bar | bar | bar |
| A narrow tablet window (an iPad half Split View 678 wide, an Android window 640 wide) | bar | bar | bar |
| iPad mini 744 by 1133, iPad 11 inch upright 834 by 1194 | bar and drawer | docked | bar and drawer |
| iPad 11 inch turned 1194 by 834, iPad 13 inch 1032 by 1376 and 1376 by 1032 | docked | docked | bar and drawer |
| A Mac window, any size | docked | docked | docked |

On Apple a cell with a bar is the `TabView` only where the sidebar is `None`. The tablet cells that say "bar and drawer" are the
split view collapsed: the system's sidebar button and edge swipe are the drawer, and no bar stands beside it
(`AppShellStyle.style(chrome:)` is `tabBar` exactly when the sidebar is `None`; deviation 18).

**Where Apple differs from the Flutter app and from Android.** In a tablet window whose sidebar is not docked (Never at any size,
Automatic or Always below their widths) the Flutter app keeps its floating bar and adds the drawer, and Android does the same
with the bar and a modal drawer. The owner's rule for an iPad is the `NavigationSplitView`, so that window is the collapsed
split view: the system's sidebar button and edge swipe slide the sidebar over, and no bar is drawn. `ShellChrome` still says
`showsTabBar`, `barHidesOnScroll` and `showsContinueButton` there, because it is the Flutter rule, so on that window Hide Tab Bar
While Scrolling has no effect (the Navigation page says so) and the Continue Reading button is drawn at the bottom start of the
page with no bar to follow. ADR 0015's "Android and Apple draw what the rule says" is true of the sidebar and the back rules and
loose on this one cell. It is an open question for the owner, asked once (section 19, item 21): keep the split view, or draw a bar
over the collapsed split view as Flutter does. The owner's text also says "bar, rail, drawer" for Android; ADR 0015 leaves the
rail out because the Flutter app has none, and a tablet gets the bar and the modal drawer, or the docked sidebar.

The window needs a shortest side of 600 and a width of 700 to have a sidebar at all; Automatic docks it from 1000. Docked, the
tab bar is gone. Not docked, the bar stays and the sidebar slides over from the leading edge. The bar hides while the reader
scrolls down and returns on the way up or at the top (Flutter `_onScroll`) only when the switch is on, a bar is showing, the
platform is not the Mac, and Reduce Motion is off. The Continue Reading button floats over the Library, beside the bar, when
its switch is on and there is something to continue (the newest History record that the content rules and incognito allow,
`ContinueReading.target`); never beside a docked sidebar, never on a Mac, and it follows the bar down when the bar hides.

### 12.4 The shells

**Android.** Navigation Compose 2.10 with type safe routes, one `NavHost` whose start destination is `TabsDest`, the tab
scaffold. Every pushed page is a sibling `composable<...>` (section 12.5).

- *Where each piece lives.* The `NavHost` composes only the front destination: while `SeriesDest`, `SourcesDest`,
  `NavigationSettingsDest` or any other sibling covers `TabsDest`, everything inside `composable<TabsDest>` is out of
  composition, its effects, `LaunchedEffect`s and `BackHandler`s included. So the line between the two is drawn on purpose.
  *In `AppShell`, above the `NavHost`, always composed:* `ShellViewModel` (`koinViewModel` in `AppShell`, which is composed
  straight under `setContent`, so the owner is the activity and the holder outlives every pushed screen; the other owner that
  works is `navController.getBackStackEntry(TabsDest)` once the graph is set, because `TabsDest` is the start destination and is
  never popped), its state, `ShellRequestEffect` (the `NavRequestEffect` over `state.navRequest`, which performs every
  `ShellDestination`: `ShowTab`, the pushes, `CloseSidebar` and `ExitApp`), the senders of `WindowResized` and
  `ReduceMotionChanged` (a fold with a pushed screen in front must still reach the holder), the shortcut publisher, and the
  `DrawerState` of the summoned sidebar, hoisted here and handed to the scaffold so the effect can close it.
  *In `TabsDest`, composed only while the tabs are in front:* `TabsScaffold`, the tab bodies and their holders (asked for with
  `koinViewModel` inside the tab's route, so scoped to the `TabsDest` entry, which stays on the back stack under a pushed
  screen), the notice snackbars, the two `BackHandler`s, hide on scroll, the Continue Reading button and the sidebar's gestures
  and buttons. The `BackHandler`s belong there: with a pushed screen in front they are gone, so that screen pops itself and the
  root guard is not involved (12.6). Only the tabs raise a notice or send `BackPressed`, so nothing is lost by drawing them there.
- *The scaffold* (`TabsScaffold`) is a Material 3 `NavigationSuiteScaffold` showing `state.tabs`, `state.selected`. `layoutType` follows
  `state.chrome`: `NavigationBar` while `showsTabBar`, the permanent `NavigationDrawer` (220 dp, the Flutter `MacSidebar.width`)
  when the sidebar is docked. The Material rail is not used. When `canSummonSidebar`, a `ModalNavigationDrawer` of the same
  tab list wraps it: opened by an inward drag from a strip at the leading edge, 24 dp wide past the system gesture inset (the Flutter
  `sidebar_drawer` on Android: 24 dp plus `WindowInsets.systemGestures`, so it does not sit under the back gesture), a press and hold on the bar, a "Show
  sidebar" accessibility action on every item, and Ctrl plus Backslash. It carries a pin button (`PinSidebar` docks it for good)
  and the docked sidebar a collapse button (`CollapseSidebar`, then the notice "Sidebar hidden. Swipe in from the left edge or
  hold the tab bar" with an action to the Navigation page). At launch, until `sidebarSummonLearned`, the edge shows the hint.
- *What a tab keeps.* Only the tab in front is composed. Each tab body sits in `rememberSaveableStateHolder().SaveableStateProvider(tab)`,
  so its scroll position and field text survive a switch, a rotation and a fold. Each tab's state holder is asked for with
  `koinViewModel` inside the tab's route, which scopes it to the `TabsDest` entry, so a switch does not lose a loaded feed or
  a Library page 3. The Library and History holders get `ScreenStopped` when their tab leaves composition (`LifecycleStartEffect`
  runs its stop block on dispose), so a tab nobody sees does no work (section 4).
- *Hide on scroll.* A `nestedScroll` connection at the scaffold tracks the direction of the reader's scroll (a pure
  `BarScrollTracker`, the port of `_onScroll`: hide on a scroll down with more content below and above, show on a scroll up or at
  the top) and slides the bar, and the Continue button, off the bottom edge.
- *Back.* The scaffold registers `BackHandler(enabled = sidebarOpen || layout.confirmExit)`, which sends `BackPressed(sidebarOpen)`.
  The Library registers its own inside `LibraryRoute`: `BackHandler(enabled = selection is not empty && !sidebarOpen)` sending
  `ClearSelection`, so back clears a selection whether or not Confirm Before Exiting is on (with the switch off the scaffold's
  handler is disabled and the system would leave the app). `sidebarOpen`, the summoned sidebar open or opening, is a parameter of
  `LibraryRoute` that the shell passes down. Compose runs the most recently added enabled handler first, and the Library's is
  added inside the scaffold's, so with the sidebar closed the selection goes first. That is not the Flutter order while the
  sidebar is open: Flutter closes the drawer before the selection (`root_shell_drawer_test`, "back with the drawer open keeps a
  Library selection"), and `RootBackPolicy` puts `CloseSidebar` before `YieldToScreen`. So the screen's handler is off while the
  sidebar is open, the scaffold's is on, and the first back closes only the sidebar; the next clears the selection. `ExitApp` is
  `finish()`. With nothing selected, the sidebar closed and the switch off, both are disabled and the system leaves. `BackOwner.of`
  (pure, over `scaffoldEnabled` and `LibraryBackRule.enabled`) says which handler takes a press, and its tests are the two Dart cases.
- *Links and shortcuts.* `MainActivity` offers `intent.dataString` to `AppLinkRequests`, and the tab named by a shortcut's extra to
  `TabSwitchRequests`, in `onNewIntent` always and in `onCreate` only when `savedInstanceState` is null, because an activity
  recreated by a rotation or after process death must not replay the launch link. The manifest has the `boundless` scheme VIEW filter and an
  `autoVerify` https filter for `boundless.moe` on `/u/` and `/series/`. The holder takes the offer whatever is in front, and
  `ShellRequestEffect` performs it at once (12.5). Dynamic shortcuts are `ShortcutManagerCompat`
  items from `ShellTabs.shortcutTabs(layout)`, published by `AppShell` (a `LaunchedEffect` keyed on the list, so the Navigation page,
  which is a pushed screen, republishes the moment the layout changes, and `MainActivity` never reads the layout) when the layout
  loads and when it changes, each with a drawable
  (`ic_shortcut_library`, `_browse`, `_search`, `_history`).
- *Test tags:* `tab_library`, `tab_browse`, `tab_search`, `tab_history`, `tab_settings` (More; the name the benchmarks use),
  and a `more_sources` row that the benchmark journeys use now that `tab_sources` is gone.

**iPhone.** A `TabView` of `state.tabs` in every orientation, one `NavigationStack` and one typed path per tab in
`NavigationModel`. On iOS 26 the bar is the system's Liquid Glass, and `tabBarMinimizeBehavior(.onScrollDown)` is applied when
`chrome.barHidesOnScroll` (before iOS 26 the bar does not hide: risk 17). The tab view keeps every tab's screens alive.

**iPad and Mac.** A `NavigationSplitView`: the sidebar is a `List` of `state.tabs`, the detail column is the selected tab's
stack. On an iPad `columnVisibility` is `.all` when the sidebar is docked and `.detailOnly` when it is not, which is the system's
own sidebar button and edge swipe sliding it over the page, and the system toggle writes `PinSidebar` or `CollapseSidebar`. With a
hardware keyboard Command Backslash flips the same visibility, as the Flutter `root_shell_drawer_test` has it (it collapses a docked
sidebar and otherwise summons or dismisses the slid over one), so it sends the events the button sends; a phone window ignores it,
and on a Mac Control Command S is the system's. On an iPad the `SidebarHidden` notice reads "Sidebar hidden. Swipe in from the left
edge or use the sidebar button.", because the Android words name a tab bar that the collapsed split view does not have. On a
Mac the chrome is always docked, so a binding derived from it would force the sidebar back open and defeat Control Command S (the
Flutter View, Hide Sidebar); there the visibility is local state and neither event is sent, because `CollapseSidebar` would write
the iPad preference and raise the notice "Swipe in from the left edge or hold the tab bar", which names gestures a Mac does not
have. A window narrower than the sidebar rule allows is not a split view at all: `AppShellStyle.style(chrome:)` returns the `TabView`
(ADR 0015, the swap on resize). *What a tab keeps:* the paths live in `NavigationModel`, and the screens of the tabs visited so far
are kept alive in the detail column by a `TabStackHost` that shows the selected stack and hides the others (no opacity, no hit
testing, no accessibility), so a tab keeps its scroll position and its pushed screens. If a device check shows that the hidden
stacks' toolbars compete, the answer is a store of screen models keyed by route, with scroll memory (risk 18).

**Mac.** The same split view. The sidebar lists the tabs, then the two sections of the Flutter `QuickOpenSections`: *Continue
Reading* (the newest history row of each of the five most recently read titles, nothing in incognito) and *Updates* (the five
library titles with the most new chapters, hidden titles left out). A row of the first resumes the title, a row of the second
opens its page (`OpenQuickRow`). The sidebar shows "Settings" for More. Command 1 to 9 select the tabs in their shown order
(`ShellTabs.tabForCommandDigit`), Command F selects Search and focuses its field (inert while Search is hidden), Command
Bracket Left goes back, Command comma (the app menu's Settings item) selects More, as the Flutter menu bar's Preferences item does,
Command R refreshes the screen in front (the Flutter `MacRefreshShortcut`: the Library and Search have a refresh, and the
stacks of hidden tabs are disabled so only the tab in front answers), Control Command S toggles the sidebar (the system's: local state, nothing stored). The
menu bar and the Dock menu list the shown tabs. The Flutter icon rail, the landing tab setting and the plain black ground are Mac appearance work and are not ported.

### 12.5 Pushed screens cover the shell

A screen pushed from any tab is drawn over the tab bar and the sidebar, and a tab switch from a link or a shortcut removes
every pushed screen first (`ShellDestination.ShowTab`, the Flutter `popUntil(isFirst)`).

- **Android:** the siblings of `TabsDest` in the root `NavHost`. `ShellRequestEffect` is hosted in `AppShell`, above the `NavHost`
  (12.4), so a request is performed whichever destination is in front: the content of `TabsDest` is not composed while a pushed
  screen covers it, and an effect there would wait for the reader to back out. `navigate(route) { launchSingleTop = true }` for a
  push; `ShowTab` is `popBackStack(TabsDest, inclusive = false)`, which removes every pushed page, and then
  `DrawerState.snapTo(Closed)`, which puts a slid over sidebar away without a motion (the Flutter `_resetDrawer`). The holder has
  already selected the tab, so the effect sends no `SelectTab`. With `SeriesDest` in front, `boundless://library`, a shortcut or
  the tap on the update notification pops to the tabs at once, and a link to a title pushes its page at once. There are no per tab
  graphs, so there is no `saveState` and `restoreState` of a tab's stack: a tab has no stack, the shell does.
- **Apple:** a pushed route is appended to the selected tab's path. On the `TabView` the destinations carry
  `.toolbar(.hidden, for: .tabBar)`. In the split view the sidebar column collapses while any path is non empty and returns to
  its earlier visibility when the last screen is popped; on the Mac the pushed screen shows below the traffic lights with the
  sidebar gone, Escape and Command Bracket Left go back. `ShowTab` clears every path, puts a slid over sidebar away, then selects.
  The shell view that holds the `ScreenModel` and performs requests sits above both containers and every stack, and a pushed
  screen does not remove it, so Apple has no hosting rule of its own; `apple-shell` tests a request performed with screens pushed.
- Reselecting the tab in front does nothing, because a pushed screen hides the bar and nothing is left to pop (ADR 0015).
- **A page that sends the reader to a tab uses `ShowTab`, never a bare select.** The repository catalog's hint ("Every source here
  is restricted ... Open Settings") is the case: pushed from More, the normal route, selecting More changes nothing, and pushed from
  Browse it would only change the selection behind a pushed page. On Android `RepoCatalogRoute.onOpenSettings` is `ShowTab(More)`; on
  Apple `RepoCatalogView` calls `showTab(.settings)` (every path cleared, then More selected, the Flutter `popUntil`), a static
  function that a test drives.

### 12.6 Back

`RootBackPolicy` (built, tested) is the Flutter root back guard with a clock. With the tabs in front it decides, in this order,
the same on every tab:

| Condition | Result |
| --- | --- |
| The slid over sidebar is open | Close it, nothing else |
| A screen holds back (the Library with titles selected, the sidebar closed) | That screen takes the press (`ClearSelection`); nothing is armed |
| Confirm Before Exiting is off | Leave the app at once |
| On, first press, or the last press was two seconds ago or more | "Press back again to exit", armed for two seconds |
| On, second press inside the window | Leave the app |

On Android the table is two handlers (12.4). The scaffold's is enabled by the first and the third rows; the Library's is enabled by
`LibraryBackRule.enabled(selectedCount, sidebarOpen)`, which is "titles are selected and the sidebar is not open". That is what
keeps the first two rows in the Flutter order, and why `RootBackPolicy` never sees `screenHoldsBack` from Android: the policy
keeps the case for the test that pins the order and for a shell that can ask its screens. The Dart cases ported are
`root_shell_behavior_test` "on: back while selecting titles only clears the selection" (the selection is cleared and nothing is
armed; the next back asks), the same with the switch off (the selection is cleared and the next back leaves), and
`root_shell_drawer_test` "back with the drawer open keeps a Library selection" (the first back closes only the drawer, the second
clears the selection).

A pushed screen pops itself; the guard is not involved. Apple has no back button, so it never sends `BackPressed`, and the
switch is shown on Android only. On Apple a touch screen ends selection with the Cancel button of the Library and a keyboard with
Escape.

### 12.7 Links

`AppLinkParser` (built, tested) reads text into `AppLink`; `LinkRouter` turns an `AppLink` into a `LinkRoute` from the layout
and who is signed in; `ShellViewModel` performs the route. A link never throws, and an unknown one is logged as a warning in
the words of the Flutter app and nothing else.

| Link | `AppLink` | What the shell does |
| --- | --- | --- |
| `boundless://library`, `browse`, `search`, `history` | `OpenTab` | `ShowTab`; Library when the tab is hidden |
| `boundless://series?ext=SOURCE&manga=ID` | `OpenSeries` | push the page |
| `boundless://manga/SOURCE/ID` (the React Native share format) | `OpenSeries` | the same |
| `boundless://addrepo?url=ADDRESS` and `add-repo` (the first Swift app's spelling) | `AddRepository` | push Sources with the address in the add field; the reader taps Add |
| `boundless://updates`, `downloads`, `stats` | `OpenPage` | push that page; dropped until its slice exists |
| `boundless://continue` | `ContinueReading` | resume the newest allowed History record; Library when there is none |
| `boundless://profile` | `Profile(null)` | the signed in reader's profile, the More tab when signed out |
| `boundless://auth/TRACKER?code=...` | `TrackerCallback` | hand to tracking; logged and dropped until it ships. Only the seven Flutter tracker names are accepted |
| `https://boundless.moe/u/NAME` | `Profile(NAME)` | the public profile; the More tab until the profile slice |
| `https://boundless.moe/series/THREAD` | `CommentThread` | the thread preview; dropped until the comments slice |
| anything else, a link with a blank id or no address | `Ignored` | a warning in the error log |

The scheme and the host are matched ignoring case, a query value is read with `%XX` escapes and `+` as a space, a name given
twice keeps its last value, and a fragment is dropped. A blank id is not a link to a title (a deviation: Flutter tries it and
reports that no such source is installed). The two web paths are the ones the website's association files list (`/series/*` and `/u/*`, with
`/u/*/card.png` excluded); the Flutter handler ignores every web link, so these are new behavior. The files list the Flutter ids
(`moe.boundless`); the apps here are `moe.boundless.kmp`, so App Links and universal links work only after the owner adds
them (risk 15). The `boundless://` scheme works without it.

**Entry points.** Android: `MainActivity` (a new intent always, the launch intent only on a fresh start; the update notification
carries `boundless://library`, so a tap shows the Library, as the Flutter notification does without a payload). Apple: `onOpenURL`, `onContinueUserActivity(NSUserActivityTypeBrowsingWeb)` and the
cold start link, each calling `Services.appLinkRequests().offer(url)`. A link that arrives before the shell exists waits in the
mailbox, which is the Flutter wait for the first frame. A notification tap or a push message that carries a link goes the same
way.

### 12.8 Home screen shortcuts

The shortcuts are Library, Browse, Search and History in the reader's order with hidden tabs left out and More never offered
(`ShellTabs.shortcutTabs`), republished when the layout changes. A shortcut's type is the tab's stored name, and a tap becomes
`TabSwitchRequests.request(tab)`, so a stale shortcut for a tab hidden since shows Library. Android: dynamic
shortcuts with the drawables above. iOS: `UIApplicationShortcutItem`s set at launch and on a layout change, with the SF Symbols
`book`, `safari`, `magnifyingglass` and `clock.arrow.circlepath`, handled in `windowScene(_:performActionFor:)` and, for a cold
launch, in the launch options.

### 12.9 Who writes what

| Piece | Task |
| --- | --- |
| `core/model/navigation`, `core/model/search`, the four preference stores and their fakes, the types of `feature/shell` and `feature/search`, `ShellViewModel` (layout, selection, chrome, back, links, requests), `NavigationSettingsViewModel`, the More hub rows | built |
| The Continue Reading button, `boundless://continue`, the Mac sidebar sections, the shell's tracing | `shell-vm` |
| The fan out, the results per source, recent searches, library suggestions | `search-vm` |
| Android: the scaffold, `TabsDest`, the root graph, the More hub, the Navigation page, Sources as a page, back, links, App Links, shortcuts, the benchmark journeys | `android-shell` |
| Apple: the same, plus `project.yml` and the Info.plist and entitlements files it writes into `apple/iOS` and `apple/macOS` (URL type, associated domains, background modes) | `apple-shell` |
| The Search screens | `android-search`, `apple-search` |

The owner listed the layout preferences, the sidebar preference, the link parser, the tab switch mailbox, the shell holder and
`feature:search` as shared tasks. The first four and most of the shell holder are built and tested in the baseline (section 1), so
only `shell-vm` and `search-vm` are shared tasks; the Search screens are tasks of their own (`android-search`, `apple-search`)
that the shells wait for, instead of being inside the shell tasks, which keeps every wave at two tasks. Exactly one task per
platform owns the shell files (`android-shell`, `apple-shell`).

## 13. Error and empty states

| Screen | State | Shown | Action |
| --- | --- | --- | --- |
| Library | loading, or no card yet while the holder asks again past hidden titles | progress, never a blank | |
| Library | nothing saved | "Your library is empty" over "Save a title from Browse." | Browse (`onOpenBrowse`, or the Browse tab on Apple), Import files |
| Library | shelf or Uncategorized empty | "No titles here" over "Nothing in this category yet." | |
| Library | the chip, a facet or the search matches nothing | "No matches" over "No titles match your filters." or "Nothing in your library matches \"text\"." | Clear Filters |
| Library | the rules hide everything saved | "All titles hidden" over "Every saved title is hidden by your content settings." | |
| Library | first page failed | the `ScreenError` | Retry |
| Library | a later page failed | the message above the kept cards | Retry (`LoadMore`) |
| Library | a bulk action failed | an error message, the selection kept | |
| Library | the update check did not run | the reason as a message, only for `CheckForUpdates` | |
| Library | the source of a Continue title is gone | "This source is not installed." | |
| Categories | empty name, duplicate name | the sentence under the field | |
| Categories | write failed | an error message | |
| Assignment | save failed | an error message, the sheet stays | Save |
| History | nothing read yet | "Nothing read yet" over "Chapters you read show up here, grouped by recency." | |
| History | the search or a facet matches nothing | "No matches" over the filters or search line | Clear Filters |
| History | a title's source is gone | "This source is not installed." | |
| History | hidden by the rules | "This title is hidden by your content settings." | |
| History | a title the rules blur | the cover blurred | Tap to reveal |
| History | after a removal | an Undo offer, once | Undo |
| Series | the heart fails | an error message, the state unchanged | |
| Library Updates | Update All with an empty library | "Your library is empty, so there is nothing to check." | |
| Search | no source installed | "No sources installed." | Go to Sources (`onOpenSources`) |
| Search | sources installed, none can be asked | "Every source is switched off, or skipped by Type, in Search Options." | Search Options |
| Search | every source answered and none matched | "Nothing in A and B matches that search." | |
| Search | every source failed | "Could not reach any source." with the source's message | Retry |
| Search | some sources failed | a notice above the results naming them: "A is unavailable right now, showing what's available from the rest." | |
| Search | waiting on sources | "Searching A, B", then "Still searching: A, B" above the results that came | |
| Shell | first back with Confirm Before Exiting on | "Press back again to exit", for two seconds | |
| Shell | the docked sidebar was collapsed | "Sidebar hidden. Swipe in from the left edge or hold the tab bar." | Settings (the Navigation page) |
| Shell | a link that is not accepted | nothing on screen; a warning in the error log | |
| Shell | a link to a page or a profile whose slice is not built | nothing happens; a profile shows the More tab | |

## 14. Performance rules applied (ADR 0008)

| Rule | How this slice applies it | Checked by |
| --- | --- | --- |
| Lazy lists with stable keys and content types | Every list is lazy and keyed (`card.key`, `row.key`, tab id, category id) | `scripts/check-lazy-items.sh` on each Android task; the unique key tests |
| Stable domain types for Compose | `compose-stability.conf` lists `core.model.library.*` | `scripts/check-compose-stability.sh` on each Android task |
| No allocation in item lambdas | Cells take the card and hoisted functions; selection is a set the cell reads | Review |
| One state per screen | Section 4 | Types |
| Indexed queries, keyset paging | Section 7 | `LibraryQueryPlanTest`, the oracle tests of `library-pages` |
| Page and read mark budgets | Sections 7.5 and 8, filtered pages and the saved keys included | `LibraryPageBudgetTest`, `ReadMarksBudgetTest`, the budget tests of the tasks, `scaledBudget` for native binaries |
| Counts never aggregated on read | Section 7.1 | The consistency property test of `library-store` |
| Nothing blocks the main thread | Database, mapping and the update check on the injected dispatchers | StrictMode in debug; review |
| Images sized to the cell | `CoverImage` and `ImageRef` as in catalog 8 | The catalog tests |
| Bulk edits one transaction | Remove, pin, mark unread, assign | Tests with a failing second step leave nothing half done |
| Background work obeys the system | Section 11 | `UpdateScheduleTest`, the platform mapping tests |
| A hidden screen does no work | The Library and History holders collect the store flows only while started, and refresh at most once per 500 ms (section 4) | The started rule tests of `library-vm` and `history-vm` |
| Memory after a long scroll | The Library holds at most 10,000 cards and releases them with the screen | The procedure of catalog 12 on the Library |
| A tab that is not in front does no work | Only the tab in front is composed (Android) or shown (Apple); the Library and History holders stop; the Continue Reading collection runs only while the button can show | The started rule tests, the collection test of `shell-vm` |
| The shell reads two small stores once | `tabs`, `selected` and `chrome` are published together; a resize recomputes a small value and touches no list | `ShellLayoutTest` |
| Search is bounded | At most four requests in flight, answers mapped and filtered on the default dispatcher, one state emission per answering source, a section replaced in place | The fan out tests and the 200 source budget test of `search-vm` |

## 15. Tracing

`TraceNames.SCREEN_LIBRARY` (`screen.library.load`, from the start of the screen to the first cards), `SCREEN_LIBRARY_PAGE`
(`screen.library.page`, each later page and each refresh of the prefix), `SCREEN_HISTORY` (`screen.history.load`) and
`LIBRARY_UPDATE` (`library.update`, one check), `SCREEN_SHELL` (`screen.shell.load`, from the start of the shell to its first loaded
state) and `SCREEN_SEARCH` (`screen.search.run`, from a query to the last source's answer). The state holders wrap their first load
as the catalog ones do.

## 16. Testing strategy

**JVM tested** (every behavior has a `commonTest` test; SQL backed ones are `jvmTest`):
- Pure rules in `core/model` (done): ordering and filters against the Dart cases, `LibraryStats`, `ChapterCounts`, the resume
  resolver case for case, the update schedule rules, status names.
- The migration and the schema (done): the tables, the upgrade equals a fresh install, every plan, the page budgets at 10,000 titles.
- The data layer on a real in-memory database: read marks (done), and by the tasks: entries and categories, pages against the
  `LibraryOrdering` oracle (every sort, direction, scope, chip, facet, search and page size, concatenated pages equal the reference,
  both keyset forms), history, the status store.
- **The oracle test.** `library-pages` generates a fixture of a few hundred titles with ties, pinned titles, unknown totals and
  random counts, and for each combination asserts that the pages of the database equal `LibraryOrdering` over the same data. The
  fakes use the same reference, so a holder tested against `FakeLibrary` sees the semantics the database has.
- **The consistency property test.** `library-store` applies a random sequence of marks, unmarks, history writes, pins and
  observations and compares the maintained columns with a recomputation from the marks and the history.
- Navigation rules in `core/model` (done): the layout value and its normalization, the tab resolution, the chrome rule for each window
  of the Flutter test sizes, every link shape and every ignored one, the router, the back policy driven with a clock, the continue and
  sidebar section rules. The four stores in `core/preferences` over the real DataStore keys, and the Search rules (matching, options,
  recent searches).
- The shell holder in `commonTest` over fakes (done): selection and the Library fallback, the chrome per window, back and the exit
  question, the sidebar notices, the tab switch mailbox (a cold request included), every link; `shell-vm` adds the Continue Reading
  button and the Mac sections. `search-vm` adds the fan out over a fake source runtime with answers held on gates.
- State holders in `commonTest` over `data/testing` fakes with a `StandardTestDispatcher`: every event of every screen, loading
  and failure paths, stale answers dropped, the cursor chain, the refresh of the prefix (one call, throttled, only while started),
  an empty page with a cursor asked again, the visibility rule, selection and bulk actions with a failing second step, the
  generation guard, `NonCancellable` completion (hold a call on a gate, clear the holder).
  Fakes expose gates the way the catalog fakes do: tasks add their own to their test folders and ask the orchestrator for a change
  to a shipped fake.
- The update check over a fake source runtime, `FakeRateLaneStatuses`, a fake clock and the fake library: single flight, the
  caps, a paced source one at a time, scarce slots round robin, a paused lane waited for, the timeout, the breaker, the deadline,
  rotation, batching, cancellation keeping what was applied, the skip rules and their order, the notification content.
- `integration`: the Koin graph of the new screens and the end to end flows (section 17, task `library-integration`).
- Android unit tests (`androidApp/src/test`): pure view helpers, the schedule and notification mappings, the shell's request
  performer over a fake back stack with a pushed screen in front, and a guard on where `AppShell` and `TabsScaffold` host what
  (12.4; the module has no Compose test runner, so the guard reads the two source files).
- **Native compile of every shared task** (not a test run): `compileTestKotlinMacosArm64` of the modules it changed (catalog 16.3, build
  line 2). `data/library` has SQL code that no native target has compiled before; the first task to touch it finds a JVM only API.
- **Android host tests** (`testAndroidHostTest`) of `core:model`, `core:preferences`, `data:library`, `data:testing`, `feature:library`,
  `feature:history`, `feature:series`, `feature:shell`, `feature:search` and `feature:settings`, run by `library-integration`: the only place a JDK 21 list member such as `removeFirst`
  is caught.

**Verified on a device or simulator** (a row of `docs/PORTING.md` moves to done only after these): section 20.

## 17. The work

### 17.1 The tasks

Twenty three tasks. Each owns disjoint paths; no task edits a path another owns. `Depends on` decides where a worktree starts
(17.2). The frozen files, changed only by the architect or the orchestrator, are: `settings.gradle.kts`, `gradle/libs.versions.toml`,
`build-logic/**`, the `build.gradle.kts` of every module except the ones a task below owns, everything in `core/model`,
`core/common`, `core/images`, `core/tracing` and `data/content`, the migration `3.sqm`, the `*UiState.kt`, `*Event.kt` and
destination files of the feature modules, `LibraryFeatureModule.kt`, `LibraryModule.kt`, the contracts of `data/library`, the
`sql/` folder of `data/library` (`SqlReadMarks`, `SeriesStats`, `Storage`), `data/testing` (the fakes and fixtures), everything the
architect built for navigation and search (`core/model/navigation`, `core/model/search`, the four stores and their tests,
`NavigationSettingsViewModel`, the two mailboxes, the More hub rows of `feature/settings`) and the tests the architect wrote. A task that needs a change in one of them asks the orchestrator, who makes it between waves. A task that needs a
test double the fakes lack writes it in its own test folder.

**Dependencies the briefs need are already in the baseline**: `feature/library`, `feature/history`, `feature/search` and
`feature/shell` have their build files and are registered in `settings.gradle.kts`; `data/library` uses `core/database` and the JSON library; `androidx.work` 2.12.0,
`androidx.core` 1.18.0 and kotlinx-datetime 0.8.0 are in the version catalog (WorkManager and core are added to the Android
build by `android-library-background`; kotlinx-datetime is a dependency of `feature/history` already). A brief that finds another
missing dependency stops and asks the orchestrator. Every wiring file a task fills already exists, one per area, owned by exactly
one task (`LibraryEntriesModule.kt`, `CategoriesModule.kt`, `LibraryPagesModule.kt`, `ReadingHistoryModule.kt`,
`LibraryUpdateStatusModule.kt`, `LibraryScreensModule.kt`, `LibraryUpdateModule.kt`, `HistoryFeatureModule.kt`, `SearchFeatureModule.kt`,
`ShellFeatureModule.kt`).

| Id | Task | Kind | Depends on | Owns |
| --- | --- | --- | --- | --- |
| `android-library-background` | Android library background work: WorkManager periodic check, notification posting, power and network conditions, and the build and application wiring of the library, history, search and shell modules | android-ui | none | `androidApp/build.gradle.kts`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/BoundlessApplication.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/updates/**`<br>`androidApp/src/main/res/values/strings_updates.xml`<br>`androidApp/src/main/res/drawable/ic_notification_chapters.xml`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/updates/**` |
| `apple-library-background` | Apple library background work: BGAppRefreshTask scheduling, notification posting, the update bridge for Swift, and the umbrella framework wiring of the library, history, search and shell modules | apple-ui | none | `shared/build.gradle.kts`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/BoundlessApple.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/Screens.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/Services.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/LibraryUpdateBridge.kt`<br>`shared/src/appleTest/**`<br>`apple/Shared/Sources/Updates/**`<br>`apple/Tests/UpdatesTests/**` |
| `storage-setup` | Storage setup: WAL, synchronous NORMAL and foreign keys on every platform driver, and the DataStore stores of the library, history, update and library content preferences | shared | none | `core/database/src/commonMain/kotlin/**`<br>`core/database/src/androidMain/**`<br>`core/database/src/appleMain/**`<br>`core/database/src/jvmMain/**`<br>`core/database/src/jvmTest/kotlin/moe/boundless/core/database/DatabaseSettingsTest.kt`<br>`core/database/src/appleTest/**`<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/DataStoreLibraryPreferences.kt`<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/DataStoreHistoryPreferences.kt`<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/DataStoreLibraryUpdatePreferences.kt`<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/DataStoreLibraryContentPreferences.kt`<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/PreferencesModule.kt`<br>`core/preferences/src/commonTest/kotlin/moe/boundless/core/preferences/Library*Test.kt`<br>`core/preferences/src/commonTest/kotlin/moe/boundless/core/preferences/History*Test.kt`<br>`core/preferences/src/jvmTest/kotlin/moe/boundless/core/preferences/FileBackedLibraryPreferencesTest.kt` |
| `library-store` | Library store: the saved titles and the categories over SQLite, with the maintained counts and the chapter count rule | shared | none | `data/library/src/commonMain/kotlin/moe/boundless/data/library/entries/**`<br>`data/library/src/commonMain/kotlin/moe/boundless/data/library/LibraryEntriesModule.kt`<br>`data/library/src/commonMain/kotlin/moe/boundless/data/library/CategoriesModule.kt`<br>`data/library/src/jvmTest/kotlin/moe/boundless/data/library/entries/**`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/LibraryEntryEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/LibraryCategoryEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/LibraryEntryCategoryEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/ReleaseEstimateEntity.sq` |
| `library-pages` | Library pages: keyset pages over the sort indexes, the key list orderings, the Continue row and the source pills | shared | none | `data/library/src/commonMain/kotlin/moe/boundless/data/library/pages/**`<br>`data/library/src/commonMain/kotlin/moe/boundless/data/library/LibraryPagesModule.kt`<br>`data/library/src/jvmTest/kotlin/moe/boundless/data/library/pages/**` |
| `reading-history` | Reading history: the history of opened chapters with its bank, the recorder with the incognito rule, removal, clear ranges and undo | shared | none | `data/library/src/commonMain/kotlin/moe/boundless/data/library/history/**`<br>`data/library/src/commonMain/kotlin/moe/boundless/data/library/ReadingHistoryModule.kt`<br>`data/library/src/jvmTest/kotlin/moe/boundless/data/library/history/**`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/ReadingHistoryEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/HistoryBankEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/ReadChapterEntity.sq` |
| `library-update` | Library update check: the runner with lanes, breaker, deadline and rotation, the skip rules, release cadence, the notification content, the status store and the Library Updates page state | shared | none | `feature/library/src/commonMain/kotlin/moe/boundless/feature/library/update/**`<br>`feature/library/src/commonMain/kotlin/moe/boundless/feature/library/LibraryUpdateModule.kt`<br>`feature/library/src/commonMain/kotlin/moe/boundless/feature/library/LibraryUpdatesViewModel.kt`<br>`feature/library/src/commonTest/kotlin/moe/boundless/feature/library/update/**`<br>`feature/library/src/commonTest/kotlin/moe/boundless/feature/library/LibraryUpdatesViewModel*Test.kt`<br>`data/library/src/commonMain/kotlin/moe/boundless/data/library/updates/**`<br>`data/library/src/commonMain/kotlin/moe/boundless/data/library/LibraryUpdateStatusModule.kt`<br>`data/library/src/jvmTest/kotlin/moe/boundless/data/library/updates/**`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/LibraryUpdateStatusEntity.sq` |
| `library-vm` | Library state holders: the Library tab, Manage Categories and the category assignment sheet | shared | none | `feature/library/src/commonMain/kotlin/moe/boundless/feature/library/LibraryViewModel.kt`<br>`feature/library/src/commonMain/kotlin/moe/boundless/feature/library/CategoriesViewModel.kt`<br>`feature/library/src/commonMain/kotlin/moe/boundless/feature/library/LibraryScreensModule.kt`<br>`feature/library/src/commonMain/kotlin/moe/boundless/feature/library/screen/**`<br>`feature/library/src/commonMain/kotlin/moe/boundless/feature/library/categories/**`<br>`feature/library/src/commonTest/kotlin/moe/boundless/feature/library/screen/**`<br>`feature/library/src/commonTest/kotlin/moe/boundless/feature/library/categories/**`<br>`feature/library/src/commonTest/kotlin/moe/boundless/feature/library/LibraryViewModel*Test.kt`<br>`feature/library/src/commonTest/kotlin/moe/boundless/feature/library/Categor*ViewModel*Test.kt` |
| `history-vm` | History state holder: grouping by day, orders, facets, open and resume, removal and undo | shared | none | `feature/history/src/commonMain/kotlin/moe/boundless/feature/history/HistoryViewModel.kt`<br>`feature/history/src/commonMain/kotlin/moe/boundless/feature/history/HistoryFeatureModule.kt`<br>`feature/history/src/commonMain/kotlin/moe/boundless/feature/history/grouping/**`<br>`feature/history/src/commonMain/kotlin/moe/boundless/feature/history/open/**`<br>`feature/history/src/commonTest/kotlin/moe/boundless/feature/history/grouping/**`<br>`feature/history/src/commonTest/kotlin/moe/boundless/feature/history/open/**`<br>`feature/history/src/commonTest/kotlin/moe/boundless/feature/history/HistoryViewModel*Test.kt` |
| `series-library` | Series page library behavior: save and remove, read marks, mark up to here, resume through the resolver, per chapter progress and the chapter question | shared | none | `feature/series/src/commonMain/kotlin/moe/boundless/feature/series/SeriesViewModel.kt`<br>`feature/series/src/commonMain/kotlin/moe/boundless/feature/series/SeriesFeatureModule.kt`<br>`feature/series/src/commonMain/kotlin/moe/boundless/feature/series/chapters/**`<br>`feature/series/src/commonMain/kotlin/moe/boundless/feature/series/library/**`<br>`feature/series/src/commonTest/kotlin/moe/boundless/feature/series/SeriesViewModel*Test.kt`<br>`feature/series/src/commonTest/kotlin/moe/boundless/feature/series/chapters/**`<br>`feature/series/src/commonTest/kotlin/moe/boundless/feature/series/library/**` |
| `shell-vm` | Shell state holder: the Continue Reading button, boundless://continue, the Mac sidebar sections and the shell's tracing | shared | none | `feature/shell/src/commonMain/kotlin/moe/boundless/feature/shell/ShellViewModel.kt`<br>`feature/shell/src/commonMain/kotlin/moe/boundless/feature/shell/ShellFeatureModule.kt`<br>`feature/shell/src/commonMain/kotlin/moe/boundless/feature/shell/resume/**`<br>`feature/shell/src/commonTest/kotlin/moe/boundless/feature/shell/ShellTestSupport.kt`<br>`feature/shell/src/commonTest/kotlin/moe/boundless/feature/shell/ShellFeatureModuleTest.kt`<br>`feature/shell/src/commonTest/kotlin/moe/boundless/feature/shell/resume/**`<br>`feature/shell/src/commonTest/kotlin/moe/boundless/feature/shell/ShellContinue*Test.kt`<br>`feature/shell/src/commonTest/kotlin/moe/boundless/feature/shell/ShellQuickOpen*Test.kt` |
| `search-vm` | Search state holder: the fan out over installed sources, results per source, options, recent searches and library suggestions | shared | none | `feature/search/src/commonMain/kotlin/moe/boundless/feature/search/SearchViewModel.kt`<br>`feature/search/src/commonMain/kotlin/moe/boundless/feature/search/SearchFeatureModule.kt`<br>`feature/search/src/commonMain/kotlin/moe/boundless/feature/search/fanout/**`<br>`feature/search/src/commonTest/kotlin/moe/boundless/feature/search/SearchTestSupport.kt`<br>`feature/search/src/commonTest/kotlin/moe/boundless/feature/search/SearchFeatureModuleTest.kt`<br>`feature/search/src/commonTest/kotlin/moe/boundless/feature/search/SearchViewModel*Test.kt`<br>`feature/search/src/commonTest/kotlin/moe/boundless/feature/search/fanout/**` |
| `android-library` | Android Library tab, Manage Categories, the assignment sheet and the Library Updates page | android-ui | `library-vm`, `library-update`, `android-library-background` | `androidApp/src/main/kotlin/moe/boundless/kmp/library/**`<br>`androidApp/src/main/res/values/strings_library.xml`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/library/**` |
| `android-history` | Android History tab | android-ui | `history-vm`, `android-library-background` | `androidApp/src/main/kotlin/moe/boundless/kmp/history/**`<br>`androidApp/src/main/res/values/strings_history.xml`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/history/**` |
| `android-series-library` | Android series page: the heart, read marks, mark up to here, the Categories action, Continue with progress and the chapter question | android-ui | `series-library`, `android-library` | `androidApp/src/main/kotlin/moe/boundless/kmp/series/**`<br>`androidApp/src/main/res/values/strings_series.xml`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/series/**` |
| `android-search` | Android Search tab: field, recent searches, library suggestions, results per source and the options sheet | android-ui | `search-vm`, `android-library-background` | `androidApp/src/main/kotlin/moe/boundless/kmp/search/**`<br>`androidApp/src/main/res/values/strings_search.xml`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/search/**` |
| `android-shell` | Android shell realigned to the Flutter navigation: five tabs, the sidebar and drawer, pushed screens over the shell, the More hub with Sources under it, the Navigation page, back, links and shortcuts | android-ui | `android-library`, `android-history`, `android-series-library`, `android-search`, `android-library-background`, `shell-vm`, `storage-setup` | `androidApp/src/main/AndroidManifest.xml`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/MainActivity.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/navigation/**`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/navsettings/**`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/shortcuts/**`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/settings/**`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/sources/SourcesRoute.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/sources/SourcesTags.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/sources/home/SourcesScreen.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/ui/TestTags.kt`<br>`androidApp/src/main/res/values/strings_navigation.xml`<br>`androidApp/src/main/res/values/strings_settings.xml`<br>`androidApp/src/main/res/values/strings_sources.xml`<br>`androidApp/src/main/res/values/strings_navsettings.xml`<br>`androidApp/src/main/res/drawable/ic_shortcut_library.xml`<br>`androidApp/src/main/res/drawable/ic_shortcut_browse.xml`<br>`androidApp/src/main/res/drawable/ic_shortcut_search.xml`<br>`androidApp/src/main/res/drawable/ic_shortcut_history.xml`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/navigation/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/navsettings/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/shortcuts/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/settings/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/sources/SourcesTagsTest.kt`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/ui/TestTagsTest.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/Tags.kt`<br>`benchmark/src/main/kotlin/moe/boundless/kmp/benchmark/Journeys.kt` |
| `apple-library` | Apple Library tab, Manage Categories, the assignment sheet and the Library Updates page | apple-ui | `library-vm`, `library-update`, `apple-library-background` | `apple/Shared/Sources/Features/Library/**`<br>`apple/Tests/LibraryTests/**` |
| `apple-history` | Apple History tab | apple-ui | `history-vm`, `apple-library-background` | `apple/Shared/Sources/Features/History/**`<br>`apple/Tests/HistoryTests/**` |
| `apple-series-library` | Apple series page: the heart, read marks, mark up to here, the Categories action, Continue with progress and the chapter question | apple-ui | `series-library`, `apple-library` | `apple/Shared/Sources/Features/Series/**`<br>`apple/Tests/SeriesTests/**` |
| `apple-search` | Apple Search tab: field, recent searches, library suggestions, results per source and the options sheet | apple-ui | `search-vm`, `apple-library-background` | `apple/Shared/Sources/Features/Search/**`<br>`apple/Tests/SearchTests/**` |
| `apple-shell` | Apple shell realigned to the Flutter navigation: five tabs, tab bar or sidebar by window, pushed screens over the shell, the More hub with Sources under it, the Navigation page, Mac commands, links and shortcuts | apple-ui | `apple-library`, `apple-history`, `apple-series-library`, `apple-search`, `apple-library-background`, `shell-vm`, `storage-setup` | `apple/project.yml`<br>`apple/Shared/Sources/BoundlessApp.swift`<br>`apple/Shared/Sources/Navigation/**`<br>`apple/Shared/Sources/Features/Settings/**`<br>`apple/Shared/Sources/Features/NavigationSettings/**`<br>`apple/Shared/Sources/Features/Sources/SourcesView.swift`<br>`apple/Shared/Sources/Features/Sources/SourcesHomeView.swift`<br>`apple/Shared/Sources/Features/Sources/SourcesRoutes.swift`<br>`apple/Shared/Sources/Features/Sources/RepoCatalogView.swift`<br>`apple/Shared/Sources/Features/Browse/BrowseHomeView.swift`<br>`apple/Shared/Sources/Features/Browse/SourceBrowseView.swift`<br>`apple/macOS/**`<br>`apple/iOS/**`<br>`apple/Tests/ShellTests/**`<br>`apple/Tests/NavigationSettingsTests/**`<br>`apple/Tests/FoundationTests/NavigationModelTests.swift`<br>`apple/Tests/BrowseTests/BrowseHomeTests.swift`<br>`apple/Tests/BrowseTests/SourceBrowseActionsTests.swift`<br>`apple/Tests/SourcesTests/SourcesHomeScreenTests.swift`<br>`apple/Tests/SourcesTests/SourcesHostedViewsTests.swift` |
| `library-integration` | Library integration: end to end flows over the real data layer, the 10,000 title scale test, graph resolution, final documents and the whole verification | shared | `android-library-background`, `apple-library-background`, `storage-setup`, `library-store`, `library-pages`, `reading-history`, `library-update`, `library-vm`, `history-vm`, `series-library`, `android-library`, `apple-library`, `android-history`, `apple-history`, `android-series-library`, `apple-series-library`, `shell-vm`, `search-vm`, `android-search`, `apple-search`, `android-shell`, `apple-shell` | `integration/**`<br>`scripts/seed-library-db.sh`<br>`androidApp/proguard-rules.pro`<br>`ARCHITECTURE.md`<br>`README.md`<br>`docs/performance/library.md`<br>`docs/performance/benchmarks.md` |

### 17.2 The baseline commit and worktrees: at most two at a time

The same model as the catalog (catalog 16.2), for the same reason: 16 GB of RAM, one Gradle process per worktree, and many tasks
editing one module under `allWarningsAsErrors`.

**The baseline.** Everything this design contains sits in the working tree of the main checkout until someone commits it, and
`git worktree add ... HEAD` copies only what is committed. So **the orchestrator commits the architect's work as the baseline**
before any task starts, and keeps the main checkout clean from then on:

```bash
cd <your checkout>
git status --short        # every line must be architect work (the paths below); anything else stays out of the commit
git add ARCHITECTURE.md README.md androidApp apple core data docs feature gradle settings.gradle.kts shared
git status --short        # nothing may remain unstaged or untracked
git commit -m "Add the library, history, navigation and search contract: design, ADRs 13 to 15, migration 3, shared types, fakes, state holder skeletons"
git tag library-baseline  # the commit wave 1 starts from; written down as <baseline>
test -z "$(git status --short)"
```

Never `git add -A` here: other agents leave diffs, staged files and stashes in this repository. `library-tasks.json` lives in
a local checkout, outside the repository, and is not committed.

**Before wave 1, one heavy acquire (the pre flight).** The architect could not run a heavy build, and no native target has built
`data/library`, `feature/library`, `feature/history` or the new files of `core/model` before. The line compiles the test sets as
well as the main ones (`compileTestKotlinMacosArm64`), because the architect's `commonTest` files in `core/model`, `core/tracing`
and `data/testing` (`LibraryOrderingTest`, `TracerTest`, `FakeLibraryTest`, and the navigation and search tests: `AppLinkParserTest`, `NavLayoutTest`,
`NavLayoutPreferencesTest` and the rest) are in frozen modules that no task compiles natively,
so a JVM only API in one of them would first surface in `library-integration`, which owns none of them. Under the lock, from the
baseline:

```bash
cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:model:compileTestKotlinMacosArm64 :core:tracing:compileTestKotlinMacosArm64 :core:database:compileTestKotlinMacosArm64 :core:preferences:compileTestKotlinMacosArm64 :data:library:compileTestKotlinMacosArm64 :data:testing:compileTestKotlinMacosArm64 :feature:library:compileTestKotlinMacosArm64 :feature:history:compileTestKotlinMacosArm64 :feature:series:compileTestKotlinMacosArm64 :feature:settings:compileTestKotlinMacosArm64 :feature:shell:compileTestKotlinMacosArm64 :feature:search:compileTestKotlinMacosArm64 :core:model:compileAndroidMain :data:library:compileAndroidMain :feature:library:compileAndroidMain :feature:history:compileAndroidMain :feature:shell:compileAndroidMain :feature:search:compileAndroidMain
```

A JVM only API in a file the architect wrote is fixed in the baseline by the orchestrator before the tag moves. Waves 1 and 2 would
otherwise find it in two worktrees at once.

- **The main checkout is clean (`git status --short` prints nothing) before every `git worktree add` and before every `git merge`.**
  If it is not, stop: commit what is yours and leave what is not, never `git stash` or `git checkout .` away someone else's work.
- **Where a worktree starts.** Every worktree starts from the tip of `master` at the moment its wave opens (`git worktree add ... HEAD`
  in the main checkout). In wave 1 the tip is the baseline commit. A task with no dependency in a later wave starts from the tip
  too, so it tests against the code that already merged. A task with dependencies starts after each of them has been merged.
- **A task commits all its work on its branch before it reports done**; a merge takes only commits.

Per wave, in the main checkout:

```bash
cd <your checkout>
# 1. merge each finished task of the previous wave, in dependency order
test -z "$(git status --short)"
git merge --no-ff task/<id> -m "Merge task <id>: <title>"
test -z "$(git status --short)"
# 2. open the next wave's worktrees from the tip of master (in wave 1 the tip is library-baseline)
git worktree add ../wt/<task> -b task/<id> HEAD
cp <briefs> ../wt/<task>/
cd ../wt/<task>     # work and commit here, on branch task/<id>
```

- The orchestrator merges every task of a wave into `master` before it opens the next wave. Because owned paths are disjoint,
  `git merge task/<id>` does not conflict; if one does, stop and report the two tasks and the path.
- Remove a worktree with `git worktree remove` once its branch is merged. Never `clean`, never a destructive git command.

### 17.3 Gradle prefix and the heavy build lock

Every Gradle run uses this prefix, one Gradle process at a time per worktree:

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process <tasks>
```

Light tasks (`compileKotlinJvm`, `jvmTest`, `spotlessApply`, `spotlessCheck`, `verifySqlDelightMigration`) run without the lock. Run
`spotlessApply spotlessCheck` as its own Gradle call, before the compile and test call: in one call, formatting reads a module's
`build` folder while its compile writes it and fails with "Could not read path ... build/classes". Never run `clean`.
**Heavy builds** are: any Android compile or assemble (`compileAndroidMain` and `compileDebugKotlin` included), an Android R8 run,
any Kotlin/Native task (`compileKotlinMacosArm64`, `compileTestKotlinMacosArm64`, `macosArm64Test`), `xcodebuild` (its pre-build step
runs Gradle for the Kotlin/Native framework) and `xcodebuild test`. **Only one heavy build may run at a time across all agents.**

**How to run one.** A foreground tool call is killed after 10 minutes. A wait for the lock plus a build can be longer, and a shell
killed while it holds the lock leaves every other agent waiting. So acquire, build and release are **one script, started as a
background command** (`run_in_background`), and the task waits for it to end. It waits for the lock in a bounded loop (two hours),
runs the build line, stops the Gradle daemons when that is safe, releases the lock and exits with the build's status:

```bash
# Stops the Gradle daemons only when no Gradle client is running. A bare ./gradlew --stop ends every daemon of this Gradle
# version on the machine, the sibling worktree's light run included. The [M] keeps pgrep from matching this script's own text.
stop_daemons() {
  if ! pgrep -f 'org.gradle.wrapper.GradleWrapper[M]ain' > /dev/null; then
    (cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --stop)
  fi
}
n=0
until mkdir /tmp/kmp-heavy.lock 2>/dev/null; do
  n=$((n + 1)); if [ "$n" -gt 480 ]; then echo "heavy lock busy for 2 hours"; exit 75; fi; sleep 15
done
( <BUILD LINE> )
status=$?
stop_daemons
rmdir /tmp/kmp-heavy.lock
exit $status
```

Stopping daemons matters on 16 GB: the prefix daemon (2 GB), the daemon Xcode's pre-build step starts with the repository's
`gradle.properties` (3 GB) and a second worktree's daemon can coexist, and the Kotlin/Native compiler adds its own. The
`pgrep` guard means a stop never kills another worktree's in-flight light run; when a client is running the stop is skipped
and the daemons are stopped by the next heavy script or by the task's own last call. A client can still start between the
check and the stop, and that run dies with "daemon disappeared": run it again. A task also calls `stop_daemons` (the same
function, pasted into its shell) once after its last Gradle call. Never hold the lock while editing, thinking or waiting for
another tool. If a tool call dies while it holds the lock, the next agent removes `/tmp/kmp-heavy.lock` only after checking that no
`gradlew` or `xcodebuild` process is running (`pgrep -fl 'gradlew|xcodebuild'`).

**The build lines.** `<BUILD LINE>` is one of these, exactly. A brief names which ones the task runs.

1. Android (every Android UI task), then the stability gate and the lazy item gate outside the lock (neither builds anything):

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true
cd ../wt/<task> && scripts/check-compose-stability.sh
cd ../wt/<task> && scripts/check-lazy-items.sh
```

2. Native compile (every shared Kotlin task), with the modules the brief lists. A JVM only API in `commonMain` or `commonTest` passes
   `jvmTest` and fails here:

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:<module>:compileTestKotlinMacosArm64
```

3. iOS build (compile only, unsigned), followed in the same acquire by the Mac build:

```bash
cd ../wt/<task>/apple && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build
cd ../wt/<task>/apple && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build
```

   Every Apple UI task runs both, because `Shared/Sources` is compiled by the iOS and the Mac target alike; join them with `&&`
   inside `<BUILD LINE>`.

4. Swift unit tests (`xcodebuild test`), **signed** and hosted by BoundlessiOS. The signing flag is not passed: the project's
   `DEVELOPMENT_TEAM` signs the app, so the host app starts as it does for the owner.

```bash
cd ../wt/<task>/apple && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test
```

   The Swift tests run in the iOS bundle only (the Mac target has no test bundle). A hosted run launches the app in the simulator,
   which is why it must be signed: an unsigned build white-screens in the Keychain hang. The `perl alarm` ends `xcodebuild` after 30
   minutes and the test time limits end a stuck test, so a hang cannot keep the lock for ever; after one, kill the leftovers of your
   own run (`pgrep -fl 'xcodebuild|xctest|Boundless KMP'`), and the script still releases the lock. `-parallel-testing-enabled NO`
   stops Xcode cloning simulators, which 16 GB cannot take.

The unsigned flag belongs to compile only builds and nothing else. **An unsigned build is never launched.** The signed run of the app
on a device or simulator is the orchestrator's.

- Keep the lock for as short as the build. The Xcode pre-build step starts its own Gradle (3 GB heap), not the prefix above, so the
  lock covers the whole `xcodebuild`.
- Android tasks run `spotlessApply spotlessCheck` (light) first, then build line 1 under one acquire.

### 17.4 Sanctioned cross task edits

There are three, each at a moment only one task can act (the manifest and `project.yml` are not among them: each belongs to the
shell task of its platform, so the permission, the background identifiers, the URL types and the intent filters land together):

1. **A compile error in a file the architect wrote** that only a wave 1 compile finds (the pre flight of 17.2 should have caught it)
   is fixed by the task that meets it, in the smallest way, and listed in its report. `apple-library-background` fixes native only
   errors and `android-library-background` fixes Android only errors; if both meet one, the orchestrator keeps one fix at the merge.
2. **`androidApp/proguard-rules.pro`** is edited by `library-integration` alone; no other task owns it in this slice.
3. **`shared/src/appleTest/kotlin/moe/boundless/shared/ScreensTest.kt`** is owned by `apple-library-background`, whose graph binds
   the whole fake set. The holders of waves 4 to 6 gain constructor arguments, and nobody runs `:shared:macosArm64Test` between
   wave 1 and wave 11, so `apple-shell` runs it first. If it fails only because the graph lacks a binding, that task adds
   the binding in the smallest way and lists it in its report. Any other failure it reports.

Everything else a task needs from another task's files it asks the orchestrator for. The apps' shell files are each owned by one
task (`BoundlessApplication.kt` by `android-library-background`; the manifest, `MainActivity.kt`, the navigation and the More hub by
`android-shell`; `Screens.kt`, `Services.kt` and `BoundlessApple.kt` by `apple-library-background`; `project.yml`, `BoundlessApp.swift`,
the navigation and the More hub by `apple-shell`).

### 17.5 Rules every task follows

- Work in your own worktree (17.2), one Gradle build at a time, the commands of 17.3, never `clean`, never a destructive git command.
  Commit on the task branch when the work is green; the orchestrator merges branches and a merge takes only what was committed.
- Touch only the paths you own. A frozen file, a new dependency or a schema change goes to the orchestrator.
- Style: no em dash, en dash or two hyphens as punctuation anywhere (code, comments, docs, strings). Comments are short and say why.
  Public API has KDoc and everything else is `internal`. Return `Outcome`, never throw across a module boundary (rethrow
  `CancellationException`). Test names are plain words with no commas, dots, colons or parentheses inside the backticks. Never use
  `removeFirst`, `removeLast`, `getFirst` or `getLast`. Fakes, not mocks. Every behavior gets a test. A common test uses only common
  API (`kotlin.time` for timing), because the native compile of 17.3 builds it too. A SQL backed test is a `jvmTest`.
- Shared Kotlin tasks end with build line 2 for the modules they changed, and every holder that keys a list has a test with a fixture
  that repeats an id where an id can repeat (section 4).
- A state holder test that leaves a screen while a call is in flight holds the call on a gate (a `CompletableDeferred` in its own
  test double); the holder must finish it and publish nothing.
- UI tasks: the state holder is the logic. A view holds none beyond layout. Read a Kotlin list once per `body` or composition. Every
  lazy list item has a key and a content type. Every interactive element has a test tag (Android: `Modifier.tag(...)`; Apple: an
  accessibility identifier) and a content description or label. Tags live in a tags file of the task that uses them
  (`LibraryTags.kt`, `HistoryTags.kt`, `SearchTags.kt`, `SeriesTags.kt`, `NavigationTags.kt`) built on the same helper; `ui/TestTags.kt` is the shell
  task's and holds only the names the benchmarks use.
- Android UI tasks make their heavy compile build line 1 (with `-PcomposeReports=true`) and run both gate scripts; Apple UI tasks run
  build lines 3 and 4.
- Strings a view shows live in the platform's resources (Android `strings_<feature>.xml`, Apple `String(localized:)` keys), never in
  shared Kotlin, except text a source or an error supplied and the English text of a `UserMessage` and of the notification content
  (section 4). Every Android resource name carries its file's prefix (`updates_`, `library_`, `history_`, `search_`, `series_`, `nav_`, `navsettings_`, `settings_`, `sources_`).
- A UI task ends with a short report: what was built, the commands run and their results, what the orchestrator must still check on a
  device or simulator.

### 17.6 Dependency graph and waves

Dependencies, in words:

- The two `*-background` tasks, `storage-setup`, `library-store`, `library-pages`, `reading-history`, `library-update`, `library-vm`,
  `history-vm`, `series-library`, `shell-vm` and `search-vm` depend on nothing: they are written against the contracts and the fakes
  that the baseline holds.
- `android-library` and `apple-library` need `library-vm`, `library-update` (the Library Updates page) and their platform's
  `*-background` task (the build wiring, the permission helper).
- `android-history` and `apple-history` need `history-vm` and their `*-background` task.
- `android-series-library` and `apple-series-library` need `series-library` and the assignment sheet of their platform's `*-library`
  task.
- `android-search` and `apple-search` need `search-vm` and their platform's `*-background` task.
- The shells need all of their platform's screens (Library, History, series, Search), `shell-vm`, `storage-setup` (the real library,
  history, update and content preference stores that the tabs resolve when they run: the layout, sidebar, search and search
  history stores are built and bound already) and the `*-background` task (the build wiring).
- `library-integration` needs every other task.

| Wave | Tasks | Why together |
| --- | --- | --- |
| 1 | `android-library-background`, `apple-library-background` | The first Android and Apple compiles of the new dependencies and of the architect's code; both need only the contracts |
| 2 | `storage-setup`, `library-store` | Storage settings and the saved titles with the categories; two JVM tasks, one heavier |
| 3 | `library-pages`, `reading-history` | Pages and history; two JVM tasks |
| 4 | `library-update`, `library-vm` | The update check and the Library state holders; the second depends on nothing the first writes |
| 5 | `history-vm`, `series-library` | The History and series state holders |
| 6 | `shell-vm`, `search-vm` | The shell's remaining holder work and the Search holder; two JVM tasks in two modules |
| 7 | `android-library`, `apple-library` | The Library screens, both platforms; the shared holders they show are merged |
| 8 | `android-history`, `apple-history` | The History screens |
| 9 | `android-series-library`, `apple-series-library` | The series page edits, which use the assignment sheet of wave 7 |
| 10 | `android-search`, `apple-search` | The Search screens |
| 11 | `android-shell`, `apple-shell` | The shells wire every screen and own the links, the shortcuts and the Navigation page |
| 12 | `library-integration` | End to end flows, scale test, final verification |

**A device build in the middle of the plan.** `BoundlessApplication` (`android-library-background`, wave 1) asks Koin for
`LibraryUpdatePreferences`, `LibraryUpdateStatusStore` and `LibraryUpdateRunner`, which are bound in wave 2 (`storage-setup`) and
wave 4 (`library-update`). From the merge of wave 1 until the merge of wave 4 the Android app on master cannot start on a device,
and nothing automated resolves the graph before `library-integration`. No task needs a device before wave 11, so this is a
warning to anyone who installs a mid plan build by hand, not a task.

### 17.7 What each task ports and writes

The brief of each task is in a local checkout (the `description` field) and repeated here. Dart paths are
relative to a local checkout. A task is done when its tests are green, the Dart tests it ports have a
counterpart, and its app (for a UI task) compiles.

**`android-library-background`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: none
- Ports: `lib/services/library_update_service.dart`, `lib/services/library_update/library_update_decision.dart`
- Dart tests ported: `test/services/library_update/library_update_decision_test.dart`, `test/services/library_update/category_opt_out_test.dart`

The Android half of the library's background work (design section 11, ADR 0014), and the build wiring every Android screen task of this slice needs. This is the first Android compile of androidx.work 2.12.0 (design risk 3). The shared parts it uses are already in the code: LibraryUpdateRunner and the report types (data/library, core/model/library), UpdateSchedule (the rule for when a check may start and the SchedulePlan), NewChaptersNotification (the content). It writes no shared Kotlin.

Build:
1. androidApp/build.gradle.kts: add implementation(projects.feature.library), implementation(projects.feature.history), implementation(projects.feature.search), implementation(projects.feature.shell), libs.androidx.work.runtime and libs.androidx.core.ktx (all in the catalog). Resolve them first. androidx.work 2.12.0 brings Room 2.7 and tracing-ktx 1.2.0 while the catalog pins androidx.tracing 2.0.4 (the 2.x rewrite): confirm one version of each wins, that Trace.beginAsyncSection and endAsyncSection still resolve for AndroidTracer, and that :androidApp:minifyReleaseWithR8 still builds. If not, pin in gradle/libs.versions.toml (ask the orchestrator for that file) and say so in the report. WorkManager's default initializer stays on: it runs at process start and ADR 0008 budgets cold start at 500 ms, so the orchestrator compares StartupBenchmark with and without it (design section 20 item 8); the fallback is on demand initialization in a later change, not a decision for this task.
2. AndroidManifest.xml is not edited here: task android-shell owns it and declares the POST_NOTIFICATIONS permission (API 33 and later) beside its intent filters. NotificationPoster checks the permission and areNotificationsEnabled() before it posts, so it is correct before the manifest merges.
3. BoundlessApplication: add libraryFeatureModule, historyFeatureModule, searchFeatureModule and shellFeatureModule to the module list after seriesFeatureModule (libraryModule is listed already); after startKoin returns, call LibraryUpdateScheduling.install(this, applicationScope, get(), get(), get(), get()) with the preferences, the status store, the runner and the error log. Keep the launch sweep for sources exactly as it is.
4. updates/, pure parts first, each with a unit test, then thin shells over the framework:
   a. SchedulePlanMapping: UpdateSchedule.plan(settings) to a WorkSpec data class (unique name "library-update", repeatMinutes, requiresUnmetered, policy UPDATE, cancel when the plan is disabled). WorkManagerScheduler is the few lines that hand a WorkSpec to WorkManager: PeriodicWorkRequestBuilder<LibraryUpdateWorker>(repeatMinutes, MINUTES) with Constraints(NetworkType.UNMETERED when requiresUnmetered else CONNECTED) and enqueueUniquePeriodicWork(..., ExistingPeriodicWorkPolicy.UPDATE), or cancelUniqueWork. WorkManager's minimum period is 15 minutes; the smallest interval offered is one hour.
   b. ConditionsMapping.of(powerSave, hasInternet, cellular, wifiOrEthernet, notMetered): DeviceConditions. A pure function; AndroidDeviceConditionsReader reads PowerManager.isPowerSaveMode and the active network's NetworkCapabilities (TRANSPORT_CELLULAR gives Cellular, TRANSPORT_WIFI or TRANSPORT_ETHERNET gives Wifi, no INTERNET capability gives None; metered = no NET_CAPABILITY_NOT_METERED) and calls it.
   c. NotificationSpecs: a pure mapping from NewChaptersNotification to AndroidNotificationSpec values: channel id "library_updates" named "Library Updates" with the description "New chapters found for a title in your library."; ids as the Flutter app: 9101 for the grouped summary, 9110 plus (key.hashCode() and 0x7fff) for a title's banner, so a later check updates that title's own banner; title, text, an inbox style when the grouped content has lines (contentTitle, summaryText), visibility SECRET when secret else PRIVATE, group key "moe.boundless.kmp.LIBRARY_UPDATES", and a content intent that opens MainActivity with the link boundless://library (an ACTION_VIEW intent on that data inside a PendingIntent with FLAG_IMMUTABLE and FLAG_UPDATE_CURRENT). The Flutter notifications carry no payload and land on the Library; so does this link once android-shell offers the activity's data to the shell, and before that MainActivity ignores the data and just opens the app. NotificationPoster creates the channel and posts the specs with NotificationManagerCompat after checking areNotificationsEnabled().
   d. LibraryUpdateWorker (CoroutineWorker): gets LibraryUpdateRunner and ErrorLog from Koin (WorkManager builds the worker itself, which is the Koin allowance ARCHITECTURE.md lists for it) and reads the conditions through AndroidDeviceConditionsReader, calls runner.run(LibraryUpdateRequest(UpdateTrigger.Background, conditions, budget = 9 minutes)), posts report.notification when it is not null, writes a failure to ErrorLog, rethrows cancellation, and ALWAYS returns Result.success(): a failed or skipped check is tried again by the next period, and retry would stack up work behind a source that is down.
   e. LibraryUpdateScheduling.install(app, scope, preferences, statusStore, runner, errorLog): the composition root asks Koin for the four and hands them in, so install asks Koin for nothing. It collects LibraryUpdatePreferences.settings, maps distinct plans through SchedulePlanMapping and applies them; ten seconds after start, when UpdateSchedule.reasonNotToRun(Launch, settings, conditions, lastCheck, now) is null, runs the runner with the Launch trigger inside runDetached(onFailure = { Log.w(...) }) from core/common, off the main thread. The last check time comes from LibraryUpdateStatusStore.
   f. NotificationPermission.shouldAsk(sdkInt, enabled, askedBefore): a pure helper the Library Updates screen of task android-library uses to ask once when Auto-Check is turned on (API 33 and later, not already enabled, not asked before).
5. strings_updates.xml (names prefixed updates_): the channel name and description. The notification texts come from the shared content and are English.

Tests (androidApp/src/test/kotlin/moe/boundless/kmp/updates, JVM): SchedulePlanMappingTest (the interval in minutes, the unmetered constraint, off cancels, a changed interval replaces the work, the same plan twice is one request); ConditionsMappingTest (power save, no internet, cellular, wifi and ethernet, metered or not); NotificationSpecsTest (the content intent carries boundless://library, the ids are the Flutter ones, a title's id is stable and two titles differ, a grouped summary maps its lines and summary to the inbox style, secret maps to SECRET visibility, hide content maps a generic text); NotificationPermissionTest (below API 33 never asks, enabled never asks, asks once); LaunchCheckPolicyTest (the launch check is skipped when reasonNotToRun says so and runs once when it does not, with a fake clock); and a test that LibraryUpdateScheduling.install applies the plan when the settings flow changes (a fake WorkSpec sink and FakeLibraryUpdatePreferences).


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (catalog 16.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done. Then, once, the R8 check: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:minifyReleaseWithR8 under one acquire.
Done when the app compiles and its unit tests pass with the old screens still reachable, and the report lists what the dependency resolution needed and the result of the R8 build.

**`apple-library-background`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: none
- Ports: `lib/services/library_update_service.dart`, `lib/services/library_update/library_update_decision.dart`
- Dart tests ported: `test/services/library_update/library_update_decision_test.dart`, `test/services/library_update/category_opt_out_test.dart`

The Apple half of the library's background work (design section 11, ADR 0014) and the umbrella framework wiring every Apple screen task of this slice needs. The shared parts it uses are already in the code: LibraryUpdateRunner and the report types, UpdateSchedule (SchedulePlan and the rule for when a check may start), NewChaptersNotification.

Kotlin (shared/):
1. shared/build.gradle.kts: api and export of feature.library, feature.history, feature.search and feature.shell (the Swift types of their states, events and destinations), as the other feature modules are.
2. Screens.kt: library(), categories(), categoryAssign(series: List<SeriesRef>) (the one parameter, parametersOf(series)), libraryUpdates() and history(), then search(), shell(isMac: Boolean) (the one parameter, parametersOf(isMac)) and navigationSettings(), each a ScreenHolder over the state and event types of feature.library, feature.history, feature.search and feature.shell. If a generic holder over a sealed interface does not export (catalog risk 4), fall back to a thin holder class per screen and say so in the report.
3. LibraryUpdateBridge (new) and Services.libraryUpdates(): the callback form of the update use case that Swift can call without coroutines. run(trigger, conditions, budgetSeconds, onResult): Cancellable calls LibraryUpdateRunner.run on a background scope and calls onResult with the LibraryUpdateReport (or null for a failure, after logging it); cancelling the returned Cancellable cancels the check (the runner keeps what it applied). reasonNotToRun(trigger, conditions): NotRunReason? asks UpdateSchedule with the current settings and last check. watchPlan(onChange: (SchedulePlan) -> Unit): Cancellable calls onChange with the plan now and after every change of the settings. Services also hands out tabSwitchRequests(): TabSwitchRequests and appLinkRequests(): AppLinkRequests, the two mailboxes of feature.shell that the link and shortcut handlers of task apple-shell call.
4. BoundlessApple.startApp: add libraryFeatureModule, historyFeatureModule, searchFeatureModule and shellFeatureModule after seriesFeatureModule in the same position as the Android root. The launch check of the library is Swift's (it needs Low Power Mode and the network path): BoundlessApple does not start it.

Swift (apple/Shared/Sources/Updates):
5. LibraryUpdateScheduling: register() registers the BGAppRefreshTask identifier "moe.boundless.kmp.library-update" (it must be called before the app finishes launching; the shell task calls it from the app's init); schedule(plan) submits a BGAppRefreshTaskRequest with earliestBeginDate = now plus the plan's repeatMinutes (cancelling the request when the plan is disabled); the handler reads the DeviceConditions (ProcessInfo.isLowPowerModeEnabled; an NWPathMonitor snapshot: cellular, wifi or ethernet, none; isConstrained or isExpensive as metered), runs the bridge with the Background trigger and a 25 second budget, sets the task's expirationHandler to cancel the check, posts the notification, calls setTaskCompleted(success: true) and submits the next request. runLaunchCheck() runs ten seconds after the shell calls it, when the rule allows, with the Launch trigger. On macOS (#if os(macOS)) there is no background task and only runLaunchCheck exists.
6. NotificationContentMapping: a pure mapping from NewChaptersNotification to UNMutableNotificationContent values: title, body, subtitle (the grouped summary), threadIdentifier "library-updates", identifiers ("library-update-grouped" and "library-update-" plus the title's key, so a later check replaces its own banner), a category without body previews for a secret notification. NotificationAuthorization.requestOnce(): asks UNUserNotificationCenter for alert, badge and sound once, for the Library Updates screen of task apple-library.
7. project.yml is not edited here: task apple-shell owns it and adds BGTaskSchedulerPermittedIdentifiers ["moe.boundless.kmp.library-update"] and UIBackgroundModes ["fetch"] (iOS only) with the URL type and the associated domain, in the same change that calls register().

Tests: Kotlin appleTest: LibraryUpdateBridgeTest with FakeLibraryUpdateRunner (the callback is called once with the report; a failure calls it with null; cancel stops the check; watchPlan calls now and after a settings change and not after cancel; reasonNotToRun follows UpdateSchedule), ScreensTest updated so every new holder (library, categories, the assignment sheet, library updates, history, search, the shell with and without isMac, navigation settings) opens from the graph, and so that graph binds the whole fake set the library holders will need, because later waves give the holders constructor arguments and nobody re-runs this test until apple-shell: FakeLibrary (as LibraryRepository, LibraryPages and CategoryRepository), FakeReadingHistory (as ReadingHistory and ReadingRecorder), FakeReadMarks (libraryModule now binds the real marks over the database, and that test's graph has none), FakeTitleMarks, FakeLibraryPreferences, FakeHistoryPreferences, FakeLibraryUpdatePreferences, FakeLibraryContentPreferences, FakeLibraryUpdateRunner and FakeLibraryUpdateStatusStore, and for the shell and search holders FakeNavLayoutPreferences, FakeSidebarPreferences, FakeSearchPreferences, FakeSearchHistory and FakeRateLaneStatuses (the search holder's RateLaneStatuses; the mailboxes are real objects), beside the source fakes it binds already (the architect could not run the native tests, so this is the first run that shows it), BoundlessAppleTest updated for the module list. Swift (apple/Tests/UpdatesTests, in the BoundlessTests bundle): NotificationContentMappingTests (grouped lines and summary, a per title identifier is stable and differs per title, secret picks the category, hide content is generic), SchedulePlanMappingTests (earliestBeginDate, disabled cancels), ConditionsMappingTests (low power mode, cellular, wifi, ethernet, none, expensive), RegistrationGuardTests (register runs once).


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (catalog 16.3), three separate acquires: (1) the native step, cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :shared:macosArm64Test; (2) build line 3, the iOS build and the Mac build under one acquire; (3) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed.
Done when all of that is green.

**`storage-setup`**

- Kind: shared. Modules: `:core:database`, `:core:preferences`
- Depends on: none
- Ports: `lib/state/preferences/library_preferences_store.dart`, `lib/state/preferences/library_browsing_preferences_store.dart`, `lib/state/preferences/history_preferences_store.dart`, `lib/state/preferences/library_update_preferences_store.dart`, `lib/state/preferences/content_settings_store.dart`
- Dart tests ported: `test/state/preferences/history_preferences_store_test.dart`, `test/state/preferences/library_badge_preferences_test.dart`, `test/screens/settings/library_browsing_settings_test.dart`, `test/state/preferences/content_settings_store_test.dart`

Two pieces of storage the library needs and nothing else owns (design sections 7.3 and 2).

1. The pragmas (ADR 0003 and 0008 ask for them; no driver set them). DatabaseConfig in commonMain holds the three settings as data: journal_mode WAL, synchronous NORMAL, foreign_keys ON, and one function that returns the statements for a connection. Android: the AndroidSqliteDriver gets a callback whose onConfigure enables write ahead logging (db.enableWriteAheadLogging()), turns foreign keys on (db.setForeignKeyConstraintsEnabled(true)) and runs PRAGMA synchronous=NORMAL; check the SQLDelight 2.4.1 API for how the callback is given and keep the schema creation as it is. Apple: NativeSqliteDriver gets the same settings through its DatabaseConfiguration (journal mode WAL, extended configuration with foreign key constraints; check the 2.4.1 signature). JVM: a createFileDriver(path) beside createInMemoryDriver, for tests and tools: pass the settings as connection properties (Properties with journal_mode WAL, synchronous NORMAL, foreign_keys true), because JdbcSqliteDriver opens connections as it needs them and a PRAGMA run through execute does not stick (the architect's LibrarySchemaUnderPragmasTest found synchronous reading back FULL that way); on Android and Apple make sure every connection the driver opens gets them, not only the first. In a debug build, log the three values read back from the database once when it opens (Android Log.i, Apple NSLog), so a device shows them. Nothing in the library code relies on foreign keys or WAL, so a driver that cannot set one must not fail the open: log and go on.
2. The four preference stores over the existing DataStore (core/preferences), each an atomic edit of its keys. LibraryPreferences (keys library_sort_key, library_sort_desc, library_display_mode, library_density, library_badge_* , library_progress_readout, library_show_filter_chips, library_content_type, library_show_continue_rail, library_show_all_tab), HistoryPreferences (history_sort_order, history_group_by_date), LibraryUpdatePreferences (update_auto_check, update_interval_hours, update_notify, update_per_title, update_hide_content, update_skip_completed, update_skip_unread, update_wifi_only, update_unmetered_only, update_smart_skip, update_exclude_uncategorized) and LibraryContentPreferences (library_unknown_action, library_mature_action, library_restricted_action, beside the browse_* ones). Enums are stored by name; a value this build does not know, a missing key and an out of range number read as the default of the value type (LibrarySettings(), HistorySettings(), LibraryUpdateSettings(), LibraryContentSettings()). The check interval is clamped to the offered choices on read (1, 3, 6, 12, 24; anything else reads 12). update { } applies the change to the current value and writes only what changed. Bind all four in preferencesModule, beside the nav layout, sidebar, search and search history stores that the architect already built and bound there (do not edit those). settings is distinctUntilChanged, as the content store does, so a write of an unrelated key wakes nobody.

Tests: DatabaseSettingsTest (jvmTest): a file driver reports journal_mode wal, synchronous 1 (NORMAL) and foreign_keys 1; the in-memory driver still works; with foreign keys on, deleting a shelf and a title through the generated queries leaves no membership (the schema's declared keys hold); the statements are exactly the three. appleTest: a temp file NativeSqliteDriver built the way BoundlessApple builds it reports the same three values (run on macOS). The Android class is a few lines that apply DatabaseConfig; its pure part is tested in commonTest and the device shows the rest through the debug log (design section 20). Preferences (commonTest over MemoryPreferencesStore, as ContentPreferencesTest does, and a file backed jvmTest): every default; a round trip of every field; an unknown stored enum reads as its default; an out of range interval reads 12; update changes only the fields it names and keeps the others; two writers do not lose each other's keys; the library content actions round trip beside the browse ones without touching them; the settings flow does not emit for a write of an unrelated key.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:jvmTest :core:preferences:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:compileTestKotlinMacosArm64 :core:preferences:compileTestKotlinMacosArm64. Then, once, the native run of the pragma test: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:macosArm64Test under one acquire, and the Android compile cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:compileAndroidMain under one acquire.
Done when all of that is green and the report says what the SQLDelight Android and native APIs needed.

**`library-store`**

- Kind: shared. Modules: `:data:library`, `:core:database`
- Depends on: none
- Ports: `lib/state/library/library_store.dart`, `lib/state/library/category_store.dart`, `lib/services/library_update/library_update_decision.dart`
- Dart tests ported: `test/library_store_test.dart`, `test/state/library/library_store_test.dart`, `test/state/library_bulk_test.dart`, `test/state/library/library_batch_writes_test.dart`, `test/state/library/category_local_fields_test.dart`, `test/state/library/category_store_local_fields_test.dart`, `test/services/backup/backup_category_options_test.dart`

Implement LibraryRepository and CategoryRepository (data/library contracts, already in the code) over the tables of migration 3 (design section 7). All classes are internal; the only public things are the contracts. Use the generated queries; the four .sq files you own may be refined (their shapes are tested by LibraryTablesTest and LibraryQueryPlanTest, which stay green); the schema (3.sqm) is frozen. Use SeriesStats and the storage { } helper of data/library/sql as they are (frozen), and the pure rules of core/model/library: ChapterCounts, LibraryStats, CategoryNames, CategorySortMode. Failures are Outcome.Failure(AppError.Storage); the reads that return a plain value or a flow (get, observeSaved, observeCount, observeSavedKeys, and the observe flows of the categories) cannot, so when the database refuses they return null, false, zero or an empty set or list and record the detail in the ErrorLog (take it as a constructor argument from the graph), and nothing throws out of the module; validation refusals are AppError.InvalidInput with the CategoryNames sentences. The sentinels of design 7.1 map in the row mappers: knownChapterCount -1 is null, trackerScore -1 is null, latestChapterAtEpochMillis 0 and lastCheckedAtEpochMillis 0 are null. contentRating and medium are stored as the lower case names of StoredNames (core/model), which is what the Flutter backup writes (mature), so the importer copies the text; the Type filter's SQL compares 'novel' and 'both'. Read them back with StoredNames.ratingOf and mediumOf; a text this build does not know reads as null.

SqlLibraryRepository:
1. add(entry): in one transaction INSERT OR IGNORE the row (titleKey = the lower case title, addedAt = updatedAt = now), file it on the shelves of categoryIds that exist, compute the maintained columns with SeriesStats.compute for the total it was given (so a title read before it was saved shows its progress at once), and return the stored LibraryEntry. A title already saved returns the stored one unchanged.
2. remove(series): in one transaction delete the memberships, the release estimate and the row of each title that is saved, and return how many were removed (a title that was not saved counts for nothing; read marks and history stay). There is no restore and no undo: the heart removes at once and a bulk removal is confirmed first.
3. setPinned(series, pinned): does not move updatedAtEpochMillis (pinning stays on the device). Returns how many changed.
4. applyObservations(observations, checkedAt): one transaction per call. For each saved title apply ChapterCounts.observe to the stored total and new count, refresh unread and progress with SeriesStats.compute, move latestChapterAtEpochMillis forward only, upsert or delete the release estimate, set lastCheckedAtEpochMillis, and never touch updatedAtEpochMillis. Return the arrivals (title, delta, rating) in order and how many titles changed. A title that is not saved is skipped. markChecked sets lastCheckedAtEpochMillis only. noteViewed(series, count) applies the same rule, never reports an arrival, then sets the new chapter count to zero.
5. updateCandidates(): one query over the entries with a left join to the estimate, ordered by lastCheckedAtEpochMillis, sourceId, mangaId (libraryByChecked), and one query of all memberships grouped in Kotlin; hasBeenOpened is lastReadAtEpochMillis > 0 or readCount > 0. 10,000 titles in 50 ms.
6. observeSaved and observeCount with asFlow on the generated queries, each distinctUntilChanged; observeSavedKeys: selectAllKeys with asFlow and mapToList on the injected io dispatcher, collected into a Set<String>, then distinctUntilChanged, so a write that leaves the set as it was (a pin, a read mark, a check) emits nothing (History asks it once for every title instead of one question per title; the fake and its test are FakeLibrary.observeSavedKeys and FakeLibraryTest); get(series) with the shelf ids.
SqlCategoryRepository:
7. create (a uuid id, trimmed name, nameKey unique, sortOrder at the end), rename, delete (memberships first, then the row, one transaction; the titles stay), reorder (the listed ids first, any other keeps its place after them), setOptions, setOrder(id, ordered) (positions 0.. for members listed, NULL for every other member of the shelf, non members ignored), observeShelves, membership (none, some, all per shelf, counting only saved titles), assign(series, add, remove) (one transaction; a title that is not saved is skipped; a new member has no position; the titles whose shelves changed get updatedAtEpochMillis = now through the touch query of LibraryEntryEntity.sq, because the Flutter setCategoriesForItem touches the item, and no other title does; returns how many titles changed), summaries (the shelves with their counts, a flow over both tables) and uncategorizedCount. Refusals: empty name, a name equal ignoring case and spacing to another shelf's, renaming to its own name is allowed.
8. Bind both in libraryEntriesModule and categoriesModule (with Koin factory parameters none).

Tests (jvmTest over the production schema, test dispatchers): one test per behavior above; add twice; add with shelves; add after reading (counts start right); a read of a closed or broken database (get, observeSaved, observeSavedKeys) gives null, false or an empty set, logs once and throws nothing; a failing second step of a bulk call leaves nothing half done (inject by dropping a table or closing the driver); pin does not move updatedAt; assign moves updatedAt of the titles whose shelves changed and of no other, and an assign that changes nothing moves nothing; remove deletes memberships and estimates in one transaction, returns the count and leaves read marks and history; a rating and a medium round trip through the stored lower case text, and a row holding the text mature reads as Mature (the importer is a plain copy); observations: the first total is a quiet baseline, a rise reports exactly the difference, a fall changes nothing, latest date only forward, estimates upsert and retract, checked time set, a title not saved skipped, a batch of 300 in one transaction under budget; noteViewed clears new and never reports an arrival; candidates order and the shelf ids; the category cases of the Flutter tests (create trims, empty and duplicate refused ignoring case, rename own name allowed, delete strips memberships, reorder keeps unlisted last, options round trip, setOrder positions, assign tri state and idempotence); and the consistency property test of design 16: a seeded random sequence of ReadMarks writes (SqlReadMarks), pins, adds, removes and observations after which every maintained column equals its recomputation from the marks and history rows. A budget test (scaledBudget) for updateCandidates at 10,000 titles (50 ms) and for observeSavedKeys at 10,000 titles (15 ms, scan and set); observeSavedKeys emits the keys, emits again only when the set changes, and a pin and a read mark do not emit.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:jvmTest :data:library:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:library:compileTestKotlinMacosArm64 :core:database:compileTestKotlinMacosArm64.
Done when green. The native step is the first native compile of data/library (design risk 1): fix a JVM only API wherever it is, including in the files the architect wrote, and say so in the report.

**`library-pages`**

- Kind: shared. Modules: `:data:library`
- Depends on: none
- Ports: `lib/state/library/library_query.dart`, `lib/state/library/library_filters.dart`, `lib/state/preferences/library_preferences_store.dart`
- Dart tests ported: `test/state/library/library_query_test.dart`, `test/state/library/library_filters_test.dart`, `test/library_sort_direction_test.dart`, `test/perf/large_library_benchmark_test.dart`, `test/screens/library_perf_test.dart`

Implement LibraryPages (the data/library contract) as SqlLibraryPages over LibraryPageSql, a builder of the statements of design section 7.4. Everything is internal. The library table is read through the SqlDriver (Koin has it) with statement text built from closed enums; every identifier in the text comes from an enum and every value is bound, never concatenated. The schema, the sort indexes and the plans are fixed by migration 3 and LibraryQueryPlanTest; this task may not change them.

Build:
1. The builder. SortIndex (title, added, lastRead, updated, unread, new, chapters, score) with its sort column, Direction, Scope (All, Uncategorized, Shelf), and the filter block from LibraryQuery: the chip (readCount = 0; knownChapterCount >= 0 AND readCount > 0 AND readCount < knownChapterCount; knownChapterCount > 0 AND readCount = knownChapterCount), sourceId IN (at most 200 ids; more are cut and the test says so), UPPER(status) IN the StatusNames of the picked statuses (Unknown is status IS NULL OR UPPER(status) NOT IN all known names), the Type (medium IS NOT 'novel'; medium IN ('novel','both')) and the search (titleKey LIKE ? ESCAPE '\' with %, _ and \ escaped). Every filter is a residual predicate (design 7.2): no index serves it, it is tested on each row the sort's index walks, and the builder adds no index hint. The source filter is the one exception: the planner reads the picked sources' members from libraryBySource and sorts only those, which is allowed and budgeted. Statement identifiers for the driver's statement cache come from a map of statement text to a stable integer, so two texts never share one.
2. page(query, after, limit, visibility): the first page (after == null) first reads the pinned titles (the partial index, the same filters), orders them in memory with LibraryOrdering, then the first limit unpinned rows; a later page is only unpinned rows. An indexed order is a keyset page, a shelf starts from its members (design 7.4), Uncategorized adds the NOT EXISTS probe. The ordering of LibraryOrder.Progress, Shuffled and Custom is made in memory: select the light columns of the scope (key, titleKey, pinned, progressPermille, the shelf position), order them with LibraryOrdering, page by LibraryCursor.position, and fetch the rows of one page by primary key inside one read transaction. The Downloaded and Tracked chips are a key set from TitleMarks: when the set is empty the page is empty and last (LibraryPage(emptyList(), null)) without any query on the library table; otherwise the scope's light key list is intersected with the set and the page is made in memory like Progress and Random (rows fetched by primary key), so the cost is bounded by the set and not by the library. Rows map to LibraryRow with the sentinels of design 7.1.
3. The refine loop of design 7.4: when visibility drops rows, read the next batch (max(limit * 2, 120)) from the cursor of the last row scanned, until the page is full or the table ends, at most eight batches per call; return the cursor of the last row scanned.
4. KeysetForm: RowValue or Portable. On the first page of a process explain the unfiltered title shape with the row value predicate (a filtered shape is never probed: the source filter sorts by design); when the plan sorts (TEMP B-TREE) or does not use the index, use Portable for the process (a >= ? AND (a > ? OR (a = ? AND (b > ? OR (b = ? AND c > ?))))). The probe takes the driver, so a test can give it a plan text.
5. continueReading(limit, visibility): the Continue query of design 7.4 with the refine loop, returned in LibraryOrdering.continueReading order. sourceOptions(): the generated selectSourceOptions. rows(series): primary key lookups in the order given. changes: a callbackFlow over SqlDriver.addListener("libraryEntryEntity", "libraryCategoryEntity", "libraryEntryCategoryEntity", listener = Query.Listener { trySend(Unit) }) with the listener removed in awaitClose, conflated; it emits nothing on collection and deduplicates nothing, because a tick has no value (design 6), and it depends on no query (the changeToken query is gone from LibraryEntryEntity.sq). Bind SqlLibraryPages in libraryPagesModule.

Tests (jvmTest, production schema, test dispatchers): the oracle test of design 16 over a fixture of a few hundred titles with ties, pinned titles, unknown totals, a spread of read counts, several sources, statuses and mediums: for every combination of sort key and direction (the eight indexed ones), scope (All, Uncategorized, a shelf), chip, facets, search and page size, the concatenated pages equal LibraryOrdering over the same data, every row appears once, pinned titles appear only on the first page and first, next is null only at the end; the same for Progress, Shuffled (a seed) and Custom (placed and unplaced); both KeysetForms give the same pages; the probe picks Portable for a plan text that sorts; a visibility rule that hides half the rows fills pages, one that hides everything returns a short page with a cursor after eight batches and the loop never spins; the SQL text of each indexed shape is checked against the shapes of LibraryQueryPlanTest, and every unfiltered indexed shape explains without TEMP B-TREE and a shelf's shapes start from its members; every filtered shape keeps the index of its sort and does not sort (one case per chip Unread, Started and Completed, per status and unknown status, per Type and the search, on every sort and both directions), except the source filter, which is served from libraryBySource or from the sort's index and never scans the table (LibraryQueryPlanTest holds these shapes; yours must equal them); search escaping (a title with % and _); the ordering ports of library_query_test and library_filters_test that are not already in LibraryOrderingTest; changes ticks on each of these writes, no value deduplicated: add, remove, setPinned, a read mark (SqlReadMarks.markRead), applyObservations, a history write (a readingHistoryEntity insert and SeriesStats.refresh in one transaction, as the recorder does, for a saved title), a shelf created, renamed and given other options, a membership; it emits nothing on collection; the Downloaded chip with no marks returns an empty last page and runs no statement on the library table (count the statements with a recording driver) and with some marks pages the marked titles in order; budget tests with scaledBudget at 10,000 titles: an indexed page 5 ms, search, Uncategorized and a shelf of 2,000 25 ms, a filtered page 25 ms for each chip, a rare status, the unknown status, each Type and a source filter with one source and with all of them (the selective ones walk the whole index), the key list orderings 50 ms, the Continue row 5 ms, rows(60) 10 ms; the first page of a library of 10,000 hidden rows within its eight batch bound; a page that reaches its bound with every row hidden returns an empty page with a cursor, and the cursor of every page is past the one sent (a holder relies on it to end its loop).


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:library:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:library:compileTestKotlinMacosArm64.
Done when green.

**`reading-history`**

- Kind: shared. Modules: `:data:library`, `:core:database`
- Depends on: none
- Ports: `lib/state/library/history_store.dart`, `lib/state/incognito_store.dart`, `lib/screens/history_screen.dart`
- Dart tests ported: `test/history_store_last_opened_test.dart`, `test/history_store_reading_time_test.dart`, `test/history_store_series_test.dart`, `test/state/history_bulk_test.dart`, `test/state/library/history_bank_test.dart`, `test/state/library/history_store_clear_ranges_test.dart`, `test/screens/history_display_test.dart`, `test/screens/reader/comic_reader_history_test.dart`, `test/screens/reader/prose_reader_history_test.dart`

Implement ReadingHistory and ReadingRecorder (data/library contracts, already in the code) over readingHistoryEntity and historyBankEntity (design sections 5.3 and 10). Internal classes; Outcome for every call; use SeriesStats.refresh in the transaction of every write that changes a title's rows, and the storage { } helper. The reads that return a plain value or a flow (anchorFor, recordsFor, positionOf, records, totalTimeReadMs, observeAnchor) cannot return an Outcome, so when the database refuses they return null, an empty list or zero and record the detail in the ErrorLog (take it as a constructor argument from the graph); nothing throws out of the module. The three .sq files you own may be refined within the shapes LibraryTablesTest and LibraryQueryPlanTest hold.

Build:
1. SqlReadingRecorder.record(session): applies shouldRecordHistory(IncognitoSession.active, session.sourceAlwaysIncognito) first and returns RecordResult.Incognito without a write; otherwise, in one transaction, INSERT OR REPLACE the chapter's row (contentRating = StoredNames.of(session.contentRating), so History can hide a title the reader never saved) with the timeReadMs of the row it replaces (never reset to zero by a rewrite: the confirmed Flutter bug), timestamp = updatedAt = now, then trim the table to 3000 rows: the oldest beyond the cap are read, their reading time added to the bank (addToBank) and deleted; then SeriesStats.refresh for the title (last read time, progress) and for the titles whose rows were trimmed. addReadingTime(chapter, deltaMs, sourceAlwaysIncognito): nothing for a non positive delta, for incognito, or for a row that is not there (it never revives a trimmed row); otherwise adds to the row and returns its new total.
2. SqlReadingHistory: records (asFlow over selectAllRecent, at most 3000 rows, contentRating read back with StoredNames.ratingOf), totalTimeReadMs (the sum of the rows plus the bank, a flow over both tables), observeAnchor and anchorFor (selectFurthestForSeries), recordsFor (newest first), positionOf (progress and time of one chapter's row or null).
3. remove(record), removeTitle(series), clear(range, now, startOfToday): Last2Hours and Today remove the rows read at or after the cutoff; NotInLibrary removes the rows of titles with no libraryEntryEntity row (NOT EXISTS on the primary key); Everything removes all rows and zeroes the bank. Each, in one transaction, moves the removed rows' reading time into the bank (Everything does not bank, and HistoryRemoval.zeroedBankMs holds what it wiped), refreshes the stats of the titles it touched, and returns the HistoryRemoval with the removed records newest first. A removal that finds nothing is an empty HistoryRemoval and changes nothing.
4. restore(removal): for each removed record whose chapter has no row now (a chapter read again since keeps its new row) insert it with updatedAtEpochMillis = now, take bankedTimeMs back out of the bank (never below zero) and put zeroedBankMs back, refresh the stats, return how many rows came back.
5. Bind both in readingHistoryModule (one object behind both contracts).

Tests (jvmTest, production schema, a fixed clock): the cases of the Dart tests: record keeps one row per chapter and a rewrite carries the reading time forward (the comic and prose reader cases); the furthest and the newest rules of anchorFor and recordsFor (history_store_series_test, last_opened_test); incognito by session and by source writes nothing and reports Incognito; the rating round trips (Mature, Restricted, Unknown and none), a stored text this build does not know reads as none, a rewrite of the chapter takes the rating of the new session, and restore puts the rating back; reading time adds, ignores a non positive delta, a gone row and incognito, and never revives; the cap at 3000 trims the oldest into the bank and the total never drops; remove and removeTitle bank the time; clear ranges use the right cutoffs (history_display_test clearHistoryRange) and NotInLibrary keeps the history of a saved title; Everything zeroes the bank and restore gives it back (history_store_clear_ranges_test); restore keeps a chapter read since, restamps updatedAt and does not double count the time; a removal that finds nothing changes nothing; the maintained last read time and progress of a saved title follow every write, trim and removal; a failing second step leaves nothing half done; a read from a closed or broken database (anchorFor, recordsFor, positionOf, records) gives null or an empty list, logs once and throws nothing. A budget test (scaledBudget) for a full 3000 row table: records 15 ms, record 5 ms, clear everything 100 ms.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:jvmTest :data:library:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:library:compileTestKotlinMacosArm64 :core:database:compileTestKotlinMacosArm64.
Done when green.

**`library-update`**

- Kind: shared. Modules: `:feature:library`, `:data:library`, `:core:database`
- Depends on: none
- Ports: `lib/services/release_prediction/library_update_checker.dart`, `lib/services/library_update_service.dart`, `lib/services/library_update/library_update_decision.dart`, `lib/services/release_prediction/release_cadence.dart`, `lib/state/library/library_update_status_store.dart`, `lib/screens/settings/library/library_updates_screen.dart`
- Dart tests ported: `test/services/release_prediction/library_update_sweep_test.dart`, `test/services/release_prediction/release_cadence_test.dart`, `test/services/library_update/library_update_decision_test.dart`, `test/services/library_update/category_opt_out_test.dart`, `test/services/library_update/grouped_notification_test.dart`, `test/services/library_update/notification_content_test.dart`, `test/state/library/library_update_status_sweep_test.dart`, `test/screens/settings/library_updates_screen_test.dart`

The shared use case behind every library update check, its pure rules, its status store and the state holder of the Library Updates page (design sections 5.5 and 11, ADR 0014). All classes are internal except the state holder, whose types are in the code. The contracts it implements or uses are in the code: LibraryUpdateRunner, LibraryUpdateStatusStore, LibraryRepository (updateCandidates, applyObservations, markChecked), CategoryRepository, LibraryUpdatePreferences, LibraryContentPreferences, ContentAccess, InstalledSourceRepository, SourceRuntime, RateLaneStatuses (data/sources), UpdateSchedule, the update types in core/model/library. Code against the fakes in data/testing; the real repositories are other tasks.

Build, in feature/library/update:
1. DefaultLibraryUpdateRunner, the algorithm of design 11 exactly: single flight (a second caller joins the running check and gets its report); UpdateSchedule.reasonNotToRun; candidates; the partition (missing, disabled or closed by the restricted lock); the Background skip rules; one queue per source; the caps (UpdateLimits(global 4, perSource 2, titleTimeout 20 s, breakerThreshold 3, flushEvery 8, flushAfter 500 ms), global 6 on a Mac passed in by the app); one title in flight per source until its client has loaded and for a lane whose RateLaneStatuses.statusOf(source).isPaced; a lane with pausedUntil in the future is passed over, and when every lane is paused the check waits for the earliest end (with the injected clock and delay) unless the deadline comes first; round robin over sources; the breaker; batches of applyObservations; markChecked for failed titles; the deadline from request.budget; cancellation applies the pending batch inside NonCancellable and rethrows; the status record; spans TraceNames.LIBRARY_UPDATE; progress as a StateFlow (total, done, failed, updated, skipped); the report (counts, per source SourceSweepStat, arrivals, notification only for Background). It never throws.
2. UpdateSkipRules: decideSkipReason(...) in the Flutter order (source missing, category excluded, completed title, never opened, smart skip) and isExcludedByCategory (a title with at least one live shelf is excluded only when every live shelf is off; one with none only by Exclude Uncategorized; ids of deleted shelves ignored).
3. ReleaseCadence.estimate(chapters, now): the port of estimateReleaseCadence over SourceChapter (median gap, batch uploads under 6 hours dropped, dedupe by chapter number else id, the 12 most recent releases, the confidence rule), returning ReleaseEstimate. The runner attaches it to every successful observation.
4. NewChaptersNotifications: the port of planLibraryUpdateNotifications, notificationContentFor and groupedNotificationContentFor (design 11): nothing when off or nothing arrived; per title up to five when asked; else one grouped summary; Hide Notification Content generic and not secret; a title hidden by ContentRules.forLibrary is dropped before counting; a blurred title counted and never named, making it secret; line breaks in a title collapsed. English text.
5. libraryUpdateModule: the runner as a single bound to LibraryUpdateRunner (with TraceNames and the Mac limit from a Koin property default), and LibraryUpdatesViewModel's factory.
6. LibraryUpdatesViewModel (feature/library): state from LibraryUpdatePreferences.settings, LibraryUpdateStatusStore.status, LibraryUpdateRunner.progress and CategoryRepository.summaries (the shelves with trackUpdates); every event writes through update { } or CategoryRepository.setOptions; UpdateNow runs a Manual check and shows a message in the words of the Flutter page (counts of updated, failed, skipped, or "Your library is empty, so there is nothing to check."); MessageShown clears by id. Writes run in NonCancellable.
In data/library/updates: SqlLibraryUpdateStatusStore over libraryUpdateStatusEntity (record replaces the one row; sourcesJson holds the per source figures, a damaged entry is dropped on read), bound in libraryUpdateStatusModule.

Tests (commonTest in feature/library with a StandardTestDispatcher, a fake clock, FakeSourceRuntime and FakeSourceClient with scripted chapter lists and delays, FakeRateLaneStatuses of data/testing (pace, pause and resume a lane), FakeLibrary and the other fakes; jvmTest for the store): the ports of library_update_sweep_test (a second caller gets the running check; the global and per source caps hold and are reached; a paced source runs one at a time; scarce slots go to each source in turn; a title that never answers fails at the timeout; three failures in a row cut the rest of that source only and a success resets the run; foreign and missing and disabled titles are never fetched; checked leaves out skipped titles and keeps failed ones; an empty library ends at once; the progress climbs to the total and ends idle; fast first and slow first give the same library; results are applied in batches), the decision, category opt out and launch rules, the cadence cases, the notification cases (the plan, the grouped summary, hidden and blurred titles, line breaks, singular and plural); a paused lane is waited for and a deadline that comes first ends the wait; the deadline stops picking up titles and the next check takes the unreached ones first (rotation by lastChecked); cancelling the caller keeps the applied batch and reports nothing; the report of a Background check carries the notification and a Manual one does not; an unreachable source does not fail the check; the status store round trips and drops a damaged source entry; the page state holder: every event, the interval choices, the shelves summary, Update All messages, writes finish when the screen goes (hold a call on a gate). A budget test: 10,000 candidates through the partition and the lanes against a fake source in under 500 ms on the JVM (scaledBudget), and the runner holds at most the batch in memory.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:database:jvmTest :data:library:jvmTest :feature:library:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:library:compileTestKotlinMacosArm64 :data:library:compileTestKotlinMacosArm64.
Done when green.

**`library-vm`**

- Kind: shared. Modules: `:feature:library`
- Depends on: none
- Ports: `lib/screens/library_screen.dart`, `lib/state/library/library_query.dart`, `lib/state/library/library_filters.dart`, `lib/state/library/category_store.dart`, `lib/state/preferences/library_preferences_store.dart`, `lib/state/preferences/library_browsing_preferences_store.dart`, `lib/navigation/installed_source_navigation.dart`
- Dart tests ported: `test/screens/library_browsing_screen_test.dart`, `test/screens/library_badges_test.dart`, `test/screens/library_card_modes_test.dart`, `test/library_sort_direction_test.dart`, `test/state/library/library_filters_test.dart`, `test/screens/settings/manage_categories_ipad_test.dart`

Fill in LibraryViewModel, CategoriesViewModel and CategoryAssignViewModel (design sections 5.1 and 5.2). The *UiState.kt, LibraryEvent.kt and the destination types are frozen: add to them if you must, never change a signature. The constructors and LibraryScreensModule.kt are yours. All dependencies are contracts with fakes in data/testing: LibraryRepository, LibraryPages, CategoryRepository, ReadingHistory, ReadMarks, LibraryPreferences, LibraryContentPreferences, ContentAccess, InstalledSourceRepository, SourceRuntime, LibraryUpdateRunner, TitleMarks, Tracer, DispatcherProvider, Clock. Heavy work (mapping pages, the visibility rule) runs on DispatcherProvider.default; the first page is traced TraceNames.SCREEN_LIBRARY and later pages SCREEN_LIBRARY_PAGE.

LibraryViewModel (every rule is in design 5.1 and 6):
1. State assembly from the preferences, the content rules (ContentRules.forLibrary of ContentAccess.rules and LibraryContentPreferences.actions), the installed sources, the shelf summaries and the Uncategorized count: the tabs of the rail (All, Uncategorized when a shelf exists and a title is on none, the shelves shown, the title counts), the selected tab resetting when the rail drops it, the sort of the tab (LibraryOrder.resolve with a seed drawn once), the look, the narrowing, the source pills, totalTitles.
2. Pages: a generation; the first page of the query; LoadMore; short pages asked again at most four times in a row, and without that limit while cards is empty and hasMore (every ask advances the cursor, a cursor equal to the one sent ends the loop; the phase stays Loading, or paging.isLoadingMore stays true after the first load; the empty reason is set only when a last page has been read, so a signed out library whose first thousands of rows are hidden never ends blank); the visibility rule built from the rules and the installed floors; cards (cover as ImageRef(url, sourceId, headers), blurred until RevealCover), emptyReason, error and paging.error. The Continue row on the All tab when shown and not narrowed.
   Visibility (design 4 and 6): a started flag, true from creation; ScreenStopped clears it and ScreenStarted sets it, and a start after a stop refreshes the prefix once. LibraryPages.changes, CategoryRepository.summaries and uncategorizedCount are collected only while started (flatMapLatest on the flag), so a reader that writes a place every few seconds over this screen costs it nothing. A tick refreshes at most once per 500 ms on the injected dispatcher and clock: the first at once, the ticks of the next 500 ms as one trailing refresh. A refresh is ONE page(query, null, limit = unpinned cards held) call followed by the ask-again rule when that page is short, published once; never chunks, because a chunk of Progress, Random or Custom would read and sort the whole key list again (50 chunks at 10,000 cards). The header text is the view's, from cards.size, paging.hasMore and the selected tab's titleCount (design 5.1); LibraryUiState has no canReorder (nothing arranges titles).
3. Events: every event of LibraryEvent. SetSort follows setSortBy (new key ascending, same key reverses, random no direction) and saves; the Type filter saves, the other narrowing lasts for the visit; the look events save. Selection and bulk: RemoveSelected, MarkSelectedRead (chapter lists through the runtime, three titles at a time and one per source, a failed title skipped, the message counts chapters and titles), MarkSelectedUnread, TogglePinSelected, MoveSelectedToCategory (a navRequest AssignCategories), each in NonCancellable, each leaving selection mode when it succeeds, a failure an error message with the selection kept. While one runs, state.bulk carries its LibraryBulkAction and done of total (MarkRead climbs per title, the others jump from 0 to the total), a second bulk event is ignored, and it is null again at the end. SelectAll picks the cards loaded so far (design 18). A context menu is the Apple views' and needs no holder code: its actions are StartSelection or ToggleSelected for the clicked title and then these events. Refresh runs a Manual check through LibraryUpdateRunner and lets go after 2.5 seconds while update shows the progress; CheckForUpdates waits and reports the counts or the NotRunReason as a message. Resume(key) is the TitleOpener of design 9 for the Library: the newest history row of the title, resumeTarget against the live chapter list, the content rules, chapterChoices when undecided, OpenChapter; a title with no history opens its page. A source that is gone, disabled or locked is a message.
4. CategoriesViewModel: the shelves with counts, create, rename, delete, reorder, the options, the sort mode (SetSort with CategorySortMode.CustomOrder is ignored unless that shelf already has it; the views offer CategorySortMode.offered), the All tab switch (LibraryPreferences.showAllTab), inputError with the CategoryNames sentences, writes in NonCancellable. CategoryAssignViewModel(titles): the tri state rows from CategoryRepository.membership, Toggle, CreateAndTick, Save (one assign call with the ticks and unticks, done on success, an error kept on the sheet), inputError.

Tests (commonTest, StandardTestDispatcher, the fakes of data/testing, FakeClock): every event of the three holders; the rail rules and the reset; the sort of a shelf with its own mode and with the Library's; the cursor chain and LoadMore stopping at the end; a change refreshes the prefix and keeps the scroll length; a stale answer of an older generation is dropped; the visibility rule hides, the blur reveals for the screen only, a rules change refreshes; short pages are asked again at most four times in a row while cards has something, and keep being asked while cards is empty (FakeLibrary(scanLimit = 3) with a rule that hides the first rows: the phase stays Loading and no empty reason is set until the last page, a library that is all hidden ends in AllHidden, a cursor that does not advance ends the loop, and a refresh whose page is empty with a cursor does the same); the Downloaded and Tracked chips with no marks give NoMatches after one page call; a change while stopped reads nothing (FakeLibrary.pageCalls unchanged and the summary flows not collected), ScreenStarted after a stop refreshes once, while started a burst of ticks gives one leading refresh and one trailing refresh per 500 ms in virtual time, a refresh is one page call with the prefix size, and a pin, a read mark (FakeLibrary.setReadStats), applyObservations and a shelf option each refresh the cards; bulk progress climbs per title for MarkSelectedRead and clears, a second bulk event during it is ignored, a failure keeps the selection; SetSort(CustomOrder) is ignored for a shelf that lacks it and kept for one that has it; every empty reason; the failure paths; selection and every bulk action with a failing second step (FakeLibrary.failWith, FakeReadMarks.failWith) and with a title whose fetch fails; Refresh lets go after 2.5 s and CheckForUpdates reports the NotRunReason; Resume with a finished chapter, with a label match, with several candidates, with a gone source and with no history; the ports of the Dart library screen tests that are state rules (library_browsing_screen_test, library_badges_test, library_card_modes_test, manage_categories_ipad_test; the health banner and the context menu are not this task's, design 5.1 and 18); clearing the holder while a bulk action is held on a gate lets it finish and publishes no message; a duplicate source pill fixture; a performance test that 10,000 rows through the mapping and the visibility rule take under 100 ms on the JVM (scaledBudget, best of five after two warm ups).


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:library:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:library:compileTestKotlinMacosArm64.
Done when green. Do not touch update/ or LibraryUpdatesViewModel (task library-update).

**`history-vm`**

- Kind: shared. Modules: `:feature:history`
- Depends on: none
- Ports: `lib/screens/history_screen.dart`, `lib/screens/history_context_menu.dart`, `lib/navigation/installed_source_navigation.dart`, `lib/navigation/resume_resolver.dart`, `lib/state/preferences/history_preferences_store.dart`
- Dart tests ported: `test/history_screen_test.dart`, `test/screens/history_display_test.dart`, `test/screens/history_lazy_test.dart`, `test/screens/settings/history_options_test.dart`

Fill in HistoryViewModel (design section 5.3). HistoryUiState.kt and its events and destinations are frozen: add, never change a signature. The constructor and HistoryFeatureModule.kt are yours. Dependencies are contracts with fakes: ReadingHistory, ReadMarks, LibraryRepository (observeSavedKeys, the one bulk answer to which titles are saved: HistoryRow.inLibrary, the Library facet and HistoryFacetCounts.inLibrary and notInLibrary come from it, never from a question per title), HistoryPreferences, LibraryContentPreferences, ContentAccess, InstalledSourceRepository, SourceRuntime, TitleMarks, Tracer, DispatcherProvider, Clock, and kotlinx-datetime (already a dependency of the module) for local calendar days.

Build:
1. grouping/: the pure ports, over HistoryRecord and a Clock-derived "now" and time zone passed in: groupHistoryByRecency (one row per title keyed by series, the furthest chapter chosen as ReadingHistory's anchor rule says, that row's time buckets and orders the title; orders last read, oldest read, title ascending and descending ignoring case, progress with ties by newest; headers only for the two date orders with Group by Date on), recencyBucket (Today, Yesterday, This Week and Last Week by real ISO week, This Month, Last Month, a month with the year only when it differs), otherEntriesForTitle, visibleHistoryEntries (the facets library scope, Type, sources, downloaded; the search over title and chapter label; titles the content rules hide dropped, and a title they blur marked): the action of a title is ContentRules.forLibrary(...).actionFor(its installed source or null, the contentRating stored on the row shown for it), a row with no rating being judged by the source's floor and the account floors alone (an imported row, or a reader that did not know the rating); Hide drops the title from the list, the pills and the counts, Blur sets coverBlurred until RevealCover(key), and a hidden title is never deleted; historySourceOptions and the facet counts counting a title once, and the shown progress through ResumeResolver.shownProgress.
2. open/: TitleOpener: fetch the live chapter list and details through the runtime, honor the content rules (a hidden title is a message), resolve with ResumeResolver (openTarget for Open and OpenChapter, resumeTarget for Resume), build ChapterChoices when undecided, and map every failure to a message ("This source is not installed.", the engine's text). It is internal and is not shared with feature/library on purpose (design 9).
3. HistoryViewModel: two flows, ReadingHistory.records (one query, at most 3000 rows) and LibraryRepository.observeSavedKeys, combined and collected only while the screen is started (design 4: a started flag, true from creation; ScreenStopped stops both, ScreenStarted collects them again and groups once, so a reader writing a row every few seconds over this screen regroups nothing), grouping on DispatcherProvider.default, the state of design 5.3, saved sort and group preferences, search and facets for the visit, ToggleExpanded filling otherChapters, Open, OpenChapter, Resume, OpenSeries, ChooseChapter, RemoveChapter, RemoveTitle, Clear(range) with startOfToday from the clock and zone, the Undo offer held until UndoRemoval or UndoDismissed (a newer removal replaces it), writes in NonCancellable, the first load traced TraceNames.SCREEN_HISTORY.

Tests (commonTest, StandardTestDispatcher, a fake clock and a fixed zone): the ports of history_screen_test (recencyBucket for today, yesterday, this and last ISO week, this and last month, a month name with and without the year, around midnight; groupHistoryByRecency keeps one row per title and the furthest chapter, sorts newest first inside a section, splits by bucket, every sort order, flat title orders, Group by Date off, nothing to group; otherEntriesForTitle; visibleHistoryEntries facets and combination; source options and counts), history_display_test (the sort order and group switches, facets narrow, hidden titles removed from the list only, Clear ranges and Undo restore the whole list, Undo after one title), the holder's every event, Open versus Resume on a finished chapter, a label match, several candidates and a gone source, removal then undo restores rows and the total reading time, the Undo offer is replaced by a newer removal, a failing removal keeps the list, writes finish when the holder is cleared mid call, a fixture with two rows of one title (one entry) and two titles of the same name from two sources (two entries). inLibrary from the saved keys (a saved title, an unsaved one, a title saved after the list loaded updates the row and the pills), the Library facet and its counts; a mature title that was read and never saved is hidden for a signed out reader and shown once signed in, a blurred one reveals for the screen only, a row with no rating from a source whose floor is Mature is hidden and from a Safe source is shown, hidden titles are not counted in any pill; nothing is collected while stopped (FakeReadingHistory and FakeLibrary emissions change nothing until ScreenStarted, which groups once). A budget test: 3000 records with 3000 saved keys and the content rules applied, grouped and mapped in 15 ms (scaledBudget).


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:history:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:history:compileTestKotlinMacosArm64.
Done when green. The kotlinx-datetime klib resolves for the native targets in the native step; report it.

**`series-library`**

- Kind: shared. Modules: `:feature:series`
- Depends on: none
- Ports: `lib/screens/browse/installed_source_series_screen.dart`, `lib/navigation/resume_resolver.dart`, `lib/state/library/read_chapters_store.dart`
- Dart tests ported: `test/navigation/resume_resolver_test.dart`, `test/state/library/read_chapters_store_test.dart`, `test/screens/browse/series_chapter_list_filter_test.dart`

Give SeriesViewModel the library behavior (design section 5.4). SeriesUiState.kt (SeriesLibraryState, ChapterRow.progressFraction, ResumeAction.progressFraction, chapterChoices) and the new SeriesEvent cases are in the code and the view model ignores them; the constructor and SeriesFeatureModule.kt are yours. Add LibraryRepository, ReadMarks (write side) and CategoryRepository is not needed. Every existing series test stays green; update the ones whose expectation the resolver changes, which are the SeriesViewModel*Test.kt files and the tests under chapters/ that you own. SeriesStateDefaultsTest.kt and ChapterFiltersTest.kt are the architect's and stay as they are.

Build:
1. Save and remove: library.observeSaved(series) into SeriesUiState.library.inLibrary. ToggleLibrary: NewLibraryEntry from the held details (title, cover and headers, genres, rating, status = the source's raw status text or "Completed" when only the completed flag is set, the medium = the title's own else the source's, knownChapterCount = ChapterListState.total (the count the source listed, before the filters and Merge Duplicates, the same number noteViewed gets: a filtered count would make the first update check report arrivals that are not new), sourceLabel = the source's name) to add, or remove; isBusy meanwhile and a second tap ignored; both in NonCancellable; a failure a message and the state unchanged. A title that is not Ready (blocked, failed, unavailable) cannot be saved.
2. After the chapter list loads for a saved title: library.noteViewed(series, chapters.size) and ReadMarks.prune(series, ids) (an empty list prunes nothing). A refresh does the same.
3. Read marks: SetChapterRead, MarkReadUpTo (the chapter and every chapter before it in reading order: by number ascending, ties in the source's order, a novel in the source's order), MarkAllRead (every chapter the list holds), MarkAllUnread, each through ReadMarks (Manual), in NonCancellable, a failure a message. ChapterRow.progressFraction from ReadState.inProgress.
4. Resume: replace resumePick's id test with ResumeResolver.resumeTarget(ReadState.anchor, chapters, isRead): the resolved chapter and its saved position (ResumeAction.progressFraction), "Start reading" at the lowest numbered chapter (the first in the source's order on a tie) when there is no anchor, chapterChoices when undecided (the candidates, or the whole list with the nearest highlighted), ChooseChapter opens the picked chapter from the top, DismissChapterChoices clears it. The resume chapter of the hide read and merge filters is the resolved one. Resume and OpenChapter keep requesting OpenChapter(ChapterRef).

Tests (commonTest, the existing helpers, FakeLibrary, FakeReadMarks, FakeReadingHistory): the ports of the series screen's Continue cases (resume by id, by number after a renumber, by label, ambiguous, finished chapter advancing, the last chapter, no history), the save and remove flow with its busy flag, a failure and a blocked title, and a save while a chapter filter or Merge Duplicates is active stores the raw total; noteViewed called once after the list with the right count and again after a refresh; prune with an empty list; every read mark event and its message on failure; mark up to here in reading order for a list sorted newest first and for a novel; progress on rows; the chooser opens and closes; hide read with the resolved resume chapter; the existing tests.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:series:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:series:compileTestKotlinMacosArm64.
Done when green.

**`shell-vm`**

- Kind: shared. Modules: `:feature:shell`
- Depends on: none
- Ports: `lib/widgets/chrome/continue_reading_button.dart`, `lib/platform/macos/mac_sidebar_quick_open.dart`, `lib/platform/macos/mac_sidebar_ranking.dart`, `lib/navigation/deep_link_handler.dart`, `lib/navigation/installed_source_navigation.dart`
- Dart tests ported: `test/widgets/continue_reading_button_test.dart`, `test/platform/macos/mac_sidebar_quick_open_test.dart`, `test/navigation/deep_link_handler_test.dart`

Finish ShellViewModel (design sections 12.4 and 12.7). The owner's list of shared tasks named the layout preferences, the sidebar preference, the link parser, the tab switch mailbox and the shell holder; all of them except the work below are in the baseline (design 12.9, ADR 0015). The architect built and tested the layout and the sidebar preference, selecting a tab with the Library fallback, the chrome for the window, back with Confirm Before Exiting, the sidebar collapse and pin, the tab switch requests and every link but the resume of boundless://continue (ShellLayoutTest, ShellBackTest, ShellRequestsTest, ShellLinksTest, NavigationSettingsViewModelTest stay green and are not yours to edit). ShellUiState.kt, the events and the destinations are frozen: add, never change a signature. The constructor and ShellFeatureModule.kt are yours, and ShellTestSupport.kt, which builds the holder, and ShellFeatureModuleTest.kt, which resolves it from a graph, follow the constructor. Every dependency is a contract with a fake in data/testing: ReadingHistory, LibraryPages, ContentAccess, LibraryContentPreferences, InstalledSourceRepository, SourceRuntime, IncognitoSession, Tracer, and the ones the holder already takes.

Build:
1. resume/TitleResumer (internal): the TitleOpener of design section 9 for the shell, a third small copy on purpose (a feature never uses another feature). Fetch the live chapter list and details through SourceRuntime, check the content rules of the Library surface (ContentRules.forLibrary of ContentAccess.rules and LibraryContentPreferences, actionFor the installed source and the rating stored on the record), resolve with ResumeResolver.resumeTarget against the record, and request ShellDestination.OpenChapter. When the resolver cannot decide, the fetch fails, or the source is gone, disabled or locked, request ShellDestination.OpenSeries instead: the series page asks the chapter question, and the shell never shows a chooser of its own. A second resume while one runs is ignored.
2. The Continue Reading button. While state.chrome.showsContinueButton (the switch on, Library in front, a bar showing) collect ReadingHistory.records and publish ShellUiState.continueButton from ContinueReading.target(records, incognito = IncognitoSession.active, hidden = the Library surface rule says Hide); stop collecting when the flag goes false, so a hidden button costs nothing. ShellEvent.ContinueReading resumes the target (item 1).
3. boundless://continue: LinkRoute.ResumeReading resolves the same target, waiting for the stores at most five seconds as the Flutter liveContinueTarget does, and resumes it; with nothing to resume it is ShowTab(Library), which is what the code does now.
4. The Mac sidebar sections, only when isMac: collect ReadingHistory.records and LibraryPages (page of the NewChapters order, descending, five rows, the Library visibility rule), build ShellUiState.quickOpen with ContinueReading.entries and ContinueReading.updatedTitles (covers as ImageRef(url, sourceId, headers)). ShellEvent.OpenQuickRow(key): a Continue Reading row resumes the title (item 1), an Updates row requests OpenSeries.
5. Trace TraceNames.SCREEN_SHELL from the start of the holder to its first loaded state.

Tests (commonTest, StandardTestDispatcher, FakeClock, the fakes of data/testing): the cases of continue_reading_button_test that are holder rules (the button shows on the Library only and only with the switch on, none for an empty History, hidden in incognito and back when it is off, a hidden title skipped and the next shown, a title the rules blur or hide, follows a new record, a finished chapter resumes the next one), mac_sidebar_quick_open_test (both sections, the newest record per title, incognito empties Continue Reading, hidden titles leave both sections, a new record moves a row up), deep_link_handler_test continue (resumes the newest allowed record, falls back to the Library tab, an uninstalled source opens the series page, a failing fetch opens the series page, an ambiguous chapter opens the series page), OpenQuickRow for each section, a second resume while one runs is ignored, a resume held on a gate finishes when the holder is cleared and publishes nothing, nothing is collected while the button is off or off a Mac (the emissions of FakeReadingHistory change nothing), the first state is traced.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:shell:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:shell:compileTestKotlinMacosArm64.
Done when green.

**`search-vm`**

- Kind: shared. Modules: `:feature:search`
- Depends on: none
- Ports: `lib/screens/search_screen.dart`, `lib/state/preferences/search_preferences_store.dart`, `lib/widgets/search/recent_queries_panel.dart`, `lib/widgets/sheets/search_options_sheet.dart`
- Dart tests ported: `test/screens/search_screen_test.dart`, `test/screens/search_screen_options_test.dart`, `test/screens/search/search_fanout_test.dart`

Fill in SearchViewModel (design section 5.6). SearchUiState.kt, SearchEvent and SearchDestination are frozen: add, never change a signature. The constructor and SearchFeatureModule.kt are yours. The pure rules are built and tested in core/model/search (SearchMatching.matches and suggestions, SearchSettings.sourcesToSearch, RecentSearches) and the stores in core/preferences (SearchPreferences, SearchHistory): use them, do not write them again. Dependencies are contracts with fakes in data/testing: SourceRuntime, FakeSourceClient, RateLaneStatuses (FakeRateLaneStatuses: pace, pause and resume a lane), InstalledSourceRepository, ContentAccess, LibraryContentPreferences, LibraryPages, IncognitoSession, ResponseCacheInvalidator, Tracer, Clock, DispatcherProvider. Your test files are SearchTestSupport.kt (builds the holder), SearchFeatureModuleTest.kt (resolves it from a graph), SearchViewModel*Test.kt and fanout/**; SearchStateDefaultsTest.kt is the architect's, stays green and is not yours to edit. feature:search was on the owner's list of shared tasks; its pure rules and its two stores are built and tested in the baseline, so this task is the holder.

Build:
1. fanout/SearchFanOut (internal): one query asked of a list of installed sources, each through SourceRuntime.clientFor and SourceClient.search(SourceSearchQuery(title = query)). At most four searches in flight (one constant). Sources are taken in the order of the Sources page. A source whose RateLaneStatus.pausedUntil is in the future is passed over for now and taken when the pause ends: the other sources go first, and when only paused ones remain it waits for the earliest end with the injected clock and delay. A paced source takes a slot like any other (its own lane spaces its requests). A source that does not answer within 20 seconds fails with a message and frees its slot. Each answer is handed on the moment it lands, so a fast source shows at once. A new query, a refresh or leaving the screen cancels the run, and an answer of an older generation is dropped. It never throws; a failure is a Failed section with a message safe to show.
2. SearchViewModel: the sources to ask are ContentRules.isSourceLocked false and SearchSettings.sourcesToSearch of the installed list. QueryChanged starts a search 400 ms after the last change (a blank text clears the results and shows the recent searches); Submit searches at once. Each answer goes through SearchMatching.matches (the match scope), then the content rules (Hide drops a title, Blur sets coverBlurred until RevealCover), and replaces its section in place: one state emission per answering source. Sections are in source order and hold the sources with results, plus the empty ones as "No results" while hideEmptySources is off. Publish pendingSourceNames, failures, phase and emptyReason (NoSourcesInstalled when nothing is installed, NoSourcesToSearch when sources are installed and none can be asked, NoResults when the search is done with no section and no failure, AllSourcesFailed when every source failed). The cards are SearchResultCard with the cover as ImageRef(url, sourceId, headers).
3. Recent searches. Submit and choosing a recent one save the query (typing = false); a search the debounce started saves it with typing = true only when it found something, so a half typed word that finds nothing is never kept. Nothing is saved while IncognitoSession.active or while saveHistory is off. state.recent mirrors SearchHistory; RemoveRecent and ClearRecent write it.
4. Library suggestions. While the field has text, LibraryPages.page(LibraryQuery(search = text), null, 60, a LibraryVisibility that keeps a row only when rules.actionFor(source, row.contentRating) is Show) goes through SearchMatching.suggestions; the five rows are state.librarySuggestions and show above the results too. A title whose action is Hide or Blur is never suggested (the Flutter librarySuggestions, which never names what the Library would not show plainly), so the 60 are 60 shown matches. OpenSuggestion requests OpenSeries.
5. Options. state.options is SearchOptionsState: the stored settings, one SearchSourceOption per enabled installed source (skippedByType from the content kind) and the number of saved searches. SetMatchScope, SetContentKind, SetSaveHistory, SetHideEmptySources and SetSourceExcluded update SearchPreferences; a change that narrows or widens what is asked runs the submitted query again, a change of the empty source switch only redraws. Refresh invalidates the response cache of the sources asked (ResponseCacheInvalidator) and runs the submitted query again. OpenTitle requests OpenSeries, OpenSource requests OpenSource, OpenSources requests OpenSources.
6. Trace TraceNames.SCREEN_SEARCH from the query to the last answer.

Tests (commonTest, StandardTestDispatcher, FakeClock, FakeSourceRuntime and FakeSourceClient with answers held on gates, the fakes of data/testing): search_fanout_test (four are started at once and the rest as they finish, never more than four in flight, every source asked exactly once), search_screen_options_test (a source switched off is never asked, Type asks only that kind, all off says NoSourcesToSearch and asks nothing, the match scope applies to what a source returns, empty sources hidden by default and listed with the switch off, the saved search rules: submitted saved deduplicated and capped, typing alone never saves, a debounced search that finds something is saved once, one that finds nothing is not, nothing in incognito or with history off, a recent search runs on choosing it, remove and clear, library suggestions up to five and ranked, a hidden title and a blurred title not suggested, the options sheet writes, Clear Search History), search_screen_test (a loose source answer is cut down to real matches), a paused lane is passed over and waited for (FakeRateLaneStatuses.pause, then resume), a source that never answers fails at 20 seconds and frees its slot, an older generation's answer is dropped, a new query cancels the run, a failing source leaves the rest standing and lists the failure, every source failing is AllSourcesFailed with Retry, locked sources are not asked, content rules hide and blur and reveal for the screen only, the phase and pendingSourceNames follow the answers, a debounce that is restarted by typing searches once, every event and its destination, leaving the screen mid search publishes nothing, the run is traced. A budget test (scaledBudget): 200 sources of 100 results each mapped and published in 50 ms on the JVM.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:search:jvmTest. Heavy (catalog 16.3, build line 2, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:search:compileTestKotlinMacosArm64.
Done when green.

**`android-library`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `library-vm`, `library-update`, `android-library-background`
- Ports: `lib/screens/library_screen.dart`, `lib/screens/settings/library/library_updates_screen.dart`
- Dart tests ported: none exist, so the tests are new

The Android screens of design sections 5.1, 5.2 and 5.5 over the state holders that are merged. A view holds no logic beyond layout; the pure helpers it needs are functions with tests. Routes follow the catalog conventions: LibraryRoute(onOpenSeries, onOpenCategories, onOpenUpdates, onOpenBrowse, sidebarOpen: Boolean = false), CategoriesRoute, LibraryUpdatesRoute, each asking for its state holder with koinViewModel inside the destination; the assignment sheet is AssignCategoriesSheet(series, onDismiss), a composable that asks for CategoryAssignViewModel with koinViewModel(key = ..., parameters = { parametersOf(series) }) and is used by the Library and, in task android-series-library, by the series page. Navigation wiring is task android-shell: do not edit navigation/ or MainActivity.

Build:
1. Library: the Scaffold of design 5.1: top bar with title and count, search field, a sort and display sheet (the sorts, direction, grid or list modes, density, badges, progress readout), a filters sheet (sources, statuses, Type), an overflow menu (Manage categories, Library updates, Check for updates); in selection mode a contextual bar with a close icon at its start (tag library_selection_close, content description Cancel selection, sends ClearSelection), the count and select all, invert, move to category, mark read, mark unread, pin and remove (the remove confirmed by an AlertDialog). The rail as PrimaryScrollableTabRow, the chips as a LazyRow of FilterChip, the Continue row as a LazyRow, the cards in a LazyVerticalGrid with AdaptiveGridCells (density 100, 130 or 180, 160 or 220 dp maximum tile width) or a LazyColumn for the two list modes, key = card.key and contentType = "card", inside PullToRefreshBox; the LoadMore glue on a snapshot flow of (lastVisibleIndex, cards.size) through NearEnd; a cell is CoverImage sized to the cell, the new chapters badge (+N), the unread badge, the status and rating badges (opaque tinted shapes), the pinned mark, a progress bar or ring by the readout, a check circle while selecting, a blur until RevealCover; long press StartSelection, tap OpenTitle or ToggleSelected; update progress in the header; the header count by the rule of design 5.1 (N titles, or M of N with a plus after M while paging.hasMore); a thin LinearProgressIndicator under the top bar from state.bulk (determinate by done of total) with the selection bar disabled while it shows; a progress indicator, never a blank, while cards is empty with no emptyReason and no error; the lifecycle glue LifecycleStartEffect sending ScreenStarted and ScreenStopped; the back handler below; no context menu (a long press starts selection and the contextual bar carries the same actions, design 5.1); EmptyState and ErrorState for every emptyReason and error with the actions of design 13; the chapter question AlertDialog; MessageHost for messages; NavRequestEffect for navigation. Back (owner rule 5, design 12.6): inside LibraryRoute a BackHandler(enabled = LibraryBackRule.enabled(selectedCount, sidebarOpen)) { onEvent(ClearSelection) }, where enabled means titles are selected and the sidebar is not open. It makes back clear the selection whether or not Confirm Before Exiting is on, because with the switch off the scaffold's handler is disabled and the system would leave the app. sidebarOpen is the LibraryRoute parameter that android-shell passes (the summoned sidebar is open or opening) and the handler is off while it is true: Flutter closes the drawer before the selection (root_shell_drawer_test, back with the drawer open keeps a Library selection), and RootBackPolicy puts CloseSidebar before YieldToScreen, so the scaffold's handler, which is on while the sidebar is open, closes it first and the next back clears the selection. With the sidebar closed Compose runs the most recently added enabled handler first, and this one is added inside the scaffold's, so the selection is cleared before the scaffold asks the exit question.
2. Manage Categories: the rows with Move up and Move down actions and a drag handle, rename and delete (confirmed) in an overflow, the switches, the sort dialog, the All tab switch, the add field with inputError.
3. AssignCategoriesSheet: ModalBottomSheet of TriStateCheckbox rows from AssignRow.membership and target, a new shelf field with CreateAndTick, Save.
4. Library Updates: the rows of design 5.5 with switches and a segmented interval row, the shelves to check, the last check card, Update All with progress. Turning Auto-Check on asks for the notification permission once through NotificationPermission.shouldAsk (task android-library-background) and a rememberLauncherForActivityResult; a refusal shows the note. The manifest permission arrives with android-shell (wave 11), so until then the request on API 33 and later is denied without a dialog; the final state is right, and the device check of the permission waits for that wave.
5. Strings in strings_library.xml (names prefixed library_), tags in LibraryTags.kt on the same Modifier.tag helper (library_grid, library_search, library_tab_<id>, library_card_<key>, library_selection_bar, categories_list, assign_save and so on), a content description on every interactive element, test tags on every one.

Tests (androidApp/src/test/.../library, JVM): density to maximum tile width, badge text and caps, progress readout labels, the tab and chip label mapping, the selection actions enabled rules, LibraryBackRule.enabled (off with nothing selected, on with one title selected, off while the sidebar is open even with titles selected, on again once it closes, and the same whatever Confirm Before Exiting says because the rule does not read it), the LoadMore glue from (lastVisibleIndex, count), the header text for a narrowed list with and without more pages, the bulk progress fraction, the blank rule (progress while the list is empty and undecided), the lifecycle glue (one event per change), the sort sheet's checked state, the empty state to action mapping, string resources present for every label (the catalog's *StringsTest pattern), tags unique.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (catalog 16.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles and its unit tests pass, and the report says what the orchestrator must check on a device.

**`android-history`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `history-vm`, `android-library-background`
- Ports: `lib/screens/history_screen.dart`, `lib/screens/history_context_menu.dart`
- Dart tests ported: none exist, so the tests are new

The Android History screen of design section 5.3 over the merged state holder. HistoryRoute(onOpenSeries) asks for HistoryViewModel with koinViewModel; navigation wiring is task android-shell.

Build: a Scaffold with a top bar (the count, a search field, a sort and filter sheet with the five orders, Group by Date, Library scope, Type, source pills and Downloaded, and a Clear history menu with the four ranges, each confirmed); a LazyColumn of sections with sticky headers (stickyHeader with contentType "header"; the words of RecencyBucket in strings: Today, Yesterday, This Week, Last Week, This Month, Last Month, a month name with or without the year) and rows keyed by HistoryRow.key with contentType "row": a 58 dp CoverImage, the title, the chapter label, the time (relative up to a week, then the locale date, as the series page does), a progress bar from progressPermille, an expand toggle revealing otherChapters, swipe to remove with an Undo snackbar driven by HistoryUndo (shown once, then UndoRemoval or UndoDismissed), a long press menu (Open, Resume, Remove chapter, Remove title, Open series), a tap that sends Open (on a blurred cover it sends RevealCover first; the cover is blurred while HistoryRow.coverBlurred); the lifecycle glue LifecycleStartEffect sending ScreenStarted and ScreenStopped; EmptyState for NoHistory and NoMatches (Clear Filters); the chapter question AlertDialog; MessageHost; NavRequestEffect. Strings in strings_history.xml (history_ prefix), tags in HistoryTags.kt, content descriptions and test tags on every interactive element.

Tests (JVM): the lifecycle glue (one event per change), the blur flag to the cover modifier, the bucket to string mapping for every RecencyBucket, the time label (today, this week, older), the progress to bar fraction, the sheet's checked state, the swipe to remove event mapping, the undo offer shown once, string resources present, tags unique.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (catalog 16.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles and its unit tests pass.

**`android-series-library`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `series-library`, `android-library`
- Ports: `lib/screens/browse/installed_source_series_screen.dart`
- Dart tests ported: none exist, so the tests are new

Add the library behavior of design section 5.4 to the existing series screen files. Do not change a signature another task uses (SeriesRoute is called by the navigation graph).

Build: a heart IconToggleButton beside the title bound to library.inLibrary and library.isBusy (ToggleLibrary), a Categories item in the overflow menu opening AssignCategoriesSheet of task android-library for this title; a context menu on a chapter row with Mark as read or unread (SetChapterRead) and Mark read up to here (MarkReadUpTo), an overflow with Mark all read and Mark all unread (confirmed); a thin progress bar under a chapter with progressFraction above zero; the Continue button shows the saved percent ("Continue, 45%") from ResumeAction.progressFraction; the chapter question as an AlertDialog listing ChapterChoices with the highlighted one, sending ChooseChapter or DismissChapterChoices. Keep every existing key, content type and test tag; new tags in SeriesTags.kt; new strings in strings_series.xml (series_ prefix).

Tests (JVM): the Continue label with and without a percent, the heart's state and content description, the row menu's actions by read state, mark up to here enabled rules, the progress bar fraction, the chooser's highlight, string resources present, tags unique and the existing ones unchanged.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (catalog 16.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles and its unit tests pass.

**`android-search`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `search-vm`, `android-library-background`
- Ports: `lib/screens/search_screen.dart`, `lib/widgets/search/recent_queries_panel.dart`, `lib/widgets/sheets/search_options_sheet.dart`
- Dart tests ported: none exist, so the tests are new

The Android Search tab of design section 5.6 over the merged state holder. SearchRoute(onOpenSeries, onOpenSource, onOpenSources) asks for SearchViewModel with koinViewModel inside the destination; navigation wiring is task android-shell: do not edit navigation/ or MainActivity. A view holds no logic beyond layout.

Build: a Scaffold. The search field is a TextField in the top bar region with a search icon, a clear button and the options button (tune icon, tinted while state.options.settings.narrowsSearch); the hint names the sources ("Search A and B", "Search your sources"). Enter sends Submit. Under the field: the Recent panel while the field is empty (a row per saved search with a remove cross, a Clear action, a tap sends Submit), the "In your library" panel (up to five rows with a small cover, tap sends OpenSuggestion) while the field has text. The results are one LazyVerticalGrid with AdaptiveGridCells (the maximum tile width of AdaptiveGrid) whose items are a full width header per source (GridItemSpan(maxLineSpan): the icon, the name, "N results" or "No results", a tap sends OpenSource) and the cards of that source (cover through CoverImage sized to the cell, the title, "N chapters", the status and rating badges, a blur until RevealCover), keys "h:<sourceId>" and "c:<sourceId>:<mangaId>" and contentTypes "header" and "card". Above the grid: the "Still searching: A, B" notice while pendingSourceNames is not empty and results exist, the "A is unavailable right now, showing what's available from the rest" notice for failures. The full screen states: "Searching A, B" with a progress indicator while nothing has answered, and an EmptyState or ErrorState per SearchEmptyReason (NoSourcesInstalled with the Go to Sources action sending OpenSources, NoSourcesToSearch with a Search Options action, NoResults, AllSourcesFailed with Retry sending Submit of the submitted query). The options sheet is a ModalBottomSheet: Save Search History and Clear Search History (with "N searches saved" or "Nothing saved"), Match In (Everything, Title, Author, Tag) and Type (All, Comics, Novels) as segmented buttons, Hide Sources With No Results, and the Sources to Search switches ("Skipped by Type" under a source the Type leaves out). Pull to refresh sends Refresh. Messages through MessageHost, navigation through NavRequestEffect. Strings in strings_search.xml (search_ prefix), tags in SearchTags.kt on the same Modifier.tag helper (search_field, search_options, search_recent_<n>, search_section_<sourceId>, search_card_<sourceId>_<mangaId> and so on), a content description and a tag on every interactive element.

Tests (JVM, androidApp/src/test/.../search): the hint text for zero, one, two and many sources, the result count label, the "N chapters" label, the empty state to action mapping for every SearchEmptyReason, the notice texts for one and many pending or failed sources, the key and content type of header and card, the options sheet's checked state and "Skipped by Type", the saved count label, string resources present, tags unique.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (catalog 16.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles and its unit tests pass.

**`android-shell`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-library`, `android-history`, `android-series-library`, `android-search`, `android-library-background`, `shell-vm`, `storage-setup`
- Ports: `lib/navigation/root_shell.dart`, `lib/navigation/shell_tabs.dart`, `lib/navigation/app_router.dart`, `lib/navigation/deep_link_handler.dart`, `lib/navigation/quick_actions_service.dart`, `lib/state/preferences/nav_layout_store.dart`, `lib/state/preferences/sidebar_hint_store.dart`, `lib/screens/settings/appearance/navigation_screen.dart`, `lib/screens/settings_screen.dart`, `lib/widgets/chrome/sidebar_drawer.dart`, `lib/widgets/chrome/continue_reading_button.dart`
- Dart tests ported: `test/navigation/root_shell_test.dart`, `test/navigation/root_shell_behavior_test.dart`, `test/navigation/root_shell_sidebar_test.dart`, `test/navigation/root_shell_drawer_test.dart`, `test/navigation/nav_layout_shell_test.dart`, `test/navigation/deep_link_handler_test.dart`

Realign the Android shell to the Flutter navigation (design section 12, ADR 0015). The three tab shell of the catalog slice (ShellTab Browse, Sources, Settings, three nested graphs, a bar or a rail by width) is replaced; this task owns every shell and navigation file, the manifest, MainActivity, the More hub, the Navigation page and the Sources page's way in. Screens are other tasks' work: ask for them by route and do not edit their folders (library/, history/, search/, series/, browse/, updates/). ShellViewModel and NavigationSettingsViewModel are merged (shell-vm): the shell draws state.tabs, state.selected and state.chrome and decides nothing about bars, sidebars or drawers.

Build:
1. navigation/Routes.kt: TabsDest (the tab scaffold, the one start destination), and the siblings SeriesDest, SourceBrowseDest, CategoriesDest, LibraryUpdatesDest, SourcesDest(prefillRepoUrl: String? = null), RepoCatalogDest, SourceSettingsDest and NavigationSettingsDest. The graph objects and the tab root routes go. ShellTab goes: the tab is the shared AppTab, and a mapping file holds its Material icon (filled when selected), label string and test tag.
2. navigation/AppShell.kt and navigation/TabsScaffold.kt. Navigation Compose composes only the front destination: while SeriesDest, SourcesDest, NavigationSettingsDest or any other sibling covers TabsDest, everything inside composable<TabsDest> is out of composition and its effects, LaunchedEffects and BackHandlers are disposed, yet a link, a shortcut or a notification tap must still be performed at once (design 12.4 and 12.5). So AppShell, above the NavHost and always composed, hosts: the ShellViewModel (koinViewModel<ShellViewModel>() with no parameter on Android, called in AppShell itself, which is composed directly under setContent, so its owner is the activity and the holder outlives every pushed screen; the equivalent owner once the graph is set is navController.getBackStackEntry(TabsDest), which is never popped), its state, the ShellRequestEffect of item 6, the senders of WindowResized and ReduceMotionChanged, the ShortcutPublisher effect of item 13, and the DrawerState of the summoned sidebar, hoisted and handed to TabsScaffold so the effect can close it. AppShell then draws a NavHost(startDestination = TabsDest) with the push and pop transitions of AppTransitions, whose TabsDest destination composes TabsScaffold and nothing that item 6 needs. TabsScaffold, composed only while the tabs are in front, holds the tab bodies and their holders, the notice snackbars, both BackHandlers, hide on scroll, the Continue Reading button and the sidebar gestures, and draws a NavigationSuiteScaffold of state.tabs whose layoutType follows state.chrome (NavigationBar while showsTabBar, the permanent NavigationDrawer when the sidebar is docked; the rail is not used), with a ModalNavigationDrawer around it when chrome.canSummonSidebar: opened by an inward drag from a strip at the leading edge that is 24 dp wide past the system gesture inset (its width is 24 dp plus WindowInsets.systemGestures at that edge, the Flutter sidebar_drawer on Android, so the strip does not sit under the system back gesture; summonStripWidth(gestureInsetDp) is pure), a press and hold on the bar, a Show sidebar accessibility action on every item and Ctrl plus Backslash; closed by a scrim tap, a drag, Escape and back; a pin button (PinSidebar), and on the docked sidebar a collapse button (CollapseSidebar), then the SidebarHidden notice as a snackbar with an action to NavigationSettingsDest; the edge hint until state.sidebarSummonLearned, and SidebarSummoned when the reader opens it. Until state.isLoaded is true the scaffold draws only the app background, no bar and no tab (the Flutter NavLayoutStore is boot critical, so its first frame already has the reader's tabs), and a custom layout never flashes the stock five; the two stores are small DataStore reads and the orchestrator compares StartupBenchmark (design risk 20). AppShell sends the window size in dp as WindowResized on the first layout and on every change (a fold included, with a pushed screen in front too) and the animator duration scale as ReduceMotionChanged.
3. What a tab keeps: only the tab in front is composed, each tab body inside rememberSaveableStateHolder().SaveableStateProvider(tab), each tab's state holder asked for inside its route so it is scoped to the TabsDest entry, which stays on the back stack under a pushed screen (the ShellViewModel is not one of them: item 2). The Library and History tabs send ScreenStopped when they leave composition and ScreenStarted when they return (their own LifecycleStartEffect does it; check it fires on dispose).
4. Hide on scroll: BarScrollTracker (pure, the port of the Flutter _onScroll: hide on a scroll down with content above and below, show on a scroll up or at the top or on a tab switch or when the switch goes off) fed by a nestedScroll connection at the scaffold, active only while chrome.barHidesOnScroll; the bar and the Continue Reading button slide off the bottom together.
5. The Continue Reading button: a small elevated Surface over the Library, bottom start of the bar's row, drawn while state.chrome.showsContinueButton and state.continueButton is not null (title, chapter label, play icon, a content description "Continue reading TITLE, CHAPTER"), a tap sends ContinueReading.
6. ShellRequestEffect, hosted in AppShell and in no composable<TabsDest> content and not in TabsScaffold (item 2): a NavRequestEffect over state.navRequest that calls ShellRequestPerformer (navigation/ShellRequestPerformer.kt, pure over a ShellNavigator with open(route), popToTabs() and back(), a SidebarHandle with snapClosed() and close(), a select-tab callback and a finish lambda, so a JVM test drives it) and then sends NavHandled. It runs whatever is in front, so a link, a shortcut or the update notification's tap that arrives with SeriesDest on top is performed at once and does not wait for the reader to back out. ShowTab is popToTabs() (popBackStack(TabsDest, inclusive = false), which removes every pushed page) and then snapClosed() on a slid over sidebar, without animating (the Flutter _resetDrawer inside _handleTabSwitchRequest), and no SelectTab, because the holder has selected the tab already; OpenSeries, OpenSources, OpenNavigationSettings and the rest push with launchSingleTop on top of whatever is there; OpenChapter, OpenPage and OpenThread are accepted and dropped until their slices ship; OpenProfile shows the More tab until the account slice (popToTabs() and SelectTab(More)); CloseSidebar is close(); ExitApp is Activity.finish(). The notices (PressBackAgainToExit, SidebarHidden) are snackbars of TabsScaffold, because only the tabs raise them, and NoticeShown acknowledges them. A page that sends the reader to a tab (RepoCatalogRoute's onOpenSettings, item 8) calls ShellRequestPerformer.showTab(tab): popToTabs(), snapClosed() and then the select-tab callback, because no holder request selected the tab for it.
7. Back (design 12.6): TabsScaffold registers BackHandler(enabled = sidebarOpen || state.layout.confirmExit) sending BackPressed(sidebarOpen), inside the TabsDest content on purpose: with a pushed screen in front it is disposed and that screen pops itself. The Library registers its own inside LibraryRoute (task android-library), enabled while titles are selected and the sidebar is not open, and you pass LibraryRoute(sidebarOpen = the sidebar is open or opening). So with the sidebar open only the scaffold's handler is on and the first press closes only the sidebar; the next press reaches the Library's handler, which clears the selection (ClearSelection) whether or not Confirm Before Exiting is on; with nothing selected the scaffold's handler asks or exits. That is the Flutter order (the drawer, then the screen, then the question), not Compose's innermost first order, which the sidebar flag overrides. navigation/BackOwner.kt holds two pure functions: scaffoldEnabled(sidebarOpen, confirmExit), which the scaffold's BackHandler uses, and BackOwner.of(sidebarOpen, confirmExit, selectedCount), which combines it with LibraryBackRule.enabled to say which handler takes a press (the scaffold does not know the selection, so this one is for the tests of the order). Check on the device that the Library's handler, added inside the scaffold's, runs first with the sidebar closed.
8. The tabs: LibraryRoute(onOpenSeries, onOpenCategories, onOpenUpdates, onOpenBrowse = SelectTab(Browse), sidebarOpen = the slid over sidebar is open or opening), BrowseRoute(onOpenSource, onOpenSources = push SourcesDest), SearchRoute(onOpenSeries, onOpenSource, onOpenSources = push SourcesDest), HistoryRoute(onOpenSeries), SettingsRoute(onOpenRow). RepoCatalogRoute's onOpenSettings is ShowTab(More): every pushed page is popped, then More is selected. The pushed routes are the ones of design 12.1.
9. settings/: SettingsScreen gains a Library group and a Sources group of rows from SettingsRow (Sources, Navigation, Library Updates) with an icon, a label and a one line summary, above the Content settings it has; SettingsRoute takes onOpenSources, onOpenNavigation and onOpenLibraryUpdates and performs SettingsDestination through NavRequestEffect; tags more_sources, more_navigation and more_library_updates; strings in strings_settings.xml.
10. navsettings/: NavigationSettingsRoute and screen over NavigationSettingsViewModel with the sections of design 12.2: the tab list (a long press drag handle with the reorder maths a pure function, Move up and Move down as visible overflow items and as accessibility actions, a switch per tab off and disabled for Library and More with the label Always shown), Restore Default Tabs while isCustom, Hide Tab Bar While Scrolling, Continue Reading Button, Confirm Before Exiting, and the sidebar choice as three segmented buttons shown only when the window's shortest side is at least 600 dp. Strings in strings_navsettings.xml.
11. sources/: SourcesRoute(onBack, prefillRepoUrl, onOpenRepo, onOpenSourceSettings): SourcesScreen gets a back arrow (tag sources_back) now that it is a pushed page, and a non null prefillRepoUrl is sent once as AddRepoUrlChanged (the OnceGuard exists), so a boundless://addrepo link fills the field and the reader taps Add. The KDoc of SourcesRoute and SourcesScreen says the Sources page, not the Sources tab.
12. MainActivity: enableEdgeToEdge as now; in onNewIntent always, and in onCreate only when savedInstanceState is null, offer intent.dataString to AppLinkRequests and the tab named by the shortcut extra moe.boundless.kmp.TAB to TabSwitchRequests (both from Koin, the one place outside a route that asks for them). An activity recreated by a rotation or after process death must not replay the launch link or shortcut. launchMode singleTask so a link reaches the running activity. The update notification's content intent (task android-library-background) is a VIEW of boundless://library, so a tap shows the Library through the same path. AndroidManifest.xml: the POST_NOTIFICATIONS permission (moved here from android-library-background), a VIEW BROWSABLE DEFAULT intent filter for the boundless scheme, and an autoVerify https filter for boundless.moe with the path prefixes /u/ and /series/ (the website's association files list the Flutter ids; the owner adds moe.boundless.kmp and the release fingerprint there, design risk 15, so say so in the report).
13. shortcuts/: ShortcutSpecs (pure: ShellTabs.shortcutTabs(layout) to id, label resource, icon resource and the TAB extra) and ShortcutPublisher (the few lines over ShortcutManagerCompat.setDynamicShortcuts) published by AppShell (item 2), a LaunchedEffect keyed on ShellTabs.shortcutTabs(state.layout) once state.isLoaded and again on every change, so it also runs while the Navigation page, a pushed screen, is the one changing the layout, and MainActivity never reads the layout and asks Koin for nothing but the two mailboxes; four vector drawables traced from the Material outline glyphs.
14. ui/TestTags.kt: TAB_LIBRARY, TAB_BROWSE, TAB_SEARCH, TAB_HISTORY, TAB_SETTINGS (More; the name the benchmarks use), MORE_SOURCES; TAB_SOURCES goes. benchmark/Tags.kt and Journeys.kt: addRepository now taps the More tab, then the Sources row, then finds the add field as before.

Tests (JVM, androidApp/src/test): Routes round trips for every route including SourcesDest with and without a prefill; the tab mapping (label, icon, tag unique, tag names); suiteTypeFor(chrome) for each cell of the table in design 12.3; summonStripWidth (24 dp with no inset, 24 dp plus the inset otherwise, the Android case of root_shell_drawer_test, never negative); ShellRequestPerformerTest, the performer over a FakeBackStack (a ShellNavigator that keeps a real list of routes starting with [TabsDest], a SidebarHandle that records snapClosed and close, a recording select-tab callback and finish), every case run with a pushed screen already in front, because that is the case that matters: with SeriesDest on top ShowTab(Library) leaves [TabsDest] and snaps the sidebar closed; with SourcesDest and then RepoCatalogDest on top ShowTab(History) leaves [TabsDest]; OpenSeries pushes on top of SeriesDest and a double request for the same page pushes one; OpenSources carries the prefill; OpenNavigationSettings pushes; CloseSidebar closes and leaves the stack as it was; OpenChapter, OpenPage and OpenThread leave the stack as it was; OpenProfile pops to [TabsDest] and selects More; showTab(More) with RepoCatalogDest on top of SourcesDest leaves [TabsDest] and selects More once; ExitApp calls finish and leaves the stack as it was (RecordingNavigator follows the new ShellNavigator); the holder side needs no case here, because ShellLinksTest and ShellRequestsTest in feature:shell show that it produces a request whatever is in front, since it knows no front destination; the hosting itself is guarded by ShellHostingTest, because a mapping test cannot see an effect that sits in the wrong place and this module has no Compose test runner: it reads navigation/AppShell.kt and navigation/TabsScaffold.kt from src/main (a Gradle unit test runs in the module directory) and asserts that ShellRequestEffect(, koinViewModel<ShellViewModel>, ShortcutPublisher, WindowResized and ReduceMotionChanged appear in AppShell.kt and not in TabsScaffold.kt, that BackHandler( appears in TabsScaffold.kt and not in AppShell.kt, and that the composable<TabsDest> block of AppShell.kt names none of the first group; BarScrollTracker (the cases of root_shell_behavior_test: scrolling down hides it, scrolling up brings it back, reaching the top brings it back, a tab switch brings it back, the switch off brings it back, nothing hides with the sidebar docked or Reduce Motion on); BackOwner.of with the two Dart cases of the back guard ported: root_shell_drawer_test back with the drawer open keeps a Library selection (sidebar open and titles selected: the scaffold's handler owns the press and closes only the sidebar while the Library's is off, the next press belongs to the Library's, which clears the selection) and root_shell_behavior_test on: back while selecting titles only clears the selection (Confirm Before Exiting on and titles selected: the Library's handler owns the press and nothing is armed; with the switch off the Library's still owns it, which is the case the scaffold's disabled handler would lose; with nothing selected the scaffold's owns it, asks, and a second press inside two seconds exits); the reorder maths of the Navigation page and its accessibility moves; the launch intent reader (a data string becomes a link offer on a fresh start and on a new intent but not when the activity was recreated, a TAB extra a tab request under the same rule, an empty intent nothing); ShortcutSpecs (the four stock shortcuts, a custom order, a hidden tab left out, More never offered, ids stable); the hub rows to SettingsRow mapping; string resources present for every label; tags unique and TestTagsTest updated.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call). Heavy (catalog 16.3, build line 1, one acquire): cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest -PcomposeReports=true, then outside the lock cd a local checkout && scripts/check-compose-stability.sh and cd a local checkout && scripts/check-lazy-items.sh. An unstable parameter or a lazy item without a key and a content type is fixed before the task reports done.
Done when the app compiles and its unit tests pass, and the report lists the device checks of design section 20 that remain, with these two named: a link and a shortcut delivered with SeriesDest on top pop to TabsDest, or push, at once (items 10 and 11), and the Library handler running before the scaffold's.

**`apple-library`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `library-vm`, `library-update`, `apple-library-background`
- Ports: `lib/screens/library_screen.dart`, `lib/screens/library/library_context_menu.dart`, `lib/screens/settings/library/library_updates_screen.dart`
- Dart tests ported: `test/screens/library/library_context_menu_test.dart`

The Apple screens of design sections 5.1, 5.2 and 5.5 over the merged state holders, with the holders Screens already hands out (task apple-library-background). A view holds no logic beyond layout; helpers are functions with tests. Navigation wiring (AppTab, AppRoute, the shell) is task apple-shell: do not edit Navigation/ or BoundlessApp.swift; screens take closures for navigation (onOpenSeries(SeriesRef), onOpenCategories, onOpenUpdates, onOpenBrowse), as the browse screens do.

Build, in Features/Library:
1. LibraryView: a ScrollView with a LazyVGrid (or a List for the two list modes) keyed by card.key, columns from AdaptiveGridLayout with the density's maximum tile width (100, 130 or 180, 160 or 220), .searchable with .onSubmit(of: .search), .refreshable (Refresh, letting go after the holder does), a toolbar with a sort Menu (the keys, direction, display modes, density, badges, progress readout), a filters button (popover on iPad and Mac, sheet on iPhone) and a More menu (Manage categories, Library updates, Check for updates), the rail as a chip strip in a safeAreaInset(edge: .top) inside one GlassGroup with glassSurface chips (the catalog's feed strip rule), the quick chips, the Continue row, cells that evaluate NearEnd.isNearEnd(index, cardCount) as they appear, covers through CoverImage sized to the cell, badges as opaque tinted capsules (RatingBadge, StatusBadge and new ones), a progress bar or ring by the readout, a blur until RevealCover. A context menu on a cover (a Mac right click, a pointer secondary click on iPad, a long press on a touch screen; Android has none, design 5.1): Open for one title, Select or Deselect, Pin to Top or Unpin, Add to Category, Mark as Read, Mark as Unread, and Remove from Library last, set apart and destructive (confirmed); with several titles it drops Open and names the count. Two pure Swift functions in LibraryContextMenu.swift, ports of menuTargetIds and libraryMenuItems of lib/screens/library/library_context_menu.dart without Download, Edit Details and Migrate: the targets are the clicked title alone outside selection mode and the selection plus the clicked title inside it; an action picks the clicked title first when it is not picked (StartSelection, which enters selection mode or picks the title) and then sends the existing bulk event (TogglePinSelected, MoveSelectedToCategory, MarkSelectedRead, MarkSelectedUnread, RemoveSelected), so the holder has no menu code. ScreenStarted and ScreenStopped from onAppear and onDisappear and from the scene phase (inactive or background is stopped). The header count by the rule of design 5.1 (N titles, or M of N with a plus after M while paging.hasMore). A thin ProgressView under the bar from state.bulk with the bulk toolbar disabled while it shows; a progress view, never a blank, while cards is empty with no emptyReason and no error. Selection mode through the screen model: a check circle on each cell, a bottom toolbar with move to category, mark read, mark unread, pin and remove (confirmed), the count in the title and a Cancel button at the leading edge of the navigation bar (the Flutter selection bar has one; it sends ClearSelection, and Escape does too through .keyboardShortcut(.cancelAction), on a Mac and on an iPad keyboard); on a Mac Command A, Escape, Delete, Command R and Command F as design 5.1 says. EmptyStateView and ErrorStateView for every emptyReason and error; the chapter question as a confirmationDialog; the user message and navigation request modifiers of the Bridge.
2. CategoriesView (List with .onMove, context menu actions for reorder so VoiceOver and keyboard work, a Form of options, rename and delete confirmed, the add field with inputError) and AssignCategoriesSheet(series) asking Screens.categoryAssign(series) with tri state rows and Save.
3. LibraryUpdatesView: the rows of design 5.5, a segmented interval picker, the shelves to check, the last check, Update All with progress; turning Auto-Check on calls NotificationAuthorization.requestOnce() (task apple-library-background) and shows the note when refused.
4. Labels in LibraryLabels.swift with String(localized:) keys, identifiers in LibraryTags.swift on every interactive element, accessibility labels.

Tests (apple/Tests/LibraryTests, in the BoundlessTests bundle): the cases of library_context_menu_test.dart that remain (outside a selection the target is the clicked title alone; inside it, the ticked titles and the clicked one; one title gets Open, Select, Pin to Top, Add to Category, Mark as Read, Mark as Unread and Remove from Library in that order; several drop Open and say how many; Remove is last, destructive and set apart; the labels follow the state, Pin to Top or Unpin, Select or Deselect), the header text with and without more pages, the bulk progress fraction, the blank rule, the scene phase to started mapping, density to tile width and column parity with AdaptiveGrid, badge text and caps, progress readout labels, the tab and chip label mapping, the selection actions enabled rules, the Cancel button shown exactly while titles are selected (a pure showsCancel(selectedCount)), the near end evaluation, the empty state to action mapping, the tri state toggle mapping, labels present for every enum case, identifiers unique, and hosted view tests of the empty and error states as the catalog's do.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (catalog 16.3): build line 3 (the iOS build and the Mac build under one acquire), then build line 4 (xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed) under another acquire, both exactly as written there with a local checkout as the worktree.
Done when all green and the report lists the simulator checks that remain.

**`apple-history`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `history-vm`, `apple-library-background`
- Ports: `lib/screens/history_screen.dart`, `lib/screens/history_context_menu.dart`
- Dart tests ported: none exist, so the tests are new

The Apple History screen of design section 5.3 over the merged holder (Screens.history()). Navigation wiring is task apple-shell; the screen takes closures (onOpenSeries).

Build, in Features/History: HistoryView: a List of Sections (headers from RecencyBucket in String(localized:) keys, a flat list for a title order), rows keyed by HistoryRow.key with a 58 pt CoverImage, title, chapter label, time (relative within a week, then the date), a progress bar, an expand disclosure listing otherChapters, swipe actions (remove chapter row, remove title), a context menu (Open, Resume, Remove chapter, Remove title, Open series), a cover blurred while HistoryRow.coverBlurred that a tap reveals (RevealCover), ScreenStarted and ScreenStopped from onAppear and onDisappear and from the scene phase, .searchable, a toolbar Menu for the five orders and Group by Date, a filter button (popover on iPad and Mac, sheet on iPhone) for Library scope, Type, source pills and Downloaded, a Clear History menu with four confirmed ranges, the Undo offer (HistoryUndo) as a banner with a button shown once, EmptyStateView for NoHistory and NoMatches, the chapter question as a confirmationDialog, the user message and navigation request modifiers. Labels in HistoryLabels.swift, identifiers in HistoryTags.swift, accessibility labels.

Tests (apple/Tests/HistoryTests): the scene phase to started mapping, the blur flag, the bucket to label mapping for every case, the time label, progress to bar fraction, the filter sheet's state, labels present, identifiers unique, a hosted view test of the empty state and of a section with a row.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (catalog 16.3): build line 3 (the iOS build and the Mac build under one acquire), then build line 4 (xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed) under another acquire, both exactly as written there with a local checkout as the worktree.
Done when all green.

**`apple-series-library`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `series-library`, `apple-library`
- Ports: `lib/screens/browse/installed_source_series_screen.dart`
- Dart tests ported: none exist, so the tests are new

Add the library behavior of design section 5.4 to the existing series screen files. Do not change a signature another file uses.

Build: a heart toolbar item bound to library.inLibrary and isBusy (ToggleLibrary); a Categories item in the More menu opening AssignCategoriesSheet of task apple-library; on a chapter row a context menu and swipe actions: Mark as Read or Unread, Mark Read Up to Here; a More menu with Mark All Read and Mark All Unread (confirmed); a thin progress bar under a chapter with progressFraction above zero; the Continue button says the saved percent; the chapter question as a confirmationDialog listing ChapterChoices with the highlighted one. Keep every existing identifier and accessibility label; new ones in SeriesTags.swift and SeriesLabels.swift. A series page is opened from the Library, History, Search and Browse tabs now, so SeriesView opens the next title with navigation?.push(route), the architect's NavigationModel.push(_:) onto the tab in front, instead of push(route, in: .browse); SeriesActionsTests follows.

Tests (apple/Tests/SeriesTests): the Continue label with and without a percent, the heart's state and label, the row actions by read state, mark up to here enabled rules, the progress fraction, the chooser's highlight, labels present, the existing tests unchanged.


Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (catalog 16.3): build line 3 (the iOS build and the Mac build under one acquire), then build line 4 (xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed) under another acquire, both exactly as written there with a local checkout as the worktree.
Done when all green.

**`apple-search`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `search-vm`, `apple-library-background`
- Ports: `lib/screens/search_screen.dart`, `lib/widgets/search/recent_queries_panel.dart`, `lib/widgets/sheets/search_options_sheet.dart`
- Dart tests ported: none exist, so the tests are new

The Apple Search tab of design section 5.6 over the merged holder (Screens.search()). Navigation wiring (AppTab, AppRoute, the shell, Command F) is task apple-shell: do not edit Navigation/ or BoundlessApp.swift; the screen takes closures (onOpenSeries(SeriesRef), onOpenSource(String), onOpenSources) as the browse screens do.

Build, in Features/Search: SearchView: a ScrollView with a LazyVGrid (columns from AdaptiveGridLayout with the maximum tile width of AdaptiveGrid) whose pinned section headers are the sources (the icon, the name, "N results" or "No results", a tap sends OpenSource) and whose cells are the cards (CoverImage sized to the cell, title, "N chapters", opaque badges, a blur until RevealCover), keyed by "<sourceId>:<mangaId>". .searchable with .searchSuggestions for the recent searches (a row per saved search, a remove swipe, a Clear row) and the "In your library" suggestions; .onSubmit(of: .search) sends Submit; a toolbar button for the options (filled while narrowsSearch) opening a popover on iPad and Mac and a sheet on iPhone with the same controls as the Android sheet. The "Searching A, B" state, the "Still searching" and unavailable notices, EmptyStateView and ErrorStateView per SearchEmptyReason as the Android task lists them, .refreshable sends Refresh, and on a Mac Command R sends it too (the Flutter Cmd+R and View > Refresh): a Button with .keyboardShortcut("r", modifiers: .command) inside #if os(macOS), which acts on the tab in front only because apple-shell disables the stacks of hidden tabs; the user message and navigation request modifiers of the Bridge. A SearchFocus value (a focus binding the shell sets) lets Command F focus the field. Labels in SearchLabels.swift with String(localized:) keys, identifiers in SearchTags.swift on every interactive element, accessibility labels.

Tests (apple/Tests/SearchTests, in the BoundlessTests bundle): the hint text for zero, one, two and many sources, the result count and chapters labels, the empty state to action mapping for every case, the notice texts, the cell key, the options state and "Skipped by Type", the saved count label, Command R wired on a Mac only (a pure refreshShortcutEnabled(isMac)), labels present for every enum case, identifiers unique, a hosted view test of the empty and error states and of a section with a card.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (catalog 16.3): build line 3 (the iOS build and the Mac build under one acquire), then build line 4 (xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed) under another acquire, both exactly as written there with a local checkout as the worktree.
Done when all green.

**`apple-shell`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `apple-library`, `apple-history`, `apple-series-library`, `apple-search`, `apple-library-background`, `shell-vm`, `storage-setup`
- Ports: `lib/navigation/root_shell.dart`, `lib/navigation/shell_tabs.dart`, `lib/navigation/app_router.dart`, `lib/navigation/deep_link_handler.dart`, `lib/navigation/quick_actions_service.dart`, `lib/platform/macos/mac_root_shell.dart`, `lib/platform/macos/mac_sidebar.dart`, `lib/platform/macos/mac_shell_tabs.dart`, `lib/screens/settings/appearance/navigation_screen.dart`, `lib/screens/settings_screen.dart`
- Dart tests ported: `test/navigation/root_shell_test.dart`, `test/navigation/root_shell_behavior_test.dart`, `test/navigation/root_shell_sidebar_test.dart`, `test/navigation/nav_layout_shell_test.dart`, `test/navigation/deep_link_handler_test.dart`, `test/platform/macos/mac_shell_navigation_test.dart`, `test/platform/macos/mac_sidebar_test.dart`

Realign the Apple shells to the Flutter navigation (design section 12, ADR 0015). The three tab shell of the catalog slice (AppTab browse, sources, settings, a style decided by idiom) is replaced; this task owns the shell files, the app entry, the Mac commands, project.yml, the More hub, the Navigation page and the Sources page's way in. Screens are other tasks' work: take them as views and closures and do not edit their folders (Features/Library, History, Search, Series, Browse, Updates). ShellViewModel and NavigationSettingsViewModel are merged (shell-vm) and reach Swift through Screens.shell(isMac:) and Screens.navigationSettings(); the shell draws state.tabs, state.selected and state.chrome and decides nothing about bars or sidebars.

Build:
1. Navigation/Routes.swift: AppTab library, browse, search, history, settings, in that order, raw values the stored names of the Kotlin AppTab (a test pins that every Kotlin case has a Swift case), title "More" and "Settings" on the Mac, and a symbol each (books.vertical, safari, magnifyingglass, clock.arrow.circlepath, ellipsis). AppRoute: series, source, categories, libraryUpdates, sources(prefillRepoUrl:), repoCatalog, sourceSettings, navigationSettings.
2. AppShellStyle.style(chrome:): tabBar exactly when chrome.sidebar is None (a phone or a narrow window) and sidebar otherwise, a pure function; the idiom and the size class are gone. On an iPad the not docked state is the split view collapsed (there is no bar beside it), design 12.3. Its tests are the table of design 12.3 (a phone upright and turned, a half Split View, an iPad mini, an iPad 11 inch in both orientations, an iPad 13 inch, a Mac) for each sidebar preference.
3. NavigationModel: five typed paths, selectedTab, push (opening the screen already on top does nothing; push(_:) onto the tab in front is already there, and a screen that several tabs can open uses it), pop, showTab(tab) which clears every path then selects (the Flutter popUntil), hasPushedScreen. Choosing the tab already selected does nothing; the pop to root on reselect of ADR 0012 is gone. RepoCatalogView (yours here) has a hint with an Open Settings button; it used to call navigation?.select(.settings), which does nothing when the catalog was pushed from More, the normal route, and only changes the selection behind a pushed page when it came from Browse. It now calls showTab(.settings): every path is cleared, then More is selected, the Flutter popUntil. The call is a static function RepoCatalogView.openSettings(_ navigation: NavigationModel?) so a test can drive it. The Browse screens name the tab they were written for: BrowseHomeView and SourceBrowseView (yours here) push with push(route), BrowseHomeView's empty state action pushes .sources(prefillRepoUrl: nil), and their tests follow (BrowseHomeTests, SourceBrowseActionsTests, SourcesHostedViewsTests no longer name a Sources tab).
4. AppShell: a ScreenModel over Screens.shell(isMac:) on the main actor; WindowResized from the window's measured size and ReduceMotionChanged from accessibilityReduceMotion. TabBarShell: a TabView of state.tabs with one NavigationStack per tab, tabBarMinimizeBehavior(.onScrollDown) on iOS 26 when chrome.barHidesOnScroll, pushed destinations carrying .toolbar(.hidden, for: .tabBar). SidebarShell: a NavigationSplitView whose sidebar is a List of state.tabs (and the Mac quick open sections, item 7), columnVisibility, on an iPad, .all when the sidebar is docked and .detailOnly otherwise (the system button and edge swipe slide it over; the system toggle sends CollapseSidebar or PinSidebar, and so does Command Backslash with a hardware keyboard, which flips the same visibility as the Flutter root_shell_drawer_test has it: a docked sidebar collapses, otherwise it is summoned or dismissed; a phone window ignores it and a Mac has Control Command S); on a Mac chrome is always docked, so the visibility is local @State that starts at .all and neither event is sent (a binding derived from chrome would force the sidebar back open against Control Command S, and CollapseSidebar would write the iPad preference and raise the notice "Swipe in from the left edge or hold the tab bar", which names gestures a Mac does not have); on both, collapsed while any path is non empty and restored to what it was on the last pop. Until state.isLoaded the shell draws the plain background and no bar or sidebar, so a custom layout never flashes the stock five (design risk 20). A TabStackHost keeps the stacks of the visited tabs alive in the detail column, showing only the selected one (hidden ones: no opacity, no hit testing, no accessibility, and .disabled(true) so their keyboard shortcuts, Command R and Command F, cannot fire), so a tab keeps its scroll position and its pushed screens. If the hidden stacks' toolbars compete, say so in the report and use a store of screen models keyed by route with scroll memory instead (design risk 18).
5. NavRequest handling over state.navRequest: ShowTab is model.showTab and also puts a slid over sidebar away on an iPad (columnVisibility back to .detailOnly, the Flutter _resetDrawer; a Mac has none); OpenSeries, OpenSources(prefill) and the rest are pushes on the selected tab; OpenChapter, OpenPage and OpenThread are acknowledged and dropped until their slices ship; OpenProfile shows the More tab; the SidebarHidden notice is a banner or alert with an action to .navigationSettings, worded for Apple: "Sidebar hidden. Swipe in from the left edge or use the sidebar button." (the Android words name a tab bar that the collapsed split view does not have), and only an iPad raises it. The shell view holding the ScreenModel sits above both containers and every stack, so a request is performed with screens pushed. The Continue Reading button is a glassSurface pill over the Library when state.continueButton is not null (title, chapter, an accessibility label), following the bar down when it minimizes.
6. Links and shortcuts: BoundlessApp .onOpenURL and .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) offer the URL string to Services.appLinkRequests(); a launch from a link is the same call. ShortcutSpecs (pure: ShellTabs.shortcutTabs(layout) to a type, title and SF Symbol book, safari, magnifyingglass, clock.arrow.circlepath) and ShortcutPublisher (the few lines over UIApplication.shared.shortcutItems), republished on every layout change; a UIApplicationDelegateAdaptor handles performActionFor and the launch options by calling Services.tabSwitchRequests().request(tab). BoundlessApp.init also calls LibraryUpdateScheduling.register() before the app finishes launching, schedules from watchPlan and runs runLaunchCheck() after start (task apple-library-background provides all three).
7. The Mac: TabCommands gives Command 1 to 9 for the shown tabs in their order (ShellTabs.commandDigit), Command F selects Search and focuses its field (inert while Search is hidden), Command Bracket Left goes back, Command comma (the Settings item of the app menu, CommandGroup(replacing: .appSettings)) selects More through showTab(.settings) as the Flutter menu bar's Preferences item does; the sidebar lists the tabs, then the Continue Reading and Updates sections from state.quickOpen with covers, a row tap sending OpenQuickRow; Control Command S (View, Hide Sidebar) hides and shows the sidebar as local state, nothing stored, neither CollapseSidebar nor PinSidebar sent (item 4); the Dock menu lists the shown tabs; the window keeps its minimum size. The icon rail, the landing tab setting and the plain ground of the Flutter Mac shell are not ported.
8. Features/Settings: SettingsView gains the Library and Sources groups of rows from SettingsRow (Sources, Navigation, Library Updates) above the Content settings, performed through SettingsDestination; identifiers more_sources, more_navigation and more_library_updates; labels. Features/NavigationSettings: NavigationSettingsView over the holder with the sections of design 12.2 (a List with .onMove and Move Up and Move Down as context menu items so VoiceOver and a keyboard can reorder, a toggle per tab off for Library and More, Restore Default Tabs, Hide Tab Bar While Scrolling on iPhone and iPad from iOS 26 only (a pure canMinimizeTabBar(osMajorVersion) decides whether the toggle is drawn, because tabBarMinimizeBehavior is iOS 26, design risk 17) and Continue Reading Button on iPhone and iPad, with a footer that says they apply while the window shows a tab bar, because an iPad window with the sidebar shows the sidebar instead and the collapsed split view has no bar to hide (design 12.3); the sidebar choice as a segmented picker on iPad). Features/Sources: SourcesView, SourcesHomeView and SourcesRoutes serve the pushed page (no Sources tab; the standalone stack uses .settings), and a non nil prefill is sent once as AddRepoUrlChanged.
9. project.yml and the four files it writes (moved here from apple-library-background). Both app targets use GENERATE_INFOPLIST_FILE with no plist, and array keys and entitlements cannot be set by build settings alone, so XcodeGen has to write a plist and an entitlements file for each: BoundlessiOS gets `info:` (path iOS/Info.plist, properties CFBundleURLTypes with the boundless scheme, BGTaskSchedulerPermittedIdentifiers ["moe.boundless.kmp.library-update"], UIBackgroundModes ["fetch"]) and `entitlements:` (path iOS/Boundless.entitlements, com.apple.developer.associated-domains ["applinks:boundless.moe"]); BoundlessMac gets macOS/Info.plist (CFBundleURLTypes only) and macOS/Boundless.entitlements (the same associated domain). The four files are generated and committed, and live in apple/iOS and apple/macOS, which is why this task owns both folders. Keep GENERATE_INFOPLIST_FILE and the INFOPLIST_KEY_ settings: with INFOPLIST_FILE set Xcode merges them into the plist. Check that none of the four lands in Copy Bundle Resources through the sources path, that the Mac sandbox and outgoing network settings still reach the signed app (codesign -d --entitlements - on the built Mac app; a key that went missing moves into the entitlements properties), and that automatic signing accepts the associated domain on the simulator and the Mac build (if it refuses, say so in the report, never drop the entitlement silently). The website's association file lists the Flutter ids; the owner adds moe.boundless.kmp, design risk 15, so say so in the report. Regenerate with xcodegen and check that xcodebuild -list still lists BoundlessiOS and BoundlessMac.

Because no task re-runs :shared:macosArm64Test between wave 1 and this one, and the holders of the later waves gained constructor arguments, run it first (heavy, its own acquire). If it fails only because the graph of shared/src/appleTest/kotlin/moe/boundless/shared/ScreensTest.kt lacks a binding, add the binding there in the smallest way and list it in the report (design 17.4, item 3); anything else is reported.

Tests (apple/Tests/ShellTests, NavigationSettingsTests and FoundationTests): the tab order, raw values and the default, AppShellStyle for every cell of design 12.3, the route to destination mapping for every route, showTab clears every path and selecting the tab in front changes nothing, the NavRequest to model operation mapping, each case run with a screen already pushed on the selected tab and on another tab (ShowTab clears every path, a single push for a double request, OpenSources with the prefill, OpenChapter dropped, OpenProfile selects More), the sidebar column visibility rule (docked, summoned, collapsed while a screen is pushed and restored, put away by ShowTab on an iPad; on a Mac the reader's choice survives a pushed screen and a resize, and a pure function from a visibility change to an event gives PinSidebar or CollapseSidebar on an iPad and nothing on a Mac; Command Backslash on an iPad flips the visibility the same way, collapses a docked sidebar and does nothing on a phone window or a Mac), the SidebarHidden words for Apple, canMinimizeTabBar for iOS 25 and 26, Command digit mapping, Command comma mapping to showTab(.settings), RepoCatalogView.openSettings (from a catalog pushed on the More path it leaves More selected with every path empty, from one pushed on the Browse path it clears that path and selects More, with More selected and nothing pushed it changes nothing; apple/Tests/SourcesTests/SourcesHostedViewsTests.swift also hosts the catalog in its all hidden state, which draws the hint, inside the shell's environment and runs the function on that NavigationModel), ShortcutSpecs (four stock, custom order, hidden left out, More never offered), the link offer from a URL and from a web activity, the hub rows to SettingsRow mapping, the reorder maths and move actions of the Navigation page, labels present for every enum case, identifiers unique (tab_library, tab_browse, tab_search, tab_history, tab_settings), the registration happens once.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), and xcrun swift-format over the Swift files with apple/.swift-format. Heavy (catalog 16.3), three separate acquires: (1) cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :shared:macosArm64Test; then build line 3 (2, the iOS build and the Mac build under one acquire), then build line 4 (3, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed) under another acquire, both exactly as written there with a local checkout as the worktree.
Done when all green and the report lists the simulator and Mac checks of design section 20 that remain.

**`library-integration`**

- Kind: shared. Modules: `:integration`
- Depends on: `android-library-background`, `apple-library-background`, `storage-setup`, `library-store`, `library-pages`, `reading-history`, `library-update`, `library-vm`, `history-vm`, `series-library`, `android-library`, `apple-library`, `android-history`, `apple-history`, `android-series-library`, `apple-series-library`, `shell-vm`, `search-vm`, `android-search`, `apple-search`, `android-shell`, `apple-shell`
- Ports: `lib/services/backup/backup_service.dart`
- Dart tests ported: none exist, so the tests are new

Last, from the tip of master with every other task merged.

1. integration/src/jvmTest: extend RealGraph with libraryFeatureModule, historyFeatureModule, searchFeatureModule and shellFeatureModule and the real data layer for the library (it already lists libraryModule and databaseModule; stop replacing ReadMarks with the fake where the flow needs real marks), and FeatureGraphTest so every new holder (Library, Manage Categories, the assignment sheet with a parameter, Library Updates, History, Search, the shell with parametersOf(false) and parametersOf(true), Navigation settings) resolves from the real graph; TabSwitchRequests, AppLinkRequests and the preference stores of the layout, the sidebar and search resolve too; LibraryUpdateRunner, ReadMarks, LibraryRepository, LibraryPages, CategoryRepository, ReadingHistory, ReadingRecorder and the four preference stores resolve.
2. End to end flows, each a test over the real database, preferences and holders (and real QuickJS with FakeNetwork where a source is involved): save a title from the series holder, see it in the Library holder, pin it, file it on a shelf created through Manage Categories, switch tabs, sort, filter by the unread chip and search; mark chapters read in the series holder and see the card's unread count and progress change and the Continue row appear; record reading through ReadingRecorder (incognito writes nothing) and see History group it, Open and Resume it, remove and undo it; a published source whose chapter list grows between two update checks: the first total is a quiet baseline, the second reports an arrival, the card shows the new badge, the report carries the notification content, the status is recorded and a source that throws three times is cut; a Background check skips a completed title and a Manual one does not; bulk remove and bulk mark unread across 200 titles; a reader's write reaches an open Library (ReadingRecorder.record of a saved title moves the card's last read and progress through LibraryPages.changes while the holder is started, changes nothing while it is stopped, and one refresh follows ScreenStarted); a signed out reader whose library starts with 3,000 mature titles gets cards from the first load by the holder's ask-again loop and never a blank, and an all hidden library ends in AllHidden; the Downloaded chip with no marks over 10,000 titles ends in NoMatches after one page call; History hides a mature title that was read and never saved for a signed out reader and shows it once signed in, hides an imported row (no rating) of a source whose floor is Mature, and takes inLibrary from the real observeSavedKeys; the content rules hide a mature title for a signed out reader and show it once signed in, in the Library and in History; the layout and the links: a layout edited through NavigationSettingsViewModel reaches ShellViewModel (hide Browse and a boundless://browse link shows Library; move History first and the tabs follow), a link offered to AppLinkRequests before the shell exists is opened when it starts, and a search across two real QuickJS sources behind FakeNetwork groups the answers per source and keeps the other source's results when one throws; the Flutter backup mapping of design 7.6: a fixture of Dart shaped JSON (library, categories with manualOrder, history, readChapters) mapped by a test-local mapper into the repositories, read back and compared field for field, which is the proof the importer will be a mapping.
3. The scale test (JVM, scaledBudget): a database of 10,000 titles with 1,000 of them read to the end (500,000 marks), the Library holder's first page, a scroll to the end with LoadMore, a selection of 1,000 titles marked unread in one call, a pull to refresh against a fake source for all 10,000 titles; each within the budgets of design 7.5, 8 and 11. scripts/seed-library-db.sh writes the same database with sqlite3 and the migration SQL, for the device check of design section 20. docs/performance/library.md is the written procedure of the deep page check (design section 20 item 4): push the seeded database into the debug build with run-as, scroll the Library under each of the eight sorts and under three filters (the Unread chip, a rare status, one source) with an adb swipe loop in the style of the memory procedure of docs/performance/benchmarks.md, read the janky frame figures from dumpsys gfxinfo (reset first) and the screen.library.page slices from a Perfetto trace of the same scroll (trace_processor_shell, a query over the slice table), and state the budgets: the page query 5 ms at the 95th percentile for an indexed page and 25 ms for a filtered one. It says why a Macrobenchmark is not used: it measures the non debuggable benchmark build, into which run-as cannot push a database. Edit the budgets table row of docs/performance/benchmarks.md that says there is no library query to point to it, and the ScrollBenchmark#scrollFeed row of the same file, whose set up says launch, Sources tab (line 45): android-shell changed the journey, so it now says More tab, Sources row. Search the repository for the words Sources tab once more at the end and fix what is left in files you own; report the rest. docs/performance/library.md also holds the start up comparison (design section 20 item 8): StartupBenchmark#coldStart[profile] on the build as it is, then with the WorkManager initializer removed from a temporary manifest override (an InitializationProvider meta-data entry for androidx.work.WorkManagerInitializer with tools:node=remove, never committed), and the rule: a median more than 25 ms slower with the initializer means on demand initialization in a follow-up.
4. Run the whole verification: spotlessCheck, jvmTest for every module, verifySqlDelightMigration, then (heavy, each under its own acquire) build line 1 on the whole app followed by scripts/check-compose-stability.sh and scripts/check-lazy-items.sh; the Android host tests of core:model, core:preferences, data:library, data:testing, feature:library, feature:history, feature:series, feature:shell, feature:search, feature:settings and integration (testAndroidHostTest, the only place a JDK 21 list member is caught); :androidApp:minifyReleaseWithR8 again and keep rules in androidApp/proguard-rules.pro only where a library's own rules do not cover WorkManager, Room and the new routes; :androidApp:lintDebug; the benchmark module still compiles (android-shell changed its journeys); build line 3; build line 4; the native tests of the modules this slice touched, with :shared:macosArm64Test among them. Fix what only the whole build shows in files you own; report anything in a file you do not own.
5. README.md and ARCHITECTURE.md: correct anything whose final shape differs from the architect's text. Leave docs/PORTING.md to the orchestrator.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (as its own call), then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process jvmTest verifySqlDelightMigration. Then the heavy steps of item 4.
Done when every command is green and the report lists the device checks of design section 20 that remain.


## 18. Deviations from the Flutter app

Each for a reason. Behavior first, then the Dart tests without a counterpart.

| Dart | Kotlin | Why |
| --- | --- | --- |
| Library, categories, read chapters and history are JSON blobs rewritten whole | Eight tables with indexes, keyset pages, maintained counts, one transaction per bulk edit | ADR 0003 and 0008. A 10,000 title library does not fit a blob |
| The titles of a category can be arranged by hand (`category_manual_order_screen`) | `customOrder` is stored (`position`), ordered and imported, but nothing arranges titles and the sort dialog does not offer it (`CategorySortMode.offered`); `LibraryUiState` has no `canReorder` | A drag screen for a grid is a piece of work of its own; the storage and ordering seam is whole (a row in PORTING.md) |
| The header counts "X of N" exactly | "N titles", or "M of N" with M the loaded cards and a "+" after it while more pages exist | The exact size of a narrowed list needs every row read under the content rules; only the last page knows it |
| The Continue row shows on the selected tab, narrowed by the chips and facets (hidden only while searching or selecting), and drops titles whose source is not installed | It shows on the All tab only, with nothing narrowing the list; a title whose source is gone is listed, and opening it says "This source is not installed." | One query of 12 rows from the last read index serves it; a row per tab and narrowing would need a query each |
| Select All picks every title of the filtered list | It picks the cards loaded so far | The list pages; the whole list would read the library |
| A cover has a right click menu with Download, Edit Details and Migrate to Another Source | Apple only: Open, Select, Pin to Top, Add to Category, Mark as Read, Mark as Unread, Remove from Library (section 5.1). On Android a long press starts selection | The three missing actions belong to the downloads, cover and migration slices |
| Incognito leases (a timed session) and keep incognito at launch (Source Safety) | Not built: `IncognitoSession` is one switch that starts off at every launch, and a source can force incognito | The Source Safety slice (a row in PORTING.md) |
| `knownChapterCount`, `trackerScore` and `latestChapterAt` may be null | Stored as -1, -1 and 0, mapped to null in the domain | An index cannot seek past NULL (ADR 0013) |
| Equal sort keys tie-break by title then id ascending in both directions | The tie break follows the direction of the sort | One index serves both directions |
| Chapter count sort reads an unknown total as 0 | An unknown total sorts below 0 | The stored sentinel is -1 |
| The Library holds every item in memory, sorts and filters with Dart lists | Pages of 60 from an indexed query; a few orderings in memory from a key list | ADR 0008 |
| Reading progress, random and custom order sort the whole list | Same orderings, from a light key list of the scope paged by position | An index cannot hold them |
| `ReadChaptersStore` keeps a set per title in memory and a completion log of 35 days | One row per chapter with its read time; no completion log | Memory; the statistics slice reads `readAtEpochMillis` |
| `markRead` counts toward the weekly goal unless told otherwise | `ReadOrigin.Backfill` stores a read time of 0 | The same rule, stored |
| `readNumbers` (imported chapter numbers) | Not stored | The importer slice adds it |
| History is grouped by title text | Grouped by source and manga id | Two sources' copies of one name were one row |
| History rows without a chapter id | Not stored | They cannot be reopened reliably; the importer drops them |
| History trimmed at 3000 rows banks the time; per app import banks | Trims at 3000 and banks; no per app bank | Import is the importer's |
| `HistoryStore.record` notifies unless told not to, and the readers write a place every few seconds | `ReadingRecorder.record` writes one row and refreshes two columns; observers see a percent step at most | One write path, bounded wakeups |
| Linked sources, duplicate warning, Add Duplicates as Source, custom covers | Not built | Merge and cover slices |
| Browse, search and suggestion results feed chapter counts to the library | Only update checks and the series page do | One writer per fact; a feed card's count is partial |
| Two sweeps: a foreground one and a background one with different code and rules | One runner; the skip rules apply to `Background` only | One path to test |
| A rotating cursor for a background sweep cut by its deadline | Titles ordered by `lastCheckedAtEpochMillis`, oldest first | No state outside the table |
| The updates feed (Recent Updates) and its log | Not built; the report lists the arrivals | A later slice; no screen asks for it |
| Smart Skip, release predictions in a store | Estimates in `releaseEstimateEntity` | The upcoming releases slice reads them |
| Source Safety levels hide titles from the Library, History and notifications | The content rules of the Library surface do | Source Safety is a later slice |
| Library content actions have a Settings row | None. The Library follows the Content settings page (`FollowingLibraryContentPreferences`) and the stored `library_*` set is not read | One row of choices a reader can see; a row for the Library alone is a later slice |
| Library Updates is a Settings sub page | A page pushed over the shell, opened from the More tab as in Flutter and also from the Library tab's menu | The Library menu entry is an addition |
| Offline start on Downloaded (Library and History) | Not built | Downloads slice |
| Safety levels and parental controls hide a title in History | A title is judged by the content rules with the rating stored on its history row (section 5.3) | The Source Safety slice replaces the rules; the rating column is the input it needs |
| Tags, safety, tracker status and bookmarked facets | Source, status, Type, the progress chips (Downloaded and Tracked present, empty) | The owner's filter list; the others need slices that do not exist |
| Removing from the Library confirms (a bulk removal) or removes at once (the heart) and does not undo | The same; the repository therefore has no `restore` | Parity |
| Settings, Appearance, Navigation edits the layout and the sidebar | More, Navigation, a row of the More hub | There is no Appearance page yet; the row moves when it exists |
| On iOS and macOS the More tab is a master and detail split view from 700 wide (`settings_split_view.dart`): the hub on the left and the page on the right | The More tab is the hub alone on every platform, and every page is pushed over the shell | Owner rule 4 (ADR 0015): one rule for every pushed page, covering the shell. A tablet split for More can follow if a reader asks for it |
| The Library card has appearance preferences: badge corners, progress style, tracker score, source and in library badges, extra card info, a custom grid extent and column count, upscale covers and the chapter grid | Partly built (see appearance-cards.md): badge corners, the three new badges, extra card info and the progress style. Not built: a custom grid extent and column count, upscale covers, the chapter grid | The remaining ones are styling of a Library that already reads well |
| The tab bar is Flutter's floating pill with a bubble | The platform's own bar: Material 3 `NavigationBar`, the `TabView` (Liquid Glass on iOS 26) | ADR 0009: each platform looks like itself. The behavior (order, hiding, hide on scroll) is the Flutter one |
| One widget tree holds the bar, the docked sidebar and the drawer, switched with an animation | Android swaps bar and drawer inside one scaffold. An iPad swaps `TabView` and `NavigationSplitView` when a window crosses 700 pt | SwiftUI cannot keep both in one tree; the screen models of the tab in front are rebuilt on that swap (ADR 0015, risk 16) |
| The drawer is summoned by an edge drag or a press and hold on the bar, with an animated hint, and the tab bar stays | Android the same. On an iPad the not docked state is the split view collapsed: its own button and edge swipe, no hint, no bar beside it, so Hide Tab Bar While Scrolling has no effect there | The system draws the sidebar toggle, and the owner's rule gives iPad and Mac the split view (ADR 0015). An open question for the owner (risk 21) |
| An `IndexedStack` keeps every tab alive | Android saves each tab's state and keeps its holder on the scaffold's entry. Apple keeps the visited stacks in a `TabStackHost` | Neither Compose nor SwiftUI has an `IndexedStack` |
| Reselecting the tab in front does nothing | The same | A pushed screen hides the bar, so there is nothing to pop (ADR 0012 popped; ADR 0015 does not) |
| The Mac has a landing tab setting, an icon rail style and a plain black ground | Not ported | Mac appearance work |
| Web links are ignored by `handleDeepLink` | `https://boundless.moe/u/NAME` and `/series/THREAD` are links | They are the two paths the website's association files list, and universal links mean nothing without them. Their screens are later slices |
| A link with a blank id opens a page that reports a missing source, and `boundless://addrepo?url=` with an empty address pushes Sources with an empty add field | Both are ignored | There is nothing real to open or to fill; More, Sources opens the same page |
| Hide Tab Bar While Scrolling on every iOS | Apple: iOS 26 and later only, and the Navigation page draws the switch only there | `tabBarMinimizeBehavior` is iOS 26 (risk 17); before it the switch would do nothing |
| A shortcut request for a hidden tab is dropped | It shows Library, like a link | The owner's rule: a request always lands somewhere |
| A `boundless://series` or `manga` link whose source is not installed pushes nothing and shows an error snackbar naming the source and the title, with a Sources action; a title imported from Mihon or Paperback gets another sentence ("Use Migrate in your Library") and no action | The link requests `OpenSeries` and the series page is pushed, and its `SourceUnavailable` state says the source is not installed. A saved title opens the same way, and the Library and History say "This source is not installed." | One path for a message that needs a screen, and the page already explains it; the Migrate sentence belongs to the importer and migration slices |
| The sidebar of the Mac is `MacSidebar`, which the touch sidebars share (`touch: true`), so an iPad and an Android tablet list Continue Reading and Updates too | Only the Mac sidebar lists them (`state.quickOpen` is filled on a Mac) | The owner scoped the sections to the Mac. Open for the owner to confirm (section 19, item 23) |
| Search shows each source's shelves before a query (v4) | The idle tab shows the recent searches | A visual extra of the Flutter v4 look, not navigation |
| Search drops the answer of an older run in the widget and has no timeout of its own | The holder cancels the older run, and a source that does not answer in 20 seconds fails | A source that hangs must not hold the "Searching" state for ever |
| Settings, Library, Search holds the search options | The Search Options sheet of the tab only | There is no such page yet |
| Library suggestions rank every matching title | They rank the first 60 matches of the database page | The library is paged (section 6) |
| `workmanager` on both platforms | WorkManager on Android, `BGAppRefreshTask` on iOS, none on macOS | Native APIs; the Flutter plugin did the same underneath |
| A platform-wide `Wi-Fi Only` through a network class | `DeviceConditions` filled in by the platform, one pure rule | Testable |

### 18.1 Dart tests without a counterpart, and the cases that are ported

| Dart test | What is ported, and what is not |
| --- | --- |
| `library_query_test`, `library_filters_test` | Ported to `LibraryOrderingTest`, `LibraryStatsTest` and the oracle test. Not ported: safety, tracker status, bookmarks, tags, missing sources banner (`library_health_banner_test`), offline start (deviation table) |
| `library_store_test`, `library_bulk_test`, `library_batch_writes_test`, `library_store_encode_test` | Ported: add, remove, batch writes in one transaction, the count rules. Not ported: cloud merges, covers, linked sources, encoding cache |
| `read_chapters_store_test` | Ported: mark, unmark, prune with an empty list, the counts. Not ported: the completion log, imported numbers |
| `resume_resolver_test` | Ported case for case (`ResumeResolverTest`) |
| `history_store_*`, `history_bulk_test`, `history_bank_test` | Ported: one row per chapter, furthest and newest rules, banking, removal, clear ranges, restore. Not ported: cloud tombstones, merge bounded, app banks |
| `history_screen_test`, `history_display_test` | Ported: recency buckets, one row per title, sort orders, facets, undo. Not ported: safety levels, parental controls, offline start, the poster layout |
| `category_*` tests | Ported: create, rename, delete, reorder, options, the stored manual order (positions and the order they give). Not ported: cloud rows, and `category_manual_order_test`, which tests the arranging screen that is not built |
| `library_update_*`, `grouped_notification_test`, `notification_content_test`, `release_cadence_test`, `library_update_sweep_test` | Ported: skip rules and their order, category opt out, notification plan and content, cadence, lanes, breaker, single flight, batching, launch due. Not ported: safety level secrecy beyond the content rules, migration waits, the background isolate's store loading |
| `library_screen`, `library_pointer`, `library_card_modes` and the other widget tests | Not ported: each platform draws its own; the behaviors are state holder tests |
| `root_shell_test`, `root_shell_behavior_test`, `root_shell_sidebar_test`, `root_shell_drawer_test`, `nav_layout_shell_test` | Ported as rules: the layout, the tab resolution, the chrome rule per window, back with Confirm Before Exiting, the Continue button's rules, shortcuts (`core/model/navigation`, `ShellViewModel`). Not ported: the glass probe, the migration pill, the incognito indicator pill (`IncognitoSession` has no switch in a screen until the reader slice, which draws the pill beside the Continue Reading button), the artwork backdrop, reduce effects and widget geometry tests |
| `deep_link_handler_test` | Ported to `AppLinkParserTest`, `LinkRouterTest`, `ShellLinksTest` and, for `continue`, `shell-vm`. The effects are data |
| `app_router_test` | It checks the Flutter route table; each shell task tests its own route table |
| `mac_sidebar_quick_open_test`, `continue_reading_button_test` | The rules are in `ContinueReadingTest`; the holder cases are `shell-vm`'s. Widget tests are not ported |
| `search_screen_test`, `search_screen_options_test`, `search_fanout_test` | Ported to `SearchMatchingTest`, `SearchSettingsTest`, `RecentSearchesTest` and, for the fan out and the holder, `search-vm`. Not ported: widget cases and the v4 shelves |
| `library_context_menu_test` | Ported to Swift tests of the two pure menu functions in `apple-library` (outside Apple the menu does not exist), without Download, Edit Details and Migrate |

## 19. Risks and open questions

1. **The SQL of `data/library` has not been compiled for Kotlin/Native.** `SqlReadMarks` and `SeriesStats` are common code over
   the generated queries and use only common API, but no native target has built them. The first task to touch `data/library`
   (`library-store`) runs build line 2 and may find a JVM only API.
2. **The keyset form on Android 8 (SQLite 3.18).** Row value ranges may not be one index range there. The builder tests its own
   plan once and falls back to the portable form; whether that is fast enough is a device check (section 20, item 4).
3. **`androidx.work` 2.12.0 and the catalog pins.** WorkManager brings Room 2.7 and `tracing-ktx` 1.2.0 while the catalog pins
   `androidx.tracing` 2.0.4. Task `android-library-background` resolves it first and may pin.
4. **Background work is not a promise.** Doze, OEM battery managers, and iOS deciding whether to run a refresh mean a check can
   be late or skipped. The page says the interval is a minimum.
5. **Mature titles hidden for a signed out reader** (catalog 7, risk 7) now hides saved titles too: a restored or imported library
   of mature titles shows `AllHidden` until the account slice signs in. The Library says why.
6. **The default state is the expensive one for paging.** When the rules hide most rows, a page reads up to eight batches. The
   bound is per call. A holder asks again at most four times in a row while it has cards, and without a limit while it has
   none, so a signed out reader whose first thousands of rows are mature never sees a blank: the loop reads 960 rows an ask and
   ends at the table's end, about 11 asks for 10,000 hidden titles.
7. **Pinning thousands of titles** makes the first page long (every pinned title) and its in memory ordering linear in them. Pinning
   is a handful of titles in practice; the bulk pin of a whole library is the pathological case, documented and bounded by the
   library.
8. **Disk.** The read marks of a heavy reader cost a few hundred megabytes (ADR 0013). A pruning on every series load keeps marks
   of chapters a source dropped from growing the table.
9. **Five tabs on iPhone.** `TabView` shows five without the system's More tab; a sixth would hide one. Our fifth tab is called More
   already, so a sixth tab must never be added without removing one.
10. **Notification permission.** Android 13 and iOS ask. A refused permission leaves the check on and the notification off; the
    Library Updates page says so.
11. **Two copies of the open logic** (`TitleOpener` in Library and in History). A fix in one must be made in the other; each has its
    own tests, and the pure rules are shared.
12. **Sync and tombstones.** Hard deletes now; the sync slice must add tombstones before a removed title can be pulled back.
13. **WorkManager at process start.** Its default initializer runs before the first frame, and ADR 0008 budgets cold start at
    500 ms. Section 20 item 8 compares `StartupBenchmark` with and without it; the fallback is on demand initialization.
14. **A filtered page can walk the whole index.** A filter that matches few titles reads every row of the sort's index (7.2). On
    the JVM that is 1.2 ms for 10,000 titles; the budget is 25 ms and the device check of section 20 item 4 reads it.

15. **App Links and universal links wait for the site.** The association files of the website (`routes/feeds.js` of boundless-web)
    list the Flutter ids `moe.boundless` and `BU8GGMBSS4.moe.boundless`. The apps here are `moe.boundless.kmp`, and the Android release
    fingerprint of this app is not in them. Until the owner adds them, https links open the browser. The `boundless://` scheme needs
    nothing.
16. **The iPad swap.** A window resized across 700 pt swaps the `TabView` for the split view and rebuilds the screen models of the tab
    in front (ADR 0015). The paths survive. A store of screen models keyed by route is the fix if a device check shows it matters.
17. **Hide on scroll before iOS 26.** `tabBarMinimizeBehavior` is iOS 26. With the deployment target at iOS 17 the bar does not hide on
    older systems, so the Navigation page does not draw the switch there.
18. **Several navigation stacks in one detail column.** Keeping the visited tabs' stacks alive inside the split view's detail is not a
    supported arrangement and their toolbars may compete (ADR 0012 rejected it for that reason). `apple-shell` tries it and reports; the
    fallback is the screen model store with scroll memory.
19. **Back on Android.** The handler at the scaffold is enabled only while the sidebar is open or Confirm Before Exiting is on, so
    predictive back plays for leaving the app otherwise and is suppressed while the question is on. The Library's handler is
    enabled while titles are selected, so predictive back previews the selection clearing. That the Library's handler, added
    inside the scaffold's, runs first with the sidebar closed is Compose's order of handlers and is a device check (section 20,
    item 10). Accepted.
20. **The shell is the first thing on screen.** It reads two small stores before it knows the tabs (the Flutter `NavLayoutStore` is
    boot critical for the same reason). Both shells draw only the background until `state.isLoaded`, so a reader with a custom
    layout never sees the stock five first. The price is two DataStore reads before the first frame of the Library, which is the
    budget of ADR 0008; `StartupBenchmark` compares (section 20, item 8).
21. **An iPad without a bar.** Where the sidebar is not docked an iPad window is the collapsed split view with no bar, while the
    Flutter app and Android keep a bar and add a drawer (12.3). Hide Tab Bar While Scrolling does nothing there. Open question for the
    owner, asked once: keep the split view, or draw a bar over it. The answer is needed before `apple-shell` (wave 11) starts; with
    none, `apple-shell` builds the split view as written.
22. **The notification permission before the shell.** `android-library` (wave 7) asks for `POST_NOTIFICATIONS` at run time, and the
    manifest entry arrives with `android-shell` (wave 11), so until then the request is denied without a dialog on Android 13 and
    later. The final state is right.
23. **Two more things for the owner to confirm, before wave 11.** (a) The owner's text says the Android suite is "bar, rail, drawer by
    window size". The Flutter app has no rail on a tablet (a bar and a modal drawer, or the docked sidebar), and ADR 0015 follows the
    app, so Android draws no rail. (b) The Flutter `MacSidebar` is shared with the touch sidebars and lists Continue Reading and Updates
    on an iPad and an Android tablet too; the design scopes the sections to the Mac, as the owner did (18). Neither changes a task's
    paths: both are a line in `android-shell` or `apple-shell`.

## 20. Integration checklist (orchestrator, after the tasks)

1. Both composition roots list `libraryFeatureModule`, `historyFeatureModule`, `searchFeatureModule` and `shellFeatureModule` after
   `seriesFeatureModule`. Check `BoundlessApplication` and `BoundlessApple.startApp` against section 3.
2. Run `./gradlew spotlessCheck jvmTest verifySqlDelightMigration`, then the heavy steps of catalog 19 item 2 for the whole app, and
   `testAndroidHostTest` of the modules in section 16.
3. Run the app on the Honor foldable, an iPhone and iPad simulator and the Mac: save a title from a series page, find it in the
   Library, file it on a shelf, mark chapters read and see the badge move, open Continue, read history appear, remove it and undo,
   pull to refresh with a source that publishes a new chapter, see the new badge.
4. **The deep page check.** Seed 10,000 titles (`scripts/seed-library-db.sh`, written by `library-integration`) into the debug build
   on the Honor phone with `run-as`, scroll the Library to the end under each of the eight sorts, and once each under the Unread
   chip, a rare status and a one source filter. Read two things: the janky frame figures of `dumpsys gfxinfo` (reset before the
   scroll) and the `screen.library.page` slices of a Perfetto trace of the same scroll. The page query must stay under 5 ms at the
   95th percentile for an indexed page and under 25 ms for a filtered one. The commands are in `docs/performance/library.md`
   (written by `library-integration`). A Macrobenchmark is not the instrument: it measures the `benchmark` build, which is not
   debuggable, and `run-as` cannot push a database into it. If a sort is slower, force the portable keyset form and compare.
5. **Background.** Turn on Auto-Check at the shortest interval; with Battery Saver on, nothing runs; with it off the job runs
   (`adb shell cmd jobscheduler run -f moe.boundless.kmp <id>`); on iOS use Xcode's Debug menu, Simulate Background Fetch, while the
   app is running from Xcode; Low Power Mode on skips it.
6. Memory: the procedure of catalog 12 on the Library, scrolling the 10,000 title database to the end and leaving the screen.
7. Dark mode, Dynamic Type and font scale, VoiceOver and TalkBack on the Library cell (title, badges, progress), the rail and the selection mode.
8. **Start up.** WorkManager initializes before the first frame. Run `StartupBenchmark#coldStart[profile]` on the build as it is, then
   with the `androidx.work.WorkManagerInitializer` meta-data removed by a temporary manifest override (never committed) and compare
   the medians (the procedure is in `docs/performance/library.md`). A median more than 25 ms slower with it means on demand
   initialization, scheduled after the first frame, in a follow-up. The 500 ms budget is the Library's first content now that it
   is the first tab.
9. Update `docs/PORTING.md`: the rows Library, Categories, Continue reading, Update checks, Reading history and Read marks move
   to `done` only after items 3 to 5 and 7 pass on each platform. The note under the table lists what waits.
10. **The shell on the Honor foldable.** Five tabs; reorder and hide them in More, Navigation and see the bar follow; fold and unfold
    mid scroll (the bar becomes the docked sidebar from 1000 dp wide, scroll position kept); hide on scroll; the Continue Reading button;
    a series page pushed from each tab covers the bar; back closes the drawer, then with Confirm Before Exiting asks and a second
    press inside two seconds leaves. Select titles in the Library: back clears the selection and asks nothing, with the switch on
    and off; with the sidebar open back closes only the sidebar, and the next back clears the selection. The close icon of the
    contextual bar does the same. A request with a pushed screen in front: from each tab push a series page, then deliver
    `boundless://library`, `boundless://history`, a home screen shortcut and the tap on the update notification. Each pops to the
    tabs at once, the named tab in front and a slid over sidebar put away (a hidden tab shows Library), and none waits for back.
    With the Navigation page in front, hide a tab and see the shortcut list follow at once. Hold a notification permission
    request on API 33 until the shell has merged.
11. **Links.** `adb shell am start -a android.intent.action.VIEW -d 'boundless://series?ext=...&manga=...'` for every shape of section
    12.7, with the app killed and running, and with a tab hidden. A home screen shortcut per tab, and again after hiding a tab.
    **A link and a shortcut delivered with `SeriesDest` on top pop to `TabsDest`, or push, at once**: repeat `boundless://library`,
    `boundless://browse`, a History shortcut and `boundless://series?ext=...&manga=...` for another title with a series page open,
    and then with the Sources page open. The effect that performs them is hosted above the `NavHost` (12.4), and this is the
    check that proves it.
12. **The Apple simulators and the Mac.** The same walk, links and shortcuts with a screen pushed included; an iPad across 700 pt in
    Split View and Stage Manager (the swap, the paths kept), Command Backslash with a hardware keyboard, the sidebar docked at 1000 pt and collapsed, a pushed screen over the sidebar, Command digits and Command F on the Mac,
    `xcrun simctl openurl booted 'boundless://...'`, a quick action from the home screen, the Dock menu. Command comma opens
    Settings, Command R refreshes the Library and Search only while each is in front (not hidden, not under a pushed screen), the
    Cancel button and Escape end a selection, the collapsed iPad window has no bar (risk 21), and the repository catalog's Open
    Settings button lands on More from a catalog pushed from More and from Browse.
13. **Search.** Three sources, one slow and one failing: results appear as they land, the failure notice, recent searches, library
    suggestions, Command R, nothing saved in incognito.
14. **App Links and universal links.** After the owner adds the ids (risk 15): `adb shell pm get-app-links moe.boundless.kmp`, and an
    https link on the Mac and the iPhone.
