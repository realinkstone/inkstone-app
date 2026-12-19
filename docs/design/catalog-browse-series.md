# Catalog, browse and series

How a reader opens Sources, installs a source, browses it, searches it and opens a title's page, on Android, iPhone, iPad
and Mac. This is the design, the contracts that are already in the code, and the split of the work.

Reference: the Flutter app in `boundless-wt/onboarding`: `lib/screens/browse`, `lib/screens/settings/sources`,
`lib/state/extensions_store.dart`, `lib/widgets/catalog`, `lib/state/content_gating.dart` and the tests under `test`.
Decision records: [ADR 0011](../adr/0011-image-pipeline.md) (images) and [ADR 0012](../adr/0012-navigation.md)
(navigation, superseded by [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md): the shell described in section 9 is replaced, see [library-history.md](library-history.md) section 12). Rules this design obeys: [ARCHITECTURE.md](../../ARCHITECTURE.md), [ADR 0004](../adr/0004-state-and-presentation.md),
[ADR 0008](../adr/0008-performance.md), [ADR 0009](../adr/0009-design-system-and-liquid-glass.md) and
[ADR 0010](../adr/0010-javascript-source-engine.md). The engine this slice sits on is in
[source-engine.md](source-engine.md).

## 1. What is built and what is not

| Piece | State |
| --- | --- |
| Source engine, installer, stores, sessions, rate lanes, descrambler (`data/sources`) | Built and tested, see the engine design |
| `core/common`: `ScreenViewModel`, `NavRequest`, `IdSequence`, `UserMessage`, `ScreenError`, `AdaptiveGrid`, `NearEnd`, `runDetached` | Built, tested on the JVM |
| `core/model`: `SeriesRef`, `ChapterRef`, `SearchTag`, `MangaStatus`, `ContentAction`, `ContentSettings`, `ContentRules` | Built, tested on the JVM |
| `core/images`: `ImageRef`, `ImageRequest`, the resolver and descramble contracts, `ImageCacheKey`, `ImageSizeBuckets`, the callback bridge | Built, tested on the JVM. The real resolver is task `image-resolver` |
| `core/tracing`: `Tracer`, `TraceNames`, the silent default | Built, tested. The platform tracers are tasks `perf-runtime` and `apple-foundation` |
| `core/preferences`: the `ContentPreferences` and `ChapterListPreferences` contracts, and the pending launch report text of `AppPreferences` | The report text is built and tested. The content and chapter stores are task `content-settings`, contracts only until then |
| `data/content`: `AccountGate`, `ContentAccess` and their Koin module | Built, tested |
| `data/library`: the `ReadMarks` seam bound to nothing read | Built, tested |
| `data/sources`: `SourceClient.searchTags()` (default empty), `ResponseCacheInvalidator`, `LaunchUpdateSweep` with `LaunchReports` (what the silent update at launch changed, widened hosts keyed by source id with `WidenedHosts`, kept until dismissed), `InstalledSource.hasUpdateFrom`, a public `isValidRepoUrl` | Built and tested. `searchTags` for scripts is task `browse-vm` |
| `data/sources`: `sourcesDataModule` binds the real `HostPolicy` | Fixed here. It did not: only the integration tests listed the policy by hand, so the first engine an app loaded would have failed with a missing definition. `HostPolicyBoundTest` pins it |
| `data/testing`: fakes of every data contract the screens use, with gates that hold an installer or session call open (section 14) | Built, tested |
| `feature/sources` (home, catalog, settings), `feature/browse`, `feature/series`, `feature/settings` | State, event and destination types and the Koin modules are built. The state holders are skeletons that publish their start state; each task fills one in |
| `integration`: the Koin graph test of every screen | Built. The end to end flows are task `catalog-integration` |
| Compose and SwiftUI screens, navigation shells, image loaders | Not built. Tasks in section 16 |
| Macrobenchmark module, baseline profile, StrictMode, signposts | Not built. Tasks `benchmarks`, `perf-runtime`, `apple-foundation` |

The old single repository screen (`SourcesViewModel`, `SourcesUiState`, the Compose `SourcesRoute` and the SwiftUI
`SourcesView`) is left in place so both apps keep compiling until the new screens replace it. The task that replaces a
consumer removes it, and `catalog-integration` removes the shared classes last.

**Scope.** Sources, Browse, Series and a small Settings. Not in this slice: the library, history, downloads, the readers,
tracking, accounts, Cloudflare web views (the `WebViewHost` implementations), search across sources, genre rules and
Parental Controls. Where a later slice plugs in, there is a seam (section 10) bound to a harmless default.

## 2. Decisions at a glance

| Question | Decision |
| --- | --- |
| UI toolkits | Jetpack Compose and SwiftUI, thin layouts over shared Kotlin state holders (ADR 0001, 0004) |
| State holder | One `ScreenViewModel<UiState, Event>` per screen: `state: StateFlow`, `onEvent`. Nothing else crosses to the view |
| One shot results | Carried in the state: `navRequest: NavRequest<Destination>?` and `message: UserMessage?`, each cleared by a `NavHandled(id)` or `MessageShown(id)` event. Every screen that can show a notice has both, the series page included. No second flow reaches Swift |
| Text in state | Text a source or an error supplied, plus the English sentences a holder authors for a `UserMessage` and for `addRepoError`, and the "Chapter N" name of an unnamed chapter, which are not localized (a stated exception, section 4). Anything a view formats ("12 chapters", dates, "Continue") is a number, an enum or a timestamp the view formats with the platform's rules |
| Ids in keyed lists | Unique by construction: the first occurrence of a repeated id wins, before any sort, filter or merge (section 4) |
| Work that must finish | Installs, updates, removes and setting writes run in `NonCancellable`, so leaving a screen never stops one half way (section 5.1) |
| Tabs | Browse, Sources, Settings, as built. Superseded by [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md): Library, Browse, Search, History, More, with Sources a page under More ([library-history.md](library-history.md) section 12) |
| Android navigation | Navigation Compose 2.10 with type safe routes in one `NavHost`, one nested graph per tab, a Material 3 adaptive navigation suite (bottom bar, rail) (ADR 0012, superseded: one root graph, a bar or a docked sidebar by the shared chrome rule) |
| Apple navigation | `TabView` on iPhone only. `NavigationSplitView` with a sidebar on every iPad and Mac, which the system collapses at compact widths. One `NavigationStack` and one typed path per tab (ADR 0012, superseded: the style follows the shared chrome rule, so an iPad window under 700 pt shows the `TabView`) |
| Images | Bytes never pass through Kotlin. `core/images` carries the request, the cache key rule and the descramble contract. Android loads with Coil 3 on OkHttp, Apple with ImageIO downsampling over URLSession, NSCache and URLCache (ADR 0011) |
| Scrambled images | One explicit path: the loader fetches, hands the bytes to `ImageDescrambleGateway` on a background thread, then decodes. A plain image never takes it |
| Content gating | One class, `ContentRules`, used by every screen. Two floors no setting lifts: restricted is hidden until unlocked, mature is hidden until signed in. A locked restricted source is not opened at all |
| Paging | The source's cursor, one page in flight, stale answers dropped by generation, never more than 400 pages of a feed, a cap on blind auto loading, the next page asked for by one shared rule (`NearEnd`) |
| Grids | Max tile width, not min: 130 on phones, 180 from 600 wide, columns from the shared `AdaptiveGrid` rule so both platforms agree |
| Catalog size | A repository can list 5,000 sources, so the catalog is its own lazy screen with search; the Sources screen lists installed sources and repositories only |
| Build infra | `:benchmark` module and baseline profile (task `benchmarks`); Compose stability, StrictMode, R8 check, tracing (tasks `perf-runtime` and `apple-foundation`) |
| Work split | 17 tasks in 9 waves of at most two, each in its own git worktree |

## 3. Module layout

```
core/model        + SeriesRef, ChapterRef, SearchTag, MangaStatus, ContentAction, ContentSettings, ContentRules
core/common       + ScreenViewModel, NavRequest, IdSequence, UserMessage, ScreenError, AdaptiveGrid, NearEnd, runDetached
core/preferences  + ContentPreferences, ChapterListPreferences (contracts), AppPreferences.pendingLaunchReport, depends on core/model now
core/images       (new) ImageRef, ImageRequest, ImageRequestResolver, ImageDescrambleGateway, ImageCacheKey, ImageSizeBuckets,
                  ImageRequestBridge, imagesModule
core/tracing      (new) Tracer, TraceSpan, NoTracer, traced, TraceNames, tracingModule
core/testing      unchanged (fakes of core contracts)
data/sources      + images/ (resolver and gateway), http/ResponseCacheInvalidator, install/LaunchReports, runtime searchTags,
                  TracedSourceRuntime
data/content      (new) AccountGate, SignedOutAccountGate, ContentAccess, contentModule
data/library      (new) ReadMarks, ReadState, NoReadMarks, libraryModule: the seams the library slice fills
data/testing      (new) fakes of the data contracts and fixtures, tests only
feature/sources   + home/ catalog/ settings/ (new screens), the old single screen until catalog-integration
feature/browse    (new) BrowseHomeViewModel, SourceBrowseViewModel
feature/series    (new) SeriesViewModel
feature/settings  (new) SettingsViewModel
integration       (new) tests that need every layer, no production code
shared            Apple umbrella framework: ScreenHolder, Screens, entry points
androidApp        Compose app: ui/, sources/, browse/, series/, settings/, navigation/, perf/
benchmark         (new, task benchmarks) Macrobenchmark and baseline profile generator
apple/Shared/Sources   Bridge/, DesignSystem/, Images/, Navigation/, Perf/, Features/{Sources,Browse,Series,Settings}/
```

Dependencies point down, as always (ARCHITECTURE.md). The new edges:

- `core/images` uses `core/common` and `core/model`. `core/tracing` uses nothing.
- `data/content` uses `core/preferences`, `core/model`, `core/common`. `data/library` uses `core/model`, `core/common`.
  `data/sources` now also uses `core/preferences` (the restricted gate reads the unlock flag), `core/images` and
  `core/tracing` (the descramble span and the traced runtime). Data modules never use each other, with the one carve out of
  ARCHITECTURE.md: `data/testing`, below. `feature/sources` takes
  the kotlinx.serialization JSON library (library only, no plugin) because a multi select is stored as JSON text that the
  source's own script reads back.
- `feature/*` use `data/*`, `core/*`. A feature never uses another feature: a screen asks the navigation layer to open
  another one, by a `NavRequest` it carries in its state.
- `data/testing` is the one place a module above `core` holds test doubles, because the doubles stand for data contracts.
  It is the analogue of `core/testing` one layer up. Production code never depends on it, and only `commonTest` and
  `jvmTest` of feature modules and `integration` do.

Public API is what a state holder's file promises: the `UiState`, `Event` and `Destination` types, the view model class,
the Koin module value and the contracts above. Everything else is `internal`, and library modules keep `explicitApi()`.
The `UiState`, `Event` and `Destination` files are **frozen**: a task adds to them but does not change a signature another
task uses, because two UIs are written against them.

### Koin modules and their names

| Module value | Where | Listed by the app roots |
| --- | --- | --- |
| `tracingModule`, then the platform tracer module | `core/tracing`, `PerfSetup.tracerModule()`, `BoundlessApple.start(tracer:)` | after `commonModule`, platform tracer last |
| `imagesModule` | `core/images` | yes |
| `contentModule` | `data/content` | yes |
| `libraryModule` | `data/library` | yes |
| `sourcesDataModule` | `data/sources`, now also binds `ImageRequestResolver`, `ImageDescrambleGateway`, `ResponseCacheInvalidator` | yes |
| `sourcesFeatureModule`, `browseFeatureModule`, `seriesFeatureModule`, `settingsFeatureModule` | feature modules | yes |
| `jsModule`, `securityModule`, `webViewHostModule` | engine modules the roots never listed because no screen used the engine; they are listed now (engine design, section 20) | yes |

The state holders, `ImageRequestBridge` and `NoReadMarks` take data layer types that only Koin, in the same module, needs to
supply, so their constructors (and the `NoReadMarks` object) are `internal`, as `LaunchUpdateSweep`'s already is. The classes stay
public because Android names them in `koinViewModel<...>()` and the Apple umbrella names them in `Screens`; the Swift export
shrinks. A state holder with an argument is a Koin `factory` that takes the argument as a parameter: `RepoCatalogViewModel`
(`repoUrl: String`), `SourceSettingsViewModel` and `SourceBrowseViewModel` (`sourceId: String`), `SeriesViewModel`
(`SeriesRef`). Android asks `koinViewModel(parameters = { parametersOf(x) })` inside a destination, so the view model
lives as long as the back stack entry. Apple asks `Screens` in the umbrella framework.

## 4. Presentation conventions

```
View  -Event->  ScreenViewModel  -call->  data contract (SourceRuntime, SourceInstaller, ...)
View  <-UiState-  ScreenViewModel  <-Outcome-  data contract
View  <-state.navRequest / state.message-  ScreenViewModel      (cleared by NavHandled / MessageShown)
```

- **One state per screen**, published as a `StateFlow`. A change is one new immutable value, so a view crosses into Kotlin
  once per change (ADR 0008). Lists inside it are never mutated after publication.
- **Events are small data classes and objects.** Swift builds them directly (`SourceBrowseEventSelectFeed(feedId:)`).
- **No value classes, function types or nested generics in a state, event or destination, and no default arguments in an
  event or destination.** Swift builds events and cannot see defaults, and the framework export turns the rest into types that
  are painful to use. A state is built only in Kotlin, so its defaults are fine. `NavRequest<D>` is the one generic, and it is
  a data class of a number and a sealed interface.
- **Text fields keep their own text in the view** and send `Search(text)` or `SetText(key, value)` on submit or focus loss.
  The state echoes it for restoring only. A view that bound a text field to an asynchronous state would lose characters.
- **Work runs off the main thread.** A state holder does its parsing, filtering and mapping with
  `DispatcherProvider.default` and publishes on the main dispatcher. Nothing in `viewModelScope` blocks.
