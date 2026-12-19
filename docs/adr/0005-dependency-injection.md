# 0005. Dependency injection

Status: accepted

## Decision

Koin. Each module exports one `Module` that wires only its own types. Each app has one composition root that lists the
modules it needs. Constructors take interfaces; nothing reaches for a global.

## Consequences

- Tests construct classes directly with fakes, with no container.
- The Apple entry points in `shared` are the only Kotlin code that calls `get()` for the UI layer.
