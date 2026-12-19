# Look performance

The budgets of the Flutter look, where each one is held and how it is measured, and the device checks that move the Platform row
"Flutter look: tokens, Normal and Liquid Glass, Appearance page" of [../PORTING.md](../PORTING.md) from `partial` to `done`. The rules
are section 8 of [the design](../design/flutter-look.md), the checks are its section 10, and the budgets they extend are
[ADR 0008](../adr/0008-performance.md) (amended by [ADR 0018](../adr/0018-flutter-look-in-native-apps.md)).

**What has run.** The shared half runs on every `:integration:jvmTest` (`LookFlowTest`) and in the unit tests of the look modules. The
static gates of the next section ran once on the slice as merged. Nothing native has run on a device: the device checklist at the end
is empty and the orchestrator fills it in.

## The budgets

| Budget | Value |
| --- | --- |
| Scrolling | Every frame at the display rate, in Normal and in Liquid Glass |
| Library page query | Unchanged: 5 ms at the 95th percentile at 10,000 titles |
| Cold start | Within 20 ms of the build before the look (fonts load lazily) |
| Glass on Apple | At most 6 glass shapes visible on a screen, not counting what the system draws (bars, sheets); none in a cell or row; all siblings in one `GlassGroup` |
| Glass on Android | Painted with `drawWithCache`: no `Modifier.shadow`, no `RenderEffect`, no `Modifier.alpha` or `graphicsLayer` on a glass container |
| Backdrop | One static layer per screen, drawn once, absent when effects are reduced |
| Drawing code | No allocation per frame; gradients keyed by (accent id, tier, surface) |

## What is checked where

| Budget or rule | Held by | How it is measured | Runs on |
| --- | --- | --- | --- |
| Tokens equal the Dart values, contrast at 4.5 over every palette and surface, the resolver matrix, the glass radius and painted opacity numbers | the tests of `core/model` | asserted by the build | JVM |
| A stored choice, a restored Flutter backup and an OS change each reach the look, the Mac first run, unknown fields survive an export | `LookFlowTest` in `integration` | asserted by the build, over the real preferences, blob adapters, hub, service and `AppearanceViewModel` | JVM |
| Compose parameters are stable, so a recomposition of a kit cell is skipped | `scripts/check-compose-stability.sh` | reads the compiler report of `:androidApp:compileDebugKotlin -PcomposeReports=true` | JVM, with an Android compile |
| Lazy lists pass `key` and `contentType` | `scripts/check-lazy-items.sh` | reads the sources | any machine |
| No glass in a cell or row, at most 6 glass shapes per Apple screen | `GlassBudget` and `GlassPlacement` (`apple/Tests/LookTests/GlassBudgetTests.swift`, `GlassPlacementTests.swift`); `LookDiagnostics` reports an overrun to the unified log in DEBUG builds | counted per screen name | Apple tests, then a device |
| Painted glass allocates nothing while drawing | `drawWithCache` in the kit; a code review item | read the kit; a Perfetto trace of the Library scroll in Liquid Glass shows no allocation spikes | review, then the Honor phone |
| The library page query is unchanged | `LibraryScaleTest` (`:integration:jvmTest`) | the 5 ms budget of [library.md](library.md), no look code is on that path | JVM |
| Scroll frames in both looks | `ScrollBenchmark#scrollFeed` of [benchmarks.md](benchmarks.md) and the Library deep page check of [library.md](library.md), run once per look | the 99th percentile `frameOverrunMs` at most 0; `Janky frames: 0` in `gfxinfo` | the Honor phone |
| Cold start | `StartupBenchmark#coldStart[profile]` of [benchmarks.md](benchmarks.md), before and after the look | the median `timeToInitialDisplayMs` within 20 ms of the earlier median | the Honor phone |
| The 10,000 title scroll and the glass budget on a busy screen | the seeded library of [library.md](library.md) in Liquid Glass | Instruments (Hitches, Core Animation) on an iPhone and an iPad; the scroll of the Library on a Mac | a device |