- **Text in state.** Text a source supplied (names, synopses) and text an error supplied (`ScreenError.message`) go to the
  view as written. A holder also authors English sentences for a `UserMessage` ("Installed Foo", "Updated Foo to the latest
  version.", the update summary, "New host access granted: ...", "Secure storage is locked...") and for `addRepoError`, and
  the fallback name "Chapter N" that `ChapterRow.title` and `ResumeAction.chapterTitle` carry for a chapter the source left
  unnamed (`SourceChapter.labelAt`). Those are **English and not localized**: a stated exception to the rule that a view owns its strings, because a message names
  data from several results at once and the Flutter app wrote them the same way. Making them localizable later means typed
  message kinds with arguments, and `UserMessage`, `SourcesHomeUiState.addRepoError` and the two chapter name fields are the only
  places that change.
  Every other string a view shows (labels, hints, empty states, the Sources notice) lives in the platform's resources.
- **Keyed lists have unique ids.** A lazy list or grid keys its items by the id the state gives (`mangaId`, a chapter `id`, a
  listing `id`, a feed `id`, a tag `id`, a field `key`). A source or a repository may repeat an id, Compose's `LazyColumn`
  throws `IllegalArgumentException` on a repeated key and SwiftUI's `ForEach` is undefined for one, so every holder removes
  the repeats **before** it builds the list: the first occurrence of an id wins, in the order the source or manifest gave,
  applied before any sorting, filtering or merging (`distinctBy { it.id }` keeps the first). Counts in the state
  (`chapters.total`, `totalListed`, `hiddenRestricted`) count the kept entries. Each holder has a test with a fixture that
  repeats an id.
- **Work that must finish is not cancelled with the screen.** `viewModelScope` is cancelled when a screen goes away. An
  install, an update, a remove and a setting write are multi step (a remove clears secrets first, then the rows), and a
  cancellation between two steps leaves a half done source. A holder therefore calls the installer, the sessions and the
  settings writes inside `withContext(NonCancellable)`, and checks that its scope is still active before it publishes the
  outcome, so a screen that is gone shows no message while the observed lists show the result.
- **Failures are `ScreenError`**: a message safe to show as written and an `ErrorKind` (network, http, parse, source, blocked,
  challenge, not found, storage, input). The view picks an icon from the kind. A `Challenge` carries the origin the engine
  already verified, which a later slice uses to offer a browser check; this slice only shows the message.
- **Tracing.** A state holder wraps its first load in a span from `TraceNames` (`screen.browse.firstPage` and so on).

### Swift specifics (framework export)

A Kotlin `List` reads in Swift as an `Array` copied on every access of the property, so a view reads a list **once per
`body`** into a local constant. A sealed interface is a protocol and its members are classes: `SourcesHomeEventTogglePinned`.
`ScreenHolder<S, E>` is generic in the umbrella framework. If the export of a sealed interface as a type argument does not
work in the installed Kotlin/Native, `apple-foundation` falls back to one thin holder class per screen and says so in its
report (risk 4).

## 5. Screens

For each screen: what it does, its state and events (the types are in the code, this is the behavior), what each platform
shows. All screens share the rules in section 4. "Gate" means `ContentRules` (section 7).

### 5.1 Sources (`SourcesHomeViewModel`)

**Does.** Lists the installed sources and the repositories the reader added. Adds and removes repositories, opens one's
catalog, checks one or all sources for updates, pins, moves, uninstalls, opens a source's settings. It is a page pushed from the
More tab ([ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md)), not a tab; a `boundless://addrepo` link opens it with the address in the add field.

**State.** `installed` (after the medium filter), `installedCount` (before it), `mediumFilter`, `repos`, `addRepoUrl`,
`addRepoError`, `updateCheck`, `launchReport`, `isLoaded`, `message`, `navRequest`.

**Rules.**
- `installed` is pinned first, then the reader's own order, from `InstalledSourceRepository.installed`. The filter is
  `MediumFilter.matches`. A source's `rating` is its effective rating (override else declared). `canMoveUp` and `canMoveDown`
  are computed inside the filtered list **and inside the source's pin group**: the list is pinned first, so `setOrder` cannot
  put an unpinned source above a pinned one and a swap across that boundary would silently do nothing. The first source of a
  group cannot move up and the last cannot move down, and a `Move` that would cross the boundary is ignored.
- `Move` swaps the source with its neighbor in the filtered list (same pin group), then writes the whole new order with
  `setOrder`, so a filter never reorders a source relative to one it cannot see.
- `AddRepo` trims and normalizes the address (`normalizeRepoUrl`), refuses an empty one or one that is not a URL with
  `addRepoError`, saves it with `deriveRepoName`, clears the field and opens that repository's catalog with one `navRequest`
  (`SourcesDestination.RepoCatalog(url)`), because the Flutter screen showed the listings of a repository the moment it was
  added and a reader who pasted an address wants to see what it offers. An address already saved only updates its name and
  opens its catalog the same way. `RemoveRepo` forgets the bookmark and leaves everything installed from it alone.
- `CheckForUpdate(id)` runs `SourceInstaller.checkForUpdate` and reports "Updated X" or "X is up to date" or the error as a
  `message`. `CheckForUpdates` runs the sweep once at a time (`updateCheck = Checking`) and reports the Dart summary:
  everything up to date, N updated, N could not be checked, and the sources whose update widened their allowed hosts by name.
- `RemoveSource(id)` calls `SourceInstaller.remove`; a `Storage` failure is a message ("Secure storage is locked...") and the
  source stays. Every installer call here (`checkForUpdate`, `checkForUpdates`, `remove`) runs inside
  `withContext(NonCancellable)` (section 4): leaving the screen mid way finishes the call and drops only the message.
- **The launch report.** `LaunchUpdateSweep` runs five seconds after launch and updates silently, so a source whose update
  widened its allowed hosts would otherwise be reported nowhere, and the manual check would then say "up to date".
  `LaunchReports.report` keeps what the sweep changed (sources updated, and the new hosts by source id, each with the
  source's name, so two sources that share a name stay two lines) in `AppPreferences` until the reader dismisses it; the
  holder maps it to `launchReport`, one `WidenedHostsItem(sourceId, sourceName, hosts)` per source, and
  `DismissLaunchReport` clears it. The card shows on the Sources screen whenever it is set, so it survives the app being
  closed before the screen was opened.
- Nothing fetches a repository here. Counting a repository's sources would parse up to 5,000 listings per repository on every
  visit; the catalog screen does that when it is opened.

**The notice.** The screen ends with the Flutter copy, unchanged: "Boundless ships no sources. You choose them, and ratings
come from each source.", with an info text that says sources are JavaScript extensions run in an on device sandbox with no
network access except through the app's request bridge, that what the reader adds and how they use it is their responsibility,
and that the Safe, Mature and Restricted ratings come from each source and are a guide, not a guarantee. The app ships empty
and the catalog is the reader's choice, so the notice is part of the screen on both platforms; it is view text, in the
platform's resources.

**Android.** A `LazyColumn` with keyed items in sections: the launch report card when `launchReport` is set (updated count, a
line per source with new host access, a Dismiss button), the medium filter as a `SingleChoiceSegmentedButtonRow`, installed
sources (icon, name, version, language, rating badge, pinned mark, overflow menu: pin, move up, move down, check for update,
settings, remove with a confirm dialog), a row "Check for updates", repositories (name, address, remove), an add field with
an Add button, and the notice. Empty states: none installed ("Add a repository below to browse and install sources"), none
matching the filter. Messages show in a snackbar. **Apple.** A `List` with the same sections, swipe actions (pin, remove),
`.onMove` is not used (order is by explicit move actions and context menu, so VoiceOver and keyboard work), toolbar button
"Check for Updates", the launch report as the first `Section` with a Dismiss button, a `Section` with a `TextField` and Add
button for repositories, and the notice as the last section footer. On iPad and Mac the list sits in the detail column of the
sidebar layout and uses the full width up to a readable maximum of 720.

### 5.2 Repository catalog (`RepoCatalogViewModel`)

**Does.** Fetches one repository's manifest, shows its sources with their installed state, searches them, installs or
updates one.

**State.** `repoUrl`, `repoName`, `phase` (loading, ready, failed), `rows`, `totalListed`, `hiddenRestricted`, `query`,
`mediumFilter`, `error`, `message`.

**Rules.**
- On open and on `Refresh` it calls `SourceCatalogRepository.fetchSources(repoUrl)`; the parse and the mapping to rows run on
  `DispatcherProvider.default`. Opening a repository is traced as `screen.repoCatalog.load`.
- **Unique ids.** A manifest can list one id twice. The listings are taken in manifest order and `distinctBy { it.id }` runs
  first: the first listing of an id wins and the later ones are dropped, before `visible`, the sort and the search. The lazy
  list is keyed by `id` safely, and `totalListed` and `hiddenRestricted` count the kept listings.
- The listing is made visible by `ContentSettings.effectiveShowAdultSources` (`List<SourceListing>.visible`), sorted safe
  first then A to Z (`sortedForBrowsing`). `hiddenRestricted` counts what the gate removed, so the empty state can say where to
  unlock them. This is the soft filter; the hard lock is in `SourceInstaller.install` (section 7).
- The search matches name, description and capabilities, ignoring case, and combines with the medium filter. It runs on every
  `QueryChanged` over the already mapped rows, with the latest query winning.
- A row's status comes from the installed list, observed: not installed; installed (with the version); update available when
  `InstalledSource.hasUpdateFrom(listing)` holds (versions differ, or the digest differs, or the installed copy has none; the
  installer uses the same function); installing while its install
  runs. Installed state updates live when an install finishes. `Install(id)` installs a new source or updates an installed
  one; a failure is a `message` with the engine's text, never a thrown error.
- A failed manifest is `phase = Failed` with a `ScreenError`; the rows are cleared. `Refresh` retries. The message for a
  repository that lists nothing differs from one whose every source is hidden by the gate.

**Android.** A `LazyColumn` (keyed by source id, `contentType` "listing") under a top bar with a search field and a medium
filter; a row is icon, name, version, rating badge, two lines of description and a trailing button: Install, Update, a check
mark with the version, or a progress indicator. On a width of 840 dp or more the list is capped to a centered column of 720.
When the gate hid every listing the hint carries an Open Settings action: `onOpenSettings`, a parameter of `RepoCatalogRoute`
that the shell maps to the More tab (Settings was renamed More).
**Apple.** A `List` with `.searchable`, a `Picker` for the medium filter in the toolbar, rows with the same content and a
`Button` whose label is the status; `.refreshable` refetches. The hint's Open Settings button calls `showTab(.settings)` on
`NavigationModel` (every path cleared, then More selected), because the catalog is a page pushed from More or Browse.

### 5.3 Source settings (`SourceSettingsViewModel`)

**Does.** Edits a source: the fields it declares (secure ones through the `SecretStore`), the switches every source has, its
login, and uninstalling.

**State.** `phase`, `header`, `groups` of `SettingsFieldUi`, `enabled`, `alwaysIncognito`, `ratingOverride`, `allowAllHosts`,
`declaredHosts`, `account`, `isRemoving`, `message`, `navRequest`.

**Rules.**
- The groups come from `SettingsField.groupedBySection()` over the installed source's schema. Values come from
  `SourceSettingsRepository.observe`, so a change made elsewhere shows. The port of `readToggleSetting` and
  `readMultiSelectSetting`: a missing toggle value is the declared default else false; a multi select is a JSON array of
  strings, a missing value is the declared default else empty, and a corrupted one is empty and never throws.
- **Unique keys.** A schema can declare one key twice. The fields are taken in the order declared and the first occurrence
  of a key wins, across sections and before the grouping, so the keyed list and a `SetText(key, ...)` event are never
  ambiguous.
- **A secure text field never puts its value in the state.** It shows `isSet` and an empty value, so its box is empty
  every time the screen opens and a view cannot tell an untouched box from an emptied one. The commit rule is therefore
  explicit, and it is one shared function so both platforms agree: `SettingsFieldUi.Text.textToCommit(typed)` returns the
  text to send as `SetText(key, ...)` or null for nothing. A secure field commits on done or focus loss **only when the typed
  text is non empty**: focusing a saved password and leaving it again must not wipe it. A plain field commits only text that
  differs from `value`. The one way to remove a saved secret is an explicit action: while `isSet` the field shows "A value is
  saved" and a "Remove saved value" button, which sends `SetText(key, "")`. After sending a typed secret the view empties its
  box. The store keeps the row of an empty value, because an empty value is a value and not a removal (`SecretStore.put`,
  `SqlSourceSettingsRepository`), so `observe` still returns the key with an empty value. The holder therefore defines
  `isSet` as "the stored value is non empty": after the action the field reads as not set, and a source that reads the
  setting gets the empty string. This is stricter than the Dart screen, which loaded the secret into a text controller.
- Every write is `SourceInstaller.setSetting`, because a setting is a snapshot per engine load and the installer drops and
  reloads the engine. **The holder ignores a `SetText` equal to the stored text** (a missing row counts as the empty
  text), for plain and secure fields alike: no installer call, so a blur that changed nothing never reloads the source.
  Text fields commit on submit or focus loss only (`SetText`), toggles, selects and multi selects at once. A refused write
  is a `message` and the field keeps what it had (a secure field keeps its set or not set mark).
- The switches (`SetEnabled`, `SetAlwaysIncognito`, `SetAllowAllHosts`, `SetRatingOverride`) go to
  `InstalledSourceRepository`. A rating override raises or relabels (section 7); the screen explains it in one sentence.
- The account row appears when the source has an http or https website. `canLogIn` is true only when the web view registry
  holds a real host (`WebViewHostRegistry.host !== NoWebViewHost`), so until the web view slice the row shows "Logged in" or
  nothing and offers no button that cannot work. `LogIn` calls `SourceSessions.logIn`; `Storage` failure is a message that says
  the login will not survive a relaunch. `ClearSavedLogin` calls `forget`. `account.busy` is true while either runs.
- `Remove` calls `SourceInstaller.remove` inside `withContext(NonCancellable)` (it clears secrets first, then the rows, and
  must not stop between them). On success it sets `phase = Removed` and a `Close` navigation request. If the
  source disappears from the installed list for any other reason the phase is `Removed` too, so the view leaves.

**Android.** A `LazyColumn` of cards: header card (icon, name, version, language, description), one card per group with its
fields (`Switch`, a row of `FilterChip`s for a select, a `OutlinedTextField` with a password transformation for a secure
one, with "A value is saved" and a "Remove saved value" button under it while `isSet`), Behavior (enabled, always incognito),
Account, Content Rating (a `SingleChoiceSegmentedButtonRow`: Default, Safe, Mature, Unrestricted), Network (allow all hosts
in the error color with the declared hosts under it), and a destructive Remove with a confirm dialog. **Apple.** A `Form`
with the same sections (a `SecureField` carries the same "A value is saved" note and "Remove saved value" button); on iPad
and Mac the form is capped to a readable width.

### 5.4 Browse (`BrowseHomeViewModel`)

**Does.** Lists the installed, enabled sources to pick from.

**State.** `sources`, `isLoaded`, `navRequest`.

**Rules.** A source is listed when it is enabled, in the Sources order (pinned first). `locked` is
`ContentRules.isSourceLocked`: the source declares itself restricted, or the reader raised it to restricted, and restricted
content is locked. A locked source still appears, with a lock; opening it does not load anything (section 5.5). No source
installed is the empty state "Install a source in Sources", whose action opens the Sources page, which is now pushed from More and
no longer a tab. On Android the screen calls `onOpenSources`, a parameter of `BrowseRoute` that the shell maps to a push of the
Sources route; on Apple the button pushes it too.

**Android.** A `LazyVerticalGrid` of source tiles with `AdaptiveGridCells` (icon, name, language, medium and rating badges).
**Apple.** A `LazyVGrid` of the same tiles.

### 5.5 Source browse (`SourceBrowseViewModel`)

**Does.** Shows one source's feeds as a paged cover grid, searches the source, filters by the genres it declares, opens a
title.

**State.** `availability`, `source`, `feeds` and `selectedFeedId`, `showMediumToggle` and `medium`, `query`, `tags`, `items`,
`paging`, `emptyReason`, `error`, `navRequest`.

**Availability.** `Loading` until the installed list is read. `NotInstalled`, `Disabled` and `Locked` are full screen
explanations and **no request is sent to the source** in any of them; their only action is back (a locked source cannot be
unlocked from this screen and a disabled one is not listed in Browse, so nothing here opens the source's settings). `Ready`
otherwise.

**Re-emission.** `InstalledSourceRepository.installed` also emits on a pin toggle, a setting change, a move and the silent
launch update. The holder reduces each emission to the facts the screen uses (availability, the source's name and medium,
its rating floor, `pinnedFeedIds`) and acts only on a fact that changed: availability turning to not installed, disabled or
locked cancels the page in flight and clears the grid, and turning `Ready` again starts at the first page; new
`pinnedFeedIds` reorder the chips and keep the selected feed; a new rating floor re-applies the gate to the loaded titles.
Any other emission changes nothing: paging, the selected feed, the loaded titles and the scroll position stay.

**Feeds.** The client's `feeds` are the chips; a feed id the source repeats keeps its first entry only (section 4). Pinned feed ids (`InstalledSource.pinnedFeedIds`, most recently pinned first)
lead the row, the rest keep the source's order; the first chip is selected on open, so a pinned feed opens first.
`TogglePinFeed` calls `toggleFeedPinned` and the chips reorder. A source that declares no feed shows no chip row and browses
the implicit feed `recent` (`SourceSearchQuery.DEFAULT_FEED`).

**A search and a tag filter both use the default feed.** While `query` is not empty or a tag is chosen,
`SourceBrowseUiState.showsFeedRow` is false (one shared rule, so both platforms hide the row at the same moment) and the
request carries the default feed. The Dart search did that for text, and Inkstone's request shape documents `feed` as
"browse only", so a source is free to ignore `includedTags` on any feed but the default one. Choosing tags with no search
text is therefore a filtered browse of the default feed, not of the selected one. The selected feed is kept and comes back
when the search and the tags are cleared.

**Medium.** `showMediumToggle` is true for a source whose medium is `Both`; `medium` then goes into the query (comics or
novel). For any other source the query carries no medium. `SelectMedium` is honored only on such a source and only for
`Comics` or `Novel`: `SelectMedium(Both)`, which the event type allows but no view sends (`Both` is what a source is, not a
choice the reader makes), is ignored, and so is any `SelectMedium` on a source whose toggle is hidden.

**Search and filter.** `Search(text)` trims the text; empty clears the search and goes back to the selected feed, unless a tag
is still chosen (then the default feed stays, as above). `LoadTags`
fetches `SourceClient.searchTags()` the first time and caches it for the screen. A source that declares none makes the status
`Unavailable`, and that answer is remembered. A failed call makes it `Failed`, which is **not** remembered: the data layer's
`DeclaredTags.load()` returns the failure (its lenient `get()`, which turns a failure into an empty list, stays for
`similarTo`), so Retry in the sheet, or opening it again, asks again. The filter button shows while the status is not
`Unavailable` (`TagFilterState.showsFilterButton`): the tags load only when the reader first opens the sheet, so the button
cannot wait for them to exist, and it goes away once the source is known to declare none. The sheet shows progress while
`Loading`, the chips when `Ready`, "This source has no filters" when `Unavailable` and the failure with Retry when `Failed`.
A tag id the source repeats keeps its first entry only. The tags map from the
source's `getSearchTags` entries: an entry without an id is skipped, and its label is `label`, else `name`, else the id
itself, so a tag the source forgot to name still filters and shows its id. `ToggleTag` and `ClearTags` change
`selectedIds`, which go in `includedTagIds`. Some individual sources read only the first selected tag (Inkstone's `dreame`
reads `includedTags[0]`, though the request shape allows several), so the filter sheet says "This source may use only the
first one" whenever more than one is chosen. A change of feed, medium, search or tags starts again from the first page.

**Items.** `TitleCard`: `mangaId` (the stable key), `title`, `cover` (an `ImageRef` with the cover's headers and the source
id), `coverBlurred`, `chapterCount`, `status` (`parseMangaStatus(status, fallbackCompleted = completed)`), `rating`. A title
whose gate action is `Hide` is not in `items`. `Blur` sets `coverBlurred` until `RevealCover(mangaId)`, which lasts for the
screen. The cards of a page are mapped when the page arrives; all of them are mapped again only when the rules change.

**Paging** is section 6. **Errors.** A failed first page with no items is a full screen `ScreenError` with Retry
(`ContinueLoading`); a failed later page is a footer with the message and Retry above the kept items. `emptyReason` is
`NoResults` (the source answered nothing) or `AllHidden` (items loaded and the gate hides all of them).

**Android.** A `Scaffold` with a top bar (source name, search icon that opens a search field, filter icon while `tags.showsFilterButton`), a
`LazyRow` of `FilterChip`s for the feeds while `showsFeedRow` (long press pins), a `SingleChoiceSegmentedButtonRow` for the medium, and a
`LazyVerticalGrid` with `AdaptiveGridCells(maxTile = 130 or 180, scaled by the cover size setting later)`, `key = mangaId`,
`contentType = "title"`, a full width footer item, `PullToRefreshBox`. A snapshot flow keyed on the **pair**
`(lastVisibleIndex, state.items.size)` sends `LoadMore` when `NearEnd.isNearEnd` holds (within 12 items of the end), so it
asks again when a page adds few titles or a request was ignored and the index did not move, and it also fires when the first
page does not fill the window. The count is the number of cards, not the grid's total, which includes the footer. Tapping a
blurred cover sends `RevealCover`, tapping a revealed one `OpenTitle`. The tag filter is a `ModalBottomSheet` of
`FilterChip`s. **Apple.** A `ScrollView` with a `LazyVGrid`, `.searchable` with `.onSubmit(of: .search)`, `.refreshable`,
feed chips, while `showsFeedRow`, in a `.safeAreaInset(edge: .top)` strip so the system bar glass sits over the content, a
toolbar filter button while `tags.showsFilterButton` (popover on iPad and Mac, sheet on iPhone), a cell that appears evaluates
`NearEnd.isNearEnd(index, cardCount)` with the current count and sends `LoadMore` when it holds, Command R refreshes and
Command F focuses the search field on Mac.

### 5.6 Series (`SeriesViewModel`)

**Does.** Shows a title's details and its chapters.

**State.** `phase`, `header`, `synopsisExpanded`, `chapters` (`ChapterListState`), `filters`, `resume`, `isRefreshing`, `error`,
`message`, `navRequest`.

**Load.** Opened with a `SeriesRef`. If the source is not installed, is disabled or is locked, the phase is
`SourceUnavailable` and nothing is requested. Otherwise the details and the chapters are requested **concurrently**; the
page is `Ready` when the details arrive, whatever the chapters are doing, so a slow chapter list never hides the title. The
gate runs on the details (`ContentRules.actionFor(source, details.contentRating)`): `Hide` makes the phase `Blocked` and
drops everything fetched; `Blur` sets `coverBlurred`. Details that fail with no header kept are `Failed` with Retry and
`error`. A failed refresh over a shown page keeps the page and sets `message` instead (an error `UserMessage` with the
failure's text, shown once by the view and cleared by `MessageShown(id)`, the same rule as every other screen, so a rotation
never shows it twice and the two platforms cannot invent a banner on one and a snackbar on the other). `error` is only the
full screen failure. The installed list is watched as in section 5.5: only an availability change moves the phase to
`SourceUnavailable`, and a new rating floor re-applies the gate to the details already held, with no request; a pin, a
setting write or the silent launch update reloads nothing.

**Header.** Title, cover, author, synopsis, tags, status, publisher, the title's maturity rating, the source's own score, the
source's name and medium. Every field a source leaves out is null or empty and the view shows nothing for it.

**Chapters.** The list is built off the main thread from `SourceClient.chapters`, the read state from `ReadMarks.observe`, the
filters from `ChapterListPreferences` and the screen's own search and group:
- Unique ids: the chapters are taken in the order the source gave and `distinctBy { it.id }` runs first (the first chapter of
  an id wins), before the order, the filters and the merge. `total` counts the kept chapters. Read marks and dates are matched
  by id, so a dropped repeat carries nothing.
- Order: ascending is a **stable** sort by number (ties keep the source's order); newest first is that list reversed. A novel
  keeps the order the source gave and `canSort` is false. "Novel" is `(details.medium ?: source.medium) == Novel`, the Dart
  `_isNovelMedium`: a title's own medium wins, so a source that declares `Both` decides per title.
- Filters, in this order: group (`scanlator`), query (matches the name ignoring case or the exact number text, so "1" does not
  match 12), hide read (read chapters before the resume chapter in reading order are dropped; the resume chapter and
  everything unread stay), merge duplicates (one chapter per number: the last in reading order wins, number 0 is never
  merged, the resume chapter represents its own group, and a chosen group makes its own copy win).
  **The resume chapter** of these two filters is the chapter `ResumeAction` points at, Start fallback included. With no
  reading history that is the chapter with the lowest number (Dart `_resumeTarget` returns the first chapter then), so nothing
  sits before it and hide read drops nothing. The Dart branch with no resume target at all, where every read chapter goes,
  is reached only for an empty list, where there is nothing to drop; the pure filter keeps it because its Dart tests pin it.
  `hasDuplicates` says whether merging would remove anything; `scanlators` lists groups by chapter count, blanks ignored.
  The Dart `chapter_list_filter.dart` and its tests are the specification. Downloaded only and whole number merging wait for
  the downloads slice.
- **Clear filters.** The empty list ("No chapters match") offers a button that sends `ClearChapterFilters`. It empties the
  search text and the group and leaves the saved hide read and merge switches alone, as the Dart session's `clear()` did. That
  is enough: hide read always keeps the resume chapter and merging always keeps one chapter per number, so only the search
  or the group can empty the list.
- A chapter named like `Title (Locked, unlocks in 5h 3m)` is split by `splitLockedChapterTitle`: `title` is the clean name,
  `lockedCountdown` the source's own text.
- Dates: a source may send release dates after the list. After the list shows, the holder calls `chapterDates` in rounds
  (at most 80) while the screen is open, merges what arrives (a fresh list keeps the dates an earlier copy had), and sets
  `isFillingDates` meanwhile. A failure stops the rounds silently.

**Resume.** `ReadMarks` gives `resumeChapterId` and the read ids. A resume id that is in the list is "Continue" at that
chapter; with none, or one that is not in the list, it is "Start reading" at the chapter with the lowest number (the first of
them in the source's order on a tie). `OpenChapter` and `Resume` set a `navRequest` carrying `OpenChapter(ChapterRef)`. **The
reader slice handles that request; until it exists the apps accept it and do nothing**, which is the seam.

**Refresh.** Pull to refresh calls `ResponseCacheInvalidator.invalidateAll()` first, so the source is asked again instead of
served from the 90 second cache, then reloads details and chapters while keeping what is on screen.

**Android.** Below 840 dp a `LazyColumn`: header, synopsis (collapsed to four lines with a toggle), the Continue button, a
sticky "Chapters" header with the count, a search action and a filter sheet, then the rows (`key = id`, `contentType =
"chapter"`). From 840 dp two panes side by side (details left, chapters right), each scrolling alone, with the chapter scroll
position kept across a fold or an unfold by hoisting the `LazyListState`. A chapter row: title, number, volume, group, date
(formatted with `DateUtils.getRelativeTimeSpanString` up to a week, then the locale date), a read mark, a lock with the
countdown. Group chips show only with two or more groups, the merge switch only when `hasDuplicates`, the sort switch only
when `canSort`. **Apple.** A `ScrollView` with `LazyVStack(pinnedViews: [.sectionHeaders])` on iPhone; `HStack` of two panes
when the horizontal size class is regular and the width is at least 840; the same row content; a `Menu` for sort and filters.

### 5.7 Settings (`SettingsViewModel`)

**Does.** The two groups of settings this slice has.

**Content.** For each of unknown, mature and restricted: Show, Blur or Hide, as saved in `ContentPreferences`. The two
floors are shown, not hidden: `matureLocked` and `restrictedLocked` disable the picker and say why ("Sign in to change",
"Restricted content is locked"), because the saved value is not what is in force. "Show restricted sources in repositories"
is `showAdultSources`, enabled only when `canShowAdultSources` (restricted content is unlocked). Nothing in this slice
unlocks restricted content (the account slice does), so on a fresh install the restricted picker and the adult sources
switch are shown disabled.

**Sources.** "Update sources on launch" is `AppPreferences.autoUpdateSourcesOnLaunch`. "Clear saved logins and browser data"
calls `SourceSessions.forgetAll` after a confirm; `isClearingLogins` is true meanwhile and a `Storage` failure is a message.
The launch sweep (`LaunchUpdateSweep` in `data/sources`) is started by both app roots five seconds after launch, on a background
scope, and runs only while this switch is on.

**Android.** A `LazyColumn` of section cards with segmented buttons and switches. **Apple.** A `Form`.

## 6. Paging and caching rules

### 6.1 The feed pager (`SourceBrowseViewModel`)

Private state of one screen: `generation`, the loaded titles as slim records (`LoadedTitle`: id, title, cover URL and
headers, content rating, status text, completed flag, chapter count), `seenIds`, `nextMetadata`, `isLast`, `pagesLoaded`,
`consecutiveEmptyPages`, `barrenPages`, `lastFailureAt`, `inFlight`. Only the cards and the `PagingState` are published.

| Rule | Value | Source |
| --- | --- | --- |
| A page is the source's own; the cursor is `SourceSearchPage.metadata`, handed back untouched | | Dart |
| One page in flight at a time; `LoadMore` while one runs, or after the end, does nothing | | Dart |
| A reset (feed, medium, search, tags, refresh) cancels the page in flight and bumps `generation`; an answer that comes back under an older generation is dropped | | Dart |
| `seenIds` filters repeats: only new ids are added | | Dart |
| The end: no cursor, or a page whose results were all seen already (the source ignores its cursor), or 400 pages | 400 | Dart |
| An empty page with a cursor, while nothing has been loaded: load the next one automatically, at most 5 in a row | 5 | Dart |
| A barren page is one that added no title the gate shows. While no title is shown, loading continues by itself; after 3 barren pages in a row it stops and `autoFillStopped` is set | 3 | Dart |
| After a failure a scroll triggered `LoadMore` is ignored for 4 seconds (injected `Clock`); `ContinueLoading` is always allowed | 4 s | Dart |
| `ContinueLoading` after `autoFillStopped` clears `barrenPages` and loads one page | | Dart |
| A change of the content rules recomputes the cards from the raw titles; if none is shown any more and more pages exist, loading continues (barren count reset) | | Dart |
| The first page of a feed is requested with the response cache; `Refresh` empties it first | 90 s cache | Dart |

The Dart letter index for A to Z feeds (`LetterGrid`, `isAlphaFeed`) is not built (section 17).

**Memory and 10,000 titles.** A feed of 10,000 titles is 500 pages of 20, so the cap of 400 pages bounds it at about 8,000
titles. The pager keeps a slim `LoadedTitle` per title, not the whole `SourceManga`, because the cards are recomputed from
these records when the content rules change and 8,000 full models would hold their synopses, tags and authors for nothing.
The cards carry even less. The pager is an internal class in `paging/` with the title to card mapping as a constructor
argument, so a test can count mapping calls.

**Cost of a page.** Mapping is O(page): only the new page becomes cards, and a rules change is the only thing that maps them
all again. Publishing is O(feed) in references: `items` is an immutable `List<TitleCard>`, so each page builds a new list that
copies up to 8,000 references (about 64 KB, once per page, on the default dispatcher), and the Swift bridge copies the list
again on every `body` that reads it. Both are accepted at the cap: a page arrives at most every few hundred milliseconds of
scrolling and copying 8,000 references takes far less than a millisecond on the JVM. The Swift copy is measured (section 12);
if a `body` takes more than 4 ms on the 400 page fixture, the fix is a chunked state (one immutable list per 100 cards, each
replaced only when it changes, so Swift bridges only the changed chunk), a change of the frozen `SourceBrowseUiState` that
goes through the orchestrator. The views are lazy, so only the visible cells exist; an image per cell is downsampled to the
cell (section 8). Nothing loads a page the reader has not scrolled toward, except the bounded auto loading above.

### 6.2 Caches

| Cache | Where | Size and lifetime | Cleared by |
| --- | --- | --- | --- |
| Source response cache | `data/sources`, memory | 90 s, 200 entries, 8 MB | `ResponseCacheInvalidator` on pull to refresh |
| Engine per source | `SourceRuntime` | 6 loaded, least recently used closed | invalidation on update, setting or removal |
| Cover memory cache | Coil `MemoryCache` / `NSCache` | Android 15 percent of the app's memory class capped at 96 MB; Apple 15 percent of physical memory capped at 128 MB | trimmed by Coil on `onTrimMemory`, emptied on an Apple memory warning; not part of the 50 MB figure (section 12) |
| Cover disk cache | Coil `DiskCache` / `URLCache` | 128 MB on Android, 256 MB on Apple, least recently used | decode failure of an entry; "Clear saved logins" does not clear covers |
| Repository manifest | none | refetched on open and refresh | |
| Installed list, settings | SQLite, observed flows | | |

Nothing in this slice adds a table, so there is no new SQL and no new query plan test. The installed list, the saved
repositories and the settings use the queries and the `EXPLAIN QUERY PLAN` tests that already exist
(`InstalledSourceQueryPlanTest`). A later slice that adds SQL adds its plan test the same way.

## 7. Content gating

One class decides: `ContentRules(settings, signedIn)` in `core/model`, fed by `ContentAccess.rules` (preferences and the
account gate). Every state holder collects the flow while it is open, so a rule changed in Settings applies to the grid
underneath at once.

| Decision | Rule |
| --- | --- |
| Action for a title | `actionFor(declared, floor)`: the declared rating raised by the source override's floor (`raisedContentRating`), none after that means Show, else the saved action for that rating after the floors |
| Restricted floor | A restricted title is Hide until `unrestrictedUnlocked`, whatever is saved |
| Mature floor | A mature title is Hide until the reader is signed in, whatever is saved. Until the account slice binds a real `AccountGate` nobody is signed in, which is what the Flutter app does on a fresh install, so mature titles are hidden |
| Genre rating | A title is rated by its own genres (`contentRatingFromGenres`, where `JsonSourceMapper` makes `SourceManga.contentRating`): restricted for a label that names adult content, mature for a suggestive one, raised over the `ageRating` the source sent and never lowering it. A label counts only whole ("Young Adult" and "Adult Cast" do not), after case and spacing, in the languages the catalog covers. A source that sends no genre for a title leaves it unrated: nothing rates a title by its source, so a source declared adult is locked until restricted content is unlocked and its unrated titles then show as the reader's unknown action says. The rating is saved with a library title when it is added, so a Library card follows the genres the title had then |
| Source override | A rating override raises every title of the source to that rating (`InstalledSource.ratingFloor`); an override below the declared rating is a badge only and lifts nothing |
| Defaults | unknown Show, mature Blur, restricted Hide |
| Catalog listing | `ContentSettings.effectiveShowAdultSources` = chosen AND unlocked decides whether restricted listings are shown |
| Install | `SourceInstaller.install` refuses a restricted listing with `Blocked` unless `RestrictedContentGate.isUnlocked()`. The real gate (`PreferenceRestrictedContentGate`, task `content-settings`) reads the same `unrestrictedUnlocked` flag as the rules, so the two cannot disagree |
| Open | `ContentRules.isSourceLocked`: a source that declares itself restricted, or that the reader raised to restricted, is not browsed and its series pages are not loaded while locked |
| Series page | The details are gated like a card; a hidden title is `Blocked`, nothing of it is shown and no chapter is requested |
| Genre rules, Parental Controls, per title overrides, similar tag matching | Not in this slice. `ContentRules.actionFor` is the one place they join later |

The restricted unlock has no UI in this slice, so `PreferenceRestrictedContentGate` always answers locked in practice: the
code path exists and is tested, and it opens when the account slice sets the flag.

## 8. Images

The full decision is [ADR 0011](../adr/0011-image-pipeline.md). In short:

```
UiState holds ImageRef(url, sourceId, headers, scrambled)         cheap, immutable, stable to Compose
   |
   v   at load time, off the main thread
ImageRequestResolver.resolve(ref) -> ImageRequest(url, headers, descramble, cacheKey)
   |        data/sources: declared headers, credential headers only for hosts the source may reach, the live
   |        session's Cookie and User-Agent for the IMAGE's origin only when the source may reach it, device agent last
   v
Android: Coil Interceptor rewrites the request, OkHttp fetches, DiskCache and MemoryCache, size constrained decode
Apple:   URLSession + URLCache fetch, ImageIO thumbnail decode at the cell size, NSCache
   |
   +-> request.descramble: fetch bytes -> ImageDescrambleGateway (Kotlin, default dispatcher) -> decode
```

- **Contract** (`core/images`): `ImageRef`, `ImageRequest`, `ImageRequestResolver`, `ImageDescrambleGateway`, `ImageCacheKey`
  (`img1|<sourceId>|<normalized url>|<p or s>`, with `@<bucket>` added for a size), `ImageSizeBuckets` (64 to 4096 ladder,
  rounding up), `ImageRequestBridge` (the same two contracts as callbacks for Swift).
- **The key never includes headers.** A solved security check changes how a picture is fetched, not which picture it is.
- **Known headers.** The engine already folds the headers that worked for an image's origin into `SourceManga.headers` and
  `ChapterContent.headers` when it maps a result, so `ImageRef.headers` carries them. The resolver adds what changes after
  the mapping: the saved session of the image's origin. **The allowlist governs it, as it governs declared credentials:** the
  session is attached only when the reference names a source and `HostPolicy.checkAddress` allows the image's host for it
  (which honors `allowAllHosts` and an empty hosts list). A reference with no source, or a host the source may not reach, gets
  no session `Cookie` and no session `User-Agent`. That is the bar the engine holds for its own requests, and without it a
  source could put a cover URL on a site it may not reach and have the app send the reader's saved login there.
- **Single frame.** Animated formats show their first frame on both platforms (the Dart app did the same): no animated
  decoder is registered in Coil, and ImageIO's thumbnail index 0 is used on Apple.
- **Decode failure** evicts that entry from the disk cache (a network failure keeps it), as the Dart widget did.
- **Size constrained requests.** The view asks for the size it draws: Android through Coil's size resolver on the cell,
  Apple through the cell's measured size times the display scale. The memory cache key carries the size bucket.
- **Off the main thread.** Resolution, fetch, decode and descramble never run on it; a view only receives a finished
  bitmap or `CGImage`.

The **descramble path** is the single place picture bytes enter Kotlin (ADR 0010 and 0011). Today no title the screens show
is marked `scrambled` (a source's `getChapterDetails` page flag arrives with the reader slice), so the path is built and
tested now and used later, and `ImageRef.scrambled` is the only switch.

## 9. Navigation graph and adaptive behavior

**Superseded.** This section describes the shell the catalog tasks built: three tabs, a nested graph per tab, a bar or a rail by
size class. [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md) replaced it with the Flutter navigation, and [library-history.md](library-history.md) section 12 is the current design: five tabs (Library,
Browse, Search, History, More), the Sources, repository catalog and source settings pages reached from More, one root graph with
every pushed screen over the shell, the sidebar rule, back, links and shortcuts. What follows is kept as the record of what was
built and what the Sources, Browse and Settings screens were designed against. The decision then was
[ADR 0012](../adr/0012-navigation.md). The graph:

```
Browse tab                    Sources tab                      Settings tab
  BrowseRoute                   SourcesRoute                     SettingsRoute
    -> SourceBrowseRoute(id)      -> RepoCatalogRoute(url)
         -> SeriesRoute(ref)      -> SourceSettingsRoute(id)
              -> (OpenChapter: nowhere yet)
```

| Class | Android | Apple |
| --- | --- | --- |
| Compact width (phones, folded foldable) | Bottom `NavigationBar`, single pane | An iPhone: `TabView`, `NavigationStack` per tab. An iPad or Mac window this narrow (Split View, Slide Over, a narrow Stage Manager window): the same `NavigationSplitView` as at any other width, which the system collapses into a stack with a sidebar button |
| Medium (600 to 839 dp: tablets portrait, unfolded foldables, large phones in landscape) | `NavigationRail`, single pane, grid up to 180 per tile | `NavigationSplitView` on every iPad and Mac: sidebar and a detail `NavigationStack`. An iPhone keeps the `TabView` in every orientation: a Plus or a Max reports a regular size class in landscape, so the shell decides by idiom (phone, pad, Mac), never by size class alone |
| Expanded (840 dp and up) | `NavigationRail`, two pane series page | The same split view; the series page has two panes from a regular size class and 840 pt of width on any device, so a Max in landscape gets the two panes and keeps its tab bar |
| Mac | n/a | The same split view in a resizable window with a minimum of 480 by 400, toolbar and menu commands |

- **The window decides, not the device.** Android reads `currentWindowAdaptiveInfo()` and never a device type, so the Honor
  foldable changes layout when it unfolds. The activity handles `orientation|screenSize|smallestScreenSize|screenLayout|
  keyboardHidden` itself, so a fold does not recreate it and reload a screen. Apple reads the size class and the measured
  width.
- **Grids** take their column count from `AdaptiveGrid.columnCount(width, maxTile, spacing)` with `maxTile` from
  `AdaptiveGrid.maxTileWidth(windowWidth)`; the tile is at most 130 on phones and 180 from 600. Both platforms call the one
  rule, so the same width gives the same columns.
- **Back.** Android: system back pops within the tab, then leaves the tab to the start destination, then the app (the
  standard multiple back stack behavior). Apple: the navigation stack's back and the edge swipe.
- **Selection.** Reselecting the current tab pops its stack to the root on both platforms.
- **State survives** as follows. Android saves each tab's back stack (`saveState`/`restoreState`) and scopes a screen's view
  model to its entry, so rotating, folding and switching tabs keep it. Apple keeps one path per tab in `NavigationModel`; on
  iPhone the `TabView` keeps each tab's views alive, so the screen models survive a tab switch too. **On iPad and Mac the
  detail column shows only the selected tab's stack, so switching sidebar items destroys the screens of the tab left behind:**
  its path survives but its `ScreenModel` does not, and coming back rebuilds the pushed screens (a 10,000 title feed starts
  again at page 1, which the 90 second response cache answers when the reader was away briefly; the scroll position is
  lost). Keeping three stacks alive in one detail column was rejected for now: several `NavigationStack`s in a split view
  detail is not a supported arrangement and their toolbars would compete. If a device check shows the loss matters, the fix is
  a `ScreenModel` store in `NavigationModel`, keyed by route and evicted when the route pops; it is not built.
- **A resize swaps nothing.** `AppShellStyle.style(isMac:isPhone:isRegularWidth:)` returns the sidebar for every Mac and
  every iPad and the tab bar for an iPhone only, so a Split View, Slide Over or Stage Manager resize across the compact width
  leaves the same `NavigationSplitView` in place and the system collapses or expands it. At a compact width another tab costs
  one extra tap, on the sidebar button. A `TabView` there is a possible later change if the owner asks for it; it would be
  that one function and the `ScreenModel` store.
- **Series route is registered once per tab graph that can open it**; today only the Browse graph does.
- **Names.** A screen composable ends in `Route` (`SeriesRoute`), the serializable route class in the `NavHost` ends in `Dest`
  (`SeriesDest`, and `BrowseDest`, `SourcesDest`, `SettingsDest` for the tab roots). On Apple the typed path is `AppRoute`.
- **Leaving a screen for another tab** is a callback of the route, not a route class: `BrowseRoute(onOpenSources)` and
  `RepoCatalogRoute(onOpenSettings)` exist for the two actions that cross tabs, and the shell maps them to a tab switch.

### Where Liquid Glass is used (Apple)

System bars, the sidebar, lists, forms, sheets and the tab bar get the system Liquid Glass with no code. Custom glass through
`glassSurface` is limited to small floating controls (ADR 0009), because glass over a busy scrolling surface costs frames
(ADR 0008). Android has none: Material 3 only.

| Used | Not used |
| --- | --- |
| The feed chip strip of the source browse screen: all chips in one `GlassGroup` (the DesignSystem helper over `GlassEffectContainer`, a plain container before iOS and macOS 26), each `glassSurface(in: Capsule(), interactive: true)`, the selected one tinted | Title cards and what sits on them: `RatingBadge` and `StatusBadge` over a cover are opaque tinted capsules, a glass layer per cell over a scrolling grid is what ADR 0008 warns against |
| The Continue or Start reading button of the series page | Source tiles of Browse, rows of Sources, the catalog, chapters and Settings: plain system `List`, `Form` and `LazyVGrid` content |
| | Footers, Retry and Load more buttons: system button styles |

## 10. Seams for later slices

| Seam | Contract | Bound now to | The later slice |
| --- | --- | --- | --- |
| Read marks and resume | `ReadMarks.observe(SeriesRef): Flow<ReadState>` in `data/library` | `NoReadMarks`: nothing read, "Start reading" at the first chapter | Library: real marks, history, progress |
| Opening a chapter | `SeriesDestination.OpenChapter(ChapterRef)` in a `NavRequest` | The shells receive it, call `NavHandled` and do nothing | Reader: routes it to the reader |
| Signed in | `AccountGate.signedIn` | `SignedOutAccountGate` | Account: the real answer, lifting the mature floor |
| Unlocking restricted content | `ContentPreferences.setUnrestrictedUnlocked` | Nothing calls it | Account: the Discord code redemption |
| Web view host | `WebViewHostRegistry.host` | `NoWebViewHost`: the login row is hidden, a security check fails with its message | Web view slice |
| Chapter content cache | `ChapterContentCache` (internal) | `NoChapterContentCache` | Downloads |
| Tracer | `Tracer` | `NoTracer`, replaced by `AndroidTracer` and `SignpostTracer` | |
| Scrambled pages | `ImageRef.scrambled` | never set by this slice | Reader: set from the page flag |

## 11. Error and empty states

| Screen | State | Shown | Action |
| --- | --- | --- | --- |
| Sources | no source installed | "No sources installed. Add a repository below." | focus the add field |
| Sources | none under the filter | "No comics sources installed" | change the filter |
| Sources | add repository failed | the field's error text | |
| Sources | a repository was added | its catalog opens | |
| Sources | update check, remove, install failed | a message with the engine's text | |
| Sources | the update at launch changed sources | a card: "Updated N sources when the app started." and, per source, the hosts it newly may reach | Dismiss |
| Catalog | loading | progress | |
| Catalog | manifest failed | the `ScreenError` with an icon for its kind | Retry (`Refresh`) |
| Catalog | repository lists nothing | "This repository has no published sources." | |
| Catalog | everything hidden by the gate | "Every source here is restricted. Unlock restricted content and turn on Show restricted sources in Settings." | open Settings (`onOpenSettings` on Android, the More tab on Apple) |
| Catalog | search matches nothing | "Nothing matches that search." | clear the search |
| Source settings | source removed | the view leaves | |
| Source settings | write refused | message, field keeps its old value | |
| Browse | no source installed | "Install a source in Sources." | open the Sources page (`onOpenSources` on Android, a push on Apple) |
| Source browse | source not installed, disabled or locked | a full screen reason, no request | back |
| Source browse | first page loading | progress in the grid area | |
| Source browse | first page failed | `ScreenError` full screen | Retry |
| Source browse | later page failed | footer with the message | Retry |
| Source browse | the tag filter is loading | progress in the sheet | |
| Source browse | the tag filter failed | the message in the sheet; the filter button stays | Retry (`LoadTags`) |
| Source browse | the source declares no filters | "This source has no filters." in the sheet, then the filter button is gone | |
| Source browse | no results | "No results. Try a different search or filter." | |
| Source browse | all hidden | "Nothing to show yet. Titles loaded so far are hidden by your content settings." | Load more (`ContinueLoading`) |
| Source browse | end reached | no footer | |
| Series | loading | progress | |
| Series | details failed | `ScreenError` full screen | Retry |
| Series | a refresh failed over a shown page | a `message` shown once (snackbar or alert), the page stays | |
| Series | blocked by the gate | "This title is hidden by your content settings." | back |
| Series | source unavailable | "This source is not available." | back |
| Series | chapters failed | the error inside the chapter area, the header stays | Retry |
| Series | source lists no chapters | "No chapters yet." | |
| Series | filters match nothing | "No chapters match." with the count | Clear filters (`ClearChapterFilters`) |
| Settings | clear logins failed | message | |

A `Challenge` error shows its message like any other in this slice. When the web view slice lands, the same `ScreenError`
carries the verified origin and a screen offers the browser check through `RetryOfferPolicy`.

## 12. Performance rules applied (ADR 0008)

| Rule | How this slice applies it | Checked by |
| --- | --- | --- |
| Lazy lists and grids, stable keys, content types | Every list is lazy; every item has a key (`mangaId`, `id`, source id) and a content type | `scripts/check-lazy-items.sh`, a gate: every `items`, `itemsIndexed` and `item` call under `androidApp/src/main` passes `key` and `contentType` (below). That the keys are unique is the state holders' duplicate id tests (section 4) |
| Stable domain types for Compose | `compose-stability.conf` lists `core.model.*`, `core.images.*`, the common state types, `feature.**` and the read-only collection interfaces as stable | `scripts/check-compose-stability.sh` on the report of every Android UI task's compile and of `catalog-integration` (below) |
| No allocation in item lambdas | Item composables take the item and a hoisted `(String) -> Unit`; no `remember` of lambdas capturing the item, no list building in a lambda | Code review. The script proves parameter stability only (no `unstable` parameter on any composable of the app, a lambda parameter included); strong skipping memoizes lambdas and lists them as stable, so a report cannot show an allocation inside one |
| State read as late as possible | `collectAsStateWithLifecycle` at the route, state passed down, `derivedStateOf` for the near-end check | Review |
| One state object per screen | Section 4 | Types |
| Images size constrained and cached | Section 8 | Unit tests of the request mapping; the memory procedure below |
| Paging, no 10,000 title load | Section 6.1 | `browse-vm` tests with a fake client serving 500 pages |
| A page republishes the list | Mapping is O(page), publishing copies up to 8,000 references (section 6.1) | A counting mapper in the `browse-vm` tests; Instruments on the 400 page fixture for the Swift `body` (4 ms) |
| Nothing blocks the main thread | Parsing, mapping and filtering on `DispatcherProvider.default`; StrictMode in debug builds | StrictMode logs; Macrobenchmark |
| StrictMode in debug | `PerfSetup.install` | `perf-runtime` |
| Query plan tests for new SQL | There is no new SQL | Section 6.2 |
| Apple `@Observable`, lazy containers with ids, no `AnyView`, Swift 6 | Every SwiftUI task | Review; builds with Swift 6 |
| Signposts and spans around loads | `TraceNames` | Perfetto and Instruments |
| Startup 500 ms (Android), 400 ms (iOS); frames at the display rate | Baseline profile and benchmarks | `benchmarks` task, run later on the Honor foldable |
| Memory back within 50 MB of the start after a long scroll and leaving the screen | The figure is retained memory and excludes the image caches (below): the screen's state is released with the screen, engines beyond 6 are closed, and the caches are trimmed on a memory warning | The procedure below, first run of `docs/performance/benchmarks.md` |

A missed budget is a bug (ADR 0008), so `benchmarks` records the numbers the first run must beat in
`docs/performance/benchmarks.md`.

**The stability gate.** ADR 0008 asks that Compose reports are reviewed when a screen is added, so the review is a script that
cannot be skipped. `perf-runtime` ships `scripts/check-compose-stability.sh`. It reads
`androidApp/build/compose/reports/*-composables.txt`, written by a compile with `-PcomposeReports=true`, and exits 1, naming
the composable and the parameter, for every `unstable` line inside a composable's parameter list; that covers a domain type
missing from `compose-stability.conf` and a lambda parameter that is not stable. It proves parameter stability and nothing
more: the rule "no allocation in item lambdas" is enforced by review. It also exits 1 when no report exists, or when the
newest report is older than the newest `.kt` file under `androidApp/src/main`, so a stale report cannot pass. It has no allow
list: an unstable parameter is fixed in the code or in the conf, and a case that cannot be fixed goes to the orchestrator.
Every Android UI task (`android-sources`, `android-browse-series`, `android-settings-shell`) makes its one heavy compile a
`-PcomposeReports=true` compile (section 16.3) and then runs the script and the lazy item gate below; `catalog-integration`
runs both again on the whole app; `perf-runtime` runs the stability script once on the composables that exist in its wave (the
foundation's and the legacy screen).

**The lazy item gate.** "A stable key and a content type on every lazy item" rests on a reviewer noticing a missing argument,
so it is a script too. `perf-runtime` ships `scripts/check-lazy-items.sh` (POSIX shell with awk; it takes a source directory
as an optional argument, default `androidApp/src/main/kotlin` under the repository root). For every call of `items(`,
`itemsIndexed(` or `item(` (a name not preceded by a letter, a digit, an underscore or a dot, so `NavigationBarItem(` and
`state.items(` are not calls of it) it takes the text up to the matching parenthesis and exits 1, naming the file, the line
and the call, unless that text holds both `key =` and `contentType =`. An `item { }` with no parenthesis cannot pass either
and fails too. It has no allow list and it needs no build, so it runs outside the lock. It proves the arguments are passed
and nothing more: that a key is unique is the duplicate id tests of section 4, and that an item lambda allocates nothing
stays a review item. `perf-runtime` runs it over the foundation's `ui` folder, because the legacy `sources/SourcesScreen.kt`
predates the rule and `android-sources` deletes it; from wave 6 on the whole tree passes it.

**The memory budget.** ADR 0008's 50 MB is a retained figure: memory after the work is back within 50 MB of where it started
(for the reader it is a 200 page chapter). For this slice the work is scrolling a 10,000 title feed to the page cap and
leaving the screen. Three things are kept on purpose and are not part of the figure, because the system may take them back
and the app gives them up on request: the decoded cover cache (96 MB cap on Android, 128 MB on Apple), the 20 MB memory part
of the Apple `URLCache`, and the 8 MB source response cache. The first two are trimmed on a memory warning (Coil's own
`onTrimMemory` handling on Android; `NSCache` emptied and the `URLCache` memory part purged on a warning or macOS memory
pressure on Apple); the third expires after 90 seconds. What counts is everything else: the screen's state (up to 8,000 slim
records and cards, released with the view model), the engines (6 loaded, least recently used closed) and the views. While the
screen is open the working set is bounded by those caps plus that state, so the number a profiler shows during the scroll is
the caps and not 50 MB; it is the number after leaving that must come back. **Measured** at the first run: record the app's
memory at rest (A); scroll the feed to the 400 page cap; leave the screen; simulate a memory warning; wait for it to settle;
record again (B). B minus A must be at most 50 MB. Android: `adb shell dumpsys meminfo moe.boundless.kmp` total PSS, and
`adb shell am send-trim-memory moe.boundless.kmp RUNNING_CRITICAL` for the warning. Apple: the persistent bytes of the
Allocations instrument, and the Simulator's Simulate Memory Warning. `ScrollBenchmark` also records `MemoryUsageMetric` for the
scroll itself, so the working set is on file.

## 13. Tracing

`Tracer.begin(name): TraceSpan` and `traced(name) { }` in `core/tracing`; names in `TraceNames`. A span can end on another
thread, so the Android tracer uses async sections (`Trace.beginAsyncSection(name, cookie)`) and the Apple tracer signpost
intervals. Used around:
- the app's own start, by the composition root of each platform: `app.start`, from the first line of
  `BoundlessApplication.onCreate` or `BoundlessApple.start` to the return of `startKoin`;
- every source call, by `TracedSourceRuntime` (a `SourceRuntime` decorator, task `perf-runtime`): `source.search`,
  `source.details`, `source.chapters`, `source.chapterDates`, `source.searchTags`, `source.chapterPages`, and `source.load`
  around the engine load inside `clientFor`; `similarTo` is not traced (no screen of this slice calls it and `TraceNames`
  has no name for it);
- screen loads, by each state holder: `screen.sources.load`, `screen.repoCatalog.load`, `screen.sourceSettings.load`,
  `screen.browseHome.load`, `screen.browse.firstPage`, `screen.browse.nextPage`, `screen.series.load`, `screen.settings.load`;
- the descramble gateway: `image.descramble`.

`AndroidTracer` lives in `androidApp/.../perf`, `SignpostTracer` in `apple/Shared/Sources/Perf`; both are installed over
the silent default by the app root. No platform tracing library is in a shared module.

## 14. Testing strategy

**JVM tested** (every behavior has a `commonTest` test; a check that needs a real engine is `jvmTest`):
- Pure rules in `core`: the grid rule, the content rules, the status parser, the cache key and size ladder, the error mapping,
  ids, the tracer helper. Done in this design.
- **Gates.** A holder test that leaves a screen while a call is in flight, or looks at a busy flag, holds the call open on a
  gate the fake already has: `FakeSourceInstaller.installGate`, `removeGate`, `checkForUpdateGate`, `sweepGate` and
  `settingGate`, `FakeSourceSessions.logInGate`, `forgetGate` and `forgetAllGate`. A fake records a call before it waits, so
  the test sees that it started. `FakeSourceInstaller(installed, settings)` also writes a setting through to the settings fake
  and clears it on a removal, as the real installer does, so a screen that observes the store sees the new value.
- State holders in `commonTest` over `data/testing` fakes with a `StandardTestDispatcher`: every event of every screen,
  loading and failure paths, stale answer dropping, paging caps and cooldown with a `FakeClock`, the gate applied and
  re-applied, install and update status changing live, secure fields never in the state.
- Data additions: the image resolver rules, the descramble gateway, `searchTags` over fakes and over real QuickJS, the traced
  runtime, the preference stores (in memory and file backed), the restricted gate.
- `integration`: the Koin graph of every screen (done) and, in `catalog-integration`, end to end flows on real QuickJS with a
  fake network: install a source, browse a feed across three pages, search, filter by tag, open a title, list chapters, sort
  and filter them, with the gate on.
- Android unit tests (`androidApp/src/test`, JVM host): the grid cells rule, the image request mapping and keyer, route
  argument round trips, pure view helpers (date text, badge mapping), the glue from `(lastVisibleIndex, itemCount)` to
  `LoadMore`, the glue from a settings field and its typed text to a `SetText` event, and the pure parts of the runtime tooling
  (task `perf-runtime`): the tracer's section name cut at 127 characters, its cookie counter and its off switch, and the
  StrictMode plan that says which detections are on for a debuggable build and none otherwise. The Android classes that
  remain are a few lines that hand those to the framework (`Trace`, `StrictMode.Builder`), which a JVM test cannot run.
- **Native compile of every shared task** (not a test run): `compileTestKotlinMacosArm64` of the modules the task changed
  (16.3, build line 2). `jvmTest` cannot see a JVM only API in `commonMain` or `commonTest`, and without this step the first
  failure would surface in a UI task of wave 6 to 8 that does not own the file.
- `scripts/check-compose-stability.sh` and `scripts/check-lazy-items.sh`, each with a fixture test (`perf-runtime`).
- **Android host tests of the new KMP modules** (`testAndroidHostTest`, which `./gradlew check` runs). The Android target
  resolves the JDK 21 list members (`removeFirst`, `removeLast`, `getFirst`, `getLast`) that `jvmTest` and the native compile do
  not see, and CONTRIBUTING rule 7 relies on this run to catch them. No shared task runs it (it is an Android compile, so a
  heavy build); `catalog-integration` runs it for every module of this slice and the orchestrator runs `check` (section 19).

**Verified on a device or simulator** (a row of `docs/PORTING.md` moves to done only after these):
- Compose and SwiftUI layouts at phone, tablet, unfolded foldable and Mac window sizes; a fold and an unfold mid scroll keep the
  position; dark mode and dynamic type or font scale.
- Scrolling a 10,000 title feed stays at the display rate, memory stays bounded (Macrobenchmark, Instruments).
- Covers with a Referer, a Cookie from a solved check (after the web view slice) and a scrambled page load.
- Navigation: each tab keeps its stack, back, tab reselect, deep process death restore on Android.
- VoiceOver and TalkBack read the rows, the status badges and the lock states.
- Release build with R8 starts, loads a source and searches (the quickjs-kt JNI check), on the Honor phone.
- Swift unit tests (`apple/Tests`, build line 4: `xcodebuild test`, signed, in a bundle hosted by the app on the simulator): the
  screen model lifetime, the image pipeline, the shell style decision.

## 15. Build infrastructure

**Benchmarks (task `benchmarks`).** A `:benchmark` module (`com.android.test`, target `:androidApp`, the `benchmark` build type
added in `androidApp/benchmark.gradle.kts` and made profileable by a manifest overlay in `androidApp/src/benchmark`). `StartupBenchmark` (cold and warm, `StartupTimingMetric`, compilation modes
none, baseline profile required, full), `ScrollBenchmark` (the Browse grid with `FrameTimingMetric`), a baseline profile
generator running the same journeys, `profileinstaller` in the app, the profile at `androidApp/src/main/baseline-prof.txt`.
The journeys find nodes by the test tags in `ui/TestTags.kt`, which holds only the names the benchmarks use (Compose
`testTagsAsResourceId` is set by the shell); every other tag lives in the feature files of the task that uses it. `ScrollBenchmark`
records `FrameTimingMetric` and `MemoryUsageMetric`, and the document carries the memory procedure of section 12. Documented in
`docs/performance/benchmarks.md`, **not run**: the first run needs the Honor foldable and a repository that serves a source.

**Runtime tooling (tasks `perf-runtime`, `apple-foundation`).**
- `androidApp/compose-stability.conf` and the compose compiler settings in the app convention plugin (reports behind a Gradle
  property, `-PcomposeReports=true`), and `scripts/check-compose-stability.sh`, the gate of section 12.
- `PerfSetup.install`: StrictMode thread and VM policy in debuggable builds, log penalty.
- R8: a check that quickjs-kt (JNI classes) and SQLDelight keep what they need in a release build; keep rules added to
  `proguard-rules.pro` only where a library's consumer rules do not cover it, with the finding in
  `docs/performance/runtime-checks.md`.
- `AndroidTracer` (androidx.tracing; the catalog pins 2.0.4, the 2.x rewrite, and `android-foundation` confirms that
  `Trace.beginAsyncSection` and `endAsyncSection` still exist there, else it pins 1.3.0), `PerfSetup.beginAppStart()` (the
  `app.start` span, begun before the graph exists, so it builds its own tracer), `TracedSourceRuntime`, and on Apple
  `SignpostTracer` (os_signpost through `OSSignposter`, category Points of Interest). Every Android class here is split into
  a pure part with a unit test in `androidApp/src/test` and a thin shell over the framework: `TraceSections` (the name cut at
  127 characters, the cookie counter) and `TracingSwitch` (whether tracing is on) behind `AndroidTracer`, and `StrictModePlan`
  (which detections are on, and none unless the app is debuggable) behind `StrictModeSetup`.
- `scripts/check-lazy-items.sh`, the gate of section 12 that every lazy `item` and `items` call passes a key and a content type.

## 16. The work

### 16.1 The tasks

Seventeen tasks. Each owns disjoint paths; no task edits a path another owns, with the three sanctioned exceptions in 16.4.
`Depends on` decides where a worktree starts (16.2). The frozen files, changed only by the architect or the orchestrator,
are: `settings.gradle.kts` (except one line, 16.4), `build-logic/**` (except `boundless.android.app.gradle.kts` for
`perf-runtime`), the `build.gradle.kts` of every module except the four the table gives to a task (`androidApp` and
`benchmark`, `shared`, `integration`), the `*UiState.kt` files of the feature modules, everything in `core/model`,
`core/common`, `core/images`, `core/tracing`, `data/content`, `data/library` and `data/testing`, the `ContentPreferences`
and `ChapterListPreferences` contracts, `SourceClient.kt`, `ResponseCacheInvalidator.kt` and the fakes (their gates
included, section 14). A task that needs a change in one of them asks the orchestrator.

**The module dependencies the briefs need are already in the baseline**, so no task edits a frozen build file: `data/sources`
depends on `core/preferences`, `core/images` and `core/tracing` (the image gateway and `TracedSourceRuntime` need the tracer
on the main and the test classpath), and `feature/sources` depends on the kotlinx.serialization JSON library (library only,
no plugin) for the multi select value that `content-settings` writes as a JSON array. A brief that finds another missing
dependency stops and asks the orchestrator. Every module file a task fills (`SourcesHomeModule.kt`, `RepoCatalogModule.kt`, `SourceSettingsModule.kt`,
`BrowseFeatureModule.kt`, `SeriesFeatureModule.kt`, `SettingsFeatureModule.kt`) already exists and is owned by the task that
fills it, so no two tasks edit one wiring file.

| Id | Task | Kind | Depends on | Owns |
| --- | --- | --- | --- | --- |
| `android-foundation` | Android foundation: dependency set, composition root, adaptive helpers, shared composables and the Coil image stack | android-ui | none | `androidApp/build.gradle.kts`<br>`gradle/libs.versions.toml`<br>`androidApp/src/main/AndroidManifest.xml`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/BoundlessApplication.kt`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/ui/**`<br>`androidApp/src/main/res/values/strings.xml`<br>`androidApp/src/main/res/values/strings_common.xml` (new)<br>`androidApp/src/main/res/values/themes.xml`<br>`androidApp/src/main/res/xml/**` (new)<br>`androidApp/src/test/kotlin/moe/boundless/kmp/ui/**` (new) |
| `apple-foundation` | Apple foundation: umbrella framework entry points, generic screen model, typed routes, design system helpers, signposts, test target | apple-ui | none | `shared/build.gradle.kts`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/BoundlessApple.kt`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/ScreenHolder.kt` (new)<br>`shared/src/appleMain/kotlin/moe/boundless/shared/Screens.kt` (new)<br>`shared/src/appleMain/kotlin/moe/boundless/shared/Services.kt` (new)<br>`shared/src/appleTest/**` (new)<br>`apple/Shared/Sources/Bridge/**` (new)<br>`apple/Shared/Sources/DesignSystem/**`<br>`apple/Shared/Sources/Navigation/Routes.swift` (new)<br>`apple/Shared/Sources/Navigation/NavigationModel.swift` (new)<br>`apple/Shared/Sources/Perf/**` (new)<br>`apple/project.yml`<br>`apple/Tests/FoundationTests/**` (new) |
| `perf-runtime` | Performance runtime: Compose stability and lazy item gates, StrictMode, R8 check, Android tracer and traced source calls | build-infra | `android-foundation` | `build-logic/convention/src/main/kotlin/boundless.android.app.gradle.kts`<br>`androidApp/compose-stability.conf` (new)<br>`scripts/check-compose-stability.sh` (new)<br>`scripts/tests/check-compose-stability-test.sh` (new)<br>`scripts/tests/fixtures/compose-stability/**` (new)<br>`scripts/check-lazy-items.sh` (new)<br>`scripts/tests/check-lazy-items-test.sh` (new)<br>`scripts/tests/fixtures/lazy-items/**` (new)<br>`androidApp/proguard-rules.pro`<br>`androidApp/src/main/kotlin/moe/boundless/kmp/perf/**`<br>`androidApp/src/test/kotlin/moe/boundless/kmp/perf/**` (new)<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/TracedSourceRuntime.kt` (new)<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/RuntimeModule.kt`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/runtime/tracing/**` (new)<br>`docs/performance/runtime-checks.md` (new) |
| `image-resolver` | Image request resolver and descramble gateway over the source layer | shared | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/images/**` (new)<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/SourcesDataModule.kt`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/images/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/images/**` (new) |
| `apple-images` | Apple image pipeline: ImageIO downsampling over URLSession, NSCache and URLCache, and the cover view | apple-ui | `apple-foundation`, `image-resolver` | `apple/Shared/Sources/Images/**` (new)<br>`apple/Tests/ImagesTests/**` (new) |
| `sources-vm` | Sources home and repository catalog state holders | shared | none | `feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/home/SourcesHomeViewModel.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/home/SourcesHomeModule.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/home/support/**` (new)<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/catalog/RepoCatalogViewModel.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/catalog/RepoCatalogModule.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/catalog/support/**` (new)<br>`feature/sources/src/commonTest/kotlin/moe/boundless/feature/sources/home/**` (new)<br>`feature/sources/src/commonTest/kotlin/moe/boundless/feature/sources/catalog/**` (new) |
| `content-settings` | Content preferences, the restricted gate, and the source settings and Settings state holders | shared | none | `core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/DataStoreContentPreferences.kt` (new)<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/DataStoreChapterListPreferences.kt` (new)<br>`core/preferences/src/commonMain/kotlin/moe/boundless/core/preferences/PreferencesModule.kt`<br>`core/preferences/src/commonTest/kotlin/moe/boundless/core/preferences/ContentPreferencesTest.kt` (new)<br>`core/preferences/src/commonTest/kotlin/moe/boundless/core/preferences/ChapterListPreferencesTest.kt` (new)<br>`core/preferences/src/jvmTest/kotlin/moe/boundless/core/preferences/FileBackedContentPreferencesTest.kt` (new)<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/install/PreferenceRestrictedContentGate.kt` (new)<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/install/InstallModule.kt`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/install/PreferenceRestrictedContentGateTest.kt` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/integration/IntegrationEnv.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/settings/SourceSettingsViewModel.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/settings/SourceSettingsModule.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/settings/form/**` (new)<br>`feature/sources/src/commonTest/kotlin/moe/boundless/feature/sources/settings/**` (new)<br>`feature/settings/src/commonMain/kotlin/moe/boundless/feature/settings/SettingsViewModel.kt`<br>`feature/settings/src/commonMain/kotlin/moe/boundless/feature/settings/SettingsFeatureModule.kt`<br>`feature/settings/src/commonTest/kotlin/moe/boundless/feature/settings/**` |
| `browse-vm` | Browse home and source browse state holders, the feed pager and source search tags | shared | none | `feature/browse/src/commonMain/kotlin/moe/boundless/feature/browse/BrowseHomeViewModel.kt`<br>`feature/browse/src/commonMain/kotlin/moe/boundless/feature/browse/SourceBrowseViewModel.kt`<br>`feature/browse/src/commonMain/kotlin/moe/boundless/feature/browse/BrowseFeatureModule.kt`<br>`feature/browse/src/commonMain/kotlin/moe/boundless/feature/browse/paging/**` (new)<br>`feature/browse/src/commonTest/kotlin/moe/boundless/feature/browse/**`<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/InstalledSourceClient.kt`<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/TrackedSourceClient.kt`<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/DeclaredTags.kt`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/runtime/InstalledSourceClientTagsTest.kt` (new)<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/runtime/TrackedSourceClientTagsTest.kt` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/runtime/SearchTagsQuickJsTest.kt` (new) |
| `series-vm` | Series page state holder, chapter list rules and resume | shared | none | `feature/series/src/commonMain/kotlin/moe/boundless/feature/series/SeriesViewModel.kt`<br>`feature/series/src/commonMain/kotlin/moe/boundless/feature/series/SeriesFeatureModule.kt`<br>`feature/series/src/commonMain/kotlin/moe/boundless/feature/series/chapters/**` (new)<br>`feature/series/src/commonTest/kotlin/moe/boundless/feature/series/chapters/**` (new)<br>`feature/series/src/commonTest/kotlin/moe/boundless/feature/series/SeriesViewModel*Test.kt` (new) |
| `benchmarks` | Macrobenchmark module and baseline profile setup, wired and documented, not run | build-infra | `android-foundation` | `benchmark/**` (new)<br>`androidApp/benchmark.gradle.kts`<br>`androidApp/src/benchmark/**` (new)<br>`androidApp/src/main/baseline-prof.txt` (new)<br>`scripts/update-baseline-profile.sh` (new)<br>`docs/performance/benchmarks.md` (new)<br>`settings.gradle.kts` |
| `android-sources` | Android Sources, repository catalog and source settings screens | android-ui | `android-foundation`, `perf-runtime`, `image-resolver`, `sources-vm`, `content-settings` | `androidApp/src/main/kotlin/moe/boundless/kmp/sources/**`<br>`androidApp/src/main/res/values/strings_sources.xml` (new)<br>`androidApp/src/test/kotlin/moe/boundless/kmp/sources/**` (new) |
| `apple-sources` | Apple Sources, repository catalog and source settings screens | apple-ui | `apple-foundation`, `apple-images`, `sources-vm`, `content-settings` | `apple/Shared/Sources/Features/Sources/**` (new)<br>`apple/Shared/Sources/SourcesView.swift`<br>`apple/Shared/Sources/SourcesModel.swift`<br>`shared/src/appleMain/kotlin/moe/boundless/shared/SourcesScreenHolder.kt`<br>`apple/Tests/SourcesTests/**` (new) |
| `android-browse-series` | Android Browse, source browse and series screens | android-ui | `android-foundation`, `perf-runtime`, `browse-vm`, `series-vm`, `image-resolver` | `androidApp/src/main/kotlin/moe/boundless/kmp/browse/**` (new)<br>`androidApp/src/main/kotlin/moe/boundless/kmp/series/**` (new)<br>`androidApp/src/main/res/values/strings_browse.xml` (new)<br>`androidApp/src/main/res/values/strings_series.xml` (new)<br>`androidApp/src/test/kotlin/moe/boundless/kmp/browse/**` (new)<br>`androidApp/src/test/kotlin/moe/boundless/kmp/series/**` (new) |
| `apple-browse-series` | Apple Browse, source browse and series screens | apple-ui | `apple-foundation`, `apple-images`, `browse-vm`, `series-vm` | `apple/Shared/Sources/Features/Browse/**` (new)<br>`apple/Shared/Sources/Features/Series/**` (new)<br>`apple/Tests/BrowseTests/**` (new)<br>`apple/Tests/SeriesTests/**` (new) |
| `android-settings-shell` | Android Settings screen, navigation graph and adaptive shell | android-ui | `android-sources`, `android-browse-series`, `content-settings` | `androidApp/src/main/kotlin/moe/boundless/kmp/settings/**` (new)<br>`androidApp/src/main/kotlin/moe/boundless/kmp/navigation/**` (new)<br>`androidApp/src/main/kotlin/moe/boundless/kmp/MainActivity.kt`<br>`androidApp/src/main/res/values/strings_settings.xml` (new)<br>`androidApp/src/main/res/values/strings_navigation.xml` (new)<br>`androidApp/src/test/kotlin/moe/boundless/kmp/settings/**` (new)<br>`androidApp/src/test/kotlin/moe/boundless/kmp/navigation/**` (new) |
| `apple-shell-settings` | Apple Settings screen, navigation shell for iPhone, iPad and Mac | apple-ui | `apple-sources`, `apple-browse-series`, `content-settings` | `apple/Shared/Sources/Features/Settings/**` (new)<br>`apple/Shared/Sources/Navigation/AppShell.swift` (new)<br>`apple/Shared/Sources/Navigation/Destinations.swift` (new)<br>`apple/Shared/Sources/BoundlessApp.swift`<br>`apple/macOS/**`<br>`apple/Tests/ShellTests/**` (new) |
| `catalog-integration` | End to end flows on real QuickJS, removal of the legacy screen, final verification | shared | `android-foundation`, `apple-foundation`, `perf-runtime`, `image-resolver`, `apple-images`, `sources-vm`, `content-settings`, `browse-vm`, `series-vm`, `benchmarks`, `android-sources`, `apple-sources`, `android-browse-series`, `apple-browse-series`, `android-settings-shell`, `apple-shell-settings` | `integration/**`<br>`androidApp/proguard-rules.pro`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/SourcesViewModel.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/SourcesUiState.kt`<br>`feature/sources/src/commonMain/kotlin/moe/boundless/feature/sources/SourcesFeatureModule.kt`<br>`feature/sources/src/commonTest/kotlin/moe/boundless/feature/sources/SourcesViewModelTest.kt`<br>`core/security/src/commonMain/kotlin/moe/boundless/core/security/UnavailableSecretStore.kt`<br>`core/security/src/commonTest/kotlin/moe/boundless/core/security/UnavailableSecretStoreTest.kt`<br>`README.md`<br>`ARCHITECTURE.md` |

### 16.2 The baseline commit and worktrees: at most two at a time

The same model as the engine plan (source-engine.md, 21.2), for the same reason: 16 GB of RAM, one Gradle process per
worktree, and many tasks editing one module under `allWarningsAsErrors`.

**The baseline.** Everything this design contains (the design and the two ADRs, the shared types, the state holder skeletons,
the Koin modules, `data/testing`, `integration`, the fakes, and edits to `androidApp/build.gradle.kts`,
`gradle/libs.versions.toml`, `settings.gradle.kts`, `boundless.android.app.gradle.kts`, `SourcesDataModule.kt` and others)
sits in the working tree of the main checkout until someone commits it, and `git worktree add ... HEAD` copies only what is
committed. A worktree cut before the commit has none of the contract. A `git merge task/<id>` in a dirty main checkout is
worse: it aborts as soon as the task touches a file the working tree has modified, and `android-foundation`, `benchmarks` and
`image-resolver` do touch such files. So **the orchestrator commits the architect's work as the baseline** before any task
starts, and the main checkout is kept clean from then on:

```bash
cd <your checkout>
git status --short        # every line must be architect work (the paths below); anything else stays out of the commit
git add ARCHITECTURE.md CONTRIBUTING.md README.md androidApp build-logic core data docs feature gradle integration settings.gradle.kts
git status --short        # nothing may remain unstaged or untracked
git commit -m "Add the catalog, browse and series contract: design, ADRs, shared types, state holder skeletons and fakes"
git tag catalog-baseline  # the commit wave 1 starts from; written down as <baseline>
test -z "$(git status --short)"
```

Never `git add -A` here: other agents leave diffs, staged files and stashes in this repository. `catalog-tasks.json` lives in
a local checkout, outside the repository, and is not committed.

- **The main checkout is clean (`git status --short` prints nothing) before every `git worktree add` and before every
  `git merge`.** If it is not, stop: commit what is yours and leave what is not, never `git stash` or `git checkout .` away
  someone else's work.
- **Where a worktree starts.** Every worktree starts from the tip of `master` at the moment its wave opens
  (`git worktree add ... HEAD` in the main checkout). In wave 1 the tip is the baseline commit, which `catalog-baseline` only
  names. A task with no dependency in a later wave (`content-settings`, `browse-vm`, `series-vm`) starts from the tip too,
  so it tests against the code that already merged and never against a baseline that is behind it. A task with dependencies
  starts after each of them has been merged. A worktree always holds the code its tests run against.
- **A task commits all its work on its branch before it reports done**; a merge takes only commits.

Per wave, in the main checkout:

```bash
cd <your checkout>
# 1. merge each finished task of the previous wave, in dependency order
test -z "$(git status --short)"
git merge --no-ff task/<id> -m "Merge task <id>: <title>"
test -z "$(git status --short)"
# 2. open the next wave's worktrees from the tip of master (in wave 1 the tip is catalog-baseline)
git worktree add ../wt/<task> -b task/<id> HEAD
cp <briefs> ../wt/<task>/
cd ../wt/<task>     # work and commit here, on branch task/<id>
```

- The orchestrator merges every task of a wave into `master` before it opens the next wave. Because owned paths are disjoint,
  `git merge task/<id>` does not conflict; if one does, stop and report the two tasks and the path.
- Remove a worktree with `git worktree remove` once its branch is merged. Never `clean`, never a destructive git command.

### 16.3 Gradle prefix and the heavy build lock

Every Gradle run uses this prefix, one Gradle process at a time per worktree:

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process <tasks>
```

Light tasks (`compileKotlinJvm`, `jvmTest`, `spotlessApply`, `spotlessCheck`, `verifySqlDelightMigration`) run without the lock.
Run `spotlessApply spotlessCheck` as its own Gradle call, before the compile and test call: in one call, formatting reads a
module's `build` folder while its compile writes it and fails with "Could not read path ... build/classes".
**Heavy builds** are: any Android compile or assemble, an Android R8 run, any Kotlin/Native task (`compileKotlinMacosArm64`,
`macosArm64Test`), `xcodebuild` (its pre-build step runs Gradle for the Kotlin/Native framework) and `xcodebuild test`.
**Only one heavy build may run at a time across all agents.**

**How to run one.** A foreground tool call is killed after 10 minutes. A wait for the lock plus a build can be longer, and a
shell killed while it holds the lock leaves every other agent waiting. So acquire, build and release are **one script, started
as a background command** (`run_in_background`), and the task waits for it to end. It waits for the lock in a bounded loop (two
hours), runs the build line, stops the Gradle daemons when that is safe, releases the lock and exits with the build's status:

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

2. Native compile (every shared Kotlin task), with the modules the brief lists. A JVM only API in `commonMain` or `commonTest`
   passes `jvmTest` and fails here, so the task that wrote it finds it and not a UI task in wave 6 to 8:

```bash
cd ../wt/<task> && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:<module>:compileTestKotlinMacosArm64
```

3. iOS build (compile only, unsigned), followed in the same acquire by the Mac build:

```bash
cd ../wt/<task>/apple && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build
cd ../wt/<task>/apple && xcodegen generate && xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessMac -destination 'platform=macOS,arch=arm64' -derivedDataPath build/DerivedData CODE_SIGNING_ALLOWED=NO build
```

   Every Apple UI task runs both, because `Shared/Sources` is compiled by the iOS and the Mac target alike; join them with
   `&&` inside `<BUILD LINE>`.

4. Swift unit tests (`xcodebuild test`), **signed** and hosted by BoundlessiOS. The signing flag is not passed: the project's
   `DEVELOPMENT_TEAM` signs the app, so the host app starts as it does for the owner.

```bash
cd ../wt/<task>/apple && xcodegen generate && perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild -project BoundlessApple.xcodeproj -scheme BoundlessiOS -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build/DerivedData -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 60 -maximum-test-execution-time-allowance 300 test
```

   The Swift tests run in the iOS bundle only (the Mac target has no test bundle). A hosted run launches the app in the
   simulator, which is why it must be signed: an unsigned build white-screens in the Keychain hang. The `perl alarm` ends
   `xcodebuild` after 30 minutes and the test time limits end a stuck test, so a hang cannot keep the lock for ever; after
   one, kill the leftovers of your own run (`pgrep -fl 'xcodebuild|xctest|Boundless KMP'`), and the script still releases the
   lock. `-parallel-testing-enabled NO` stops Xcode cloning simulators, which 16 GB cannot take. If `apple-foundation` had to
   fall back to a bundle with no host (its brief), that bundle never launches the app and may add `CODE_SIGNING_ALLOWED=NO`.

The unsigned flag belongs to compile only builds and nothing else. **An unsigned build is never launched.** The signed run of
the app on a device or simulator is the orchestrator's.

- Keep the lock for as short as the build. The Xcode pre-build step starts its own Gradle (3 GB heap), not the prefix above,
  so the lock covers the whole `xcodebuild`.
- Android tasks run `spotlessApply spotlessCheck` (light) first, then build line 1 under one acquire.

### 16.4 Sanctioned cross task edits

Three edits happen in a file that another task owns or that is frozen, because they can only happen at one moment, and
the merge order makes them conflict free:

1. `benchmarks` adds `include(":benchmark")` to `settings.gradle.kts`.
2. `apple-sources` deletes the `sourcesScreen()` member of `BoundlessApple.kt` (owned by `apple-foundation`) when it removes
   the last user of the old holder, together with `SourcesScreenHolder.kt`, which it owns.
3. `catalog-integration` adds R8 keep rules to `androidApp/proguard-rules.pro`, which `perf-runtime` owns. `perf-runtime`
   merges in wave 2 and `catalog-integration` runs in wave 9, so the two never overlap in time, and the path is listed in both
   rows of 16.1 for that reason.

`IntegrationEnv.kt` is not an exception: `content-settings` owns it. It adds `preferencesModule` to the composition root there,
because the restricted gate now reads a preference, and no other task edits that file.

### 16.5 Rules every task follows

- Work in your own worktree (16.2), one Gradle build at a time, the commands of 16.3, never `clean`, never a destructive git
  command. Commit on the task branch when the work is green; the orchestrator merges branches and a merge takes only what was
  committed.
- Touch only the paths you own. A frozen file, a new dependency or a schema change goes to the orchestrator.
- A task whose state holder constructor needs a Koin definition that `integration/.../FeatureGraphTest` does not provide
  cannot make `:integration:jvmTest` green by itself: that test lists only `commonModule`, `tracingModule`, `libraryModule`,
  `contentModule`, the four feature modules and the fakes in its `fakes` module, and it belongs to `catalog-integration`.
  Such a task stops at that point and asks the orchestrator, who adds the definition to the test.
- Style: no em dash, en dash or two hyphens as punctuation anywhere (code, comments, docs, strings). Comments are short and
  say why. Public API has KDoc and everything else is `internal`. Return `Outcome`, never throw across a module boundary
  (rethrow `CancellationException`). Test names are plain words with no commas, dots, colons or parentheses inside the
  backticks. Never use `removeFirst`, `removeLast`, `getFirst` or `getLast`. Fakes, not mocks. Every behavior gets a test. A
  common test uses only common API (`kotlin.time` for timing), because the native compile of 16.3 builds it too.
- Shared Kotlin tasks end with build line 2 for the modules they changed, and every holder that keys a list has a test with a
  fixture that repeats an id (section 4).
- UI tasks: the state holder is the logic. A view holds none beyond layout. Read a Kotlin list once per `body` or composition.
  Every lazy list item has a key and a content type. Every interactive element has a test tag (Android: `Modifier.tag(...)`;
  Apple: an accessibility identifier) and a content description or label. `ui/TestTags.kt` belongs to `android-foundation`
  and holds only the names the benchmarks use; every other tag lives in a tags file of the task that uses it
  (`sources/SourcesTags.kt`, `browse/BrowseTags.kt`, `series/SeriesTags.kt`, `settings/SettingsTags.kt`,
  `navigation/NavigationTags.kt`) built on the same `Modifier.tag` helper.
- Android UI tasks make their heavy compile build line 1 (with `-PcomposeReports=true`) and run `scripts/check-compose-stability.sh`
  on it and `scripts/check-lazy-items.sh`; an unstable parameter or a lazy item without a key or a content type is fixed
  before the task reports done. Apple UI tasks run build lines 3 and 4.
- Strings a view shows live in the platform's resources (Android `strings_<feature>.xml`, Apple string literals with
  `String(localized:)` keys), never in shared Kotlin, except text a source or an error supplied and the English text of a
  `UserMessage` and of `addRepoError` (section 4). Every Android resource name carries its file's prefix (`common_` in
  `strings_common.xml`, `sources_`, `browse_`, `series_`, `settings_`, `nav_`), so tasks that merge never define one name
  twice.
- A UI task ends with a short report: what was built, the commands run and their results, what the orchestrator must still
  check on a device or simulator.

### 16.6 Dependency graph and waves

Dependencies, in words:

- `android-foundation`, `apple-foundation`, `image-resolver`, `content-settings`, `sources-vm`, `browse-vm` and `series-vm`
  depend on nothing.
- `perf-runtime` and `benchmarks` need `android-foundation`: it resolves the Android dependency set and owns the app build file.
- `apple-images` needs `apple-foundation` and `image-resolver`.
- `android-sources` needs `android-foundation`, `perf-runtime` (the stability gate), `image-resolver` (the real resolver behind
  the source icons), `sources-vm` and `content-settings`; `apple-sources` needs `apple-foundation`, `apple-images`,
  `sources-vm` and `content-settings`.
- `android-browse-series` needs `android-foundation`, `perf-runtime`, `browse-vm`, `series-vm` and `image-resolver`;
  `apple-browse-series` needs `apple-foundation`, `apple-images`, `browse-vm` and `series-vm`.
- The shells, `android-settings-shell` and `apple-shell-settings`, need the sources and browse-series tasks of their platform
  and `content-settings`, because they wire every screen and Settings reads the preferences. `android-settings-shell` has
  `perf-runtime` through both of its Android dependencies.
- `catalog-integration` needs every other task.

| Wave | Tasks | Why together |
| --- | --- | --- |
| 1 | `android-foundation`, `apple-foundation` | The first Android and Apple compiles; they settle the dependency set and the framework export |
| 2 | `perf-runtime`, `image-resolver` | Needs the Android foundation; a JVM task beside an Android one |
| 3 | `apple-images`, `sources-vm` | Needs the Apple foundation and the resolver |
| 4 | `content-settings`, `browse-vm` | Two JVM tasks |
| 5 | `series-vm`, `benchmarks` | A JVM task beside a build infra one |
| 6 | `android-sources`, `apple-sources` | The shared state holders they show are merged |
| 7 | `android-browse-series`, `apple-browse-series` | The same, for browse and series |
| 8 | `android-settings-shell`, `apple-shell-settings` | The shells wire every screen |
| 9 | `catalog-integration` | Removes the legacy screen, runs the whole graph and the end to end flows |

### 16.7 What each task ports and writes

The brief of each task is in a local checkout (the `description` field) and repeated here.
Dart paths are relative to a local checkout. A task is done when its tests are green, the Dart tests it
ports have a counterpart, and its app (for a UI task) compiles.

**These briefs are history.** They are the record of the tasks as they ran, and the shell they describe (three tabs, a Sources tab,
a nested graph per tab, a bar or a rail) was replaced by [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md). Where a
brief says Sources tab, Settings tab, `ShellTab`, `SourcesGraph` or a rail, the current design is
[library-history.md](library-history.md) section 12 and the tasks `android-shell` and `apple-shell` of its section 17.7, which
now own those files.

**`android-foundation`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: none
- Ports: nothing (new code)
- Dart tests ported: none exist, so the tests are new

Build what every Android screen task uses, and make the app start the new object graph. This is the first Android compile of the dependency set and of the new shared modules (design section 18, risks 1 and 2).

Build:
1. androidApp/build.gradle.kts and gradle/libs.versions.toml: the set is already declared (Navigation Compose 2.10.2, adaptive 1.3.0 and the navigation suite from the Compose BOM, Coil 3.6.3 with coil-network-okhttp, profileinstaller, tracing, icons, the serialization plugin through the app convention plugin). You resolve it first. Fix coordinates, versions and conflicts: coil-network-okhttp is built against OkHttp 4.12 and Ktor 3.6.0 brings OkHttp 5.5.0, so confirm one version wins and Coil's fetcher works with it, else pin OkHttp or use coil-network-ktor3 and say so in the report. Confirm the serialization plugin works with AGP 9.4.1. Add test dependencies for androidApp/src/test (kotlin test, coroutines test). Keep the line apply(from = "benchmark.gradle.kts"). Also check androidx.tracing: the catalog pins 2.0.4, the 2.x rewrite. Inspect the resolved library (unzip classes.jar from the aar and run javap) and confirm that androidx.tracing.Trace.beginAsyncSection(String, int) and endAsyncSection(String, int) still exist; if they do not, pin 1.3.0 in the catalog (androidxTracing) and say so in the report, because perf-runtime writes AndroidTracer against them.
2. BoundlessApplication: the composition root of design section 3 in this order: commonModule, the user agent module, jsModule, securityModule, webViewHostModule, networkModule, databaseModule, preferencesModule, tracingModule then PerfSetup.tracerModule(), imagesModule, libraryModule, sourcesDataModule, contentModule, sourcesFeatureModule, browseFeatureModule, seriesFeatureModule, settingsFeatureModule. Call PerfSetup.install(this) first in onCreate, and start LaunchUpdateSweep.runIfEnabled() (data/sources, already bound) once from an application scope on Dispatchers.Default after a 5 second delay, ignoring the returned result (the sweep keeps what it changed as a LaunchReport, which the Sources screen shows), so the update check never sits on the start path. Run it inside runDetached(onFailure = { Log.w(...) }) from core/common: resolving the sweep out of Koin can fail (the keystore, the database), and an exception nobody catches in that coroutine would end the app five seconds after every launch, so only cancellation may propagate. Begin the app start span right after PerfSetup.install(this) with val start = PerfSetup.beginAppStart() and end it when startKoin returns (TraceNames.APP_START; beginAppStart is a silent skeleton today that perf-runtime makes real). MainActivity stays as it is (the shell task rewrites it) and keeps showing the old SourcesRoute.
3. Manifest: data extraction rules and full backup content rules that exclude files/secrets/v1.bin (engine design section 20 step 4), keep allowBackup false, and on the activity android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout|keyboardHidden" and resizeableActivity true (ADR 0012). res/xml holds the rule files.
4. ui/theme: keep BoundlessTheme (Material 3 with dynamic color); add a small Dimens object (spacing 4, 8, 12, 16, 24; grid spacing 12; readable max width 720).
5. ui/adaptive: AdaptiveGridCells(maxTileWidth, spacing): a Compose GridCells that calls the shared AdaptiveGrid.columnCount; rememberWindowWidthDp(); WindowWidthClass (Compact, Medium, Expanded at 600 and 840) from currentWindowAdaptiveInfo().
6. ui/components: EmptyState(icon, title, body, action), ErrorState(ScreenError, onRetry) with an icon per ErrorKind, LoadingFooter, MessageHost (shows a UserMessage in a snackbar once and calls onShown(id)), NavRequestEffect(request, onHandled, perform) (a LaunchedEffect keyed on request id), RatingBadge and StatusBadge for ContentRating and MangaStatus. Each has a @Preview. Their strings go in strings_common.xml, every resource name prefixed common_.
7. ui/images (ADR 0011): an ImageLoader factory (Koin gets ImageRequestResolver and ImageDescrambleGateway): memory cache 15 percent of the memory class capped at 96 MB, disk cache 128 MB in cacheDir/images, no animated decoder, crossfade off, allowHardware on; an Interceptor that takes an ImageRef as data, calls the resolver and proceeds with the resolved url, httpHeaders and the memory and disk cache keys from ImageCacheKey (key for the decoded size through ImageCacheKey.sized); a Keyer; one Fetcher for requests whose descramble flag is set (reads the body and response headers, calls the gateway on Dispatchers.Default, returns the bytes it gets); removal of the disk cache entry on a decode failure only; CoverImage(ref, blurred, modifier) and SourceIcon(ref, size) composables that load at the size they draw and show a neutral placeholder. Nothing here runs on the main thread except the composable itself.
8. ui/TestTags.kt: the constants and a Modifier.tag(...) helper, with the names the benchmarks use: tab_browse, tab_sources, tab_settings, sources_list, source_row_<id>, add_repo_field, add_repo_button, repo_row_<url>, catalog_list, install_<id>, browse_source_<id>, browse_grid, browse_search, feed_chip_<id>, title_card_<mangaId>, series_chapters, chapter_row_<id>, continue_button. Only these: every other tag lives in a feature file of the task that uses it (design section 16.5), built on the same helper.

Tests (JVM, androidApp/src/test): AdaptiveGridCellsTest (column counts at 360, 411, 600, 840, 1024 against AdaptiveGrid), image request mapping (extract the interceptor's pure part into a function from ImageRequest to header map and test it, including that the cache keys equal ImageCacheKey), ErrorKind to icon mapping, window class thresholds.

Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck. Heavy (section 16.3): the Android build line without -PcomposeReports=true and without the stability script, which perf-runtime adds: :androidApp:compileDebugKotlin :androidApp:testDebugUnitTest under one acquire, and :androidApp:lintDebug under one acquire at the end.
Done when the app compiles and unit tests pass with the old Sources screen still reachable, and the report lists what the dependency resolution needed.

**`apple-foundation`**

- Kind: apple-ui. Modules: `:shared`, `apple`
- Depends on: none
- Ports: nothing (new code)
- Dart tests ported: none exist, so the tests are new

Build the Apple foundation: the Kotlin entry points Swift calls, the generic screen adapter and its lifetime rule, the typed routes, shared SwiftUI helpers, the signpost tracer and the unit test target. This is the first Kotlin/Native compile of the new modules (design section 18, risk 2).

Kotlin (shared/):
1. shared/build.gradle.kts exports core.model, core.common, core.images, core.tracing, core.webview, feature.sources, feature.browse, feature.series and feature.settings (api and export) and has implementation dependencies on every data module the roots need.
2. ScreenHolder<S : Any, E : Any> in appleMain: owns a ViewModelStore and a ScreenViewModel<S, E>, exposes state: StateWatcher<S>, onEvent(E) and close() (store.clear()). Screens (a KoinComponent object) has one function per screen returning a holder: sourcesHome(), repoCatalog(repoUrl), sourceSettings(sourceId), browseHome(), sourceBrowse(sourceId), series(sourceId, mangaId), settings(); a parameter goes in with parametersOf. Services exposes imageBridge(): ImageRequestBridge. If a sealed interface cannot be used as a type argument in the Swift export, fall back to one thin holder class per screen and record it in the report (design risk 4).
3. BoundlessApple.start(userAgent) and start(userAgent, tracer) (both overloads, Swift sees no default arguments) list the same modules as the Android root in the same order: commonModule, user agent module, jsModule, securityModule, webViewHostModule, networkModule, databaseModule, preferencesModule, tracingModule then a module binding the Swift tracer, imagesModule, libraryModule, sourcesDataModule, contentModule and the four feature modules. Start LaunchUpdateSweep.runIfEnabled() once from a background scope 5 seconds after start() and ignore the returned result (the sweep keeps what it changed as a LaunchReport, which the Sources screen shows). Run it inside runDetached(onFailure = { NSLog(...) }) from core/common: resolving the sweep out of Koin can fail (the Keychain, the database), and an exception nobody catches in that coroutine ends the process on Kotlin/Native five seconds after every launch, so only cancellation may propagate. start(userAgent, tracer) begins TraceNames.APP_START on the tracer it was given before startKoin and ends the span when startKoin returns; start(userAgent) uses NoTracer. Keep sourcesScreen() and SourcesScreenHolder until apple-sources removes them.
Swift:
4. Bridge/ScreenModel.swift: protocol ScreenSource (current state, watch, send, close) with an extension making ScreenHolder one, and @MainActor @Observable final class ScreenModel<S: AnyObject, E: AnyObject>. Lifetime rule (design risk 5): init stores only a factory, so a SwiftUI @State initial value that is discarded never starts a screen; start() builds the holder once and subscribes (the view calls it from .task); send(_:) forwards an event; deinit cancels the subscription and closes the holder. A view never closes a model in onDisappear, because a pushed screen disappears its parent.
5. Bridge: a modifier onNavRequest(_ request, perform:) that performs each request id once and then calls the screen's NavHandled(id), and onUserMessage(_ message, onShown:) that shows an alert or banner once.
6. DesignSystem (keep GlassChip and glassSurface, ADR 0009): GlassGroup(spacing:content:), the one place GlassEffectContainer is used. That type exists only on iOS 26 and macOS 26 and the deployment targets are 17 and 14, so GlassGroup wraps its content in GlassEffectContainer(spacing:) under #available(iOS 26.0, macOS 26.0, *) and is a plain Group before that, which keeps ADR 0009's rule that every glass use goes through DesignSystem; AdaptiveGridLayout(maxTileWidth, spacing, content) computing columns from the Kotlin AdaptiveGrid.columnCount, EmptyStateView, ErrorStateView(ScreenError, onRetry) with an SF Symbol per ErrorKind, LoadingFooterView, RatingBadge, StatusBadge. Use system bars and lists; glass only on small floating controls (design section 9 says where). RatingBadge and StatusBadge are opaque tinted capsules, not glass: they sit on scrolling covers.
7. Navigation/Routes.swift: enum AppTab { browse, sources, settings } and enum AppRoute: Hashable { repoCatalog(url), sourceSettings(sourceId), source(sourceId), series(sourceId, mangaId) }. Navigation/NavigationModel.swift: @Observable with selectedTab, one [AppRoute] path per tab, push(_:in:), popToRoot(_:), and re-selecting the current tab pops it. The shell task builds the views.
8. Perf/SignpostTracer.swift: final class SignpostTracer: Tracer using OSSignposter(subsystem: "moe.boundless.kmp", category: .pointsOfInterest); begin(name) starts an interval with the name as public metadata and returns a TraceSpan whose end() ends it.
9. project.yml, the test target and the scheme that runs it. (a) Add the target BoundlessTests: type bundle.unit-test, platform iOS, sources path Tests (so each apple/Tests/<Name>Tests folder a later task adds is picked up with no further project.yml edit), a dependency on BoundlessiOS, PRODUCT_BUNDLE_IDENTIFIER moe.boundless.kmp.tests, GENERATE_INFOPLIST_FILE YES. (b) Add scheme with testTargets [BoundlessTests] to the BoundlessiOS target; without it xcodebuild -scheme BoundlessiOS test fails with "scheme not configured for the test action". After xcodegen generate, xcodebuild -project BoundlessApple.xcodeproj -list must still list the schemes BoundlessiOS and BoundlessMac. (c) The bundle is hosted by BoundlessiOS and its tests run signed (design section 16.3, build line 4). XcodeGen sets BUNDLE_LOADER and a TEST_HOST built from the target name, but the product is named Boundless KMP, so set TEST_HOST to $(BUILT_PRODUCTS_DIR)/Boundless KMP.app/Boundless KMP; tests import the app with @testable import Boundless_KMP. (d) The project level OTHER_LDFLAGS links -framework BoundlessShared. The test bundle must not inherit it: the static Kotlin framework is already linked into the host app, and a second copy inside the bundle would start a second Kotlin/Native runtime (two heaps, two Koin graphs) in the test process. Give BoundlessTests its own OTHER_LDFLAGS of -lsqlite3 only, with no $(inherited), and check that the bundle links, the Kotlin symbols resolving through the bundle loader. If it cannot resolve them through the host, fall back to a bundle with no host (no TEST_HOST, no BUNDLE_LOADER) that compiles Shared/Sources without BoundlessApp.swift (excludes) and links BoundlessShared itself, the one Kotlin runtime in its process; it never launches the app, so it may be built unsigned. Say in the report which of the two is in force.
Tests: Kotlin appleTest ScreenHolderTest (holder publishes state, forwards events, close stops collecting, using a small fake ScreenViewModel). Swift apple/Tests/FoundationTests: ScreenModelTests with a fake ScreenSource (the factory is not called before start, a discarded model never starts, start builds once, deinit closes), NavigationModelTests (push, pop, reselect), AdaptiveGrid column count parity with the Kotlin rule.
Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck (formatting only; Swift is formatted with xcrun swift-format using apple/.swift-format). Heavy (section 16.3), three separate acquires: (1) the native step, :shared:macosArm64Test through the Gradle prefix; (2) build line 3, the iOS build and the Mac build under one acquire (the design system and navigation are shared with Mac); (3) build line 4, xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed.
Done when all of that is green and the old Sources screen still runs through the old holder.

**`perf-runtime`**

- Kind: build-infra. Modules: `:androidApp`, `:data:sources`, `build-logic`
- Depends on: `android-foundation`
- Ports: nothing (new code)
- Dart tests ported: none exist, so the tests are new

The performance tooling that is not the benchmarks (ADR 0008, design sections 12, 13 and 15).

Build:
1. Compose stability. In boundless.android.app.gradle.kts point the compose compiler at androidApp/compose-stability.conf and add reports behind a Gradle property (composeReports=true writes reports and metrics under androidApp/build/compose), so default builds stay fast. The conf lists as stable: moe.boundless.core.model.*, moe.boundless.core.images.*, moe.boundless.core.common.ScreenError, ErrorKind, UserMessage, NavRequest, moe.boundless.data.library.ReadState, moe.boundless.feature.**, and the read only collection interfaces kotlin.collections.List, Set and Map (a published state never mutates its lists). Each entry has a comment saying why. Run the gate of item 7 on the composables that exist in this wave (the shared components of android-foundation and the legacy Sources screen) and record in runtime-checks.md that no parameter is reported unstable; an unstable parameter in a file you do not own goes to the orchestrator in the report. Run the lazy item gate of item 8 on androidApp/src/main/kotlin/moe/boundless/kmp/ui only (the legacy sources/SourcesScreen.kt predates the rule and android-sources deletes it) and record the result too.
2. StrictMode in PerfSetup.install (the file and object exist, fill the body): only when the application is debuggable, thread policy detectAll with penaltyLog, VM policy detectLeakedClosableObjects, detectLeakedSqlLiteObjects, detectActivityLeaks with penaltyLog. Split the decision from the framework so the decision has a test: StrictModePlan.kt is pure Kotlin (an internal data class with StrictModePlan.forApp(debuggable: Boolean): for a debuggable app thread detectAll and the three VM detections, each with the log penalty, otherwise a plan with nothing on), and StrictModeSetup.kt is the few lines that translate a plan into StrictMode.ThreadPolicy.Builder and StrictMode.VmPolicy.Builder and install them. A disk read or network call on the main thread found by it is reported in the task report, not fixed in another task's files.
3. R8. Read the consumer rules shipped in the quickjs-kt, SQLDelight android driver, Koin and kotlinx.serialization artifacts in the Gradle cache; add to proguard-rules.pro only the keep rules a library's own rules do not cover, each with a comment naming the library and why; run :androidApp:minifyReleaseWithR8 and inspect build/outputs/mapping/release (configuration.txt, usage.txt, seeds.txt) to show quickjs-kt's JNI classes and native methods and the SQLDelight driver survive; record the evidence in runtime-checks.md. This is configuration evidence only; the release build smoke on the Honor phone stays with the orchestrator.
4. AndroidTracer : Tracer in perf/, built on androidx.tracing async sections (Trace.beginAsyncSection(name, cookie) and endAsyncSection with an AtomicInteger cookie, names cut to the API limit of 127 characters, no work when tracing is off). Keep the logic out of the framework calls so androidApp/src/test can pin it: TraceSections.kt holds sectionName(name) (cuts to 127 characters), CookieSource (an AtomicInteger that hands out a new cookie per span, wrapping on overflow), the SectionSink interface (begin(name, cookie), end(name, cookie)) with the androidx.tracing implementation as the only class that calls Trace, and TracingSwitch (a class over a () -> Boolean, whose platform version reads whether tracing is enabled). AndroidTracer(sink, cookies, switch) does the rest: when the switch is off begin returns one shared no-op span and takes no cookie and calls nothing; when on it takes a cookie, begins the section under sectionName(name) and returns a span that ends that same section with that same cookie, on any thread. Then PerfSetup.tracerModule() = module { single<Tracer> { AndroidTracer() } }. Use the androidx.tracing version android-foundation left in the catalog (2.0.4, or 1.3.0 if the 2.x line lacked these calls). PerfSetup.beginAppStart() (a silent skeleton that BoundlessApplication already calls, and ends when startKoin returns) returns AndroidTracer().begin(TraceNames.APP_START); the Koin graph does not exist yet at that point, so it builds its own tracer. core/tracing is already a dependency of :data:sources on the main and the test classpath (that build file is frozen).
5. TracedSourceRuntime in data/sources runtime: a SourceRuntime decorator. clientFor delegates inside a TraceNames.SOURCE_LOAD span and returns a SourceClient wrapper that wraps search, searchTags, details, chapters, chapterDates and chapterPages in tracer.traced with the matching TraceNames.SOURCE_* name; similarTo, isLoaded and invalidate delegate untraced (no screen of this slice calls similarTo and TraceNames has no name for it). RuntimeModule binds SourceRuntime as TracedSourceRuntime(DefaultSourceRuntime(...), getOrNull<Tracer>() ?: NoTracer).
Tests (commonTest, RecordingTracer from data/testing is not available to data/sources, so write a small recorder beside the tests): each wrapped method begins and ends one span with the right name and returns what the inner client returned, a failing Outcome still ends the span, a cancelled call ends it, clientFor of an unknown source records a load span and returns NotFound, isLoaded, invalidate and similarTo delegate and record no span, the existing RuntimeModuleTest stays green.
Tests (androidApp/src/test/kotlin/moe/boundless/kmp/perf, JVM, a fake SectionSink that records): a name of 127 characters stays whole and one of 128 is cut to 127; successive cookies differ and 1,000 calls from several threads never repeat one; with the switch off begin touches neither the sink nor the cookie source and returns a span that does nothing; with it on a span ends the section it began, with the same name and cookie, once, even when ended on another thread; two open spans of one name have different cookies; StrictModePlan.forApp(true) turns every detection of item 2 on with the log penalty and forApp(false) turns none on.
6. docs/performance/runtime-checks.md: how to read a Compose report, how to run the lazy item gate, how to capture a Perfetto trace and what span names to look for (TraceNames), how to see StrictMode violations (adb logcat -s StrictMode), and what the R8 check found. The Apple signpost tracer is apple-foundation's.
7. scripts/check-compose-stability.sh, the gate of design section 12 (executable). It takes the report directory as an optional argument (default androidApp/build/compose/reports under the repository root), reads every *-composables.txt in it, and exits 1 printing the composable and the parameter for each parameter line that starts with unstable inside a composable's parameter list. It also exits 1 when the directory has no composables report and when the newest report is older than the newest .kt file under androidApp/src/main (a stale report must not pass), and exits 0 with a one line summary (composables checked, none unstable) otherwise. Plain POSIX shell with awk, no allow list. scripts/tests/check-compose-stability-test.sh runs it over fixtures in scripts/tests/fixtures/compose-stability/ (copy the shape of a real composables report from the run of item 1): a clean report passes, one with an unstable parameter fails and names the composable and the parameter, a missing directory fails, a stale report fails (set file times with touch -t); the test script exits non-zero on the first wrong result.
8. scripts/check-lazy-items.sh, the lazy item gate of design section 12 (executable). It takes a source directory as an optional argument (default androidApp/src/main/kotlin under the repository root) and reads every .kt file under it. For every call of items(, itemsIndexed( or item( whose name is not preceded by a letter, digit, underscore or dot, it takes the text up to the matching closing parenthesis (it may span lines) and exits 1, printing file:line and the call, unless that text holds both `key =` and `contentType =`. An `item {` or `items {` with no parenthesis fails too. Lines whose first non space characters are //, /* or * are ignored. It also exits 1 when the directory does not exist or holds no .kt file, and exits 0 with a one line summary (N lazy item calls checked) otherwise. Plain POSIX shell with awk, no allow list, no build needed. scripts/tests/check-lazy-items-test.sh runs it over fixtures in scripts/tests/fixtures/lazy-items/: a tree whose calls pass key and contentType (one on a single line, one spread over three lines, an itemsIndexed) passes and counts them; items(list) { } fails; a call with only key fails; a call with only contentType fails; `item { }` fails and a name like NavigationBarItem( or state.items( or a variable called items is not mistaken for a call; a missing directory fails; the failing runs name the file and line. The test script exits non-zero on the first wrong result.
Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:sources:jvmTest. Also run scripts/tests/check-compose-stability-test.sh and scripts/tests/check-lazy-items-test.sh (light). Heavy (section 16.3, one acquire per run): :androidApp:compileDebugKotlin, then :androidApp:minifyReleaseWithR8, then (once) build line 1 (:androidApp:compileDebugKotlin :androidApp:testDebugUnitTest with -PcomposeReports=true, which also runs the new unit tests) followed by scripts/check-compose-stability.sh and scripts/check-lazy-items.sh androidApp/src/main/kotlin/moe/boundless/kmp/ui, then the native step :data:sources:compileTestKotlinMacosArm64 (TracedSourceRuntime is common code).
Done when those are green and runtime-checks.md has the findings: Compose stability, lazy items, StrictMode and R8.

**`image-resolver`**

- Kind: shared. Modules: `:data:sources`, `:core:images`
- Depends on: none
- Ports: `lib/widgets/media/boundless_cached_image.dart`, `lib/sources/source_http_client.dart`, `lib/sources/challenge/browser_identity.dart`
- Dart tests ported: `test/sources/source_http_client_test.dart`

Implement the two image contracts of core/images over the source layer (ADR 0011). All new classes are internal; the only public thing is what core/images already declares.

Build in data/sources/.../images/:
1. SourceImageRequestResolver : ImageRequestResolver. For an ImageRef r, in order:
   a. Start from r.headers (names compare ignoring case; a later duplicate wins).
   b. Parse r.url with parseWebUrl. Not http or https: return a request with no headers and the plain cache key.
   c. Decide once whether the source may reach the image: allowed is true when r.sourceId is non null AND HostPolicy.checkAddress(r.sourceId, r.url) is Allowed. That check honors allowAllHosts and an empty hosts list, and it is the bar the engine already holds: verifiedChallengeOrigin accepts an origin only when checkAddress allows it for the source, and the source HTTP client attaches a session only after the handler's allowlist check. Keep a declared Authorization, Proxy-Authorization or Cookie only when allowed; otherwise drop those three and keep the rest (Referer, User-Agent and so on).
   d. Session, only when allowed: look up ChallengeSessionStore.sessionFor(origin of the image URL). Its cookieHeader replaces any Cookie and its userAgent, when not blank, becomes the User-Agent. The lookup is by the image's own origin, never the source's, so one site's cookies never reach another host. When not allowed (the source may not reach that host, or the ref names no source) no Cookie comes from a session and no session User-Agent is used, and the store need not be asked. Without this a source whose allowlist excludes a site could put a cover URL on it and make the app send an authenticated GET there with the reader's saved login or Cloudflare cookie (a blind request forgery through an image).
   e. A User-Agent still missing or blank becomes WebViewHostRegistry.host.userAgent (the order SourceHttpClient uses). This device agent fallback applies whether or not a session was attached.
   f. descramble = r.scrambled; cacheKey = ImageCacheKey.of(r).
   It never throws: any failure inside returns the plain request built from the declared headers; CancellationException is rethrown.
2. DefaultImageDescrambleGateway : ImageDescrambleGateway over the internal ImageDescrambler: runs on DispatcherProvider.default, inside a tracer.traced(TraceNames.IMAGE_DESCRAMBLE) span, returns the descrambler's Outcome unchanged. core/tracing is already a dependency of :data:sources on the main and the test classpath (that build file is frozen).
3. ImagesDataModule (internal) included by SourcesDataModule: singletons for ImageRequestResolver and ImageDescrambleGateway. The tracer is getOrNull<Tracer>() ?: NoTracer, so existing graph tests that do not list tracingModule still resolve.
Tests (commonTest, the fakes in data/sources commonTest: FakeChallengeSessionStore, FakeHostPolicy, FakeWebViewHost, FakeImageDescrambler): one test per rule above, including: a session cookie for origin A is not sent to origin B; an off allowlist host loses Authorization but keeps Referer; an allowed host keeps Authorization; a blank session user agent falls back to the device agent; a session cookie replaces a declared one; these three, named exactly so, which run against the real InstalledSourceHostPolicy over a fake installed repository (see PolicyRig in the engine/policy tests) so the allowAllHosts and empty hosts list rules are the real ones: `a session for a host the source may not reach is not attached` (neither its Cookie nor its User-Agent, a declared Cookie is dropped too, and the device agent applies), `allowAllHosts attaches it` (a source with allowAllHosts and a declared host list that excludes the image host), `a ref without a source gets no session` (a ref with a null sourceId and a saved session for its origin); the scrambled flag and the cache key; an address that is not http gets no headers; a throwing store gives the plain request; the gateway runs on the default dispatcher, passes the response headers through, returns a failure unchanged and records the span. jvmTest: a Koin graph test that ImageRequestResolver, ImageDescrambleGateway and ImageRequestBridge resolve from sourcesCompositionRoot plus tracingModule and imagesModule (do not edit IntegrationEnv.kt, content-settings owns that file).
Commands: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :data:sources:jvmTest :core:images:jvmTest
Then the native step (section 16.3, build line 2, one acquire): :data:sources:compileTestKotlinMacosArm64 :core:images:compileTestKotlinMacosArm64.
Done when green. No Android or Apple app build is needed here; the native step proves the common code compiles for Kotlin/Native, and apple-images and android-foundation consume this.

**`apple-images`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `apple-foundation`, `image-resolver`
- Ports: `lib/widgets/media/boundless_cached_image.dart`
- Dart tests ported: none exist, so the tests are new

Implement the Apple half of ADR 0011.

Images/ImagePipeline.swift: actor ImagePipeline (shared instance) with load(ref: ImageRef, pixelSize: CGSize) async -> CGImage?:
1. The base key and the sized key come from the Kotlin ImageCacheKey (never reimplement the rule in Swift).
2. Memory: NSCache<NSString, CGImageBox>, cost = width * height * 4, totalCostLimit 15 percent of ProcessInfo.physicalMemory capped at 128 MB, emptied on a memory warning (and on the macOS memory pressure source), which also drops the memory part of the image URLCache (set its memoryCapacity to 0 and back to 20 MB); design section 12 excludes these caches from the 50 MB retained figure because of this.
3. A map of in flight tasks by key: concurrent requests for one key share one task; the task is cancelled when its last waiter is cancelled.
4. Resolve the request through the Kotlin ImageRequestBridge from Services into a URLRequest with the resolved headers. ImageRequestBridge.resolve documents that after Cancellable.cancel() the callback is not called, so a plain withCheckedContinuation would leak a continuation that never resumes whenever a cell scrolls away, and its load task would never finish. Wrap the callback in withTaskCancellationHandler: a small lock protected box resumes the continuation exactly once, from the callback with the request or from onCancel with nil after calling cancel() on the Cancellable, and whichever comes second is ignored.
5. Fetch with a dedicated URLSession: its own URLCache (20 MB memory, 256 MB disk, directory Caches/images), no cookie storage and no cookie header of its own (cookies come from the resolved headers), returnCacheDataElseLoad for 200 responses with no explicit expiry.
6. Decode with CGImageSourceCreateThumbnailAtIndex(index 0, kCGImageSourceCreateThumbnailFromImageAlways, kCGImageSourceCreateThumbnailWithTransform, kCGImageSourceShouldCacheImmediately, kCGImageSourceThumbnailMaxPixelSize = longest side of pixelSize) on a utility priority detached task, never on the main actor; first frame only.
7. The descramble path is a separate function used only when the resolved request has descramble set: fetch the bytes and response headers, call ImageRequestBridge.descramble on a background task, then downsample the returned data; a failure returns nil. A plain image never reaches it.
8. On a decode failure remove the URLCache entry for the request; a network failure keeps it.
Images/CoverImage.swift: SwiftUI CoverImage(ref: ImageRef?, blurred: Bool) measures its size (onGeometryChange), asks for pixel size times displayScale, shows a neutral placeholder until the picture arrives, no cross fade over a scrolling grid, reloads when the ref changes, cancels in .task(id:) when the cell goes away, applies a blur to the decoded picture when blurred. SourceIcon(ref:, size:) for source icons. Decorative unless given an accessibility label. Reading the Kotlin ImageRef fields happens once per load.
Tests in apple/Tests/ImagesTests (they run in the BoundlessTests bundle of apple-foundation) with a URLProtocol stub and generated images: a 4000 by 6000 JPEG decodes to at most the requested size on its longest side; a second load of one key does not call the network (memory hit) and a third after the memory cache is emptied is served by URLCache; two concurrent loads of one key make one network call; a ref with descramble calls the bridge and a plain one never does (inject the bridge behind a small protocol); a corrupt body returns nil and removes the cache entry, a 500 keeps it; cancelling a load cancels its task, and with a fake bridge that never calls back the cancelled load finishes with nil instead of hanging; a callback that arrives after the cancel does not resume twice; the size bucket and key come from Kotlin.
Commands: heavy (section 16.3): build line 3 (the iOS build and the Mac build, the pipeline is shared) under one acquire, then build line 4 (xcodebuild test for BoundlessiOS on the iPhone 18 Pro simulator, signed) under another. Format Swift with xcrun swift-format.
Done when all green.

**`sources-vm`**

- Kind: shared. Modules: `:feature:sources`
- Depends on: none
- Ports: `lib/screens/settings/sources/sources_screen.dart`, `lib/screens/settings/sources/browse_repo_screen.dart`, `lib/state/extensions_store.dart`, `lib/widgets/catalog/source_listing_row.dart`
- Dart tests ported: `test/state/extensions_store_test.dart`, `test/screens/settings/sources_layout_test.dart`

Fill in SourcesHomeViewModel and RepoCatalogViewModel (design sections 5.1 and 5.2). The SourcesHomeUiState.kt and RepoCatalogUiState.kt files are frozen: add to them if you must, never change a signature. Constructors may change; the two Koin module files are yours. Heavy work (mapping 5,000 listings, filtering) runs on DispatcherProvider.default; the first load of each screen is wrapped in the TraceNames span.

SourcesHomeViewModel:
- installed = InstalledSourceRepository.installed mapped to InstalledSourceItem (effective rating, icon ImageRef(iconUrl, sourceId)), filtered by MediumFilter.matches, installedCount before the filter; repos from SavedRepoRepository.repos; isLoaded after both flows emitted once. launchReport comes from LaunchReports.report, mapped to LaunchReportItem (the updated count, and one WidenedHostsItem(sourceId, sourceName, hosts) per entry of widenedHostsBySource, which is keyed by source id and carries the name in WidenedHosts, in name order and then id order, so two sources that share a name are two items); DismissLaunchReport calls LaunchReports.dismiss().
- Move: swap with the neighbor in the filtered list and the same pin group, apply the whole order with setOrder; canMoveUp and canMoveDown are false at the ends of the filtered list and at the edge of the pin group (the list is pinned first, so a swap across the boundary could not take effect), and a Move across it is ignored. TogglePinned calls setPinned.
- AddRepo: normalizeRepoUrl, empty gives addRepoError, not a URL (the public isValidRepoUrl of data/sources) gives addRepoError, else save SavedRepo(url, deriveRepoName(url)), clear the field and the error, and set a navRequest SourcesDestination.RepoCatalog(url) so the catalog opens at once (design section 5.1: the Flutter screen showed the listings of a repository when it was added); an address already saved only updates its name and opens its catalog the same way. RemoveRepo forgets only the bookmark.
- CheckForUpdate(id): installed.get then installer.checkForUpdate; message "Updated <name> to the latest version." / "<name> is already up to date." / the failure message (isError). CheckForUpdates: one sweep at a time (updateCheck Checking), then one message built like the Dart checkForUpdatesMessage (up to date, N sources updated, N couldn't be checked, and "New host access granted: name (hosts)" for widened hosts, one entry per source from widenedHostsBySource using WidenedHosts.sourceName).
- RemoveSource calls installer.remove; failure is an error message and the source stays. OpenSettings and OpenRepo set a navRequest (IdSequence); NavHandled and MessageShown clear them by id only when the id matches. Every installer call (install, checkForUpdate, checkForUpdates, remove) runs inside withContext(NonCancellable) and its result is published only if the scope is still active (design section 4): leaving the screen mid way finishes the work and shows no message. Message texts are English and not localized (section 4).
RepoCatalogViewModel:
- Load on open and on Refresh through SourceCatalogRepository.fetchSources (phase Loading, then Ready or Failed with error = AppError.toScreenError()); a stale response from an earlier Refresh is dropped.
- Unique ids first: the fetched listings go through distinctBy { it.id } in manifest order (the first listing of an id wins) before anything else. Visibility: List<SourceListing>.visible(settings.effectiveShowAdultSources) then sortedForBrowsing, from ContentAccess.rules (re-applied live); hiddenRestricted counts the removed ones; totalListed counts the visible ones before filter and query, all counted after the dedupe.
- Rows: status from the installed list (observed): Installed with installedVersion, UpdateAvailable when InstalledSource.hasUpdateFrom(listing) (core/model, the function the installer's update check also uses), Installing while that id installs. Query matches name, description and capabilities ignoring case, combined with MediumFilter; latest query wins.
- Install(id): sets Installing, SourceInstaller.install(repoUrl, listing), then a message "Installed <name>" or the failure text (Blocked, Http, Parse, Storage); never throws. Remember the repository (SavedRepoRepository.save) when it is not saved yet. The install call runs inside withContext(NonCancellable) as above.
Tests (commonTest, StandardTestDispatcher, the fakes of data/testing): every event of both holders; filter and order; move at the ends; add repo rejects empty and invalid and trims, a good address saves the repository and requests its catalog, and so does one that is already saved; a stale catalog response is dropped; the gate hides restricted listings and counts them, and a rules change re-applies; install status goes NotInstalled, Installing, Installed live with FakeSourceInstaller; update available; install failures become messages; message and nav ids clear only on a matching id; traced spans are recorded with RecordingTracer; a manifest that repeats an id lists it once, the first listing wins and the counts match (duplicate id fixture); a pinned source cannot move below an unpinned one and the flags say so; clearing the holder (through a ViewModelStore, as ScreenHolder does) while a remove, an install or an update check is suspended on FakeSourceInstaller.removeGate, installGate or checkForUpdateGate lets it finish and publishes no message (the gates are in data/testing already, design section 14); the launch report maps, names the widened hosts and DismissLaunchReport clears it, and two sources that share a name are two lines of it (duplicate name fixture). A performance test for ADR 0008: 5,000 listings through RepoCatalogViewModel (mapping, visible, sort and a query) take under 100 ms on the JVM (warm up twice, assert the best of five runs, time with kotlin.time.TimeSource). Port the rating override cases of extensions_store_test (effectiveRating shown). From sources_layout_test port the cases "the list is the default layout" (installed and catalog sources listed, pinned first, move up present) and "a grid tile keeps its actions working" (the unpin action) as holder tests; its grid layout, toggle and text scale cases are not ported (design section 17). The medium filter has no Dart test, so its tests are new, written from _matchesFilter in sources_screen.dart.
Commands: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:sources:jvmTest :integration:jvmTest
Then the native step (section 16.3, build line 2, one acquire): :feature:sources:compileTestKotlinMacosArm64.
Done when green. Do not touch the legacy SourcesViewModel files (catalog-integration removes them).

**`content-settings`**

- Kind: shared. Modules: `:core:preferences`, `:data:sources`, `:feature:sources`, `:feature:settings`
- Depends on: none
- Ports: `lib/state/preferences/content_settings_store.dart`, `lib/state/preferences/chapter_list_preferences_store.dart`, `lib/screens/settings/sources/extension_settings_screen.dart`, `lib/screens/settings/library/content_settings_screen.dart`, `lib/sources/settings_field.dart`
- Dart tests ported: `test/state/preferences/content_settings_store_test.dart`, `test/sources/settings_field_test.dart`, `test/state/extensions_store_test.dart`, `test/screens/settings/content_settings_render_test.dart`

Three pieces that share one data source of truth: the stored content settings.

1. Preference stores (core/preferences). DataStoreContentPreferences : ContentPreferences and DataStoreChapterListPreferences : ChapterListPreferences over the existing DataStore, keys browse_unknown_action, browse_mature_action, browse_restricted_action (the browse surface only, stored by enum name; an unknown value reads as the default; the Flutter store keeps a separate library map, which the library slice will store as library_*_action beside these, so the names must say which surface they are), content_show_adult_sources and content_unrestricted_unlocked (not per surface, so they keep the content_ prefix), chapter_hide_read, chapter_merge_duplicates, chapter_newest_first (default true). Bind both in preferencesModule. setUnrestrictedUnlocked stays a plain write (the account slice calls it).
2. The restricted gate (data/sources). PreferenceRestrictedContentGate : RestrictedContentGate answers ContentPreferences.settings.first().unrestrictedUnlocked; installModule binds it instead of LockedRestrictedContentGate (keep that class). Edit IntegrationEnv.kt sourcesCompositionRoot to also list preferencesModule so the existing graph and lifecycle tests keep resolving; fix any test that breaks because the gate now reads a preference. Tests: gate locked on a fresh store, unlocks and re-locks live, install of a restricted listing is Blocked while locked and succeeds once the flag is set (through the real DefaultSourceInstaller test harness).
3. SourceSettingsViewModel (design section 5.3) and SettingsViewModel (section 5.7). The *UiState.kt files are frozen; the module files and constructors are yours.
   SourceSettingsViewModel: header from InstalledSource; groups from SettingsField.groupedBySection() over the schema after distinctBy { it.key } (the first field of a key wins, across sections) with values from SourceSettingsRepository.observe; port readToggleSetting (unset gives the default else false; the stored text is "true" or not) and readMultiSelectSetting (JSON array of strings; unset gives default else empty; corrupted gives empty and never throws) into form/ (kotlinx.serialization JSON is on the classpath of feature/sources, library only, no plugin: parse with Json.parseToJsonElement and write ToggleMulti as a real JSON array, JsonArray(values.map(::JsonPrimitive)).toString(), because the source's own script parses the stored text through App.getSourceSetting); a secure Text field never puts its value in the state (value empty, isSet true when the stored value is non empty). SetText(key, "") on a set secure field is the Remove saved value action: it stores an empty string, the store keeps the row because an empty value is a value, so the field then reads as not set. A SetText whose value equals the stored text (a missing row counts as the empty text) is ignored for every text field, secure or not: no installer call, so a blur that changed nothing does not drop and reload the engine. What the views send is decided by SettingsFieldUi.Text.textToCommit (written and tested already, frozen). SetText, SetToggle ("true" or "false"), SetSelect and ToggleMulti (JSON array text) go through SourceInstaller.setSetting and a failure is an error message with the field keeping its old value; SetEnabled, SetAlwaysIncognito, SetAllowAllHosts, SetRatingOverride go to InstalledSourceRepository; account is non null when the source website is an http or https address, canLogIn = WebViewHostRegistry.host !== NoWebViewHost, loggedIn from SourceSessions.hasSession(website), LogIn maps Failure(Storage) to a message saying it will not survive a relaunch and true/false to nothing or "no login saved"; ClearSavedLogin calls forget, and account.busy is true while either runs; Remove calls installer.remove with isRemoving true meanwhile, then phase Removed and a Close navRequest; a source that leaves the installed list for any reason is phase Removed. Remove, SetText, SetToggle, SetSelect, ToggleMulti, LogIn and ClearSavedLogin, and in SettingsViewModel ClearSavedLogins, run their installer or session call inside withContext(NonCancellable) and publish the outcome only while the scope is active (design section 4); message texts are English and not localized. Wrap the first load in TraceNames.SCREEN_SOURCE_SETTINGS.
   SettingsViewModel: ContentSection from ContentPreferences.settings and AccountGate.signedIn (matureLocked = !signedIn, restrictedLocked = !unrestrictedUnlocked, canShowAdultSources = unrestrictedUnlocked); SetRatingAction and SetShowAdultSources write ContentPreferences; SourcesSection autoUpdateOnLaunch from AppPreferences; ClearSavedLogins runs SourceSessions.forgetAll with isClearingLogins and a success or Storage failure message. Trace TraceNames.SCREEN_SETTINGS.
Tests: the store tests port content_settings_store_test (defaults, a round trip, an unknown stored value reads as default) over the in memory store and a file backed jvmTest like FileBackedPreferencesTest; the settings_field_test read helpers; one test per event of both holders with the fakes of data/testing, including that a secure value never appears in any state and that a refused write leaves the old value. Also, with FakeSourceInstaller(installed, settings) so that a write lands in the settings fake: SetText(key, "") on a set secure field stores an empty string and isSet turns false (Remove saved value); an empty SetText on a secure field that is not set writes nothing; a SetText equal to the stored text of a plain field writes nothing and installer.settingWrites stays empty (an unchanged blur causes no installer call); a secure SetText equal to the stored secret writes nothing; a changed plain text is written once; a schema that repeats a key lists the field once (duplicate key fixture); clearing the holder while a remove is suspended on FakeSourceInstaller.removeGate (or a setting write on settingGate) lets it finish and publishes nothing, and in SettingsViewModel the same for ClearSavedLogins held on FakeSourceSessions.forgetAllGate, with isClearingLogins true while it is held; the account busy flag is true while LogIn is held on logInGate and while ClearSavedLogin is held on forgetGate.
Commands: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :core:preferences:jvmTest :data:sources:jvmTest :feature:sources:jvmTest :feature:settings:jvmTest :integration:jvmTest
Then the native step (section 16.3, build line 2, one acquire): :core:preferences:compileTestKotlinMacosArm64 :data:sources:compileTestKotlinMacosArm64 :feature:sources:compileTestKotlinMacosArm64 :feature:settings:compileTestKotlinMacosArm64.
Done when green.

**`browse-vm`**

- Kind: shared. Modules: `:feature:browse`, `:data:sources`
- Depends on: none
- Ports: `lib/screens/browse/installed_source_browse_screen.dart`, `lib/screens/browse/feed_grid_screen.dart`, `lib/state/content_gating.dart`, `lib/models/manga_status.dart`, `lib/sources/js_engine/installed_source_runtime.dart`
- Dart tests ported: `test/screens/browse/browse_autofill_cap_test.dart`, `test/screens/browse/feed_lazy_grid_test.dart`, `test/state/content_gating_rules_test.dart`, `test/state/content_gating_overrides_test.dart`, `test/helpers/fake_source_gateway.dart`

Fill in BrowseHomeViewModel and SourceBrowseViewModel (design sections 5.4, 5.5 and 6.1) and make SourceClient.searchTags real. BrowseHomeUiState.kt and SourceBrowseUiState.kt are frozen; the module file and the constructors are yours.

1. searchTags in data/sources: InstalledSourceClient overrides searchTags(): the entries of DeclaredTags that are JSON objects with an id (text or number, interpolated as text) and a label, falling back to name, and when both are missing or blank to the id itself (the tag still filters and the reader sees its id), mapped to SearchTag; entries without an id are skipped; a call that fails is Failure and not remembered; a source without the method is Success(empty). DeclaredTags.get() cannot carry the failure (it returns an empty list for both none and failure, fetched.orEmpty()), so add DeclaredTags.load(): Outcome<List<JsonObject>> (Failure when the call failed, not remembered; Success otherwise, remembered) and make get() the lenient form on top of it, which similarTo keeps using; searchTags uses load(). TrackedSourceClient overrides it inside tracked { } so an engine is never closed under the call. Tests: InstalledSourceClientTagsTest (shapes: label, name fallback, the id as label when neither is present, numeric id, missing id skipped, non array result, failure not remembered) and TrackedSourceClientTagsTest over the existing fakes; SearchTagsQuickJsTest on real QuickJS with a source declaring getSearchTags.
2. BrowseHomeViewModel: enabled sources from InstalledSourceRepository.installed in order, locked = ContentRules.isSourceLocked, icon ImageRef; navRequest OpenSource; isLoaded after the first emission. Trace TraceNames.SCREEN_BROWSE_HOME.
3. SourceBrowseViewModel and the pager (paging/): availability from the installed source (NotInstalled, Disabled, Locked send no request), with re-emissions as design section 5.5 says: reduce each emission of InstalledSourceRepository.installed to the facts the screen uses (distinctUntilChanged), act only on a changed availability (cancel the page in flight and clear the grid, restart at page one when Ready again), a changed pinnedFeedIds (reorder the chips, keep the selected feed) or a changed rating floor (re-apply the gate), and do nothing for any other emission; feeds ordered with pinnedFeedIds first and the first chip selected (a feed id or tag id the source repeats keeps its first entry only); medium toggle only for SourceMedium.Both, and SelectMedium is honored only on such a source and only for Comics or Novel (SelectMedium(Both), and any SelectMedium on a source without the toggle, changes nothing and sends no request); Search trims and empty clears; a search or a chosen tag hides the feed row (SourceBrowseUiState.showsFeedRow, already in the state file) and the request carries SourceSearchQuery.DEFAULT_FEED with the text and the tag ids, while selectedFeedId is kept and takes effect again once both are cleared; LoadTags fetches searchTags once per screen (Unavailable when the source declares none, remembered; Failed when the call failed, not remembered, so Retry or reopening the filter asks again; TagStatus.Failed and TagFilterState.showsFilterButton are in the state file already), ToggleTag and ClearTags set includedTagIds; every reset bumps a generation and cancels the page in flight. Implement exactly the table of section 6.1: one page in flight, seenIds, the end rules (no cursor, an all repeated page, 400 pages), up to 5 automatic loads while nothing is loaded and the pages come back empty, up to 3 barren pages while nothing is shown then autoFillStopped, a 4 second failure cooldown for LoadMore on the injected Clock with ContinueLoading always allowed and clearing the barren count, Refresh calls ResponseCacheInvalidator.invalidateAll first. Keep a slim LoadedTitle per loaded title (id, title, cover URL and headers, content rating, status text, completed flag, chapter count), not the SourceManga, to bound memory at the 400 page cap; the pager is an internal class in paging/ with the title to card mapping as a constructor argument. Cards: TitleCard from LoadedTitle with ImageRef(image, sourceId, headers), status parseMangaStatus(status, completed), gate action from ContentRules.actionFor(source, contentRating): Hide drops the title, Blur sets coverBlurred until RevealCover; map only the new page into cards (each title is mapped once) and rebuild all cards only when the rules change; a rules change with nothing shown and more pages continues loading. emptyReason NoResults vs AllHidden; error full screen vs footer is a view decision from error plus items. Heavy work on DispatcherProvider.default. Trace the first page and next pages with TraceNames.
Tests (commonTest with FakeSourceClient.servePages, FakeSourceRuntime, FakeInstalledSourceRepository, FakeContentAccess, FakeClock, StandardTestDispatcher): port browse_autofill_cap_test (3 barren pages then stop and Load more resumes with 3 more, a repeating source stops after the repeat, a failure is not retried by scroll ticks for 4 seconds); every feed, medium, search and tag event; choosing a tag with no search text sends the default feed and turns showsFeedRow false, and clearing the tags sends the selected feed again; SelectMedium(Both) is ignored; the stale answer of a replaced query is dropped; 500 pages serve and the 400 page cap holds, and a counting mapper shows that each title is mapped exactly once across the 400 pages (mapping is O(page), design section 6.1); feeds and tags that repeat an id are listed once (duplicate id fixture); a failed getSearchTags makes the tags Failed and the next LoadTags asks again, while a source that declares none is Unavailable and is not asked twice; a re-emission of the installed list that changes only a pin, a setting or the version leaves paging, the selected feed and the grid as they were and sends no request (the fake client's search count stays), and an availability change sends nothing and Ready again restarts at page one; the gate hides, blurs and reveals and re-applies on a rules change; availability variants send no request; pinned feed order and TogglePinFeed; Refresh invalidates the cache once; spans recorded. From feed_lazy_grid_test port what is state: a page of 120 titles publishes 120 cards in one state; mounting only the covers near the screen is a view property, covered by ScrollBenchmark and the device check.
Commands: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:browse:jvmTest :data:sources:jvmTest :integration:jvmTest
Then the native step (section 16.3, build line 2, one acquire): :feature:browse:compileTestKotlinMacosArm64 :data:sources:compileTestKotlinMacosArm64.
Done when green.

**`series-vm`**

- Kind: shared. Modules: `:feature:series`
- Depends on: none
- Ports: `lib/screens/browse/installed_source_series_screen.dart`, `lib/utils/chapter_list_filter.dart`, `lib/state/preferences/chapter_list_preferences_store.dart`, `lib/sources/locked_chapter.dart`, `lib/models/manga_status.dart`
- Dart tests ported: `test/utils/chapter_list_filter_test.dart`, `test/screens/browse/series_chapter_list_filter_test.dart`

Fill in SeriesViewModel (design section 5.6). SeriesUiState.kt is frozen; the module file and the constructor are yours.

Port to chapters/ (pure, internal, tested without a view model) the Dart chapter_list_filter.dart: canonicalChapterIndices (last occurrence in reading order wins, number 0 never merged, whole number grouping is not needed yet but keep the parameter off), hasDuplicateChapters, chapterScanlators (by count then name, blanks ignored), chapterNumberText (12 and 12.5), and filterChapterIndices without the downloaded filter. Order: ascending is a stable sort by number, newest first is that list reversed, a novel keeps the source order and canSort is false. A list is a novel's when (details.medium ?: source.medium) == Novel (the Dart _isNovelMedium: a title's own medium wins, so a source that declares Both decides per title), and it is rebuilt when the details arrive after the chapters. Hide read keeps the resume chapter, every unread chapter and everything after the resume in reading order. The resume chapter is the one ResumeAction points at, Start fallback included: with no history it is the chapter with the lowest number (Dart _resumeTarget returns the first chapter then), so nothing is read before it and hide read drops nothing. The pure filterChapterIndices keeps the Dart branch for a null resume index (every read chapter goes) because its Dart tests pin it; the view model passes null only for an empty list.
SeriesViewModel:
- Phase: SourceUnavailable when the source is not installed, disabled or ContentRules.isSourceLocked (no request; watch the installed list as design section 5.5 says: reduce each emission with distinctUntilChanged, only an availability change moves the phase, a new rating floor re-applies the gate to the held details with no request, and any other emission reloads nothing); otherwise request details and chapters concurrently; Ready when the details arrive; the gate runs on the details (Hide gives Blocked and drops everything fetched, Blur gives coverBlurred until RevealCover); details failing with no header kept give Failed with Retry, a failed refresh keeps the page and sets message (an error UserMessage with the failure's text, one per failure, cleared by MessageShown(id) only when the id matches), not error; chapters failing set chapters.error and keep the header.
- Header from SourceManga: title, ImageRef cover with headers and source id, author, synopsis, tags, parseMangaStatus(status, completed), publisher, contentRating, communityRating, source name and medium. Fields are null or empty when absent.
- Chapters: built on DispatcherProvider.default from chapters(), ReadMarks.observe, ChapterListPreferences.settings and the screen's own query and scanlator; rows with splitLockedChapterTitle (title and lockedCountdown), labelAt(index) for a blank name, isRead, isResume. SetHideRead, SetMergeDuplicates and SetSort write ChapterListPreferences; SearchChapters and SelectScanlator are screen state, and ClearChapterFilters empties both and leaves the saved hide read and merge switches alone (neither can empty the list, so only the search or the group can). total is the count before filters and after the dedupe: the chapters go through distinctBy { it.id } first, in the order the source gave (the first chapter of an id wins), before the sort, the filters and the merge, so the lazy list's keys are unique.
- Dates: after the list is shown call chapterDates in rounds (at most 80) while the screen is open, merge times into the rows (a refreshed list keeps the dates an earlier copy had), isFillingDates meanwhile, a failure stops silently, and the rounds stop when done is true or the screen is cleared.
- Resume: ReadState.resumeChapterId present in the list gives ResumeAction(isContinue = true); otherwise the chapter with the lowest number and isContinue false. OpenChapter(id) for a known chapter and Resume set navRequest OpenChapter(ChapterRef(series, id)); an unknown id does nothing. Nothing handles it yet.
- Refresh: ResponseCacheInvalidator.invalidateAll() then reload details and chapters keeping the shown state (isRefreshing). Retry reloads after a failure.
- Trace TraceNames.SCREEN_SERIES around the first load.
Tests: port chapter_list_filter_test (hide read cases, merge duplicates cases including the tie that does not flip under reversal, the resume chapter represents its group, group chip, query matches a name or an exact number, filters combine, chapterNumberText) and series_chapter_list_filter_test where it is about rules (hide read removes rows and Continue still resumes, a search narrows and the count is the filtered count, group chips only with two or more groups, a novel has no sort); view model tests for every event and phase (MessageShown clears only a matching id), the gate (Blocked, Blur then Reveal), a failed refresh keeps the page and shows one message, ClearChapterFilters empties the search and the group and leaves hide read and merge as saved, a novel by the details medium on a Both source has no sort, hide read with no history drops nothing, concurrent load with a slow chapter list showing the header first, failure variants, dates rounds, resume variants with FakeReadMarks, preference writes and live reaction to a changed preference, refresh invalidating the cache, spans recorded; a re-emission of the installed list with the same availability (a pin, a setting write, a version bump) neither reloads the details nor the chapters (the fake client's call counts stay) and keeps the chapter list, and a changed rating floor re-applies the gate without a request; a source that repeats a chapter id lists it once, the first wins, total counts the kept chapters and dates and read marks match by id (duplicate id fixture).
Commands: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :feature:series:jvmTest :integration:jvmTest
Then the native step (section 16.3, build line 2, one acquire): :feature:series:compileTestKotlinMacosArm64.
Done when green.

**`benchmarks`**

- Kind: build-infra. Modules: `:benchmark`, `:androidApp`
- Depends on: `android-foundation`
- Ports: nothing (new code)
- Dart tests ported: none exist, so the tests are new

Wire the benchmarks of ADR 0008 and document them. Nothing is run on a device in this task (design section 15).

1. settings.gradle.kts: add include(":benchmark") as the only change (sanctioned edit, section 16.4).
2. benchmark/build.gradle.kts: a com.android.test module targeting :androidApp, minSdk 28, self instrumenting, with the dependencies libs.androidx.benchmark.macro.junit4, libs.androidx.test.uiautomator and libs.androidx.test.ext.junit. Use the androidx.baselineprofile plugin (libs.plugins.baselineprofile 1.5.0) if it works with AGP 9.4.1; if it does not, say so in the report and use the manual route: a BaselineProfileRule test that writes the profile and scripts/update-baseline-profile.sh that copies it to androidApp/src/main/baseline-prof.txt.
3. androidApp/benchmark.gradle.kts (applied from androidApp/build.gradle.kts, which you do not edit): a benchmark build type initWith release, signed with the debug key, not debuggable, matchingFallbacks release, same R8 rules as release. profileinstaller is already an app dependency. A non debuggable app can be measured only when it is profileable, and the main manifest belongs to android-foundation, so add the overlay androidApp/src/benchmark/AndroidManifest.xml (yours): a manifest with xmlns:android and xmlns:tools holding application > profileable android:shell="true" tools:targetApi="29", which only the benchmark variant merges. Check the merged manifests under androidApp/build/intermediates/merged_manifests: the benchmark one has the profileable element and the release one does not.
4. The journeys in benchmark/src/main/kotlin, finding nodes by resource id from the test tags in androidApp/.../ui/TestTags.kt (the shell task turns on testTagsAsResourceId): StartupBenchmark (cold and warm, StartupTimingMetric, CompilationMode None, Partial with baseline profile required, and Full), ScrollBenchmark (launch, Sources tab, add the repository given by instrumentation argument repoUrl, default https://boundless.moe/repo, install the source named by sourceName, Browse tab, open the source, fling the grid ten times, FrameTimingMetric and MemoryUsageMetric with Mode.Last), SeriesOpenBenchmark (open the first title and wait for the first chapter row), and BaselineProfileGenerator running the startup, browse scroll and series open journeys.
5. docs/performance/benchmarks.md: how to run each benchmark on the Honor foldable with adb and Gradle, the arguments, where results land, the ADR 0008 budgets to compare (cold start 500 ms with the profile, no dropped frames, 5 ms page query, memory within 50 MB retained after the scroll, with the image caches excluded), the memory procedure of design section 12 with its exact adb commands (reading A at rest, scroll the feed to the 400 page cap, leave the screen, adb shell am send-trim-memory moe.boundless.kmp RUNNING_CRITICAL, reading B from adb shell dumpsys meminfo, B minus A at most 50 MB), how to regenerate and commit the profile, that nothing has been run yet, and the checklist of the first run (it compiles, the profile is not empty, startup improves with the profile, frame timing has no janky frames, memory returns within 50 MB after the long scroll, nothing in StrictMode logs).
Verification here is configuration and compilation only: heavy (section 16.3, one acquire, the Gradle prefix as the build line): :benchmark compile for the benchmark variant and :androidApp:assembleBenchmark (the exact task names depend on the plugin; list them in the report), then the merged manifest check of item 3. Light: spotlessApply spotlessCheck.
Done when the benchmark module compiles and the app assembles in the benchmark build type.

**`android-sources`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-foundation`, `perf-runtime`, `image-resolver`, `sources-vm`, `content-settings`
- Ports: `lib/screens/settings/sources/sources_screen.dart`, `lib/screens/settings/sources/browse_repo_screen.dart`, `lib/screens/settings/sources/extension_settings_screen.dart`, `lib/widgets/catalog/source_listing_row.dart`
- Dart tests ported: `test/screens/settings/sources_layout_test.dart`

Compose screens over SourcesHomeViewModel, RepoCatalogViewModel and SourceSettingsViewModel (design sections 5.1 to 5.3). Replace the old sources/SourcesRoute.kt and SourcesScreen.kt.

Routes (the contract with the shell, stateless screens below them):
  @Composable fun SourcesRoute(onOpenRepo: (String) -> Unit = {}, onOpenSourceSettings: (String) -> Unit = {})
  @Composable fun RepoCatalogRoute(repoUrl: String, onBack: () -> Unit, onOpenSettings: () -> Unit)
  @Composable fun SourceSettingsRoute(sourceId: String, onClose: () -> Unit)
The defaults on SourcesRoute keep MainActivity (which still calls SourcesRoute()) compiling until the shell replaces it. RepoCatalogRoute has no defaults, nothing calls it before the shell: the hint shown when the gate hides every listing carries an Open Settings action that calls onOpenSettings, which the shell maps to the Settings tab (a screen cannot switch tabs by itself). Each route gets its view model with koinViewModel(parameters = { parametersOf(arg) }), collects state with collectAsStateWithLifecycle, shows MessageHost and NavRequestEffect (opening a repo or settings calls the lambda, then NavHandled), and passes state and one onEvent lambda to a stateless screen composable with @Preview functions.
Screens: SourcesScreen (the launch report card when state.launchReport is set (a line per WidenedHostsItem, keyed by sourceId), with a Dismiss button; medium filter segmented row, installed LazyColumn with keys and contentType, overflow menu per row with a remove confirm dialog and move up and move down enabled by canMoveUp and canMoveDown, check for updates row with progress, repositories with remove and an add field and button, the Sources notice of design section 5.1 with its info text as the last item, empty states, width capped to 720 dp and centered from 840 dp), RepoCatalogScreen (search field, medium filter, LazyColumn of listing rows keyed by id with the status button, loading, failed with ErrorState, the hidden restricted hint, the empty states of section 11), SourceSettingsScreen (cards per design: header, groups with Switch, FilterChip rows, OutlinedTextField with a password transformation for a secure field that commits on IME done or focus loss through field.textToCommit(typed) and sends SetText only when it returns text (an untouched or empty box sends nothing, so a saved secret is never wiped by a focus change) and then empties its box, and while isSet shows the supporting text sources_secret_saved ("A value is saved") and a TextButton sources_remove_saved_value ("Remove saved value") that sends SetText(key, "") (a plain field commits the same way through textToCommit), Behavior, Account shown only when state.account is non null with the log in button only when canLogIn, Content Rating segmented, Network with the declared hosts line, destructive Remove with a confirm dialog). Source icons through SourceIcon from ui/images. Strings in res/values/strings_sources.xml, every resource name prefixed sources_ (among them sources_remove_saved_value = "Remove saved value" and sources_secret_saved = "A value is saved"). Test tags on every interactive element: the benchmark names from ui/TestTags.kt, the rest in sources/SourcesTags.kt (the Remove saved value button per field key included); content descriptions on icons and badges.
Tests (androidApp/src/test, JVM): pure view helpers (rating and medium label mapping, the add repo field behaviour helper) and the screen state to action mapping where it is not a composable, among it the glue from a settings text field and its typed text to a SetText event or none: a plain field sends only a changed text, a secure field sends nothing for an empty box and the typed text otherwise, and the Remove saved value action sends SetText with an empty value (SettingsFieldUi.Text.textToCommit itself is tested in feature/sources).
Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck. Heavy (section 16.3): build line 1 (:androidApp:compileDebugKotlin :androidApp:testDebugUnitTest with -PcomposeReports=true) under one acquire, then scripts/check-compose-stability.sh and scripts/check-lazy-items.sh; an unstable parameter, or a lazy item without a key or a content type, is fixed before you report done.
Done when the app compiles and the tests pass. The orchestrator checks the screens on a device after the shell merges.

**`apple-sources`**

- Kind: apple-ui. Modules: `apple`, `:shared`
- Depends on: `apple-foundation`, `apple-images`, `sources-vm`, `content-settings`
- Ports: `lib/screens/settings/sources/sources_screen.dart`, `lib/screens/settings/sources/browse_repo_screen.dart`, `lib/screens/settings/sources/extension_settings_screen.dart`, `lib/widgets/catalog/source_listing_row.dart`
- Dart tests ported: `test/screens/settings/sources_layout_test.dart`

SwiftUI screens over the three sources state holders (design sections 5.1 to 5.3). They replace the old SourcesView.swift and SourcesModel.swift and the Kotlin SourcesScreenHolder (sanctioned edit: also delete the sourcesScreen() member of BoundlessApple.kt, section 16.4).

Views under Features/Sources (no NavigationStack of their own; the shell provides stacks and destinations, and navigation goes through NavigationModel and AppRoute from apple-foundation):
- SourcesView (keep this name and a no argument init, BoundlessApp.swift still builds it until the shell replaces it; until then it wraps itself in a NavigationStack with .navigationDestination for AppRoute.repoCatalog and .sourceSettings) lists installed sources and repositories: a List with sections, the launch report as the first Section when state.launchReport is set (updated count, a line per source with new host access, ForEach id sourceId, a Dismiss button), the medium filter as a Picker in the toolbar, swipe actions (pin, remove with a confirm), context menu with move up and move down (disabled by canMoveUp and canMoveDown), check for update and settings, a toolbar Check for Updates button with progress, a Section with a TextField and Add button, and the Sources notice of design section 5.1 (with its info text) as the last section footer. Empty states from section 11.
- RepoCatalogView(url) (.searchable, a medium Picker, rows with the status as the trailing Button, .refreshable, the hidden restricted hint with a button that switches to the Settings tab through NavigationModel, loading and ErrorStateView).
- SourceSettingsView(sourceId) a Form (header, groups, Toggle, a segmented or menu Picker for a select, multi select as toggled rows, SecureField for a secure text field that commits on submit or focus loss through field.textToCommit(typed), sending SetText only when it returns text (an untouched or empty box sends nothing, so a saved secret is never wiped by a focus change) and then emptying its box, and while isSet shows the note String(localized: "A value is saved") and a Button String(localized: "Remove saved value") that sends SetText(key, "") (same identifier as the Android tag), Behavior, Account, Content Rating Picker, Network, a destructive Remove with a confirmationDialog); leaves when navRequest is Close.
Each view owns a ScreenModel created lazily (apple-foundation lifetime rule), starts it in .task, uses onNavRequest and onUserMessage, reads each Kotlin list once per body, ForEach with ids, no AnyView. Icons through SourceIcon from Images. Width capped to a readable 720 on iPad and Mac. Accessibility labels on rows, badges and buttons, identifiers matching the Android test tags where they exist.
Tests in apple/Tests/SourcesTests: pure helpers (label mappings, the add repo input rule, the glue from a settings text field and its typed text to a SetText event or none: a secure field sends nothing for an empty box, and the Remove saved value action sends an empty SetText) and ScreenModel driven by a fake ScreenSource for the sources home (state in, event out).
Commands: heavy (section 16.3): build line 3 (the iOS build and the Mac build) under one acquire, then build line 4 (xcodebuild test, signed) under another. Format Swift with xcrun swift-format.
Done when all green.

**`android-browse-series`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-foundation`, `perf-runtime`, `browse-vm`, `series-vm`, `image-resolver`
- Ports: `lib/screens/browse/installed_source_browse_screen.dart`, `lib/screens/browse/feed_grid_screen.dart`, `lib/screens/browse/installed_source_series_screen.dart`, `lib/widgets/catalog/poster_card.dart`, `lib/widgets/catalog/poster_badges.dart`, `lib/widgets/catalog/rating_pill.dart`, `lib/utils/adaptive_layout.dart`
- Dart tests ported: `test/screens/browse/feed_lazy_grid_test.dart`, `test/screens/browse/series_chapter_list_filter_test.dart`, `test/screens/browse/series_ipad_layout_test.dart` (the cases named in the brief)

Compose screens over BrowseHomeViewModel, SourceBrowseViewModel and SeriesViewModel (design sections 5.4 to 5.6).

Routes (the contract with the shell):
  @Composable fun BrowseRoute(onOpenSource: (String) -> Unit, onOpenSources: () -> Unit)
  @Composable fun SourceBrowseRoute(sourceId: String, onBack: () -> Unit, onOpenSeries: (SeriesRef) -> Unit)
  @Composable fun SeriesRoute(series: SeriesRef, onBack: () -> Unit, onOpenChapter: (ChapterRef) -> Unit)
Each gets its view model with koinViewModel and parametersOf, collects state with collectAsStateWithLifecycle, applies NavRequestEffect and MessageHost, and renders a stateless screen with @Previews. onOpenSources is the action of the empty Browse state ("Install a source in Sources"): a screen cannot switch tabs by itself, so the shell maps it to the Sources tab. SourceBrowseRoute has no settings callback: the not installed, disabled and locked screens offer back only (design section 11).
Browse: a LazyVerticalGrid of source tiles with AdaptiveGridCells (icon, name, language, medium and rating badges, lock overlay for locked), the empty state whose action calls onOpenSources. Source browse: the Scaffold of section 5.5 (top bar with search field and a filter action while tags.showsFilterButton, LazyRow of FilterChips for feeds with long press to pin, shown while state.showsFeedRow, medium segmented row for sources with both, LazyVerticalGrid with AdaptiveGridCells(AdaptiveGrid.maxTileWidth(width), 12 dp), key = mangaId, contentType = "title", a full width footer item for loading, the error with Retry, Load more and the end, PullToRefreshBox, a snapshotFlow keyed on the pair (lastVisibleIndex, state.items.size) whose emissions pass through NearEnd.isNearEnd and send LoadMore (so a page that adds few titles, or a request that was ignored, with the index unchanged still asks again, and a first page that does not fill the window keeps loading; the count is the number of cards, not the grid's total, which includes the footer), a tap on a blurred cover sends RevealCover and on a revealed one OpenTitle, the tag ModalBottomSheet with the note about the first tag and its Loading, Ready, Unavailable and Failed states (Failed shows the message with Retry, which sends LoadTags), availability screens and every state of section 11). The cover card draws CoverImage, the title, chapter count text ("1 chapter", "N chapters" from plurals), StatusBadge and RatingBadge. Series: below 840 dp one LazyColumn (header, synopsis collapsed to four lines, Continue or Start button, sticky Chapters header with the filtered count, sort, search and a filter sheet with group chips only for two or more groups, merge only when hasDuplicates, sort only when canSort, then the rows keyed by id with contentType "chapter"); from 840 dp two panes with their own scrolling and a hoisted LazyListState so a fold or unfold keeps the chapter position; chapter rows with title, number, volume, group, date (relative text up to a week then the locale date), read mark, lock with the countdown; every state of section 11 (the empty filtered list offers Clear filters, which sends ClearChapterFilters, and a refresh that failed over a shown page arrives as state.message and shows through MessageHost). OpenChapter is passed to onOpenChapter and the shell ignores it. Item composables take the item and a hoisted callback (no lambdas capturing the item in the list, no list building inside items). Strings in strings_browse.xml (names prefixed browse_) and strings_series.xml (names prefixed series_). Test tags: the benchmark names from ui/TestTags.kt (browse_grid, title_card_<id>, feed_chip_<id>, browse_search, series_chapters, chapter_row_<id>, continue_button), every other tag in browse/BrowseTags.kt and series/SeriesTags.kt.
Tests (androidApp/src/test, JVM): the glue from (lastVisibleIndex, itemCount) pairs to LoadMore as a pure function over a Flow, including the pairs (19, 20) then (19, 22), which must ask twice (NearEnd itself is tested in core/common), date text, badge and plural mapping, column counts of the grid at 360, 600 and 1024 dp through AdaptiveGridCells. Dart tests: browse_grid_scale_test is not ported (the Cover size setting is not built; the column rule is tested through AdaptiveGridCells). From series_ipad_layout_test port "splits Info from Chapters at tablet widths" (two panes from 840 dp) and the two resize cases that carry the chapter offset and the Info offset (the hoisted scroll states); its dock, comments, swipe, selection, tracker recommendation and glass cases belong to later slices. feed_lazy_grid_test is a view property: keys and content types are checked in review and by ScrollBenchmark.
Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck. Heavy (section 16.3): build line 1 (:androidApp:compileDebugKotlin :androidApp:testDebugUnitTest with -PcomposeReports=true) under one acquire, then scripts/check-compose-stability.sh and scripts/check-lazy-items.sh; an unstable parameter, or a lazy item without a key or a content type, is fixed before you report done.
Done when the app compiles and the tests pass.

**`apple-browse-series`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `apple-foundation`, `apple-images`, `browse-vm`, `series-vm`
- Ports: `lib/screens/browse/installed_source_browse_screen.dart`, `lib/screens/browse/feed_grid_screen.dart`, `lib/screens/browse/installed_source_series_screen.dart`, `lib/widgets/catalog/poster_card.dart`, `lib/widgets/catalog/poster_badges.dart`, `lib/widgets/catalog/rating_pill.dart`
- Dart tests ported: `test/screens/browse/feed_lazy_grid_test.dart`, `test/screens/browse/series_chapter_list_filter_test.dart`, `test/screens/browse/series_ipad_layout_test.dart` (the cases named in the brief)

SwiftUI screens over BrowseHomeViewModel, SourceBrowseViewModel and SeriesViewModel (design sections 5.4 to 5.6), in Features/Browse and Features/Series. Views have no NavigationStack of their own; navigation goes through NavigationModel and AppRoute from apple-foundation.

- BrowseHomeView: AdaptiveGridLayout of source tiles (SourceIcon, name, language, badges, lock), the empty state with a button that selects the Sources tab.
- SourceBrowseView(sourceId): ScrollView with a LazyVGrid (AdaptiveGridLayout with AdaptiveGrid.maxTileWidth), ForEach over the cards with id mangaId and a CoverImage cell (blurred state, chapter count text from a localized plural, StatusBadge, RatingBadge as the opaque tinted capsules of the design system, no glass over covers), .searchable with .onSubmit(of: .search) sending Search, .refreshable sending Refresh, the feed chips, shown while state.showsFeedRow, in a .safeAreaInset(edge: .top) strip, all chips in one GlassGroup (DesignSystem, from apple-foundation: it wraps GlassEffectContainer only on iOS 26 and macOS 26, the app targets 17 and 14) with glassSurface(in: Capsule(), interactive: true) and the selected one tinted (context menu pins), the medium Picker for sources with both, a toolbar filter button shown while tags.showsFilterButton (popover on iPad and Mac, sheet on iPhone) with tag chips, the first tag note and the Loading, Unavailable and Failed states (Failed shows the message with Retry, which sends LoadTags), a cell that appears evaluates NearEnd.isNearEnd(index, cardCount) with the current count and sends LoadMore when it holds (so a page that adds few titles, or a request that was ignored, still asks again, and a first page that does not fill the window keeps loading), footer for loading, error with Retry, Load more and end, every state of section 11, Command R refresh and Command F focus search on Mac.
- SeriesView(sourceId, mangaId): LazyVStack with pinned section headers on iPhone, a two pane HStack when the size class is regular and the width is at least 840, header (cover, title, author, status, rating, tags), synopsis expand, the Continue or Start button (glassSurface in a Capsule, interactive), the chapter list with a Menu for sort, hide read and merge duplicates, a search field, group chips only with two or more groups, rows with title, number, volume, group, formatted date, read mark and lock with the countdown, all states of section 11 (the empty filtered list offers Clear Filters, which sends ClearChapterFilters, and a refresh that failed over a shown page arrives as state.message and shows through onUserMessage). OpenChapter requests are acknowledged and ignored.
Measure the body of SourceBrowseView on a 400 page fixture with Instruments (Time Profiler, or xcrun xctrace) if the task can run it, and put the time in the report; otherwise list it as a device check for the orchestrator. Over 4 ms goes to the orchestrator (design section 6.1). Each view owns a lazily created ScreenModel started in .task, uses onNavRequest and onUserMessage, reads each Kotlin list once per body, ForEach with ids, no AnyView, @Observable. Accessibility labels and identifiers (the same names as the Android test tags). Format Swift with xcrun swift-format.
Tests in apple/Tests/BrowseTests and SeriesTests (they run in the BoundlessTests bundle of apple-foundation): pure helpers (plural text, date text, badge mapping) and ScreenModel driven by fake sources for the browse and series states; NearEnd itself is tested in core/common. Dart tests: browse_grid_scale_test is not ported (the Cover size setting is not built; the column rule is tested by the Kotlin AdaptiveGrid parity test of apple-foundation). From series_ipad_layout_test port "splits Info from Chapters at tablet widths" (two panes from a regular size class and 840 pt) and the two resize cases that keep the chapter offset and the Info offset; its dock, comments, swipe, selection, tracker recommendation and glass cases belong to later slices. feed_lazy_grid_test is a view property: ids and lazy containers are checked in review.
Commands: heavy (section 16.3): build line 3 (the iOS build and the Mac build) under one acquire, then build line 4 (xcodebuild test, signed) under another.
Done when all green.

**`android-settings-shell`**

- Kind: android-ui. Modules: `:androidApp`
- Depends on: `android-sources`, `android-browse-series`, `content-settings`
- Ports: `lib/screens/settings/library/content_settings_screen.dart`, `lib/navigation/root_shell.dart`, `lib/navigation/shell_tabs.dart`
- Dart tests ported: `test/navigation/root_shell_test.dart`, `test/navigation/root_shell_sidebar_test.dart`

The Settings screen and the shell that wires every screen (ADR 0012, design sections 5.7 and 9).

- settings/SettingsRoute: Compose over SettingsViewModel: the Content section (a segmented control per rating, disabled with the reason text when matureLocked or restrictedLocked, the adult sources switch enabled only when canShowAdultSources) and the Sources section (update on launch switch, Clear saved logins and browser data with a confirm dialog and progress). MessageHost.
- navigation/: @Serializable route classes with a Dest suffix, so they do not clash with the screen composables of the same names: the tab roots BrowseDest, SourcesDest and SettingsDest and the argument routes SourceBrowseDest(sourceId), SeriesDest(sourceId, mangaId), RepoCatalogDest(url) and SourceSettingsDest(sourceId); one NavHost with three nested graphs (Browse: tab root, source, series; Sources: tab root, repo catalog, source settings; Settings: tab root); AppShell using NavigationSuiteScaffold with the suite type from currentWindowAdaptiveInfo (bar in Compact, rail otherwise), tab switching with popUpTo(startDestination) { saveState = true }, launchSingleTop and restoreState, reselecting the current tab pops to its root; destinations call the routes of android-sources and android-browse-series and map their lambdas to navigate: BrowseRoute(onOpenSource = navigate to SourceBrowseDest, onOpenSources = switch to the Sources tab), SourceBrowseRoute(onBack, onOpenSeries = navigate to SeriesDest), RepoCatalogRoute(url, onBack, onOpenSettings = switch to the Settings tab), SourcesRoute(onOpenRepo, onOpenSourceSettings), SeriesRoute(onBack, onOpenChapter ignored) and SourceSettingsRoute(sourceId, onClose); a tab switch from inside a screen uses the same popUpTo(startDestination) { saveState = true }, launchSingleTop and restoreState as the bar. OpenChapter is accepted and ignored. Tags: the tab_* names from ui/TestTags.kt, the rest in navigation/NavigationTags.kt and settings/SettingsTags.kt; strings in strings_settings.xml (names prefixed settings_) and strings_navigation.xml (names prefixed nav_).
- MainActivity: enableEdgeToEdge, BoundlessTheme, AppShell; Modifier.semantics { testTagsAsResourceId = true } at the root so the benchmarks find tags; tabs carry the tab_* test tags.
Tests (JVM): route argument round trip through the type safe route serialization (create the NavDestination args with the SavedStateHandle route decoder if available, else test the serializers), tab to route mapping, the cross tab callbacks (onOpenSources selects the Sources tab root, onOpenSettings the Settings tab root), the pure shell decisions (suite type per width class, reselect pops), SettingsRoute state to action mapping helpers.
Commands: light: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck. Heavy (section 16.3): build line 1 (:androidApp:compileDebugKotlin :androidApp:testDebugUnitTest with -PcomposeReports=true) under one acquire, then scripts/check-compose-stability.sh and scripts/check-lazy-items.sh, then :androidApp:lintDebug under another acquire.
Done when the app compiles, lint is green and the tests pass. The orchestrator runs the whole app on the foldable.

**`apple-shell-settings`**

- Kind: apple-ui. Modules: `apple`
- Depends on: `apple-sources`, `apple-browse-series`, `content-settings`
- Ports: `lib/screens/settings/library/content_settings_screen.dart`, `lib/navigation/root_shell.dart`, `lib/navigation/shell_tabs.dart`
- Dart tests ported: `test/navigation/root_shell_test.dart`, `test/navigation/root_shell_sidebar_test.dart`

The Settings screen and the shell (ADR 0012, design sections 5.7 and 9).

- Features/Settings/SettingsView: a Form over SettingsViewModel: Content (a Picker per rating, disabled with a footer explaining the floor when matureLocked or restrictedLocked, the adult sources Toggle disabled unless canShowAdultSources) and Sources (update on launch Toggle, Clear saved logins and browser data with a confirmationDialog and progress). ScreenModel, onUserMessage.
- Navigation/AppShell.swift: the style is a pure function AppShellStyle.style(isMac:, isPhone:, isRegularWidth:) tested in ShellTests. It returns the sidebar for every Mac and every iPad, whatever the size class, and the tab bar for an iPhone only, in every orientation (a Plus or a Max reports a regular width in landscape and must keep its tab bar). This is the owner's decision: the sidebar is a NavigationSplitView that the system collapses at compact widths (Split View, Slide Over, a narrow Stage Manager window), so the shell never swaps view trees when a window is resized. isRegularWidth does not change the result; it stays in the signature so that a TabView at compact iPad widths, if the owner ever asks for it, is a change inside this one function. The tab bar style is a TabView (Browse, Sources, Settings) with one NavigationStack per tab bound to the path in NavigationModel (a TabView keeps each tab's screens alive); the sidebar style is a NavigationSplitView with a List sidebar of the tabs and the selected tab's NavigationStack in the detail. Switching sidebar items replaces the detail stack, so the other tabs' ScreenModels are destroyed and only their paths survive: a documented limitation (design section 9), not something to work around here. Re-selecting a tab pops it; system glass on bars and the sidebar, no custom glass in the shell (ADR 0009, design section 9). Navigation/Destinations.swift: the one navigationDestination(for: AppRoute.self) switch mapping each AppRoute to RepoCatalogView, SourceSettingsView, SourceBrowseView and SeriesView, and the NavRequest destinations of every screen mapped to NavigationModel pushes; OpenChapter is acknowledged and ignored.
- BoundlessApp.swift: BoundlessApple.shared.start(userAgent:tracer:) with the SignpostTracer, then AppShell in a WindowGroup. macOS: default and minimum window size (480 by 400), keyboard shortcuts for switching tabs (Command 1 to 3), the SQLite shim stays.
Tests in apple/Tests/ShellTests: tab and route mapping, the shell style decision as a pure function (Mac gives the sidebar, iPhone in portrait and in landscape as a Max gives the tab bar, and an iPad gives the sidebar at a regular width and at a compact one, so a resize across the threshold never changes it), NavigationModel pops on reselect, SettingsView state to event mapping with a fake ScreenSource.
Commands: heavy (section 16.3): build line 3 (the iOS build and the Mac build) under one acquire, then build line 4 (xcodebuild test on the iPhone 18 Pro simulator, signed) under another. Format Swift with xcrun swift-format.
Done when all green.

**`catalog-integration`**

- Kind: shared. Modules: `:integration`, `:feature:sources`, `:core:security`
- Depends on: `android-foundation`, `apple-foundation`, `perf-runtime`, `image-resolver`, `apple-images`, `sources-vm`, `content-settings`, `browse-vm`, `series-vm`, `benchmarks`, `android-sources`, `apple-sources`, `android-browse-series`, `apple-browse-series`, `android-settings-shell`, `apple-shell-settings`
- Ports: nothing (new code)
- Dart tests ported: `test/sources/js_engine/js_extension_engine_test.dart`

Last, from the tip of master with every other task merged.

1. Remove the legacy screen: delete SourcesViewModel.kt, SourcesUiState.kt and SourcesViewModelTest.kt, and the legacy factory line of SourcesFeatureModule.kt (grep first: no Android or Apple file may still reference them). Delete the dead UnavailableSecretStore.kt and its test (engine design section 20 step 5; grep first).
2. integration/src/jvmTest: extend FeatureGraphTest to the real data layer (sourcesCompositionRoot like data/sources' IntegrationEnv with a fake network and the real QuickJS factory, preferencesModule, contentModule, libraryModule, imagesModule, tracingModule, the four feature modules) so every state holder resolves out of the real graph, and the end to end flows, each a test: install a sample source (publish it to a fake repository) through RepoCatalogViewModel and see the installed list and the Sources screen change; BrowseHome lists it; SourceBrowseViewModel loads three pages of a feed and stops at the end, a search, a tag filter, pinned feed order; the gate hides a restricted title and blurs a mature one once signed in (FakeAccountGate) and a locked restricted source sends no request; SeriesViewModel loads details and chapters of a title, sorts, filters, merges duplicates, reports a locked chapter's countdown and resumes with FakeReadMarks; SourceSettingsViewModel writes a secure setting and the source sees it on its next call while the state never held it; SettingsViewModel changes a rating action and the open browse screen re-applies it; the traced runtime records the source spans; LaunchUpdateSweep and LaunchReports resolve out of the real graph (no graph test resolved them before, and both app roots call the sweep), and runIfEnabled over a fake network updates a published source and leaves a LaunchReport that SourcesHomeViewModel shows and DismissLaunchReport clears; a repository manifest of 5,000 sources parses and maps in under 100 ms through the real SourceCatalogRepository and RepoCatalogViewModel (ADR 0008; two warm up runs, then the best of five, timed with kotlin.time.TimeSource). Reuse the shapes of SampleSource and FakeNetwork from data/sources jvmTest by copying what you need (they are internal to that module). integration/build.gradle.kts is yours: add the repository modules the real graph needs (core.js, core.network, core.database, core.security) and the JSON library; a library that is not in the version catalog goes to the orchestrator.
3. Run the whole verification: spotlessCheck, jvmTest for every module, verifySqlDelightMigration, then (heavy, section 16.3, each under its own acquire) build line 1 on the whole app (:androidApp:compileDebugKotlin :androidApp:testDebugUnitTest with -PcomposeReports=true) followed by scripts/check-compose-stability.sh and scripts/check-lazy-items.sh; the Android host tests of the modules this slice added or changed (:core:images, :core:tracing, :data:content, :data:library, :data:testing, :data:sources, :feature:sources, :feature:browse, :feature:series, :feature:settings and :integration, each as :module:testAndroidHostTest) under one acquire, because only the Android target flags a JDK 21 list member such as removeFirst (CONTRIBUTING rule 7); :androidApp:minifyReleaseWithR8 again, because the R8 check of perf-runtime ran before the serialization routes, Navigation and Coil existed (look at the mapping and configuration output for the new classes, and add keep rules to androidApp/proguard-rules.pro only where a library's own rules do not cover them: the file is yours for this, design section 16.4); :androidApp:lintDebug; build line 3 (the iOS and Mac builds); build line 4 (the Swift tests, signed). Fix what only the whole build shows in files you own; report anything in a file you do not own.
4. README.md layout block and ARCHITECTURE.md are updated by the architect and you own both now: add the benchmark module line to the README layout block (the module exists by now) and correct anything whose final shape differs. Leave docs/PORTING.md to the orchestrator, whose device checks decide the rows.
Commands: cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process spotlessApply spotlessCheck, then cd a local checkout && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process jvmTest verifySqlDelightMigration
Done when every command above is green and the report lists the device checks of design section 19 that remain.


## 17. Deviations from the Flutter app

Each for a reason. Every one is listed here, in two tables: behavior first, then the Dart tests that have no counterpart.

| Dart | Kotlin | Why |
| --- | --- | --- |
| Settings > Sources lists every repository's listings inline in a column | The Sources screen lists installed sources and repositories; a repository's catalog is its own lazy, searchable screen | A repository can list 5,000 sources, which a column inside a list cannot virtualize (ADR 0008). Dart's own `BrowseRepoScreen` is this screen |
| Counting sources per repository by fetching every repository on open | Not done | It would parse up to 5,000 listings per repository on every visit |
| Two browse layouts (pill grid, sectioned rails), a letter index for A to Z feeds, Cover size setting | One layout: feed chips and a grid | Out of this slice. Pinned feeds lead the chips and open first; Dart used pins only in the sectioned layout |
| The Browse tab shows rails from every source and a cross source feed | The Browse tab is a source picker | Search across sources is a later slice (PORTING.md); rails need the library for "in library" marks |
| A tag filter existed only for `similarTo` | A tag filter sheet in the source browse | The brief asks for the filters a source declares; `getSearchTags` is the only filter a source declares |
| Per source `Hide`/`Blur` through `resolveContentAction` with genre rules, Parental Controls, per title overrides, similar tag matching | Rating actions and the two floors only (`ContentRules`) | Genre rules and Parental Controls are later slices; `actionFor` is where they join |
| An installed restricted source is browsed and relies on per title ratings | A restricted source is not opened while restricted content is locked | Respects the gate on every path, not only at install. A lower override never opens it |
| Mature titles hide until signed in, and nobody can sign in yet | The same, through `SignedOutAccountGate` | Parity with a signed out Flutter app. The account slice rebinds the gate |
| Secure setting values loaded into the text field | The value never enters the state; `isSet` only, and a saved secret is removed by an explicit "Remove saved value" action | A password must not sit in a state object that views and logs can read |
| Credential headers an image source declared were sent to whatever host the image URL named, with the saved session of that host | `Authorization`, `Proxy-Authorization` and `Cookie` declared by a source, and the saved session's `Cookie` and `User-Agent`, are attached only to a host the source's allowlist permits (`HostPolicy.checkAddress`, which honors `allowAllHosts`); a reference with no source gets no session; the session is also looked up by the image's own origin only | Image loading bypasses the engine's host policy, so this keeps a source from sending its token, or the reader's saved login or solved security check, to a host of its choosing (a blind authenticated request through an image) |
| Image cache keyed by URL | Keyed by source, normalized URL and the scrambled flag, plus a size bucket in memory | Per source cleanup, no refetch after a security check, near sizes share an entry |
| `ImageCache` and flutter_cache_manager decode at the GPU texture limit unless a cell passes a size | Every cover is decoded at its cell's size | ADR 0008 |
| Chapter order from the reading settings, per comic setting | `ChapterListPreferences.newestFirst`, default true | The reading settings slice does not exist yet; it can own the value later |
| `List.sort` for chapter order (not stable) | A stable sort, newest first is the ascending list reversed | A tie must not flip with the order |
| `chapterDisplayLabel` joined the title and a lock emoji | `title` and `lockedCountdown` apart; each view draws its lock | Presentation (engine design, section 18) |
| `_resumeTarget` resolves the saved chapter by id, number and label with a chooser | A resume id that is in the list, else the first chapter | That resolver needs history, which is the library slice |
| Offline copy of a series for library titles (`SeriesDetailCache`) | None | Library and downloads slices |
| Pull to refresh invalidates `SourceHttpClient` | `ResponseCacheInvalidator` | The client is internal; the seam is public and one method |
| Comments, tracker metadata, similar titles, volumes, cover actions on the series page | Not built | Later slices (PORTING.md series rows); `similarTo` already exists in the client |
| `SettingsStore` change notification with `ChangeNotifier` | `Flow` of settings, `ContentAccess.rules` | ADR 0004 |
| Android and iOS share a widget tree | Two UIs over one state | ADR 0001 |
| A window is tablet class when its shortest side is at least 600 (`isTabletWindow`), the page splits in two from 800, and phones stay phone class in landscape | Classes come from the window width alone: 600 and 840 (Android from `currentWindowAdaptiveInfo()`, Apple from the size class and the measured width). A phone in landscape that is 600 or more wide gets 180 tiles, on Android the rail and past 840 the two pane series page (the rail is superseded by [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md): the shell has a bar or a docked sidebar by the shared chrome rule, and the tile and two pane rules stand) | The owner asked for layouts by available width, because foldables, split screen and Mac windows resize freely and a phone in landscape is a window like any other. An iPhone still keeps the tab bar in every orientation, decided by idiom (section 9) |
| The sidebar needs a window at least 700 wide with a shortest side of 600, docks from 1000, can be summoned, collapsed and pinned, and has an Auto, On or Off preference | Android shows the rail from 600. Apple shows the split view on every iPad and Mac, with the system's own collapse at compact widths (superseded by [ADR 0015](../adr/0015-navigation-follows-the-flutter-app.md): both platforms use the Flutter thresholds through one shared rule, Android has no rail, and an iPad window under 700 pt shows the `TabView`) | The sidebar preference and its animation are chrome the platforms now draw themselves. The thresholds differ because Material's classes decide on Android and the system decides on Apple |
| "Update sources on launch" and "Show restricted sources when browsing a repo" sit on the Sources screen | Both are in Settings, under Sources and Content | One home for preferences. The Sources screen stays a list of what is installed |
| The Sources screen can switch between a List and a Grid layout, saved in the theme (`SourcesLayout`) | A list only | The switch is appearance chrome; the grid cases of `sources_layout_test` are not ported (17.1) |
| `boundless://addrepo` opens the Sources screen with the repository field filled | Not handled in this slice. The add field takes an address by hand or by paste. Handled by the navigation work ([library-history.md](library-history.md) section 12.7) | Out of scope for this slice |
| A failed install opens an "Install Failed" dialog | A `UserMessage` in a snackbar or an alert, error styled | One message channel for every screen (section 4) |
| The series page is ready only when the details and the chapters have both loaded | Ready when the details arrive; the chapter list has its own loading and error state | A slow chapter list must not hide the title (section 5.6) |
| The launch update reported nothing | A `LaunchReport` kept until dismissed, shown on the Sources screen | An update that widened a source's hosts must not be lost behind a later "up to date" (section 5.1) |

### 17.1 Dart tests without a counterpart, and the cases that are ported

| Dart test | What is ported, and what is not |
| --- | --- |
| `browse_grid_scale_test` | Not ported: the Cover size setting does not exist in this slice. The column rule is covered by `AdaptiveGridTest`, the Android `AdaptiveGridCells` test and the Apple parity test |
| `feed_lazy_grid_test` | The state part: a page of 120 titles is 120 cards in one state (`browse-vm`). Mounting only the covers near the screen is a view property, checked in review and by `ScrollBenchmark`; there is no JVM counterpart |
| `series_ipad_layout_test` | Ported: "splits Info from Chapters at tablet widths" (two panes from 840), "a resize carries the chapter offset" and "a resize carries the Info offset" (the fold case). Not ported: the Info, Read and Comments pages and the dock, the comments thread and its draft, download buttons, swipes, selection, tracker recommendations, the more tags chip, glass finish and status bar cases. They belong to later slices |
| `series_chapter_list_filter_test` | Ported: hide read with Continue, search and the filtered count, group chips with two or more groups, the novel without a sort switch, the sort setting. Not ported: downloaded only (downloads slice) |
| `sources_layout_test` | Ported: the list as default (installed and catalog sources, pinned first), the unpin action. Not ported: the grid layout, the toggle and its saved choice, the text scale and wide window column cases. The Dart medium filter has no test, so ours is new |
| `root_shell_test`, `root_shell_sidebar_test` | Ported: tab to route mapping, the tab bar on phones and the sidebar on tablets as pure decisions, reselect pops. Not ported: docking, summoning, collapsing and pinning the sidebar and its saved choice, its animation, the Appearance row, the Mac pill, the drawer and the migration pill, the floating tab bar sizing |
| `content_settings_render_test` | Ported as `SettingsViewModel` state (the floors, the disabled pickers); the rendering is each platform's own |

## 18. Risks and open questions

1. **Android dependency resolution is unproven.** The new set (Navigation Compose 2.10.2, adaptive 1.3.0 and the navigation
   suite from the Compose BOM, Coil 3.6.3, tracing 2.0.4, profileinstaller 1.4.1, the serialization plugin through the app
   convention plugin) was checked against Maven metadata but never resolved by Gradle here. `coil-network-okhttp` is built
   against OkHttp 4.12 while Ktor 3.6.0 brings OkHttp 5.5.0; `android-foundation` is the first to resolve it and decides
   between pinning OkHttp and `coil-network-ktor3`. It also checks that the serialization plugin works with AGP 9.4.1's
   built in Kotlin.
2. **Native compile of the new modules is unproven.** `core/images`, `core/tracing`, `data/*` and the feature modules were
   compiled for the JVM only. `apple-foundation` is the first Kotlin/Native build of everything, and each shared task
   compiles its own modules and tests for native (16.3, build line 2), so a JVM only API in `commonMain` or `commonTest`
   is found by the task that wrote it.
3. **Baseline profile plugin and AGP 9.4.1.** `androidx.baselineprofile` 1.5.0 may not support it. `benchmarks` falls back to a
   `BaselineProfileRule` test and a copy script, and says so.
4. **Generic holder export to Swift.** `ScreenHolder<S, E>` with a sealed interface as `E` may not export cleanly. Fallback in
   section 4: a thin holder class per screen.
5. **SwiftUI state lifetime.** A `@State` initial value is evaluated for every view init, so a screen model must not start
   work in `init`. The lifetime rule is in `apple-foundation`'s brief and tested.
6. **Foldable behavior.** The Honor foldable is the device that proves the adaptive claims: fold and unfold mid scroll, a
   window resized to a split screen, and the two pane series page. The two pane page starts at 840 dp and a large foldable's
   inner display is close to that width, so the unfolded Honor may get one pane in one orientation and two in the other. Only a
   device shows it (section 19, item 3).
7. **Locked mature titles.** With nobody able to sign in, mature titles are hidden for everyone until the account slice. That
   is parity with a signed out Flutter app but may surprise: Settings says why.
8. **`getSearchTags` cost.** It can be a network call. It is fetched only when the filter opens and remembered for the engine's
   life, but a source whose tags need a challenge fails until the web view slice.
9. **Quickjs on Android release builds.** The R8 check in `perf-runtime` is configuration evidence only; the device smoke
   (load a source and search in a release build) is the orchestrator's and stays open from the engine plan.
10. **Image headers, sessions and the host policy.** Dropping credential headers and the saved session for hosts off a
    source's allowlist could break a source that serves covers from an undeclared host: with a token, or from a site behind a
    security check the reader solved. The allowlist governs sessions as it governs declared credentials, because otherwise a
    source could aim a cover URL at a site it may not reach and make the app send the reader's saved login there. The fix for
    a source is to declare the host, or for the reader to allow all hosts for it.
11. **The hosted Swift test bundle.** It runs in the signed app on the simulator, so the app's start (the Koin graph, the
    Keychain) is part of every test run; the `perl alarm` and the test time limits of 16.3 bound a hang. The project's
    `OTHER_LDFLAGS` would link the static Kotlin framework a second time into the bundle and start a second Kotlin/Native
    runtime, so the bundle gets its own flags (`apple-foundation`, item 9); if the Kotlin symbols do not resolve through the
    host, the fallback is a bundle with no host, which never launches the app.
12. **`androidx.tracing` 2.0.4 is the 2.x rewrite.** `Trace.beginAsyncSection` may have moved. `android-foundation` checks the
    resolved library and pins 1.3.0 if it did, before `perf-runtime` writes `AndroidTracer`.
13. **State lost on iPad and Mac tab switches.** The detail column swaps the stack, so a feed reloads from page 1 after the
    reader visits another sidebar item (section 9). A `ScreenModel` store in `NavigationModel` is the fix if a device shows it
    matters. A window resize swaps nothing: the same split view stays and the system collapses it.
14. **A page republishes the list.** 8,000 references per page and a Swift copy per `body` are accepted at the cap; the Swift
    cost is measured, and a chunked state is the fix if a `body` exceeds 4 ms (section 6.1).

## 19. Integration checklist (orchestrator, after the tasks)

1. Both composition roots list the modules of section 3. Check `BoundlessApplication` and `BoundlessApple.start` against it.
2. Run `./gradlew spotlessCheck jvmTest` for the whole build, then `:androidApp:assembleDebug :androidApp:lintDebug`,
   `:androidApp:minifyReleaseWithR8` again (the keep rules must cover the final set: serialization routes, Navigation, Coil,
   quickjs-kt, SQLDelight), `scripts/check-compose-stability.sh` on a `-PcomposeReports=true` compile and
   `scripts/check-lazy-items.sh`, the Apple tests (`macosArm64Test`, `iosSimulatorArm64Test`, signed), the Swift tests of build
   line 4 (signed) and the Xcode builds for both schemes. Then `./gradlew check` under one heavy acquire (16.3), or at least
   `testAndroidHostTest` of every KMP module of this slice: it compiles the shared code against the Android API, the only
   place a JDK 21 list member such as `removeFirst` is caught (CONTRIBUTING rule 7), and `jvmTest` does not do that.
3. Run the app on the Honor foldable (Android 14), an iPhone and iPad simulator and the Mac with a repository that serves a
   source: install it, browse a feed to the third page, search, filter by a tag, open a title, sort and filter chapters, switch
   tabs and back, fold and unfold mid scroll, rotate. Use the demo repository `boundless.moe/repo`. Two checks that no unit test
   can make: (a) open a series page on the unfolded Honor in **both orientations** and note which one shows two panes, because
   the 840 dp line sits near a large foldable's inner width and the two pane layout may show only in landscape; do not assume
   it shows whenever the phone is unfolded, and if the owner wants two panes in both, the line is the one constant in
   `WindowWidthClass` and its Apple twin. (b) Drag an iPad window through Split View and Slide Over across the compact width
   on a source browse screen and a series page, and confirm the screen and its scroll position survive the system collapsing
   the split view.
4. Run the benchmarks once (`docs/performance/benchmarks.md`) and compare with the budgets of ADR 0008; commit the generated
   baseline profile. Run the memory procedure of section 12: retained memory after the long scroll and a memory warning is
   within 50 MB of the start, and the Swift `body` of the source browse screen stays under 4 ms on the 400 page fixture.
5. Update `docs/PORTING.md`: Browse feeds per source, Series page, Per-source settings screen and Install, update and remove
   sources move only as each is verified on a device. The note under the table lists what waits.
6. Delete `core/security/.../UnavailableSecretStore.kt` and its test if `catalog-integration` has not (engine design, step 5).
