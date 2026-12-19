# 0001. Native UI on a shared Kotlin core

Status: accepted

## Context

The Flutter app draws every pixel itself. That gives one codebase but means the UI is never the platform's own: system
Liquid Glass, native lists, native navigation and accessibility are imitated, and the renderer's cost (battery, heat)
sits on top of the app's own. The goal of the rebuild is the best performance and the most native feel on each platform.

## Decision

Share everything that is not UI as Kotlin Multiplatform. Build each UI with the platform's own toolkit:

- Android: Jetpack Compose with Material 3.
- iOS, iPadOS and macOS: SwiftUI, one set of Swift sources for all three, using the system Liquid Glass on OS 26.

State holders are shared too (ADR 0004), so a screen's behavior is written and tested once; only its layout is native.

## Consequences

- Two UI codebases (Compose, SwiftUI) instead of one. The cost is bounded because they are thin: layout over shared
  state.
- Real platform features come free or cheap: Liquid Glass, WidgetKit, Handoff, App Clips, Android widgets.
- The Kotlin core is the only place logic lives. A bug fixed there is fixed on every platform.
- Windows and Linux are not covered. If they return, Compose Multiplatform Desktop can sit on the same core.