The Compose and SwiftUI rules of section 8 that no tool can prove (an item lambda that allocates, a `.shadow` per grid cell, a
`.drawingGroup` over glass, a `Color` built inside a lambda) are review items, as in ADR 0008.

## How to run the static gates

Under the heavy lock, one Gradle build at a time:

```sh
until mkdir /tmp/kmp-heavy.lock 2>/dev/null; do sleep 15; done
./gradlew :androidApp:compileDebugKotlin -PcomposeReports=true
rmdir /tmp/kmp-heavy.lock
scripts/check-compose-stability.sh
scripts/check-lazy-items.sh
```

The stability script fails on an unstable parameter of a composable; a domain type missing from `androidApp/compose-stability.conf`
is the usual cause. [runtime-checks.md](runtime-checks.md) explains how to read a report.

To run a benchmark in each look, set the look through the app before the run and keep it: `tap_id more_appearance`, then
`tap_id appearance_theme_flat` or `tap_id appearance_theme_glass` (and `appearance_display_amoled` for AMOLED). The choice is stored,
so a cold start of the benchmark keeps it. Record the look in the name of the result.

## What `LookFlowTest` proves

All of it over the production graph (`RealGraph`), with only the network, the clock and the database driver replaced:

- Every stored choice (display mode, accent, Normal or Liquid Glass, Reduce Visual Effects, font) written through
  `AppearancePreferences` reaches the look the service publishes; the two choices the look does not carry (Dynamic Cover Accent, text
  scale) are stored and leave the look as the resolver gives it.
- The Wallpaper accent shows Default with no system color, takes the color the hub is fed, keeps the last color while the OS is silent,
  and is never offered or cached on an iPhone.
- Feeding the hub moves an Apple look between Normal and real glass (an OS with glass, Low Power Mode, Reduce Transparency, a hot
  device, Increase Contrast), and Reduce Visual Effects drops glass. On Android glass is always painted and power saving drops only the
  backdrop.
- A Flutter `app_theme_store_v1` document restored through the blob adapter changes the look and the stored settings; the first export
  gives the document back, and after another choice the export still carries the fields Kotlin does not map. Damaged values fall to the
  defaults, the Wallpaper id is kept with no color, and the old `cosmicOrange` id shows Nova.
- The Mac first run starts in AMOLED and Liquid Glass (Normal until macOS 26 reports glass), a later choice is not undone by a second
  first run, a backup restored before the first run is kept, and the Mac caches its system color.
- The Appearance state holder follows a choice, a restore and the hub together with the service.

## Findings

- **A DataStore collector that starts while a write is in flight can miss that write.** Seen with `androidx.datastore` 1.2.1 on the
  JVM while writing `LookFlowTest`: a `settings.first { ... }` started while the look service was caching the system accent did not
  return for 20 seconds, although a fresh read showed the value, and a test write that overlapped the service's first subscription
  left the look stale until the next write. A collector that was already running received every later write (480 runs of the flow
  scenarios, none lost). In the app the only write that can overlap the service's subscription is its own accent cache, whose value
  the hub already carries; an Appearance page opened in the instant of a write could show the earlier value until the next write.
  The test waits for the service to follow the hub before it writes, and reads the store afresh each time it waits for a value.

## Static gate results

Run on the slice as merged (master `6874281`) plus this task, under the heavy lock, on 2026-10-19. `check` ran without the iOS
simulator tests (`-x iosSimulatorArm64Test`), which the orchestrator runs on a device. The native test compile of every module needs a
Gradle heap above the 2 GB of the light gate: at `-Xmx2g` it ran out of memory, at `-Xmx5g` it finished.

