# 0004. State and presentation

Status: accepted

## Decision

Each screen has a `UiState` data class, a sealed `Event`, and a ViewModel (`androidx.lifecycle`, multiplatform) that
exposes `StateFlow<UiState>` and `onEvent(Event)`. Views render state and send events; they hold nothing else.

Android collects the flow with `collectAsStateWithLifecycle`. Apple code never sees a coroutine: a `StateWatcher` turns
the flow into a plain callback, and a screen holder owns the ViewModel's lifetime, because SwiftUI has no ViewModel
store. Errors cross the boundary as `Outcome` values, never as thrown exceptions.

## Consequences

- Behavior is tested once, in `commonTest`, with fake repositories.
- A third-party Swift flow bridge (SKIE) is not needed. Revisit if the number of observed flows makes the hand written
  bridge a burden and SKIE supports the Kotlin version in use.
