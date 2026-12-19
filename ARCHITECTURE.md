# Architecture

## Layers and the one rule

Dependencies point down only. A module may use modules in a lower row, never a higher or the same row.

| Layer | Modules | Holds |
| --- | --- | --- |
| App | `androidApp`, `apple/*`, `shared` | UI, platform wiring, dependency injection start |
| Feature | `feature/*` | One screen's state holder, state and events. Pure Kotlin, no UI toolkit. A feature never uses another feature |
| Data | `data/*` | Repositories: where data comes from, DTOs, mapping to domain types. A data module never uses another data module (the one carve out is `data/testing`, below) |
| Core | `core/*` | Models, error and result types, HTTP, database, preferences, JavaScript runtime, secure storage, the web view contract the UI implements, the image and tracing contracts |

Test doubles are not a layer. `core/testing` holds fakes of core contracts, `data/testing` fakes of data contracts (it sits a
layer up because it needs them, so it is the one data module that uses `data/sources`, `data/content`, `data/library` and
`data/reader`: the carve out to the rule above), and `integration` holds tests that need every layer. Production code depends on
none of them.
`integration` builds the real graph (a database file under the settings of a device, the preferences, the installer, the QuickJS
engine, the library with its update check and every feature module) and drives the state holders the way a view does. Only the
network is faked, and the clock and the database driver are wrapped so a test can move time and count statements. It runs on the
JVM only, and its scale tests hold the Library to the budgets of [ADR 0008](docs/adr/0008-performance.md) at 10,000 titles
([docs/performance/library.md](docs/performance/library.md)) and the reader to its budgets at 2,000 chapters, 200 pages and a
200,000 character novel with 5,000 marks ([docs/performance/reader.md](docs/performance/reader.md)). The reader's flows list the
reader modules after the library modules, as the app roots do, and play the renderer: the platform's picture decoding and text
measuring are the only things left out. `LookFlowTest` drives the look over the same graph: a stored choice, a restored Flutter
backup and an OS change fed to the hub each reach the look the service publishes. `benchmark` is an Android test module that measures start up, scrolling and the reader of
`androidApp`; it ships nothing.

A use case that joins two data modules (the library update check needs the library and the sources) is a contract in one of them
and an implementation in the feature module that needs it, because the feature layer is the one that may use both
([ADR 0014](docs/adr/0014-library-background-work.md)).

`core/model` depends on nothing. `feature/*` never touches a DTO, a database row or an HTTP type, and `data/*` never
returns one: both sides of a boundary only see domain types from `core/model`.

## Data flow

```
View  -event->  ViewModel  -call->  Repository  ->  HTTP / database / preferences
View  <-state-  ViewModel  <-Outcome-  Repository
```

- **One state per screen.** A screen has one immutable `UiState` published as a `StateFlow`, and one `onEvent` entry
  point. Views hold no logic beyond layout.
- **Outcomes, not exceptions.** A repository returns `Outcome<T>`; failure carries an `AppError` whose message is safe to
  show as written. Nothing throws across a module boundary, so Swift never meets an uncaught Kotlin exception.
- **Cancellation is never swallowed.** Code that catches broadly rethrows `CancellationException`.

## Where things live inside a module

```
<module>/src/commonMain/kotlin/moe/boundless/<layer>/<name>/   shared code
<module>/src/<platform>Main/...                                 only what the platform must supply (expect/actual)
<module>/src/commonTest/...                                     tests run on every target
```

- Package equals module path: `:data:sources` is `moe.boundless.data.sources`.
- A module's public API is what its `README` section here promises. Everything else is `internal`; library modules build
  with `explicitApi()` so nothing becomes public by accident.
- One top level type per file, named after the file, except that a small group of closely related types (a sealed
  hierarchy, a contract and its value types) may share a file named for the group. A file that grows past about 300 lines
  is split by responsibility.
- `expect/actual` is a last resort. Prefer an interface in common code with a platform implementation supplied by DI.

## Dependency injection

Koin, with one `Module` per Gradle module declared next to the code it wires, and one composition root per app that
lists them (`BoundlessApplication` on Android, `BoundlessApple.start` for Apple). The only code that asks Koin for a type
outside a module definition is the composition root, the Apple entry points in `shared` (`Screens`, `Services`), on Android the
route of each screen, which asks for its state holder with `koinViewModel` and the route arguments as parameters, the Android
worker of the library update check, which WorkManager builds itself and which asks for the `LibraryUpdateRunner` contract and the
`ErrorLog` ([ADR 0014](docs/adr/0014-library-background-work.md); Apple reaches the runner through `Services`), and the Android
activity and the Apple link and shortcut handlers (through `Services`), which ask for the two mailboxes of `feature/shell` that
carry a link or a shortcut to the shell ([ADR 0015](docs/adr/0015-navigation-follows-the-flutter-app.md)).

The Android `DownloadService` asks for the `DownloadEngine` and the `DownloadStore` in the same way (a service is built by the system), and the Apple
`Services.downloads()` hands the engine to Swift as `DownloadsBridge`. Nothing else outside the roots reaches the engine; the other features
use the `DownloadQueue` contract in `data/downloads` ([the downloads design](docs/design/downloads.md)).

`LookService` and `LookEnvironmentHub` have no Koin caller outside the roots (`BoundlessApplication`
on Android, which starts the service and hands the hub to the activity's environment source) and the Apple `Services` (`look()`, one
`LookBridge` for Swift); every screen receives the look as a value. The one appearance read outside them is the Android series
route, which takes `AppearancePreferences` for the Dynamic Cover Accent switch.

