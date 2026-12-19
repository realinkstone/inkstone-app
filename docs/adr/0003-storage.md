# 0003. Storage

Status: accepted

## Context

The Flutter app keeps library, history, progress and settings in `shared_preferences` JSON blobs and a few files. A
change to one setting can rewrite a large library, and there are no migrations to speak of.

## Decision

| Kind of data | Store | Why |
| --- | --- | --- |
| Library, history, read chapters, downloads index, saved repositories | SQLite through SQLDelight, WAL mode, versioned migrations | Queries and indexes instead of rewriting blobs; reactive flows; schema verified at build time |
| Small typed settings (theme, last repository, reader options) | DataStore Preferences | Atomic, async, one place for keys and defaults |
| Credentials and tokens | Platform keystore behind a `SecretStore` interface: Android Keystore, Apple Keychain | Never in the database or in preferences |
| Covers, downloaded pages, caches | Files through Okio, under one directory per purpose, with size budgets | Large blobs stay out of SQLite |

Rules: every schema change is a numbered migration with a test; a table has an index for every query that filters or
sorts on it; images are stored downscaled; caches have a byte budget and evict least recently used first.

## Consequences

- Saving one title writes one row, not the whole library.
- The old app's data is read once by an importer and rewritten in the new shape, so the two layouts never coexist.
- Disk use is bounded by design instead of by cleanup.
