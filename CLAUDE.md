# Inkstone (built on BoundlessKMP)

Kotlin Multiplatform core, SwiftUI on Apple, Compose on Android and Desktop. Read [ARCHITECTURE.md](ARCHITECTURE.md) for the
layer rule and [CONTRIBUTING.md](CONTRIBUTING.md) for the rules of change. They bind every session, human or agent.

## The loop for any change

1. Grep dependents of what you touch. Change only what the task names.
2. Put logic in `feature/*` or lower with a `commonTest`. Views hold layout only.
3. Cover the twins: Android, Apple, Desktop, and comics and novels, or say which are out of scope.
4. Run `./scripts/preflight.sh` (add `--apple` for Swift or any Kotlin type Swift builds, `--android` for Android, `--fix` to format). A
   closed gate means stop.
5. Commit one concern, staging by name. Run `git diff --cached --name-only` first. Never `git add -A`.
6. Push only when asked. Never force push `main`.

## Traps that already cost us

- Kotlin default parameters are invisible to Swift: pass every new field in Swift call sites and test fixtures.
- A new Swift file needs the tracked `ios/` and `macos/` projects regenerated (`./scripts/check-ios-project.sh`). `apple/` is git
  ignored and goes stale: `cd apple && xcodegen generate`.
- Kotlin/Native test names: no `, . : ;` in a backticked name.
- Do not use JDK 21 list APIs (`removeFirst`, `removeLast`, `getFirst`, `getLast`).
- Liquid Glass: never under opacity, blur, mask or fade. Use the shared kit, never stock Material or a hand rolled blur.
- Compose: never measure a `Measurable` twice; use intrinsics.
- Persisted data only grows. An old backup must still restore.
- Test builds never use the real bundle id or the real library.
- There is no simulator runtime: Swift tests do not run here. Compile them (`build-for-testing`) and say they were not run.
- Keep 6 GB of disk free and run one heavy build at a time.

## Writing

No em or en dashes, no `--` in prose. Comments are short and say why. UI copy uses commas, colons and full stops.

## Reporting

State what was run and what was not. "Not run" with a reason is fine. "Tests pass" for tests that did not run is not. CI that
cannot run (billing) is unverified, not green.

## Never without the owner's yes

Push, force push, replace a published release, delete data, run a build under the real bundle id, install on someone else's device.