The reader adds two more places. Its route asks for `ReaderViewModel` with the chapter as the one parameter and for
`ReadingSettingsViewModel` with the kind (and the surface, for the quick sheet) the same way, and Apple reaches them through
`Screens.reader` and `Screens.readingSettings` and the platform bridge through `Services.readerPlatform()`. And on Android the
reader's leaf composables read a few contracts from `KoinPlatform` once, when they enter the composition, because a `RecyclerView`
adapter, the chrome and a share card editor are built inside layouts that have no parameter list to carry them: `ReaderDevice`,
`ReaderPreferences`, `ReaderLoaders`, `ImageRequestResolver`, `ImageDescrambleGateway`, `DispatcherProvider`, `Tracer` and, when the
device has one, `BatteryReader` (`ReaderRoute`, `ReaderLoaderEffect`, `ComicReaderBody`, `NovelReaderBody`, `ShareCardEditor` and
`ChromeDeps`). Nothing else in `androidApp` does this. The reader's three modules (`readerPreferencesModule`, `readerDataModule`,
`readerFeatureModule`) are listed after the library modules, and the platform seams that `readerFeatureModule` binds quiet defaults
for (`PageWarmer`, `NetworkClassSource`, `ReaderDevice`) are replaced by listing the app's own module after it.

## Storage

See [ADR 0003](docs/adr/0003-storage.md): relational data in SQLite through SQLDelight, small typed settings in
DataStore, secrets in the platform keystore, large blobs as files. The library, its categories, read marks and history are
[ADR 0013](docs/adr/0013-library-data-model.md).

## Quality gates

`./gradlew check` runs, per module: ktlint through Spotless, compiler warnings as errors, and the tests. A shared module's
tests run on the JVM and, as Android host tests, against the Android API, which is the only place a JDK 21 list member such
as `removeFirst` fails. Android lint runs on the app. See [ADR 0006](docs/adr/0006-formatting-analysis-and-tests.md).

CI (`.github/workflows/ci.yml`) runs the format check, the JVM tests, the debug build and lint, and on a Mac the native tests
and the iOS build. The Android host tests, the Swift tests (`xcodebuild test`, signed, on a simulator) and the two scripts
below belong to the integration checklist of [the catalog design](docs/design/catalog-browse-series.md), section 19.

Two scripts guard the Compose rules of [ADR 0008](docs/adr/0008-performance.md): `scripts/check-compose-stability.sh` reads the
compiler's report and fails on an unstable parameter, and `scripts/check-lazy-items.sh` fails on a lazy list item without a
`key` and a `contentType`. How to run them and what the performance tooling found is in
[docs/performance/runtime-checks.md](docs/performance/runtime-checks.md).

## Screens

Every screen is a `ScreenViewModel<UiState, Event>` in a `feature/*` module. A one shot result (navigate, show a message) is
a field of the state that the view clears with an event, so nothing but the state flow reaches Swift. See
[the catalog, browse and series design](docs/design/catalog-browse-series.md), [the library, history, navigation and search design](docs/design/library-history.md)
and [ADR 0015](docs/adr/0015-navigation-follows-the-flutter-app.md), which makes the navigation follow the Flutter app and supersedes
ADR 0012. The reader, comic and novel, is one holder with six controllers behind it ([the reader design](docs/design/reader.md)); the
pages are drawn and decoded by each platform ([ADR 0016](docs/adr/0016-comics-renderer-technology.md)) and the novel text is laid out
by each platform's text engine and paginated by shared code ([ADR 0017](docs/adr/0017-novel-text-layout.md)).

## The look

The native apps wear the Flutter look on the Library, History, Browse, Search, Sources, Series, More, Settings and Appearance
screens, with native controls ([ADR 0018](docs/adr/0018-flutter-look-in-native-apps.md), [the design](docs/design/flutter-look.md)).
It is data first and the UIs only draw it:

- `core/model/design` holds the tokens (`SurfaceTokens`, `AccentPalette`, `GlassRecipe`, `PanelType`) and the pure rules
  (`AppearanceSettings`, `LookEnvironment`, `LookResolver`), with no UI toolkit. `core/preferences` stores the choices
  (`AppearancePreferences`) and reads and writes the Flutter `app_theme_store_v1` document (`AppThemeBlob`).
- `feature/settings` holds `LookService`, which resolves the stored choices and what the OS says into one `ResolvedLook` published as
  a `StateFlow`, `LookEnvironmentHub`, which each platform feeds with its OS state, and `AppearanceViewModel`.
- Android: `ui/theme` builds the `PanelTheme` (Material color scheme, shapes, typography, fonts) from the look once per change, and
  `ui/panel` is the look aware kit. Apple: `DesignSystem/Look` holds `Look` (a value read from `@Environment(\.look)`) and the
  environment feeder, and `DesignSystem/Panel` is the kit.
- A screen never branches on Normal or Liquid Glass; the kit does. Glass is painted on Android (`drawWithCache`, no blur) and the
  OS's own on Apple 26 and newer, grouped in a `GlassGroup`, with at most six shapes on a screen and none in a cell or row.

The budgets and the device checks are in [docs/performance/look.md](docs/performance/look.md).

## Performance and design

Budgets and rules that apply from the first screen are in [ADR 0008](docs/adr/0008-performance.md). The look of each
platform, including Liquid Glass on Apple, is in [ADR 0009](docs/adr/0009-design-system-and-liquid-glass.md). Images are
in [ADR 0011](docs/adr/0011-image-pipeline.md). The reader's budgets and where each is held are in
[docs/performance/reader.md](docs/performance/reader.md), the look's in [docs/performance/look.md](docs/performance/look.md).
