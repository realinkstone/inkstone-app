# Runtime checks

The performance tooling that is not the benchmarks (ADR 0008, design sections 12, 13 and 15): the Compose stability gate,
the lazy item gate, tracing, StrictMode and the R8 check. Each section says how to run the tool and what it found on
2026-10-17, when the task `perf-runtime` built them. Nothing here was run on a device: the Honor foldable runs are the
orchestrator's, and the sections say which ones.

## Compose stability

### Reading a report

A compile with `-PcomposeReports=true` writes the compiler's reports. It is a heavy build (design section 16.3), so it runs
under the lock:

```bash
./gradlew :androidApp:compileDebugKotlin -PcomposeReports=true
```

| File | What it holds |
| --- | --- |
| `androidApp/build/compose/reports/androidApp-composables.txt` | One entry per composable with the stability of every parameter. The gate reads this |
| `androidApp/build/compose/reports/androidApp-classes.txt` | The stability of each class the module declares, with the fields that decide it |
| `androidApp/build/compose/reports/androidApp-composables.csv` | The same counts as a table: skippable, restartable, groups |
| `androidApp/build/compose/metrics/<compile task>/androidApp-module.json` | Totals for the module: how many composables are skippable, how many parameters are stable |

An entry in `composables.txt` looks like this:

```
restartable skippable scheme("[androidx.compose.ui.UiComposable]") fun moe.boundless.kmp.ui.components.ErrorState(
  stable error: ScreenError
  stable onRetry: Function0<Unit>
  stable modifier: Modifier? = @static <expression>
)
```

- `restartable skippable` is what a screen wants. Strong skipping is on, so a composable with an unstable parameter is
  still skippable, but it compares that parameter by identity, and a new equal instance recomposes it. Stable parameters
  compare by `equals`.
- Each parameter line starts with `stable` or `unstable`. A parameter whose stability depends on a type parameter, such as
  `NavRequest<D>?`, prints no word and is decided at run time. The gate does not report it.
- A composable with no parameters is one line, `fun name()`. A closing line can carry a return type, `): Type`.
- A type from another module is unstable until `androidApp/compose-stability.conf` lists it, because the compiler cannot
  see how the module built it. Every entry in the conf has a comment that says why it is safe to list.

Reports are written for the app's own compilations only. The unit test compile writes the same file names and would
overwrite the report with an empty one, so `boundless.android.app.gradle.kts` hands the report options to the app's
compilations alone. A compile with the flag always runs and is never restored from the build cache, because a skipped or
cached compile writes no report.

### The gate

```bash
scripts/check-compose-stability.sh                  # androidApp/build/compose/reports
scripts/check-compose-stability.sh <dir> <sources>  # another report folder, and the sources it must be newer than
scripts/tests/check-compose-stability-test.sh       # the fixtures that pin the gate
```

It exits 1 and prints the composable and the parameter for each `unstable` line. It also exits 1 when the folder has no
`*-composables.txt`, when the reports list no composable at all (a format change would otherwise pass in silence), and when
the newest report is older than the newest `.kt` file under `androidApp/src/main`. It needs no build and has no allow list:
fix the code or the conf, and take a case that cannot be fixed to the orchestrator. It proves parameter stability and
nothing more. That an item lambda allocates nothing stays a review item.

### Findings

The foundation's shared components and the legacy Sources screen: **28 composables checked, none unstable**. No unstable
parameter sits in a file this task does not own.

To see that the conf is what makes it pass, the same compile was run once with the conf emptied (and then restored). The gate
found 9 unstable parameters in the same 28 composables:

| Composable | Unstable parameter | Listed in the conf by |
| --- | --- | --- |
| `SourcesRoute` | `SourcesViewModel?` | `moe.boundless.feature.**` |
| `SourcesScreen` | `SourcesUiState` | `moe.boundless.feature.**` |
| `SavedRepoRow` | `SavedRepo` | `moe.boundless.core.model.*` |
| `SourceRow` | `SourceListing` | `moe.boundless.core.model.*` |
| `ErrorState` | `ScreenError` | `moe.boundless.core.common.ScreenError` |
| `MessageHost` | `UserMessage?` | `moe.boundless.core.common.UserMessage` |
| `NavRequestEffect` | `NavRequest<D>?` | `moe.boundless.core.common.NavRequest` |
| `CoverImage` | `ImageRef?` | `moe.boundless.core.images.*` |
| `SourceIcon` | `ImageRef?` | `moe.boundless.core.images.*` |

