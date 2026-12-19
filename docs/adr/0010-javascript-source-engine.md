# 0010. JavaScript source engine

Status: accepted

## Context

Sources are JavaScript files that repositories publish. The app has to run them on every platform, against two bundled
libraries (`cheerio`, `crypto-js`), with network access that the app controls. The Flutter app does this with
JavaScriptCore on Apple and QuickJS on Android, through a plugin, and its sources are written and tested against those
two engines.

## Decision

- **Engines.** QuickJS through `io.github.dokar3:quickjs-kt` on Android and the JVM, and the system JavaScriptCore
  through Kotlin/Native on iOS and macOS. Same engines as the Flutter app, so published sources behave the same. Android
  and the JVM run one copy of the QuickJS code, from a shared source set.
- **A runtime that never calls back.** `JsRuntime` has one method that matters: `evaluate(script): String?`, which
  drains promise jobs before it returns. A script talks to the app by pushing messages into an outbox, and the engine
  reads the outbox after each evaluate and answers by evaluating `__settle(...)`. No host function is ever registered,
  so there is no per engine callback binding to write, and JavaScriptCore needs no Objective-C blocks from Kotlin.
- **Libraries as Kotlin source.** A build plugin turns each bundle into a generated object holding short string
  chunks, joined on use. It works on every target with no resource or asset wiring, and the file is proven identical
  by a SHA-256 check in a test.
- **Browser features through a callback interface in its own module.** Cloudflare checks, web view scripts and the
  reader's login page are a `WebViewHost` interface in `core/webview` that the UI layer implements with callbacks, behind
  shared coordinators that queue, de-duplicate and time out. The module is small so Swift can implement the interface
  without exporting all of `data/sources`. The platform implementations are a later UI slice.
- **Typed host errors.** A host call that fails rejects the script's promise with `{message, kind, origin?}`, where
  `kind` is `source`, `blocked`, `challenge` or `notFound`. When the source lets that rejection reach the caller
  unchanged, the engine turns it into the matching `AppError`, so a screen can offer to finish a security check in a
  browser. A source that wraps the error reports as `source`. A source can also throw such an object itself, so the engine
  builds a `Challenge` only for an origin that passes the source's allowed hosts, the same bar as `executeInWebView` and
  `requestBrowserVerification`, and reports `source` for any other, so a screen never acts on an address a script chose.
- **Secrets stay out of SQLite.** Values of settings fields declared secure, every value a source keeps as state (one
  JSON object per source, capped at 64 KB so a source cannot fill the store), and the cookies of a saved session go to
  the `SecretStore` (Android Keystore, Apple Keychain). ADR 0003 holds without
  exception. Every call that writes or removes a secret returns an `Outcome`, so a refusal by a locked Keychain or
  Keystore is a `Storage` failure the caller sees: saving a login fails with it, and forgetting a login, clearing
  settings or state, and uninstalling a source remove the secrets first and fail, changing nothing else, when they
  cannot, so success never hides a secret left behind and a reinstall never reads an old token.

## Exceptions to other ADRs

- **ADR 0008, "Image bytes never pass through Kotlin".** Two paths bring image bytes into Kotlin: a source reading
  `data` of an image response from `schedule` (kept as ISO-8859-1 so every byte survives as one character), and
  `App.descrambleImage`, which decodes, redraws and re-encodes a scrambled page. Scope: only a source that opts in by
  calling them, which is comix.to today. The reader's own image loading never goes through them; each platform decodes
  and caches the images it shows as ADR 0008 says. One image is in memory a few times at once (the response, the string,
  the decoded raster, the encoded copy) and none is kept: the response cache refuses a body above its 8 MB cap and
  descrambling runs on the default dispatcher, one call at a time per request.
- **ADR 0008, "one shared HTTP client" with "an on disk cache".** The source transport is a client of its own, built from
  its own configuration (the OkHttp targets may share one connection pool, Apple has its own session), and it keeps no
  cookies and no HTTP cache, on any platform. A source request can carry credentials and its body can be an
  authenticated page, so the engine builds the `Cookie` header from a saved session itself and runs its own 90 second
  memory cache. The app's other fetches and image loading keep the shared client and the platform caches.

## Known gaps and parity kept on purpose

- **Redirects.** Both clients follow redirects without checking each hop against the source's host allowlist, as the
  Flutter client does. A 302 can leave the allowlist. The owner chose parity; checking every hop is the fix if it is
  ever wanted.
- **An empty `hosts` list means unrestricted.** A source that declares no hosts can reach any host. The owner chose
  parity with the Flutter app. The reader can already switch a source to allow all hosts, and the allowlist is the only
  check a source's network access has.

## Consequences

- A third engine, or a replacement of either, is one class plus the shared contract test suite.
- Every host reply costs two evaluates (deliver, then read the outbox). That is microseconds against a network round
  trip, and it keeps the seam this small.
- A script that never yields cannot be interrupted on JavaScriptCore. QuickJS can be stopped; JavaScriptCore relies on
  the per call timeout abandoning the call.
- Android's system SQLite is 3.18 at API 26, so storage queries avoid UPSERT and newer features.
- The Android and JVM runtimes are one file, so the JVM tests do run the QuickJS runtime code Android compiles. What no
  test runs is the Android `quickjs-kt` artifact and its native library, because the Android host test cannot load them.
  The engine row in the porting map waits for a smoke run on a device.
- Details, tables and the task split are in [the source engine design](../design/source-engine.md).
