# Contributing

## Before you push

```bash
./gradlew spotlessApply check
```

CI runs the same command. A change that fails it does not merge.

## Rules of the house

1. **Follow the layer rule** in [ARCHITECTURE.md](ARCHITECTURE.md). If a change needs an upward dependency, the design is
   wrong, not the rule.
2. **Domain types only across boundaries.** DTOs, database rows and HTTP types stay inside their module.
3. **Return `Outcome`, do not throw**, for anything the reader can hit.
4. **Public API is deliberate.** Default to `internal`. A new `public` declaration needs a KDoc that says what it is for.
5. **Every behavior has a test** in `commonTest`, named for the behavior (`a 200 response hands back its body`). Test
   names are plain words: Kotlin/Native rejects commas, dots and colons in backticked names.
6. **No dashes in prose.** Comments, docs and UI copy use commas, colons and full stops. Keep comments short and say why,
   not what.
7. **Stay inside the oldest runtime's API.** Avoid `removeFirst`, `removeLast`, `getFirst`, `getLast` and other JDK 21
   additions: they compile against a new Android SDK and crash on older devices. `check` runs the Android host tests on
   JDK 17 to catch this.
8. **One concern per commit**, imperative subject line, body explains why.

## Adding a module

1. Add it to `settings.gradle.kts` under the right layer.
2. Its `build.gradle.kts` applies a convention plugin (`boundless.kmp.library` or `boundless.kmp.serialization`) and lists
   only its dependencies. If you copy a block from another module's build file, move it into a convention plugin instead.
3. Give it a Koin `Module` if it provides anything injectable.
4. Add its row to the table in the README and the layer table above.

## Decisions

A decision that is expensive to reverse gets an ADR in `docs/adr/`: context, decision, consequences. Superseding an ADR
means a new ADR, not an edit. A wording fix or a detail that changes no decision may be edited in place; the commit says so,
and the ADR that relies on it records it.

## Changing things without breaking them

The codebase is too big to hold in one head, so safety comes from process, not memory.

### Before you write

1. **Find who depends on it.** Grep the symbol across `feature`, `data`, `shared`, `apple`, `androidApp` and `desktopApp`
   before changing a shared type, a Koin parameter or a persisted key. Change only what the task names.
2. **Find the twin.** Every user facing feature exists on Android, Apple and Desktop, and on comics and novels. Decide in the
   first minute which ones the change covers and say so in the commit. A feature that is deliberately one platform is gated
   by a capability (`ShellDevice.offersTabLayers`), never by a hidden `if` in a view.
3. **Put logic in the shared core.** Views hold layout only. If a decision can be a pure function or a state holder rule, it
   goes in `feature/*` with a `commonTest`, so Swift and Compose cannot drift apart.

### While you write

4. **Additive first.** New fields get defaults, new behaviour is off or capability gated until proven, a removal is its own
   commit. Persisted data (database, preferences, backups) only grows: a new column or key never changes what an old one
   means, and an old backup still restores.
5. **Kotlin defaults do not exist in Swift.** A new constructor or `copy` field with a default still has to be passed by every
   Swift call site and test fixture. Build the Apple app after any change to a type Swift constructs.
6. **New Swift file means regenerate the projects.** Run `./scripts/check-ios-project.sh`; commit the regenerated
   `ios/` and `macos/` projects in the same commit. Xcode Cloud builds those, not `apple/` (git ignored, goes stale).
7. **Glass and motion rules.** Liquid Glass is never under opacity, blur, mask or fade: it appears by insertion. Use the
   shared kit, no stock Material and no hand rolled blur. No hardcoded text colours.
8. **Measure once** in Compose layouts (intrinsics, not a second `measure`). A crash that only a device shows is a defect of
   the rule, not of the device.
9. **Bug fixes start with a failing test** that reproduces it, then the fix. No test possible (a device only fault) means the
   commit says how it was reproduced and verified.

### Definition of done

`./scripts/preflight.sh` runs this table for the files you changed (`--apple`, `--android`, `--fix`, `--dry`).

| Change touches | Must pass before commit |
| --- | --- |
| Any Kotlin | `./gradlew spotlessApply` then `spotlessCheck` and `jvmTest` on the touched modules |
| `feature/*`, `data/*`, `core/*` | the above plus `:integration:jvmTest` |
| Android UI | `:androidApp:assembleDebug :androidApp:lintDebug` |
| Anything Swift constructs, or Swift | `xcodebuild` Release build of the iPhone scheme, native test compile (`build-for-testing`) |
| New Swift or project settings | `check-ios-project.sh` clean |
| Persisted data | a migration or restore test with an old fixture |
| Visible UI | looked at on a real device or an offscreen render, light and dark, not only compiled |

"Not run" is allowed only when said out loud in the commit or the report, with the reason. Never write "tests pass" for tests
that were not run.

### Shipping

10. **One concern per commit, staged by name.** `git commit` takes the whole index and other sessions pre stage files: run
    `git diff --cached --name-only` first and `git add` only your paths. No `git add -A`.
11. **Commit when verified, push when asked.** A pushed commit is final: fix forward, never force push `main`.
12. **Test builds never use the real bundle id** or the real library. Use a sweep id or an offscreen render so a test cannot
    migrate real data.
13. **Release builds are not replaced.** A published release is fixed; the next fix is the next version.
14. **Check CI, do not assume it.** GitHub Actions and Xcode Cloud are the final gate. Red means stop and fix before the next
    feature; a CI that cannot run (billing, quota) is reported as unverified, not as passing.
15. **Keep disk above 6 GB** before a build and run one heavy build at a time.

### When a change is large

Split it so every commit builds and passes on its own: shared model and state holder first (with tests), then one platform,
then the others, then the settings or entry point that exposes it last. If it cannot be split, it needs an ADR first.