The conf entries `ErrorKind`, `ReadState` and the three collection interfaces are not exercised by a composable yet. They
are listed because the design names them and the screens of the next waves take them; the gate will say if one is missing.

## Lazy items

```bash
scripts/check-lazy-items.sh                                       # androidApp/src/main/kotlin
scripts/check-lazy-items.sh androidApp/src/main/kotlin/moe/boundless/kmp/ui
scripts/tests/check-lazy-items-test.sh                            # the fixtures that pin the gate
```

Every call of `items(`, `itemsIndexed(` or `item(` must pass a named `key` and a named `contentType` at the top level of the
call, which may spread over lines. A name preceded by a letter, a digit, an underscore or a dot is not the call, so
`NavigationBarItem(` and `state.items(` are skipped. An `item { }` or `items { }` with no parenthesis cannot pass either and
fails. Strings, comments and lines that start with `//`, `/*` or `*` are ignored. The gate needs no build and has no allow
list. It proves the arguments are passed. That a key is unique is the duplicate id tests of the state holders.

### Findings

- `androidApp/src/main/kotlin/moe/boundless/kmp/ui` (the foundation): **0 lazy item calls checked, passes**. The shared
  components hold no lazy list yet.
- The whole of `androidApp/src/main/kotlin`: 7 of 7 calls fail, all in the legacy `sources/SourcesScreen.kt`, each missing
  `contentType` (lines 47, 58, 60, 65, 66, 75 and 76). That file predates the rule and `android-sources` deletes it, so
  nothing was changed here. From wave 6 the whole tree must pass.

## Tracing

`AndroidTracer` writes Perfetto async sections through androidx.tracing 2.0.4. A span can end on another thread, which a
suspending call does, so it uses `Trace.beginAsyncSection(name, cookie)` and `Trace.endAsyncSection(name, cookie)` and never
a thread bound slice. `DependencyContractTest` pins that both calls exist in the resolved library. With tracing off a span
costs one read of the switch: no cookie is taken, nothing is written and every span is the same shared object.

| Span | Where it is opened |
| --- | --- |
| `app.start` | `BoundlessApplication.onCreate`, from the first line to the return of `startKoin`. It builds its own tracer, because the graph does not exist yet |
| `source.load` | `TracedSourceRuntime.clientFor`, around the engine load of a source's first use |
| `source.search`, `source.details`, `source.chapters`, `source.chapterDates`, `source.searchTags`, `source.chapterPages` | `TracedSourceRuntime`'s client, one span per call |
| `screen.sources.load`, `screen.repoCatalog.load`, `screen.sourceSettings.load`, `screen.browseHome.load`, `screen.browse.firstPage`, `screen.browse.nextPage`, `screen.series.load`, `screen.settings.load` | The state holders, when they are filled in |
| `image.descramble` | The descramble gateway, when it is built |

`similarTo` is not traced. The names are the constants of `TraceNames`.

### Capture a trace

The app must be debuggable or profileable, or the system does not trace it: a debug build is debuggable, and the benchmark
build type is profileable. Record with the Perfetto UI (ui.perfetto.dev, Record new trace, Android, Atrace apps:
`moe.boundless.kmp`) or from a shell:

```bash
adb shell perfetto -o /data/misc/perfetto-traces/boundless.pftrace -t 20s -a moe.boundless.kmp \
  sched freq idle am wm gfx view binder_driver
adb pull /data/misc/perfetto-traces/boundless.pftrace
```

Start the recording, then launch or use the app. For a cold start, run `adb shell am force-stop moe.boundless.kmp` before the
recording and open the app after it begins. Open the file in ui.perfetto.dev.

### Read it

The spans are async slices, under the process `moe.boundless.kmp` in the UI. In the query tab, the trace processor lists them:

```sql
select name, count(*) as calls, round(avg(dur) / 1e6, 1) as avg_ms, round(max(dur) / 1e6, 1) as max_ms
from slice
where name = 'app.start' or name like 'source.%' or name like 'screen.%' or name like 'image.%'
group by name
order by max_ms desc
```

A `screen.*` span with a `source.*` span inside it says how much of the wait was the source. A `source.load` that repeats for
one source means the engine was evicted (more than six loaded) or invalidated.

### Findings

No trace was captured here, so the names are checked by unit tests (`AndroidTracerTest`, `TraceSectionsTest`,
`TracedSourceClientTest`, `TracedSourceRuntimeTest`) and by the release dex: R8 inlined the tracer into
`BoundlessApplication.onCreate`, where the `app.start` string and the async section calls are present. The first capture on
the Honor foldable is the orchestrator's.