| Gate | Result |
| --- | --- |
| `:androidApp:compileDebugKotlin -PcomposeReports=true` | builds |
| `scripts/check-compose-stability.sh` | 748 composables checked, none unstable. The slice introduced no unstable parameter, so nothing was changed |
| `scripts/check-lazy-items.sh` | 60 lazy item calls checked, all pass |
| `:shared:macosArm64Test` | passes |
| `check` of every module | fails in four places, none in a file of this slice; see below |

What failed in `check`, first the one the look slice caused:

- `NovelFontFilesTest` (`:integration`): "the Android family files are the ones that name the fonts" counts every `.xml` in
  `androidApp/src/main/res/font` and expects the 13 novel families. The theme layer added `bricolage_grotesque.xml` (commit
  `53320fb`), so it finds 14. The test should count only the `novel_` family files (`it.extension == "xml" && it.name.startsWith("novel_")`);
  with that one change it passes. The file is outside this task's paths.
- `core:model` and `data:backup` do not compile their tests for macOS (`BackupSectionsTest.kt:47`, a backtick name with a comma, and
  `BackupReaderStrictnessTest.kt:238`, the deprecated `String(CharArray)`). Both came with the backup codec and model commits
  (`2273c60`, `7c24b38`), not with the look. They fail `macosArm64Test` for those two modules only.
- `LibraryScaleTest` and `LibraryUpdateRunnerBudgetTest` missed a time budget while the whole `check` ran every module's tests at
  once. Each passes alone. `ReaderComicFlowTest` timed out at 120 seconds in one full run of `:integration:jvmTest` and passed alone and
  in the next full run.

## Device checklist

The orchestrator fills these in, with the Flutter reference capture from the same device beside each screen. Write the date, then
`pass` or the defect and its commit. A check that fails is a bug, not a note.

### 1. Screens in both looks against Flutter

Normal and Liquid Glass, each across Dark, Light and AMOLED, with the Default, Nova and Mono accents. Android is the Honor phone;
iPhone and iPad are simulators; the Mac is the owner's.

| Screen | Honor phone | iPhone | iPad | Mac |
| --- | --- | --- | --- | --- |
| Library | | | | |
| History | | | | |
| Browse | | | | |
| Search | | | | |
| Sources | | | | |
| Series | | | | |
| More | | | | |
| Appearance | | | | |

### 2. Appearance choices

| Check | Honor phone | iPhone | iPad | Mac |
| --- | --- | --- | --- | --- |
| Each choice applies at once | | | | |
| Each choice survives a restart | | | | |
| Restoring a Flutter backup changes the look | | | | |

### 3. Accessibility and power

| Check | Honor phone | iPhone | iPad | Mac |
| --- | --- | --- | --- | --- |
| Font scale 1.3 (Android) or Dynamic Type AX3 (Apple): rows and chips grow, two line titles stay two lines | | | | |
| Reduce Transparency: Normal with solid surfaces | n/a | | | |
| Increase Contrast or high contrast text: ink on accent fills switches | | | | |
| Reduce Motion: the kit's animations stop | | | | |
| Low Power Mode or battery saver: backdrop and glass drop | | | | |

### 4. Performance

| Check | Honor phone | iPhone | iPad | Mac |
| --- | --- | --- | --- | --- |
| Library grid scroll at the display rate in Normal | | | | |
| Library grid scroll at the display rate in Liquid Glass | | | | |
| Glass budget on a busy screen at 10,000 titles (at most 6 shapes, none in a cell) | n/a | | | |
| Cold start within 20 ms of before | | | | |

### 5. The reader

| Check | Honor phone | iPhone | iPad | Mac |
| --- | --- | --- | --- | --- |
| The reader still opens | | | | |
| Its chrome follows the new accent and display mode | | | | |

### 6. Glass by OS

| Check | iOS 17 | iOS 18 | iOS 26 | macOS 26 |
| --- | --- | --- | --- | --- |
| Liquid Glass shows Normal with the explanation (no glass) or real glass (26) | | | | |
