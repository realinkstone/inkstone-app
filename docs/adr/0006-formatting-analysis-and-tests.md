# 0006. Formatting, analysis and tests

Status: accepted

## Decision

- **Kotlin formatting:** ktlint (official code style) through Spotless, configured by the root `.editorconfig`. The format
  is enforced by `check`; `spotlessApply` fixes it.
- **Swift formatting:** `swift-format` with `apple/.swift-format`.
- **Static analysis:** Kotlin warnings are errors, library modules use `explicitApi()`, Android lint runs on the app.
  detekt is adopted when its 2.x line is stable for the Kotlin version in use.
- **Tests:** `kotlin.test`, `kotlinx-coroutines-test` and Turbine in `commonTest`, run on the JVM for speed and on the
  native targets in CI. Fakes, not mocks. Repositories are tested against a fake `HttpFetcher`, view models against a
  fake repository.
- **Architecture tests** (Konsist) pin the layer rule once there are enough modules for it to matter.

## Consequences

- Style is never a review topic. A red `check` is the only feedback.