## StrictMode

`PerfSetup.install` decides from the manifest flag: only a debuggable app gets any detection (`StrictModePlan.forApp`).

| Policy | On | Penalty |
| --- | --- | --- |
| Thread | `detectAll`: disk reads and writes, network, slow calls, unbuffered IO, resource mismatches | log |
| VM | `detectLeakedClosableObjects`, `detectLeakedSqlLiteObjects`, `detectActivityLeaks` | log |

A release build installs nothing. The release dex was checked: the install is inlined into `onCreate` behind
`ApplicationInfo.FLAG_DEBUGGABLE`, and every builder call is skipped when it is clear. See the violations with:

```bash
adb logcat -s StrictMode
```

Each violation prints the stack that caused it. Reproduce the screen, read the first frame that is ours, and fix it in the
code that owns it. Only the log penalty is on, so a violation never kills the app.

### Findings

No main thread disk read or network call was observed, because the debug build was not run on a device. The first run is
the orchestrator's. Where to look first, from reading the start path and not from a log: `MainActivity` builds the Sources
screen's view model on the main thread, and that resolves the catalog repository (the shared HTTP client), the saved
repository store (the database driver) and the preference store from Koin there. If the thread policy logs a disk read in
the first frames, it is most likely one of those constructors, and the fix belongs to the module that owns it.

## R8

Configuration evidence for the release build. The smoke run of a release build on the Honor phone (load a source, search)
is still the orchestrator's.

```bash
./gradlew :androidApp:minifyReleaseWithR8
```

The outputs are in `androidApp/build/outputs/mapping/release`: `configuration.txt` (every rule R8 read, with the file it came
from), `seeds.txt` (what the keep rules matched), `usage.txt` (what was removed) and `mapping.prt` (the renaming, a zip of
partitions in AGP 9.4.1; there is no `mapping.txt`). The shrunk dex is
`androidApp/build/intermediates/dex/release/minifyReleaseWithR8/classes.dex`, and `dexdump` from the SDK build tools lists
its classes and methods.

### What each library ships

| Library | Consumer rules | Result |
| --- | --- | --- |
| quickjs-kt 1.0.15 | Keeps `QuickJs`, `QuickJsException`, `JsProperty`, `JsFunction`, `JsObject` and `kotlin.UByteArray` | Covers the JNI classes with one gap, below |
| SQLDelight android driver 2.4.1 | None | None needed. `AndroidSqliteDriver` and the generated database are referenced directly, with no reflection, and survive (renamed) in the dex |
| Koin 4.2.2 | `-dontwarn org.koin.**` only | None needed. The DSL resolves without reflection |
| kotlinx.serialization 1.11.0 | Keeps `Companion`, `serializer()` and the `$$serializer` descriptor of `@Serializable` classes | Enough for the type safe routes and for the JSON the source layer reads |

### quickjs-kt

`libquickjs.so` exports 29 `Java_com_dokar_quickjs_QuickJs_*` natives and calls back into `QuickJs` by method name
(`onCallFunction`, `onCallGetter`, `onCallSetter`, `loadModule`, `normalizeModule`, `getModuleSource`, `getModuleBytecode`,
`hasModuleNormalizer`, `onModuleCompiled`, `onModuleLoadFailed`, `setEvalException`, `setUnhandledPromiseRejection`,
`clearHandledPromiseRejection`). It looks up `JsFunction`, `JsObject`, `JsProperty`, `QuickJsException`, `QuickJs` and
`MemoryUsage` by class name. From the run:

- All 29 native methods of `QuickJs` are in the release dex with their original names and descriptors.
- Every callback above is in `seeds.txt` with its original name and descriptor.
- `QuickJs`, `QuickJsException`, `JsFunction`, `JsObject` and `JsProperty` keep their names in the dex.
- **The gap.** The library's rules do not keep `MemoryUsage`, which the native `getMemoryUsage` builds through a constructor
  taking 26 longs. AGP's own rule for native methods kept its name, but R8 removed its constructor and fields: the release
  dex held an empty abstract class (`usage.txt` listed its members). Nothing calls `getMemoryUsage` today, so no release
  build would have failed yet, but a later memory diagnostic would have crashed with `NoSuchMethodError`.
  `proguard-rules.pro` now keeps it. After the rule, `seeds.txt` lists its fields and the dex class is final, with its
  constructor and 26 long fields.

R8 reported no warning for any of this.
