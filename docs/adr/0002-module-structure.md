# 0002. Module structure and dependency rules

Status: accepted

## Context

A single shared module becomes the place where everything lands. The Flutter app has 270K lines in one package, and its
layers (screens, widgets, services, state) reach into each other.

## Decision

Modularize by layer and feature: `core/*`, `data/*`, `feature/*`, with the dependency rule in ARCHITECTURE.md. Build
configuration lives in convention plugins (`build-logic`), so a module's build file lists dependencies and nothing
else. Library modules use `explicitApi()` and treat warnings as errors.

## Consequences

- The compiler enforces the layers: a feature cannot import a DTO because its module does not depend on the parser.
- Adding a module is a few lines, so splitting is cheap and files stay small.
- Incremental builds only recompile what changed.
