# Source engine

How the native apps run the JavaScript sources that repositories publish, so they can browse, search, read details, list
chapters and fetch pages. This is the design, the contracts that are already in the code, and the split of the work.

Reference: the Flutter app in `boundless-wt/onboarding`, `lib/sources`, `lib/state/extensions_store.dart` and
`assets/js`. Decision record: [ADR 0010](../adr/0010-javascript-source-engine.md). Rules this design obeys:
[ARCHITECTURE.md](../../ARCHITECTURE.md), [ADR 0003](../adr/0003-storage.md), [ADR 0008](../adr/0008-performance.md).

## 1. What is built and what is not

| Piece | State |
| --- | --- |
| Generator that ships JavaScript files as Kotlin (`boundless.js.bundles`) | Built, tested on the JVM |
| `core/js`: `JsRuntime` contract, one QuickJS runtime shared by Android and the JVM (`jvmCommonMain`), bundled cheerio and crypto-js | Built. JVM verified by 17 tests against real QuickJS. The Android build compiles the same file, but nothing executes it until a device smoke run (section 19) |
| JavaScriptCore runtime for Apple | Placeholder that compiles. Task `core-js-runtime` |
| `core/security`: `SecretStore` contract, contract suite, JVM memory store (`FakeSecretStore` is in `core/testing`) | Built and tested. The Android Keystore and Apple Keychain stores are placeholders that refuse writes. Task `secret-store` |
| `core/webview`: the `WebViewHost` contract the UI implements, with the login capture and `clearBrowserData` | Built and tested. The Android and Apple implementations are a later UI slice, not part of this plan |
| `core/model`: domain types, `HostAllowlist`, the strict `parseWebUrl`, locked chapter helpers | Built and tested |
| `core/common`: `AppError` (with `Source`, `Blocked`, `Challenge`, `NotFound`, `Storage`), `ErrorLog` | Built and tested |
| Migration `2.sqm` and the queries for installed sources, settings and sessions | Built and tested, with a query plan test. Not shipped yet, so it was edited in this revision and is frozen again |
| Contracts of the HTTP client, rate lanes, stores, installer, engine, runtime, descrambler, host policy (with its `checkAddress` and `verifiedChallengeOrigin` helpers), sessions | Built, compile on the JVM, with fakes and contract suites |
| The implementations behind those contracts | Twelve tasks, section 21 |

Nothing here is wired into a screen yet. The composition roots (`androidApp`, `shared`) gain the modules in section 20
when the first screen needs the engine.

**Scope.** This plan builds the shared code and everything that can be tested without a device. It does not build the
platform `WebViewHost` (an Android WebView, a WKWebView, the login page), and it does not build the screens. Those are a
later UI slice, and until it exists the PORTING rows for Cloudflare challenges, saved logins and the web view host stay
`todo`, because the coordinators can only be tested against a fake host.

## 2. Decisions at a glance

| Question | Decision |
| --- | --- |
| JavaScript engine | QuickJS (`io.github.dokar3:quickjs-kt` 1.0.15) on Android and JVM from one shared source set, system JavaScriptCore on iOS and macOS |
| How a script reaches the app | An outbox the engine reads after each evaluate. No host function is ever registered |
| Where the engine lives | `core/js` runs scripts. `data/sources` bridges the `App` API and owns everything about sources |
| One runtime per | Source, created on first use, at most 6 kept loaded |
| Shipping cheerio and crypto-js | A Gradle plugin generates Kotlin objects holding 16,000 character chunks, in `commonMain` |
| Cloudflare, web view scripts, logins | `WebViewHost` in its own small module `core/webview`, a callback interface the UI implements. Shared coordinators queue, de-duplicate and time out |
| Secrets | Secure setting values, all source state (one JSON value per source, capped at 64 KB) and the cookies of saved sessions go to the `SecretStore` (Keystore, Keychain), never to SQLite. ADR 0003 holds. Every call that writes or removes one returns an `Outcome` (`Storage` on refusal), and a removal takes the secret first and changes nothing else when that fails, so success never hides a secret left behind (section 16) |
| Other storage | SQLite (migration 2) for installed sources, code, non secret settings and session metadata. DataStore for one flag |
| Errors | `Outcome<T>` everywhere. Host failures carry a kind (`source`, `blocked`, `challenge`, `notFound`) that the engine maps to the matching `AppError`. The kind is a label only: a `challenge` becomes `AppError.Challenge` just when its origin passes the source's allowed hosts, else it is `Source`. Cancellation is the only exception that crosses |
| Time budgets and caps | One file, `SourceLimits` |
| Redirects | Followed without checking each hop against the allowlist (Dart parity, a known gap) |
| Empty `hosts` list | Unrestricted (Dart parity) |
| Host checks | One `HostPolicy` read fresh on every call. `schedule`, `executeInWebView` and `requestBrowserVerification` all go through its `checkAddress`, which runs the strict URL parser first. The engine checks the origin of a `challenge` rejection with `verifiedChallengeOrigin`, which is `checkAddress` too |
| Work split | Twelve tasks, each in its own git worktree, at most two at a time |

## 3. Module layout

```
core/common     Outcome, AppError (+Source, Blocked, Challenge, NotFound, Storage), ErrorLog
core/model      InstalledSource, SourceManga, SourceChapter, ChapterContent, SourceSearch, SourceFeed,
                ContentRating, HostAllowlist, WebUrl (parseWebUrl), LockedChapter
core/js         JsRuntime, JsRuntimeFactory, JsLibraries, the QuickJS runtime (jvmCommonMain), the two bundles
core/network    HttpFetcher (text, GET) and HttpTransport (any method, bytes, headers)
core/database   migration 2 and its queries
core/preferences  one new key: update sources on launch
core/security   SecretStore, SecurityModule, the platform stores                                   (new)
core/webview    WebViewHost, ChallengeSolver and their request, result and callback types           (new)
core/testing    fakes of contracts that live in other modules, and quickJsRuntimeFactory() for JVM tests
data/sources    everything about sources, in packages:
                  http/       SourceHttpClient, rate lanes and their status, response cache, challenge retry
                  webview/    session store contract, SourceSessions, script and verifier contracts
                    challenge/  challenge coordinator, session store, SourceSessions, retry offer policy
                    scripts/    script runner and its shim, browser verifier
                  state/      InstalledSourceRepository, SourceSettingsRepository, SourceStateStore
                  install/    SourceInstaller (download, verify, install, update, remove), RestrictedContentGate
                  descramble/ ImageDescrambler and the per platform image codec
                  engine/     SourceEngine, prelude, outbox pump, HostChannelHandler, HostServices, HostPolicy with checkAddress
                    policy/     InstalledSourceHostPolicy, the real HostPolicy
                    host/       the handlers behind each App function
                  runtime/    SourceRuntime, SourceClient, JSON to domain mapping
```

Dependencies point down, as always: `data/sources` uses `core/js`, `core/network`, `core/database`, `core/security`,
`core/webview`, `core/model`, `core/common`. `core/testing` is used by tests only. `core/js` knows nothing about sources:
it runs a script and returns text, which is why a new engine is one class. `core/webview` knows nothing about sources
either, which is what lets the Apple framework export it alone.

Public API (`public` plus KDoc) is only what a feature or an app needs: `SourceClient`, `SourceRuntime`,
`SourceInstaller`, `InstalledSourceRepository`, `SourceSettingsRepository`, `SourceSessions`, `RetryOfferPolicy` (the UI
asks it whether to offer a manual check), `RateLaneStatus` and `RateLaneStatuses`, and the model types. `core/webview` and `core/security` are public by nature. Everything else is
`internal`. The JVM helper that builds a real QuickJS factory for tests is in `core/testing`, and the digests of the
bundled libraries are internal to `core/js`.

File rule (ARCHITECTURE.md): one top level type per file, except a small group of closely related types, such as a
contract and its value types, which share a file named for the group. `HostProtocol.kt`, `ChallengeSolver.kt` and
`SourceHttpClient.kt` are such groups.

## 4. The JavaScript runtime

### Choice

| Option | Verdict |
| --- | --- |
| `io.github.dokar3:quickjs-kt` 1.0.15 | Chosen for Android and JVM. Built with Kotlin 2.4.10 and coroutines 1.11.0, so it matches our toolchain. Android, JVM, iOS, macOS, Linux, Windows. Apache 2.0. Supports interrupting a running script, a heap limit, a timeout |
| `app.cash.quickjs` | Abandoned in 2021, Android and JVM only |
| Zipline | Built around running Kotlin/JS services, a heavier API than we need |
| JavaScriptCore via `platform.JavaScriptCore` | Chosen for Apple. Ships with the OS (no engine in the binary), and it is what the Flutter app runs sources on, so behaviour is identical. The klib exists in the installed Kotlin/Native for `ios_arm64`, `ios_simulator_arm64` and `macos_arm64` |

quickjs-kt also has Apple klibs, so QuickJS on Apple is the fallback if JavaScriptCore turns out badly. The dependency
is declared once, in the `jvmCommonMain` source set that Android and the JVM share, so Apple does not carry it.

### One copy for Android and the JVM

`core/js` builds a `jvmCommon` source set from the default hierarchy template (`applyDefaultHierarchyTemplate` with a
`jvmCommon` group that matches the JVM target and the Android library target by platform). `QuickJsRuntime`,
`QuickJsRuntimeFactory` and the Koin binding are written once there and compiled for both. `withAndroidTarget()` does not
match the Android library plugin's target, so the group matches compilations whose platform type is `androidJvm`.

### Contract

```kotlin
interface JsRuntime {
    suspend fun evaluate(script: String, sourceName: String = "script.js"): Outcome<String?>
    suspend fun close()
}
```

- Calls never overlap. Each runtime serialises its own evaluates.
- When `evaluate` returns, every promise job the script queued has run. Proven for QuickJS by test.
- Script error, a script that ran too long, and a closed runtime are `Outcome.Failure(AppError.Source)`.
  Only coroutine cancellation is thrown.
- Strings come back as they are, numbers and booleans in JavaScript text form, `undefined` and `null` as null.
- Limits per runtime: heap 128 MB, evaluate 30 s, stack engine default. A stack limit above the real thread stack
  crashes instead of throwing, so it stays at the default unless the threads are known.

`JsRuntimeContract` (in `commonTest`) is the behaviour suite. QuickJS runs it in `jvmTest`. The JavaScriptCore runtime
must pass the same suite in `appleTest`. It includes the two libraries and the outbox protocol, so a runtime that passes
it can host the engine.

### Threading

QuickJS gets `DispatcherProvider.default` as its job dispatcher and each runtime serialises with a `Mutex`.
JavaScriptCore does the same on a serial lane (JSC allows serial use from any thread, not concurrent). No script runs
on the main thread. `Dispatchers.Default` may move a runtime's next evaluate to another thread, so a deep recursion that
fits one thread's stack may not fit another's; risk 5 in section 19 covers measuring it on a device.

### Why no callbacks

Registering Kotlin functions with a script needs a different binding per engine. For JavaScriptCore it would mean
Objective-C blocks built from Kotlin, which Kotlin/Native does not do for an `id` parameter, or a cinterop shim, and
neither can be checked without a native build. The outbox needs only `evaluate`, so both engines sit behind a two
method interface and one protocol is tested once on the JVM. See section 6.

## 5. Shipping cheerio and crypto-js

`core/js/bundles/cheerio.slim.js` (328,764 bytes) and `cryptojs.slim.js` (72,317 bytes) are the exact files of the
Flutter app: the npm packages `cheerio` ^1.2.0 (`dist/browser/slim.js`) and `crypto-js` 4.2.0, bundled with esbuild
(browser platform, IIFE format, global names `cheerio` and `CryptoJS`). Never edit them. To update one, rebuild it
the same way and replace the file; the SHA-256 constant regenerates.

Mechanism: the convention plugin `boundless.js.bundles` registers `generateJsBundles` and adds its output to
`commonMain`. The module declares:

```kotlin
jsBundles {
    packageName.set("moe.boundless.core.js.bundles")
    bundle("Cheerio", "bundles/cheerio.slim.js")
    bundle("CryptoJs", "bundles/cryptojs.slim.js")
}
```

and gets `internal object CheerioBundle { const val SHA256; const val LENGTH; fun source(): String }`.
`JsLibraries.cheerio()` and `JsLibraries.cryptoJs()` are the public face. The digests and lengths are `internal` in
`JsLibraries`, because only the module's own test reads them.

Why this and not a resource: common code has no portable resource API, and Android assets, an iOS bundle and a JVM
classpath would each need their own loader. Generated source works identically on every target, including the JVM tests.

Constraints the generator respects, each of which fails the build if broken:

- A string constant in a class file is at most 65,535 bytes. Chunks are 16,000 characters, so the worst case (3 bytes a
  character) is 48,000.
- Kotlin folds `const` string concatenation back into one constant, so the chunks are an `Array<String>` joined at run
  time with `joinToString`, never `const val a = b + c`.
- Anything outside printable ASCII is written as `\uXXXX` (crypto-js has one non-ASCII character). `\`, `"` and `$`
  are escaped.
- `source()` joins on every call and caches nothing, so the app does not hold a second 330 KB copy. The engine calls it
  once per load.

`JsLibrariesTest` proves the chunks rejoin to the original: it hashes `source()` and compares with the SHA-256 the
generator took from the file bytes.

Cheerio needs `atob` to exist before it loads, so that its entity decoder does not reach for `Buffer`. The prelude
defines a byte preserving `atob` first (section 7).

## 6. Host protocol: the outbox

A script never calls Kotlin. It leaves messages, the engine reads them, and answers by evaluating a function.

```
script  calls __send(channel, payload)           pushes onto __outbox[]       (inside the runtime)
engine  evaluates "__drain()"                    gets a JSON array of {c, p}  (one string back)
engine  evaluates "__settle(id, ok, json)"       the script's promise settles
```

The one rule that shapes the engine: **promise jobs run after the script that queued them has finished.** So a reply is
two evaluates, deliver and then drain:

```
evaluate("__settle(7, true, {...})")   // resolves the promise; its .then runs before this returns
evaluate("__drain()")                  // now reads what those reactions sent
```

`OutboxProtocolTest` has the test that pins this (`a host reply is delivered in one evaluate and its effects read in the
next`). Doing both in one script reads the outbox before the reactions run and loses messages.

### Prelude functions (written by task `engine-core`)

| Function | Does |
| --- | --- |
| `__send(channel, payload)` | Pushes `{c, p}` onto `__outbox`, where `p` is a snapshot made with `JSON.parse(JSON.stringify(payload))` inside a try and catch. A payload that cannot be stringified (a cycle, a BigInt) sends nothing and returns false, so one bad request never poisons the outbox and a later change to the request cannot alter what was sent |
| `__drain()` | Returns `JSON.stringify(__outbox.splice(0))` |
| `__ask(channel, payload)` | Allocates an id, stores `{resolve, reject}` in `__pending`, sends `{id, ...payload}` through `__send`, returns the promise. When `__send` returns false it rejects that promise with `{message: 'The request could not be read.', kind: 'source'}` |
| `__settle(id, ok, value)` | Resolves, or rejects with `value` itself, `__pending[id]` and deletes it. A rejection `value` is a plain object `{message, kind, origin?}`. An unknown id is ignored |
| `__invoke(callId, method, ...args)` | Runs `await __source[method](...args)` inside try and catch, then sends `settle` |
| `__fire(timerId)` | Runs a `setTimeout` callback. A callback that throws is caught and reported through `console.error` |

`OutboxProtocolTest` (`data/sources`, `jvmTest`) runs a miniature of this prelude against real QuickJS with a real
`Source` class: a call that awaits a request, a throwing source, a rejected reply, two calls interleaving, a reply for
an unknown call, and the wire shape of a typed error: a rejection keeping its `kind` and `origin` through `__settle` and
`__invoke` into the settle message, a kind or origin that is not text left out, a source that wraps the error losing
both, and a source forging both itself, which is the reason the engine verifies the origin (section 11). It is the
executable specification of the protocol; `engine-core` grows it into the real prelude and keeps the test.

### What `__invoke` sends

`__invoke` normalises before anything leaves the runtime, because `Error.message` is not enumerable and
`JSON.stringify(new Error('x'))` is `{}`:

- **Success.** `{callId, ok: true, json}` where `json = JSON.stringify(result)`, in its own try and catch. When
  `JSON.stringify` returns `undefined` (the result was `undefined`, a function or a symbol) the message has **no `json`
  key**, and the engine reads a missing `json` as a null result. A value that cannot be stringified (a cycle, a BigInt)
  becomes a failure of that call, so one bad result never poisons the outbox.
- **Failure.** `{callId, ok: false, message, stack?, kind?, origin?}` with `message = String(e.message ?? e)`, `stack` only
  when present, and `kind` and `origin` copied only when they are strings on the caught value. That is how a host
  rejection keeps its kind (section 11). Both are the script's claim: a source can throw such an object itself, so the
  engine never acts on `origin` before it has verified it. Arguments are written by the engine as JSON, with `undefined`
  for a null element.

### Channels

The names and payloads are in `HostChannels`. A handler is `HostChannelHandler { channel; handle(payload, context):
HostReply }` and returns `Resolve(value)`, `Reject(kind, message, origin?)` or `None`. The engine launches one coroutine
per message, so a slow request never blocks a console line or another request. A rejection reaches the script as the
plain object `{message, kind, origin?}` for the same reason as above. `rateLimit` is fire and forget: no promise, no reply.

## 7. The host API surface

Everything a source can use. A name not listed here does not exist: there is no `fetch`, no `XMLHttpRequest`, no
`Buffer`, no `btoa`, no `TextEncoder`, no `setInterval`. Sources must go through `App`.

### Source class contract

`module.exports.Source` is a class. At load the engine does `new Source()` and requires these to be functions:

| Method | Gets | Resolves with |
| --- | --- | --- |
| `getSearchResults(request, metadata)` | `request` is `{title?, feed, includedTags?: [{id, label}], medium?}`, `metadata` is the previous page's `metadata` or `undefined` | `{results: [PartialManga], metadata?}` |
| `getMangaDetails(mangaId)` | the id | `{mangaInfo: {...}}` |
| `getChapters(mangaId)` | the id | `[{id, name, number, time?, group?, volume?}]` |
| `getChapterDetails(mangaId, chapterId)` | both ids | `{pages: [url], headers?, referer?, text?}` |

Optional: `getSourceFeeds()` (synchronous, `[{id, name}]`, read once at load; a throw or a malformed result means no
feeds and never a failed load), `getSearchTags()` (async, `[{id, label}]`, remembered, section 8), `getChapterDates(mangaId)`
(`{dates: {chapterId: epochMs}, remaining}`).

### Globals defined before the source runs

| Name | Behaviour |
| --- | --- |
| `module`, `exports` | CommonJS: `module.exports` starts as `{}` |
| `cheerio` | The cheerio bundle |
| `CryptoJS` | The crypto-js bundle |
| `atob(input)` | Strips every character outside `A-Za-z0-9+/`, decodes in groups of four, tolerates missing padding, and returns one character per byte. There is no UTF-8 step, so binary data survives |
| `console.log/info/warn/error/debug` | Message to the platform log. `error` and `warn` also go to `ErrorLog` as warnings, prefixed with the source name, at most 50 lines a minute per source (a fixed one minute window) |
| `setTimeout(fn, ms, ...args)`, `clearTimeout(id)` | The engine waits `ms` then fires. `clearTimeout` cancels. A callback that throws is reported through `console.error` |

### `App`

| Function | Exactly what it does |
| --- | --- |
| `App.createRequestManager(options?)` | Returns `{schedule(request)}`. If `options.rateLimit` is `{requestsPerSecond?, requestsPerMinute?}` it sends a `rateLimit` message at once that configures the source's rate lane. Fire and forget: nothing waits for it and nothing comes back, and a malformed value changes nothing. The lane belongs to the source and outlives the engine |
| `manager.schedule(request)` | Always returns a promise and never throws: a missing request, or a `url` that is not text, rejects `{message: 'The request needs a url.', kind: 'source'}`. `request` is `{url, method?, headers?, body?}`. `url` must be an http or https address; any other scheme rejects `blocked` with `Only http and https addresses can be requested.` before a host is looked at. `method` defaults to GET and is upper cased. `headers` values are made strings with `String(value)`. `body` is sent as is when a string, as its JSON text when any other non null value, and not at all when null or undefined. Resolves `{status, headers, data}`: `headers` have lower case names, `data` is the body as text (images as ISO-8859-1, see section 10). Any status resolves, including 4xx and 5xx. Rejects with a kind (section 11) when the host is not allowed (`blocked`), the site cannot be reached (`source`), a security check cannot be cleared (`challenge`, with its origin) or the source was uninstalled meanwhile (`notFound`). A 429, or a 503 with `Retry-After`, is waited out and retried up to 3 times before the reply is handed over |
| `App.createRequest(options)` | Returns `options` unchanged |
| `App.getSourceSetting(key)` | The reader's value as a string, or `undefined` when never set. A snapshot taken at load: changing a setting reloads the engine. A secure value is in the snapshot like any other |
| `App.createSourceStateManager()` | Returns `{store, retrieve}` |
| `state.store(key, value)` | Persists any JSON value for this source and key in the `SecretStore`. Resolves `undefined`, or rejects `source` when the platform store refuses or the source's whole state would pass 64 KB (`SourceLimits.MAX_STATE_BYTES`), in which case nothing is written. Replacing a value is measured by the result |
| `state.retrieve(key)` | Resolves the stored value, or `undefined` for a missing key, a stored `null`, text that is no longer valid JSON, or a secret that cannot be read |
| `App.descrambleImage({base64, headers?})` | Undoes comix.to's image obfuscation (section 14). `base64` is real base64 or a raw byte string such as a binary `data`. Resolves `{base64}` or `{error}`. The host never rejects (`__ask` can, `source` `The request could not be read.`, for a payload that cannot be stringified) |
| `App.capabilities` | An array of what this build does beyond the base format, today `['descramble-recipe']`. A build without it has none, so a source that needs a capability checks `(App.capabilities || []).includes(name)` and throws a clear error when it is missing |
| `App.requestBrowserVerification({url})` | The address is checked exactly like `executeInWebView`'s, a removed source included. A refused address resolves `{error: 'Host "x" is not on this source's allowed hosts list.'}` and shows nothing. Otherwise it shows `url` to the reader and resolves `undefined` when they close it, or after 3 minutes. The host never rejects (`__ask` can, as above) |
| `App.executeInWebView({html or url, baseUrl, script, timeoutMs?, runBeforePageScripts?})` | Runs `script` in a real web view. With `html` it loads that markup at `baseUrl` with no network request for the document. With `url` it navigates there. Resolves `{value}` or `{error}`. The host never rejects (`__ask` can, as above). The rules are below |
| `App.base64Encode(text)` | Base64 of the UTF-8 bytes |
| `App.base64Decode(text)` | Strips non alphabet characters, tolerates missing padding, then decodes the bytes as UTF-8 with `decodeURIComponent(escape(s))`, so invalid UTF-8 **throws a `URIError`** from the call |

#### `executeInWebView` rules

- **Which address is checked.** `url` when it is not null, else `baseUrl`, through `HostPolicy.checkAddress` (below). A
  blank address, `about:blank`, a bad address and any scheme but http and https have no host, and an empty host is
  refused **even for a source with no allowlist or with allow all hosts**: `{error: 'Host "" is not on this source's
  allowed hosts list.'}`. A host that is parsed but not allowed is refused the same way with its name. So is a source that
  was removed meanwhile: the handlers of this channel and of `requestBrowserVerification` never reject, so they cannot answer `notFound`
  and resolve `{error: 'Host "x" is not on this source's allowed hosts list.'}` with the parsed host's name, as the Dart
  app did.
- **Defaults and coercion.** `timeoutMs` is `options.timeoutMs || 45000` in the prelude, so zero or missing is 45,000, and
  the handler also falls back to 45,000 for a value that is not a positive number. `runBeforePageScripts` is coerced to a
  boolean (`!!`).
- **Timing.** The run's timeout starts when the run starts, not while it waits behind another script. On expiry the
  result is `{error: 'timed out after <ms>ms'}` and the host is cancelled.
- **Cache.** Successes only, 45 seconds, keyed by `html`, `url`, `baseUrl`, `script` and `runBeforePageScripts`. The key
  does not include `timeoutMs`.
- **Reporting.** The first `__reportResult` or `__reportError` wins. `__reportResult()` with no argument yields
  `{value: null}`. `__reportError(message)` yields `{error: String(message)}`. A value JSON cannot stringify becomes an error.

Inside an `executeInWebView` script: `__reportResult(value)` and `__reportError(message)` end the run,
`__fetchJSON(url, options)` is `fetch` that throws `Error('HTTP <status>')` on a non-2xx and parses JSON, and
`__watchFetch(urlSubstring, idleMs, timeoutMs)` collects the URLs of matching page requests in call order and resolves
once `idleMs` pass without a new one. The shared code prepends these; the host only has to provide
`window.__boundlessPost(kind, text)` (section 13).

#### Who applies each rule

Each rule has one owner, so none is done twice or skipped. The prelude (task `engine-core`) shapes JavaScript values. The
handlers (task `engine-host`) decide what needs the app: the host policy, the rate lane, the network, the web view. The
engine core (task `engine-core`) turns a failed call into an `AppError`. A
source can call `__send` itself, so a handler trusts nothing about the shape of a payload: one with no `id` is dropped
(there is nothing to reply to), and a field of the wrong type gets the same rejection or default the prelude would have
produced, never an exception.

| Rule | Owner |
| --- | --- |
| `App.createRequest` returns its option unchanged. `createRequestManager` sends a `rateLimit` message when `options.rateLimit` is an object | prelude |
| `schedule`: a missing request, or a `url` that is not text, rejects `source` `The request needs a url.` | prelude |
| `schedule`: `method` defaults to GET and is upper cased, header values are `String(value)`, a body that is not a string becomes its `JSON.stringify` text and null or undefined sends none | prelude |
| Every message is snapshotted with JSON by `__send`; a request that cannot be stringified, its body included, rejects `source` `The request could not be read.` and sends nothing | prelude |
| `executeInWebView`: `timeoutMs` is `options.timeoutMs \|\| 45000` and `runBeforePageScripts` is `!!` of its option | prelude |
| `rateLimit`: a malformed or non positive limit changes nothing | handler |
| The address check of `schedule`, `executeInWebView` and `requestBrowserVerification` through `HostPolicy.checkAddress`, and the reply for each outcome (next section) | handler |
| `schedule`: known headers recorded, rate lane, cache policy, the send, and the mapping of a reply or failure to `Resolve` or `Reject(kind)` | handler |
| A field a forged `__send` left in the wrong shape: the same rejection or default as above | handler, as a trust boundary only |
| A `challenge` rejection that reaches `__invoke`'s settle message: its `origin` goes through `verifiedChallengeOrigin`; off the allowlist, or missing, the failure is `Source` | engine (task `engine-core`) |

### Host allowlist

`isHostAllowed(hosts, allowAllHosts, host)` in `core/model`. A source with no declared hosts is unrestricted (Dart
parity, owner decision), and so is a source the reader switched to allow all. Otherwise the host must equal an entry or,
for `*.example.com`, be a real subdomain: `evilexample.com` does not match, and neither does the bare `example.com`.
Comparison ignores case.

The host is never taken from a string by hand. `parseWebUrl(text)` in `core/model` reads an address strictly where it
decides the destination, the authority, and returns null for anything a browser might read differently: only `http` and
`https`, text before the last `@` is credentials and never the host (`https://allowed.com@evil.com/` is `evil.com`), the
port is split off, `[::1]` loses its brackets, the host is lower case, one trailing dot is dropped, and whitespace,
control characters or backslashes in the authority, and a percent sign or a non ASCII character in the host, are refused.
The path, query and fragment are not inspected: `https://x.com/search?q=one piece` is accepted and the transport encodes
it, as `Uri.parse` did in Dart. Its `origin` (`scheme://host[:port]`, default port dropped, no credentials) is the key for
sessions, the per site request cap and the cooldown.

It is enforced in three places, and each makes the one call `HostPolicy.checkAddress(sourceId, address)`: `schedule`,
`executeInWebView` and `requestBrowserVerification`. A fourth caller is the engine, when a `challenge` rejection names an
origin (`verifiedChallengeOrigin`, section 11). The helper is built, in `HostPolicy.kt`, with its own tests, so that
no handler parses or splits a host itself and `engine-host` does not wait for `host-policy`. It parses the address with
`parseWebUrl`, asks `HostPolicy.check` about the parsed host only, and answers an `AddressAccess`:

| `AddressAccess` | `schedule` | `executeInWebView` and `requestBrowserVerification` |
| --- | --- | --- |
| `Allowed(url)` | goes on, keyed by `url.origin` | goes on |
| `NotHttp` (`parseWebUrl` refused it) | rejects `blocked`, `Only http and https addresses can be requested.` | resolves `{error: 'Host "" is not on this source's allowed hosts list.'}` |
| `NotAllowed(url)` | rejects `blocked`, `Host "<host>" is not on this source's allowed hosts list.` | resolves `{error: 'Host "<host>" is not on this source's allowed hosts list.'}` |
| `NotInstalled(url)` | rejects `notFound`, `<Source> is no longer available.` | resolves the same `{error}` as `NotAllowed`, like Dart |

`InstalledSourceHostPolicy` (task `host-policy`) is the `HostPolicy` behind it. It reads the installed source **fresh on
every call**, so a reader's change applies to the very next request, and answers `SourceNotInstalled` for a source that
was removed. An address `parseWebUrl` refuses never reaches a transport, a web view or the verifier.

## 8. Data flow of one call

Browse, search, details, chapters and pages are all the same path. Search as the example:

```
ViewModel (main)
  1 client.search(SourceSearchQuery)                            SourceClient, suspend
  2   build {title?, feed, includedTags?, medium?} and metadata as JSON
  3   engine.call("getSearchResults", [request, metadata])      withTimeout(SourceLimits.engineCall)
  4     inFlight++ ; callId = next ; pending[callId] = CompletableDeferred
  5     runtime.evaluate("__invoke(callId, 'getSearchResults', req, undefined)")        JS lane
  6     runtime.evaluate("__drain()")  ->  [{c:'request', p:{id:3, request:{...}}}, ...]
  7     for each message, in order, launch a coroutine on io:
  8       handler 'request':  HostPolicy.checkAddress -> rate lane.acquire -> SourceHttpClient.send
  9                           -> cache / concurrency gate / identity / challenge retry -> HttpTransport
 10       reply: evaluate("__settle(3, true, {status, headers, data})") then evaluate("__drain()")
 11     the script resumes, may ask more (steps 7 to 10 again), finally returns
 12     the prelude sends {c:'settle', p:{callId, ok:true, json:'...'}}
 13     the drain that finds it completes pending[callId]
 14   engine.call returns Outcome<JsonElement?>                  inFlight goes down, maybe finish a deferred close
 15   map JSON to SourceManga list (task source-runtime)         skip bad items, keep the rest
 16 Outcome<SourceSearchPage> back to the ViewModel
```

Differences by call: `details` unwraps `mangaInfo` and fills a missing `mangaId` from the argument. `chapters` maps the
array. `chapterPages` reads the content cache first and refreshes a stale copy behind the reader (section 9). Until the downloads slice supplies a real cache, `RuntimeModule` binds `NoChapterContentCache`, which keeps nothing, so every `chapterPages` asks the source and no background refresh ever starts. Every
image-bearing result (`image`, `pages`) gets the engine's known headers for that image's origin when the source gave none:
for a manga the known headers are merged under the declared ones (a declared key wins, the same instance comes back when
nothing is added), for chapter pages only when `headers` is null, using the first page's origin. The engine records a
request's non shape headers per origin **before the request is sent and whatever its status**, and replaces the earlier
set for that origin (`accept`, `content-type`, `content-length` and `accept-encoding` are never kept; nothing left means
nothing is recorded).

### Similar titles

`similarTo(manga, feed = "recent", limit = 12)` is a nicety, so it never fails. Exactly:

1. A title with no tags gives an empty success.
2. `wanted` is the title's tags, lower cased.
3. The source's search tags come from `getSearchTags` (below); a call that failed counts as no tags. Walk the title's tags
   in order; for each, find the **first** declared tag whose `label` (its `name` when it has no `label`) equals it ignoring
   case. Only then look at that tag: with an `id` it contributes the `id` as text, without one it contributes nothing,
   and a later tag with the same label is not tried. That is the Dart order, the match first and the `id` check after.
   Stop once 4 ids are collected.
4. With no ids, run one plain `search(feed)`. Otherwise run one `search(feed, includedTagIds = [id])` per id,
   concurrently, never one search that ANDs the ids.
5. Merge the pages in order. Skip the title itself. De-duplicate by `mangaId`: a later duplicate replaces an earlier one
   and keeps the earlier position.
6. A candidate's overlap is the number of its tags, ignoring case, that are in `wanted`. Keep those above 0, sort by
   overlap descending (stable, so ties keep merge order) and take `limit`.
7. A failed search in step 4, or a failure in step 5 or 6, is recorded in `ErrorLog` as a warning
   `Extension "<id>".similarTo failed: <message>` and returns an empty success. A failed `getSearchTags` is not one of
   these: the engine already logged it, and step 4 runs the plain `search(feed)`, as Dart's `_fetchSearchTags` swallowed it
   and returned an empty list.

`getSearchTags` is called once per engine and the answer is remembered by the client, which lives as long as the engine:
a source without the method is remembered as having none, a result that is not an array is remembered as empty, items
that are not objects are skipped, and a **failed call is not remembered** and counts as no tags for the `similarTo` that saw
it, so the next one asks again.

### Locked chapters

A source marks an early access chapter by ending its name with `(Locked, unlocks in 5h 3m)`, `5h`, `3m` or `moments`.
`core/model` has `parseLockedChapterCountdown(name)`, a `Duration` or null, and `splitLockedChapterTitle(name)`, the
clean title and the source's own countdown text. The Flutter `chapterDisplayLabel` joins the title and a lock emoji into
one string; that is presentation, so it is not ported and each UI draws its own lock icon beside the two parts. The
countdown is only as fresh as the chapter list it came from.

## 9. Threading, cancellation, lifetimes

- **Lanes.** `default` runs the JavaScript lane. `io` runs handlers (network, SQL). `main` is never used by this code.
- **Concurrency.** Many calls can be in flight on one engine. They interleave at `await` points inside JavaScript, and
  every evaluate is serialised by the runtime. Handlers run concurrently.
- **Cancelling a caller** cancels the wait, removes `pending[callId]` and decrements `inFlight`. The script keeps
  running and its requests finish, because JavaScript cannot be unwound safely. A late `settle` for a call nobody waits
  on is dropped. (Cancelling the network work of an abandoned call needs a call id on each request, which async
  JavaScript cannot give us. Left out on purpose.)
- **Closing an engine** (`SourceEngine.close`, called when a source is updated, removed, has a setting changed, or is
  evicted): new calls on the engine fail at once with `NotFound`, the runtime is released when `inFlight` reaches zero,
  then the engine scope is cancelled. A reply that arrives after that finds a closed runtime and is discarded: `evaluate`
  returns a failure, it never touches freed memory. This is the Dart `dispose` deferral, and its two safety tests. A screen
  does not meet that `NotFound`: the client it holds is a `RenewingSourceClient` (next bullet).
- **Engine cache.** `SourceRuntime` keeps one entry per installed source: the engine, its `SourceClient` and a scope. It
  loads lazily, shares a load among concurrent callers, forgets a failed load so the next call retries, hands back the
  same client until the entry is invalidated, and closes the least recently used idle engine beyond `MAX_LOADED_ENGINES`
  (6). Each engine holds both libraries and a heap, and ADR 0008 asks for lazy, reused runtimes.
- **A client outlives its engine.** The reader keeps the client it opened with for a whole session, and an engine can be
  closed under it (an update, a changed setting, or eviction while the reader sits idle between requests). The client the
  runtime hands out is therefore a `RenewingSourceClient` over the tracked client: each engine call first asks whether its
  entry has left the map and, when it has, goes to `clientFor(id)` (a fresh engine; `NotFound` `<id> is not installed.` when
  the source was removed) and runs there. A call that was refused by a closing engine in the instant between that question
  and the engine is asked once more the same way. `cachedDetails` and `cachedChapters` never touch the engine and pass
  through. Before this, a reader whose engine had been evicted failed every chapter with `<Source> is no longer available.`
  until the reader was reopened (seen in the error log as `Extension "asurascans" is no longer available.`).
- **Background work scope.** The stale while revalidate refresh of chapter pages and the cache write that follows a fetch
  are fire and forget, so they need a scope that outlives the caller (a screen can leave mid refresh) and dies with the
  engine. The entry in `DefaultSourceRuntime` owns it: a `CoroutineScope(SupervisorJob() + io)` created with the engine
  and passed to the client, cancelled right after `engine.close()` in `invalidate` and in eviction. Errors in it are
  swallowed and logged as warnings.
- **A runaway script.** QuickJS stops a script past the evaluate timeout and the call fails. JavaScriptCore cannot, so
  there the call timeout abandons the call and the lane stays blocked until the script ends. Documented, not solved.
- **Cooperative cancellation.** Code that catches broadly rethrows `CancellationException`, as everywhere.

## 10. Timeouts and caps

The budgets that more than one module needs are in `SourceLimits`. The rest sit beside the one class that uses them: the
retired connection grace in the transport, and the throttle retry count and back-off ladder in `RateLimiting.kt` (the
pause cap is in `SourceLimits`).

| Budget | Value | Where |
| --- | --- | --- |
| One source call | 270 s: two challenge waits (2 x 120 s) plus 30 s | engine |
| A caller waiting for one Cloudflare check, queueing included | 120 s | challenge coordinator |
| One HTTP exchange | 45 s | transport |
| Manifest fetch, source download | 15 s | catalog, installer |
| One evaluate | 30 s | runtime |
| `executeInWebView` | the source's `timeoutMs`, default 45 s. The UI host backstops at 3 min | script runner |
| `requestBrowserVerification` | 3 min | verifier |
| Response cache | 90 s, 200 entries, 8 MB at two bytes a character, oldest inserted out first | HTTP client |
| Requests to one origin at once | 6 | HTTP client |
| After a failed check, no new attempt for that site | 20 s | HTTP client |
| Throttle: retries / pause cap / ladder without `Retry-After` | 3 / 60 s / 2, 4, 8, 16, 30 s | rate lane |
| Trust in a clearance with no reported expiry | 30 min | challenge coordinator |
| Trust in a saved login whose cookies report no expiry | 30 days | sessions |
| Result cache of web view scripts | 45 s | script runner |
| Retired connections are closed after | 30 s | transport |
| Console lines to the error log per source | 50 a minute | engine |
| Loaded engines | 6 | runtime |
| One source's state, all keys together | 64 KB | state store |
| Clearing the web view's data | 15 s | sessions facade |

`SourceLimitsTest` asserts the one relation that must hold: a source call outlasts two sequential solves, or it times
out while it waits behind another site's check.

### Text and binary bodies

A source reads `response.data` as a string, and it hands image bytes to `App.descrambleImage` through that string. So
the decoder has one rule:

1. `image/*`, `audio/*`, `video/*`, `font/*` and `application/octet-stream`: **always ISO-8859-1**, which keeps every byte
   as one character, whatever else the header says. Bytes that happen to be valid UTF-8 are no reason to read them
   differently, because `descrambleImage` depends on one byte per character.
2. Else a `charset` in `Content-Type`: use it.
3. Else `text/*`, `application/json`, `application/javascript`, `application/xml` and anything ending `+json` or `+xml`:
   UTF-8.
4. Else (a missing or unknown type only): UTF-8 if the bytes are valid UTF-8, otherwise ISO-8859-1.

`descrambleImage` accepts both real base64 and such a byte string: text matching `^[A-Za-z0-9+/]*={0,2}$` that decodes
is base64, anything else is read as one byte per character. This is the path that sends image bytes through Kotlin,
which ADR 0008 otherwise forbids; ADR 0010 records the exception and its scope.

## 11. Error mapping

`AppError` has these cases for the engine. Messages are safe to show as written; the detail (stack, source URL) goes to
`ErrorLog`.

| Case | When | `AppError` | Message |
| --- | --- | --- | --- |
| Bad argument | empty repository URL, a login address that is not http or https | `InvalidInput` | existing |
| No response | the app's own fetches (catalog, install download) get none, or a whole source call outlasts its budget | `Network` | `Could not reach <host>: <detail>`, `<Source> did not answer in time.` |
| Bad status | download of a source is not 200 | `Http(status)` | `Download of "<name>" returned HTTP <status>.` |
| Unreadable | a source returned the wrong shape, a digest does not match, manifest is not JSON | `Parse` | `<Source> returned something the app cannot read for <method>.`, the digest warning |
| The source failed | its code threw or rejected, did not load, lacks the four methods, a script ran too long, the engine could not start, a request inside the script failed for any other reason | `Source` | `<Source> failed: <its message>`, `<Source> failed to load: <detail>` |
| Refused on purpose | a restricted source while locked; a script's request, web view or verification to a host off its allowlist; a request to an address that is not http or https | `Blocked` | `"<name>" is a restricted-content source. Unlock restricted content in Settings first.`, `Host "<host>" is not on this source's allowed hosts list.`, `Only http and https addresses can be requested.` |
| Security check | a site's check could not be cleared, was still there after clearing, is in its 20 s cooldown, or needs a web view for every page. The origin is always one the source's allowed hosts permit (item 3) | `Challenge(origin)` | `Could not get past <host>'s Cloudflare check.`, `Still challenged after solving <host>'s check.`, `Could not load <host>.`, the cooldown and non GET texts of section 12 |
| Not there | a source that is not installed, an engine already closed, a source removed during a host call | `NotFound` | `<Source> is not installed.`, `<Source> is no longer available.` |
| Storage | the platform secret store refused a write or a removal (saving a login, a secure setting or source state; forgetting a login, clearing settings or state, uninstalling a source) | `Storage` | `Secure storage is locked. Unlock the device and try again.` and similar. Section 16 says what each caller does |

### How a kind reaches the caller

Inside a script a failed host call is a rejection, and the rejection says why:

1. A handler returns `HostReply.Reject(kind, message, origin?)`, where `kind` is `Source`, `Blocked`, `Challenge` or
   `NotFound` (`HostErrorKind`). The request handler maps what `SourceHttpClient` returned: `AppError.Challenge` becomes
   kind `Challenge` with its origin, a host the policy refuses becomes `Blocked`, a source gone becomes `NotFound`, and
   every other failure, a site that could not be reached included, becomes `Source`.
2. The engine delivers it as `__settle(id, false, {message, kind, origin?})`, with `kind` as its wire string (`source`,
   `blocked`, `challenge`, `notFound`). The prelude rejects the pending promise with that same object.
3. If the source lets it propagate, `__invoke` catches the very object, copies `kind` and `origin` into the `settle`
   message, and the engine maps:
   - `blocked` to `AppError.Blocked(message)` and `notFound` to `AppError.NotFound(message)`;
   - `challenge` to `AppError.Challenge(origin, message)` **only when `origin` passes
     `HostPolicy.verifiedChallengeOrigin(sourceId, origin)`**, which is `checkAddress` returning `Allowed`, and with the
     origin that call returns (parsed, lower case, no credentials, no path). A missing origin, an address that is not
     http or https, a host off the allowlist and a source removed meanwhile are `AppError.Source("<Source> failed:
     <message>")` instead;
   - `source`, no kind, or a kind this version does not know to `AppError.Source("<Source> failed: <message>")`.

   The check exists because `kind` and `origin` sit on an object the source can throw itself
   (`throw {message: 'x', kind: 'challenge', origin: 'https://phish.example'}`). A screen may act on a `Challenge`: offer
   to finish the check in a browser, or call `ChallengeSolver.solve(origin)`. This typed error is the one path where
   text a script chose can reach such an action, and unchecked it would go around the owner decision that
   `requestBrowserVerification` and `executeInWebView` show only a source's allowed hosts. A real challenge passes,
   because the request handler sets `origin` from a request the policy had already allowed. The engine reads the policy
   from `HostServices`, fresh, so it is the same bar as the other two channels. For a source that declares no hosts, or
   that the reader switched to allow all, the allowlist admits every http or https address and so does this check; that
   gives it nothing new, because it can already ask `requestBrowserVerification` to show any address.
4. **A source that catches the rejection and throws its own error, or rethrows `new Error(e.message)`, loses the kind and
   is reported as `Source`.** That is deliberate: a source may handle a challenge itself. The kind is a hint for the
   reader's screen (such as offering to finish a check in a browser), never a security signal; the allowlist is enforced
   by the handler before any network access. `blocked` and `notFound` carry only text, so a forged one changes which
   `AppError` case shows words a `Source` failure could show anyway. The origin is the exception, which is why item 3
   verifies it.

The host-not-allowed text is the one the Dart app used. Failures are never thrown across a module boundary; handlers turn
every failure into a reply.

### Failure logging

The engine is the one recorder of load and call failures, so every screen gets them without doing anything. At Error
level, with the source id and the stack where there is one: `Extension "<id>" failed to load: <detail>`,
`Extension "<id>" does not export a Source class with the required methods.`,
`Extension "<id>".<method> threw synchronously: <detail>`, `Extension "<id>".<method> failed: <detail>` and
`Extension "<id>" is no longer available.`. The client records only what the engine does not see: `similarTo` failures
and failed background refreshes, at Warning level. Console `warn` and `error` lines are Warning level, prefixed with the
source name and capped (section 7). The `AppError` message uses the source's display name; the log keeps the id, as the
Flutter log did.

## 12. The HTTP stack

### Transport (core/network)

`HttpTransport.execute(TransportRequest): Outcome<TransportResponse>`: any method, headers exactly as given (no
`User-Agent` is added), a text body, a timeout, and the answer as bytes with lower case header names. It decompresses. It
is a client of its own, not the app's shared one (ADR 0010 records the exception to ADR 0008): the OkHttp targets
(Android, JVM) may share one `ConnectionPool` between the two clients, but Apple builds a separate `NSURLSession` from its
own configuration, which is a separate pool. It follows redirects without checking each hop against a source's
allowlist, as the Dart client did: a known gap, section 19.

**It is stateless on the wire**, on every platform: no cookie jar, no HTTP cache. The source engine builds the `Cookie`
header from a saved session and runs its own 90 second cache, so a stored `Set-Cookie` or a second cache would corrupt
both. Concretely the Ktor implementation (task `source-http`):

- builds its client from its own configuration, not `createHttpClient`: no `UserAgent` plugin (the shared client's plugin
  appends a header), no default `HttpTimeout` of 15 s (sources need 45 s, so each request sets `timeout {}`), no
  `HttpCookies`, no `HttpCache`;
- OkHttp (Android, JVM): `CookieJar.NO_COOKIES` and no `Cache`, set explicitly. OkHttp adds its own `User-Agent` only to a
  request that has none, and `SourceHttpClient` always sets one;
- Darwin (iOS, macOS): the engine's session configuration sets `HTTPCookieStorage = nil`, `HTTPShouldSetCookies = false`,
  `HTTPCookieAcceptPolicy = never`, `URLCache = nil` and `requestCachePolicy = reloadIgnoringLocalCacheData`. The default
  `NSURLSessionConfiguration` shares `NSHTTPCookieStorage` and `URLCache` with the whole process, which would store
  `Set-Cookie` across sources, attach cookies on top of the explicit header, and serve cached GETs past the 90 s window.
  The configuration lives in one internal function so an `appleTest` can assert each value;
- tests: a `MockEngine` test that no `Cookie` or `User-Agent` is added, that a `Set-Cookie` reply is not replayed, and that
  the client has no cookie, cache or user agent plugin; the Darwin configuration test above.

`recycleConnections()` drops the transport's pooled connections so the next request uses the network settings now in force
(a changed DNS setting). `KtorHttpTransport` and `KtorHttpFetcher` each read their client from a provider of their own,
per request, because the two clients are configured differently (the fetcher's keeps the `UserAgent` plugin and the 15 s
timeout, the transport's has neither) and cannot be one. Recycling swaps the transport's client for a fresh one built from
the same configuration and closes the retired one after 30 seconds, so requests in flight finish. The fetcher is not
touched by this plan: when network settings can change, that slice gives it the same swap. This is the Dart
`recycleConnections`; the slice that owns network settings calls it.

Bodies come back as bytes. `decodeResponseText` implements the rule of section 10.

### SourceHttpClient (data/sources/http)

Port of `source_http_client.dart`. Per request, in order:

1. **Cache.** A bodyless GET reads the cache (90 s). The key is the URL **plus the request headers** (names lower cased,
   sorted), so two sources, or two `Authorization` values on one URL, never share an entry. The Dart key was the URL
   alone. Concurrent identical GETs are not merged into one request, as in Dart. A hit returns at once.
2. **Cooldown.** A site in its 20 s post-failure cooldown fails fast with `Challenge(origin, "<host> just failed its
   Cloudflare check; waiting a moment before trying again rather than repeating a solve that just failed.")`. This is
   `Challenge`, not `Network`, everywhere in this design.
3. **Identity.** The user agent is the live session's (a blank one counts as absent), else the source's own non empty one,
   else the device WebView's (`WebViewHost.userAgent`), never the HTTP library's. A session's cookie header replaces any
   `Cookie` the source set. Header names compare ignoring case.
4. **Passthrough.** A site whose session is `WebviewPassthrough` skips the doomed plain request: a bodyless GET is loaded
   through the solver under **the session's user agent** (blank means the device's), and the page is the answer; anything
   else fails `Challenge("<host> requires a full browser session for every request; only a plain GET can be served that
   way.")`. A load that does not come back fails `Challenge("Could not load <host>.")` and starts the cooldown.
5. **Send.** Wait for one of 6 slots for the origin, send with a 45 s timeout. No response is `Network("Could not reach
   <host>: <detail>")`.
6. **Detect.** A 403 or 503 is a challenge when it has `cf-mitigated: challenge` or the body, first 4 KB lower cased,
   contains `just a moment`, `cf-turnstile`, `challenges.cloudflare.com` or `bot challenge not passed`. A plain 403 from
   the site is left alone. A 200 is also a challenge when its first 4 KB hold both `browser verification` and
   `challenge-assets/challenge.js`: the proof of work page MangaDex redirects a browser looking agent to (a web view clears
   it by itself, and the page title `... Browser verification...` is a check title for the solver, `ChallengePage`); or
   when they hold `making sure you`, `not a bot` and `within.website` (the Anubis proof of work page, title "Making sure
   you're not a bot!", read live on two deployments). A 403 or 429 is Vercel's challenge when it has
   `x-vercel-mitigated: challenge` or the title `Vercel Security Checkpoint` (`deny` is a refusal and is left alone).
   AWS WAF's challenge (202 with `x-amzn-waf-action: challenge`) and DDoS-Guard's browser check are NOT recognised: the
   first has no known page title for the solver to wait out, and the second has no verified signature.
7. **Clear the cooldown.** Any reply that is not a challenge clears the site's cooldown.
8. **Solve.** A challenge asks the `ChallengeSolver`, solving a request that is not a bodyless GET against the site root,
   because a bodyless navigation is all a web view can do. **The solve always runs under the device web view's user
   agent, whatever agent the source named**: most sources name iPhone Safari, and a Chromium WebView claiming to be Safari
   is the contradiction Cloudflare escalates. The retry then carries the new session's identity. Not solved: cooldown 20 s
   and `Challenge("Could not get past <host>'s Cloudflare check.")`.
9. **Retry.** Read the session the solve saved. A solved bodyless GET whose returned page was for the same URL is classified
   once: retry plain, and if that works the site is `CookieBridge` and the retry is the answer, else it is
   `WebviewPassthrough` and the browser's HTML is the answer (status 200, no headers). Any other solved request retries
   exactly once with the new session. Still challenged after the retry: cooldown and `Challenge("Still challenged after
   solving <host>'s check.")`; otherwise the cooldown clears and the retry is returned. The classification is saved with
   `ChallengeSessionStore.save`. If that save fails (`Storage`) the client records a Warning, `Could not keep the <host>
   session: <message>`, and carries on: the store still holds the session with its mode in memory, so this run behaves,
   and the next launch classifies again.
10. **Store.** A 2xx reply to a cacheable request is cached, `NoStore` aside. The cache never holds more than 200 entries or
   8 MB, evicts oldest inserted first, drops expired entries from the front as it goes, never scans, and refuses a single
   body larger than the whole cap.

`<host>` is the lower case host without port. The post-failure cooldown exists because a retry loop against a check that
just failed is what turns a challenge into an IP ban.

`invalidateAll()` empties only the response cache, for a reader's refresh gesture. "Clear saved logins and browser data"
is `SourceSessions.forgetAll()`, the Dart `clearSavedLoginsAndBrowserData`. It does three things:

1. It empties the sessions. Their cookies leave the `SecretStore` first, and a refusal is the `Storage` failure it
   returns, with the sessions still saved.
2. It asks `WebViewHost.clearBrowserData` to delete the web view's own cookies, web storage and saved HTTP credentials.
   The step matters because a later solve or login capture reads that shared cookie store (section 13): a login forgotten
   only in the app's session store would come back on the next solve. It runs even when step 1 failed, and waits at most
   `SourceLimits.clearBrowserData` (15 s). A host that reports it could not clear, or never answers, is
   `Failure(Storage("The browser could not clear its saved data."))`, and the handle is cancelled.
3. It always calls `SourceHttpClient.invalidateAll()`.

When both steps fail, the failure of step 1 is the one returned.

### Rate lanes

Port of `source_rate_limiter.dart`. One lane per source for the life of the app. `configure` takes the stricter of per
second and per minute (the larger gap) and **replaces** the lane's interval with it, so a source that raises its limit
takes effect on its next load; it does not keep the stricter of old and new, and a call with no positive limit changes
nothing. `acquire` hands out slots in call order, honouring a pause. `backOff` counts a strike and uses `Retry-After` in
seconds or as an HTTP date, else 2, 4, 8, 16, 30 s, capped at 60 s, and never shortens a pause already in force.
`recovered` resets the strikes and so the ladder. The clock is injected so tests do not sleep.

A lane is also readable. `RateLaneStatus` is public: `isPaced`, `declaredInterval`, `pausedUntil` (null when not paused
now) and `strikes`. `RateLaneStatuses.statusOf(sourceId)` hands it out. The library update checker reads `isPaced` to
spread requests to a paced source, and library migration reads the others to avoid adding to a throttled one.
`HttpModule` (task `source-http`) binds `RateLanes` and `RateLaneStatuses` to the same single instance, so a screen reads
the lane the engine paces on; `SourcesGraphTest` resolves both.

## 13. Cloudflare, logins and web views: the UI contract

The engine never touches a web view. `WebViewHost` is what the UI layer implements once per platform and installs in
`WebViewHostRegistry` (default `NoWebViewHost`: every check fails, every script reports no browser, a login captures
nothing, and clearing succeeds because there is nothing to clear). Both live in `core/webview`, a module of its own so the Apple framework can export it alone and Swift can
implement the interface without seeing `data/sources`. **The implementations are a later UI slice.**

```kotlin
interface WebViewHost {
    val userAgent: String
    fun solveChallenge(request: ChallengeRequest, callback: ChallengeCallback): Cancellable
    fun runScript(request: ScriptRequest, challenges: ChallengeSolver, callback: ScriptCallback): Cancellable
    fun showPage(url: String, callback: PageClosedCallback): Cancellable
    fun captureLogin(request: LoginRequest, callback: LoginCallback): Cancellable
    fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable
}
```

Callbacks, not suspend functions, so Swift implements it without coroutines (ADR 0004). Each returns a `Cancellable`:
cancelling it means no one waits any more, so the host stops and closes whatever it showed.

Shared coordinators (tasks `webview-challenge` and `webview-scripts`) sit between the engine and the host, so the host is
asked for one thing at a time and never has to queue or time out:

| Coordinator | Port of | Behaviour |
| --- | --- | --- |
| Challenge coordinator, implements `ChallengeSolver` | `challenge_coordinator.dart` | One solve at a time app wide. Every concurrent caller, for any URL, joins the queue. After a solve it moves to the next URL on the same origin first. A solve resolves the waiters of that URL with the page HTML and fails everyone if it did not clear. Each waiter times out after 120 s. When the last waiter of the current URL leaves, it moves on and cancels the host. A solve that cleared writes the `ChallengeSession` (cookies, the agent the browser really used, expiry from the `cf_clearance` cookie or +30 min, the existing mode or `CookieBridge`) before it resolves anyone. If the save fails (`Storage`) the store still holds the session in memory, so the coordinator records a Warning, `Could not keep the <host> session: <message>`, and still resolves its waiters: the check was cleared and this run works, only the next launch solves again. `pendingOrigins` is a `StateFlow<Set<String>>` of the origins being solved or queued, which cover backfill and library migration watch to hold back requests to a site with a check open |
| Script runner, implements `WebViewScripts` | `webview_script_runner.dart`, `execute_in_webview_coordinator.dart` | One script at a time app wide. Prepends the shim. 45 s cache for successes only. Times out with `{error: 'timed out after Nms'}` counted from the start of the run, and cancels the host. Rules in section 7 |
| Browser verifier, implements `BrowserVerifier` | `browser_verification_coordinator.dart` | One page at a time. A second request for the same URL waits on the same sheet. 3 min limit |
| Session store, implements `ChallengeSessionStore` | `challenge_session_store.dart` | In memory plus the `challengeSessionEntity` table, with the cookies in the `SecretStore`. A session past its expiry reads as absent. **So does a row whose cookies cannot be read** from the `SecretStore`: a restored Android backup keeps the database but not `files/secrets/v1.bin`, a reset Keystore cannot open what it sealed, and a locked keychain fails the read. In `sessionFor` and in `observe` such a row is no session, so `hasSession` is not true and a request never carries an empty `Cookie` header; the orphan row stays until the next `save` replaces it or `invalidate` removes it. `observe(origin)` emits the live session on every change. `save`, `invalidate` and `invalidateAll` return `Outcome<Unit>`. `save` puts the session in memory first, then its cookies in the `SecretStore`, then the row: a refused cookie write returns `Storage`, writes no row, and the session still serves this run. `invalidate` and `invalidateAll` (all three places) remove the cookies first, then the row and the memory entry: a refusal returns `Storage` and changes nothing, so the session is still saved and the caller can say so. The Dart migration that dropped sessions filed under a retired user agent is not ported: a new app has none |
| Sessions facade, implements `SourceSessions` | `source_login_screen.dart`, the `_AccountSection` of `extension_settings_screen.dart` | What a screen sees: `hasSession(siteUrl)` as a Flow (source settings shows "Logged in" from it), `logIn` (`Outcome<Boolean>`), `forget` and `forgetAll` (`Outcome<Unit>`). `DefaultSourceSessions.logIn` maps a refused save to `Failure(Storage)`; `forget` and `forgetAll` return the store's failure unchanged, so "Clear Saved Login" never reports success while the cookies are still in the Keychain or Keystore. `forgetAll` then asks `WebViewHost.clearBrowserData` and empties the response cache (section 12). See below |
| Retry offer policy | `retry_offer_policy.dart` | `RetryOfferPolicy`, a pure class and the one **public** type of `webview/challenge`, because the UI uses it directly: offer a manual check once per site per 3 minutes, only while the app is visible |

### Saved logins

A solved Cloudflare check and a reader's login are one record per origin, as in Flutter: both are "the cookies this site
gave us, and the agent they were issued to". `SourceSessions.hasSession` is therefore true after either, as it was in
Flutter. `logIn(siteUrl)` shows the site's page through `WebViewHost.captureLogin`; on Done the host reads every cookie
the web view holds for the origin from the platform's shared cookie store, and the facade saves a session with those
cookies, the agent the browser used (`navigator.userAgent`), mode `CookieBridge`, and an expiry of the **longest** cookie
expiry, else 30 days. The longest, not the shortest, because guessing too long costs one later 401 that sends the reader
back to log in, and guessing too short forgets a login the site would have honoured for weeks. A later Cloudflare solve
reads the same shared cookie store, so it carries the login forward instead of replacing it. That is also why
`forgetAll` clears the web view's data (section 12). The per site `forget(siteUrl)`, "Clear Saved Login", forgets only
the app's record, as the Dart screen did: the web view keeps that site's cookies and a later solve of the site reads
them into a new session. Known gap, parity kept (section 18). A blank saved user agent is
treated as absent: the client never sends an empty `User-Agent`. When the store refuses the save (`Storage`), `logIn`
returns `Failure(Storage)` but the session stays in memory: `hasSession` is true and the login works until the app
closes, so the screen says it will not survive a relaunch instead of pretending it was kept.

### What each UI must do

The Dart widgets are the specification: `challenge_solver_overlay.dart`, `execute_in_webview_overlay.dart`,
`browser_verification_sheet.dart`, `source_login_screen.dart`.

- **`solveChallenge`**: open the URL in a web view with `request.userAgent`. Try invisibly first, polling about every
  750 ms: the title `Just a moment...` means the check is still showing, and a page over 200 characters of HTML without
  that title means it cleared. Give up on the invisible attempt after 30 s, after 9 s if no check ever showed, or at
  once if the page posts `interactiveBegin` (Cloudflare needs a person). Then show a visible sheet the reader can tap
  through. On success report `html`, `cookieHeader` (every cookie for the origin), `userAgent` (`navigator.userAgent`)
  and the `cf_clearance` expiry. On failure the UI may offer to finish in a browser, using `RetryOfferPolicy` and the origin of the `AppError.Challenge`, which the engine has already checked against the source's allowed hosts (section 11).
- **`runScript`**: an off-screen web view in a normal 400 by 800 viewport (a tiny or zero viewport is itself a signal
  bots have), with the request's agent. Define `window.__boundlessPost(kind, text)` before the script: `"result"` carries
  JSON text, `"error"` a message. With `runBeforePageScripts` inject at document start. Otherwise wait for the page to
  load, wait out a visible check for up to 10 s, then run once; if the page still shows the check, ask `challenges` to
  clear that URL, reload, and run. Never run the script twice.
- **`showPage`**: a sheet with the page and a Done button.
- **`captureLogin`**: the site's page with a Done button. On Done read all cookies for `request.origin` from the shared
  cookie store; with none, keep the page open and tell the reader "No login found yet. Log in on the page below, then tap
  Done again." On success report `cookieHeader`, `userAgent` and the longest cookie expiry. Closing the page reports a
  result that is not `captured`.
- **`clearBrowserData`**: delete the platform's shared cookie store, web storage and saved HTTP credentials, and report
  `true` when every part was cleared and `false` when any was not.
- **`userAgent`**: the platform WebView's default agent, read once at start (a believable stand-in until then).

## 14. Image descrambling

`App.descrambleImage` exists because a source's sandbox has no image codec. The only published user is comix.to. Two
independent layers, each applied only if its headers are present:

1. **Byte XOR** (`x-enc-seed`, `x-enc-len`, `x-enc-algo`) over the still compressed file. Runs only when `x-enc-seed`
   parses as a 64 bit integer that is **not zero** and `x-enc-len` parses as an integer. Only the first `min(len, size)`
   bytes are touched. Algorithm `2` is ambiguous between three xorshift variants and the LCG, so all four are tried and
   the first result that has a JPEG, PNG or WebP signature wins; **when none shows a signature, the first candidate is
   kept**. Any other algorithm, or none, is the LCG. Arithmetic is 32 bit, with `& 0xFFFFFFFF` standing in for unsigned
   wraparound on a 64 bit `Long`.
2. **5 by 5 tile shuffle** (`x-scramble-grid` = `5x5`, `x-scramble-seed`, `x-scramble-algo` 1, 2 or 3,
   `x-scramble-hash` mapping `03632` to 58414 and `02900` to 117532). **Skipped, returning the layer one result, unless
   the grid header is exactly `5x5`, the algorithm is absent or 1, 2 or 3, and the seed parses as a 64 bit integer that is
   not zero.** The hash header is trimmed and anything else maps to 0. Decode to pixels, redraw 25 tiles from their
   shuffled positions, encode as JPEG quality 90. Seed is `seed xor hash`. Algorithm 3 uses xorshift with the seed `or 1`,
   others an LCG. The tile size is **floor division** of the width and height by 5, so a right and bottom strip is left
   over when the size is not a multiple of 5. Dart leaves that strip unwritten (black); Kotlin starts from a copy of the
   source so the strip keeps its own pixels, which is what the scrambler left there. An image narrower or shorter than 5
   pixels fails with `Image too small to reassemble a 5x5 tile grid`.

With neither layer's headers the same array instance comes back.

The tile logic and PRNGs are pure common code over an `IntArray` raster; only decode and JPEG encode are per platform
(`ImageIO` on the JVM, `BitmapFactory` on Android, ImageIO and CoreGraphics on Apple, deliberately not UIKit so iOS
and macOS share it). This is the one place image bytes pass through Kotlin, which ADR 0008 otherwise forbids, and only
for a source that opts in; the exception and its scope are in ADR 0010. The Dart code has no test for it, so the Kotlin
tests build a scrambled image with the forward permutation and check the round trip, and pin PRNG output against values
produced by running the Dart functions.

## 15. Install and update flow

`SourceInstaller` (task `persistence-installer`). Nothing is bundled and no repository is preset, ever.

**Install** `install(repoUrl, listing)`:

1. A `Restricted` listing is refused with `Blocked` unless the `RestrictedContentGate` says unlocked. This is the real
   gate, not the listing filter. Until the content settings slice supplies the real answer the app binds a gate that is
   always locked (which is what the Flutter app effectively is on a fresh install), so the first `SourceInstaller`
   resolution succeeds in Koin.
2. URL: `<repo>/<id>/index.js`, plus `?v=<sha256>` (URL encoded) when the listing has a digest, so a fresh manifest is
   never paired with a stale cached bundle.
3. Download with `HttpTransport` (15 s). Unreachable: `Network`. Not 200: `Http`.
4. The digest is taken over the **raw bytes**, then they are decoded as UTF-8 for storage. (Hashing a re-encoded string
   fails on any file with a non-ASCII character, because a server often omits the charset.) Compared lower case. A
   mismatch is `Parse` with the "corrupted download or tampered bundle" text, and nothing is stored.
5. One transaction: `insertListing` then `updateListing` (section 16), and the code. On an id already installed this is
   the update path: listing fields and code replaced, every switch the reader set and the source's place kept.
6. `SourceRuntime.invalidate(id)` so the next call runs the new code.

**Remove** returns `Outcome<Unit>`, and the secrets go first, in the order that risks the least.
`SourceStateStore.clearFor(id)` runs first (a token the source can fetch again), then `SourceSettingsRepository.clear(id)`
(which removes the secure values before the rows), and the run stops at the first failure. Only when both succeeded are
the row and the code deleted (`InstalledSourceStore.delete`), then `SourceRuntime.invalidate(id)`. When the secure store
refuses, the first failure (`Storage`) is returned and the source stays installed and loaded. A refused state clear
touches nothing else, so the reader's settings are intact. A refused settings clear leaves the settings as they were with
the state already gone, which costs a re-login and nothing the reader typed. So an uninstall never reports success while
a password or token is still in the keychain, and a reinstall under the same id never reads an old one (a source's state
is one secret key, so a leftover would be read straight back). Calling remove again finishes the job. For an id that is
not installed it still clears any secrets left under that id, and succeeds.

**Settings**: `setSetting` stores the value and invalidates the engine, because settings are a snapshot per load. It
returns an `Outcome`: a secure value the platform store refuses is `Storage`, nothing is written and the engine is not
reloaded.

**Update check**: `hasUpdate(installed, listing)` is true when the versions differ, or when the listing has a digest that
differs from the installed one (a republish under the same version) or the installed source has none (a one time
self healing reinstall). The sweep fetches each distinct repository once, concurrently, with a failed fetch counted as
failed per source, then installs the updates one at a time through the same verified path. A source that failed to
install counts as failed and does not stop the rest.

**Widened hosts**: for an updated source, the new patterns that none of the previous patterns cover, using
`hostMatchesPattern(previous, next)`. A previous list that was empty is already unrestricted, so nothing can widen. A
previous list that was not empty and a new list that is empty widens to `any host`. The result is reported so the UI can
tell the reader, as the Dart app does.

## 16. Storage

| Data | Where | Why |
| --- | --- | --- |
| Installed source rows, code, the reader's switches | SQLite, migration `2.sqm` | Relational, listed often |
| Setting values of fields that are not secure | SQLite | Keyed by source and key, cleared per source. DataStore keys are not dynamic |
| Setting values of secure fields (`SettingsField.Text(secure = true)`) | `SecretStore`; SQLite keeps only a row with `secret = 1` and no value | A password is a credential. ADR 0003 |
| Source state (`App.createSourceStateManager`), every value | `SecretStore` only, no table: one JSON object per source under one key, at most `SourceLimits.MAX_STATE_BYTES` (64 KB) | A source decides what it stores and it is usually a session token. One value is one thing to cap and one key to remove |
| Session metadata (origin, agent, mode, times) | SQLite | Per origin, small, not secret |
| Session cookies (a solved check or a login) | `SecretStore`, key per origin | A login cookie is a session token |
| Update sources on launch (default on) | DataStore, `core/preferences` | One typed flag |
| Response cache, web view result cache | Memory | Seconds of lifetime |

Tables (`2.sqm`; edited in this revision because it has not shipped, never edit once shipped): `installedSourceEntity`,
`installedSourceCodeEntity` (the code apart, so listing never reads hundreds of kilobytes), `sourceSettingEntity` (with a
`secret` flag), `challengeSessionEntity` (no cookie column). There is no `sourceStateEntity`. Hosts, settings schema and
pinned feed ids are JSON text columns: they are only ever read with their row.

Rules this migration follows, each of which cost a build failure to learn:

- **SQLite 3.18 on API 26.** No UPSERT, so install is `INSERT OR IGNORE` then `UPDATE` in one transaction. No window
  functions, no `RETURNING`.
- **Switches are `INTEGER` 0 or 1.** The `AS Boolean` mapping does not generate in a migration file.
- **No foreign keys** on settings: the Dart tests set values for ids that are not installed, and the installer clears
  them in the same transaction as the row.
- **An index for the list order**: `installedSourceListOrder (pinned DESC, sortOrder ASC, id ASC)`. A test asserts with
  `EXPLAIN QUERY PLAN` that listing sources uses it and does not sort (ADR 0008); `persistence-installer` owns it.
- A reinstall keeps `pinnedFeedIds`. The Dart code reset them on every update, which looks like a bug since its own
  comment says locally owned fields survive.
- SQLDelight names the generated property of a column called `value` `value_`.

### The SecretStore

```kotlin
interface SecretStore {
    suspend fun put(key: String, value: String): Outcome<Unit>
    suspend fun get(key: String): Outcome<String?>
    suspend fun remove(key: String): Outcome<Unit>
    suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit>
}
```

Keys are plain text and not secret. Values are text, expected under 64 KB. A failure is `AppError.Storage`; a value that
can no longer be decrypted reads as absent. `SecretKeys` (in `data/sources`) builds the keys with every part percent
encoded, so a slash inside a source id cannot make one source's prefix cover another's: `source-setting/<id>/<key>`,
`source-state/<id>` (one key for all of a source's state) and `session-cookies/<origin>`.

**The 64 KB ceiling is enforced where a source controls the size.** Of the three writers, the reader types a setting and
the browser supplies cookies, while only a source chooses what it stores, so `SourceStateStore` enforces a cap (below).
Without one a source could write megabytes, and the Android file store, which rewrites every secret of every source on
each put, would slow or exhaust everyone else's secrets and sessions.

A secure value is chosen by the installed source's schema at write time. The setting row records `secret = 1` and the
value is empty; reads follow the row, so a key that became secure keeps working and moves on its next write. A write the
store refuses fails and writes nothing. A read the store fails is logged and answers as absent.

**Android** (task `secret-store`): an AES-256 key in the Android Keystore (alias `moe.boundless.secrets.v1`, GCM, no
padding, randomized encryption, not tied to the device being unlocked so background work can read). Values are sealed
with a fresh 12 byte IV and a 128 bit tag, with the key name as associated data so a value moved to another key does not
open. One file, `files/secrets/v1.bin` in the app's private files directory, holds a map of key to sealed bytes, written whole
and atomically (a temporary file in the same directory, then a rename) under a lock. Every put therefore rewrites every
secret of every source. That is cheap because each value is small (a token, a cookie header or a password, a few hundred
bytes to a few KB, with 64 KB the contract's ceiling), and a put that arrives while a write runs waits its turn, so
nothing is lost or interleaved. The sealing is behind a small `Sealer` interface, so the file store is common code that
the JVM tests run with a software AES-GCM. The file must be excluded from backup (section 20 step 4 names this exact
path; the manifest rules are the orchestrator's), because a restored file cannot be decrypted; if it ever is, its values
read as absent.

**Apple** (task `secret-store`, `appleMain` shared by iOS and macOS): Keychain generic passwords, service
`moe.boundless.secrets`, account = key. On iOS `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, so a background launch
can read and nothing syncs. On macOS the data protection keychain is **not** used: the direct build is not team signed and
every call failed there with -34018 in the Flutter app. A locked device (-25308) is a `Storage` failure with a message to
unlock; reads do not wait. An unsigned simulator build hangs on Keychain access, so Keychain tests need a signed run.

**JVM**: memory only, for tests and tools. `FakeSecretStore` in `core/testing` shows what was stored and can be told to
fail; `SecretStoreContract` runs against it, the JVM store and every real store.

### Source state cap

`SourceStateStore` keeps a source's keys as one JSON object under `SecretKeys.state(id)`. The object's UTF-8 size
(`stateSizeBytes`) may not pass `SourceLimits.MAX_STATE_BYTES`, 64 KB, for all keys together.

- `store` reads the object, sets the key, measures the result and writes it, under one lock so two writes of the same
  source cannot lose each other. A result over the cap fails with `stateTooLarge()` (`InvalidInput`, `A source can keep at
  most 64 KB of state.`) and writes nothing. The handler rejects the script's `state.store` with kind `source` and that
  message.
- A replacement is measured by its result, so a smaller value always fits where the old one did.
- An object that is no longer valid JSON, or that cannot be decrypted, reads as empty, and the next write replaces it. If
  the platform store refuses the read, `store` fails with `Storage` instead of overwriting what it could not see.
- `retrieve` decodes the object and returns one key. `clearFor` removes the one key.
- The cap is the same number in `FakeSourceStateStore`, and `SourceStateStoreContract` has the cases (exactly full,
  one over, many small keys, replacing, one source not limiting another, clearing makes room), so the fake and the real
  store agree.

### When the SecretStore refuses

A write or a removal that the platform store refuses is an `AppError.Storage`, and no caller turns it into silence. The
rule for every removal is the same: **the secret goes first and everything else after**, so a failure leaves something a
repeat call can find and finish, and what the reader sees is true. `removeAllWithPrefix` finds the secrets without any
marker row. A read that fails is logged and answers as absent.

| Call | Order | On refusal |
| --- | --- | --- |
| `SourceSettingsRepository.set`, secure field | secret, then the marker row | `Storage`, nothing written |
| `SourceStateStore.store` | read the state, then write it | `Storage`, nothing written; the script's `state.store` rejects `source`. Over the cap it is `InvalidInput` and the same rejection |
| `ChallengeSessionStore.save` | memory, cookies, row | `Storage`, no row, the session still serves this run. The coordinator and the HTTP client record a Warning and carry on, the coordinator still resolving its waiters. `SourceSessions.logIn` returns `Failure(Storage)` |
| `ChallengeSessionStore.invalidate`, `invalidateAll` | cookies, then row and memory | `Storage`, nothing changed, the session is still saved |
| `SourceSettingsRepository.clear` | secrets by prefix, then rows | `Storage`, rows and values kept |
| `SourceStateStore.clearFor` | secrets by prefix | `Storage` |
| `SourceInstaller.remove` | state secret, then settings secrets, then row and code, then the engine; stops at the first refusal | `Storage`, the source stays installed |
| `SourceSessions.forget`, `forgetAll` | the session store's order; `forgetAll` then clears the web view's data | `Storage`, sessions kept (`forgetAll` still clears the web view's data and empties the response cache) |

## 17. Testing strategy

- **Contract suites** run against every implementation: `JsRuntimeContract` (QuickJS now, JavaScriptCore later),
  `SecretStoreContract`, `SourceStateStoreContract`, `SourceSettingsRepositoryContract`, `InstalledSourceStoreContract`,
  `ChallengeSessionStoreContract`. Each runs today against its fake, so the fake is proven to behave like the real thing, and the real implementation
  subclasses it in `jvmTest` (or `appleTest` for the Apple stores). The state contract includes the size cap. The session contract includes a session whose cookies were lost after a relaunch, through its `reopenWithoutCookies` hook, which the fake answers with an empty store and the SQL store with a real orphan row.
- **Fakes** for every contract, in `core/testing` (`FakeJsRuntime`, `FakeHttpTransport`, `FakeClock`, `InMemoryErrorLog`,
  `FakeSecretStore`) and `data/sources/src/commonTest/.../fakes` (HTTP client, rate lanes, state, descrambler, web view
  host, solver, session store, engine, stores, runtime, host policy). Fakes, not mocks. Every fake that stands for a store
  that can refuse (`FakeSecretStore`, `FakeSourceStateStore`, `FakeSourceSettingsRepository`, `FakeChallengeSessionStore`)
  has a `failure` switch, so the refusal paths of section 16 are tested without a real keystore (`FakeRefusalTest`); `FakeSourceStateStore` also enforces the state cap, and `FakeWebViewHost` keeps each `clearBrowserData` call to finish by hand. They are frozen: a task needing
  other behaviour writes its own double beside its tests.
- **Every behavior has a `commonTest` test**, against fakes. A behavior that can only be seen with real QuickJS has its
  logic tested in `commonTest` with `FakeJsRuntime` and its end to end check in `jvmTest`.
- **Real engine tests** live in `jvmTest` of `data/sources` and run real QuickJS (`quickJsRuntimeFactory()` from
  `core/testing`, which builds the factory the apps get from `jsPlatformModule`) with the Dart tests' JavaScript fixtures.
  They cannot live in `commonTest`, because the Android host test runs `commonTest` with the Android QuickJS library,
  which cannot load its native code on a desktop JVM.
- **Query plans.** `InstalledSourceQueryPlanTest` asserts with `EXPLAIN QUERY PLAN` that the source list uses its index
  and that a lookup by id searches. It runs the query SQLDelight generated and explains the SQL that really went to the
  driver, captured by `RecordingSqlDriver` (`QueryPlanSupport.kt` in `core/database` `jvmTest`), so editing a query in the
  `.sq` file cannot leave a copied string green. Every task that adds a query that filters or sorts adds a plan assertion
  the same way.
- **Memory.** `JavaScriptCoreStringReleaseTest` ports `jscore_string_release_test.dart` to macOS: 800 evaluates of a
  190 KB script must grow the process footprint by less than 40 MB, because a per evaluate string leak is a jetsam risk.
- **Time** is injected (`Clock`, delays through the test scheduler). No test sleeps.
- Test names are plain words. No commas, dots, colons or parentheses in backticks.
- **The Android QuickJS build is never executed by these tests.** The row in PORTING.md waits for a smoke run on a device:
  load a source, run a search, run the recursion check of risk 5.

Run per module: `./gradlew :core:js:jvmTest`, `:core:security:jvmTest`, `:data:sources:jvmTest`,
`:core:database:jvmTest`, then `spotlessApply`. Native and Android builds are the orchestrator's.

## 18. Deviations from the Flutter app

Intentional, each for a reason. Every one is listed here.

| Dart | Kotlin | Why |
| --- | --- | --- |
| Promise polling every 20 ms, then 100 ms | No polling: the script reports through the outbox | Event driven, no idle wakeups (ADR 0008) |
| One engine per source forever | At most 6 loaded, least recently used closed | Memory and heat |
| `console` has `log`, `warn`, `error` | Adds `info` and `debug`; `warn` and `error` also go to the error log, 50 lines a minute per source | A source calling `info` or `debug` threw a TypeError. The log cap is new |
| `setTimeout` only by the plugin | Explicit `setTimeout` and `clearTimeout` | No plugin, and a source that clears its timer should work |
| An update dropped `pinnedFeedIds` | Kept | Matches the stated intent that locally owned fields survive |
| A search result with no `mangaId` became the id `"null"` | Skipped | Port rule: skip the bad item, keep the rest |
| Cache bypass through a zone value | `CachePolicy.NoStore` on the request | No zones in Kotlin; explicit |
| Engine errors are exceptions with a message | `Outcome` with `AppError`, and host rejections carry a kind that maps to `Blocked`, `Challenge` or `NotFound`. A `challenge` becomes `Challenge` only for an origin that passes the source's allowed hosts, else `Source` | Rule of the house, and the retry offer needs the origin. A source can forge the kind and origin, so a screen must never receive a script chosen address |
| Body decoding by `package:http`: the charset, else UTF-8 only for `application/json`, else Latin-1 even for `text/html` | Images, audio, video, fonts and `application/octet-stream` are always ISO-8859-1. Otherwise the charset, else UTF-8 for text types, else for a missing or unknown type UTF-8 when valid and ISO-8859-1 when not | Text pages decode correctly without a declared charset, and a binary body never depends on whether its bytes happen to be valid UTF-8. A behaviour change, an improvement |
| `hostMatchesPattern` compares case sensitively | Lower cases both sides | Hostnames are case insensitive; a pattern in capitals never matched |
| `Uri.parse(url).host` for any scheme, and `uri.authority` (with credentials) as the origin key | The strict `parseWebUrl`: http and https only, credentials never the host and never in the origin. Strict only in the authority: whitespace, control characters and backslashes are refused there, while a path or query such as `?q=one piece` is accepted and left to the transport, as `Uri.parse` accepted it | A host check is only as good as its parser, but a search term with a space must still go out, and credentials must not become a cache key |
| Response cache keyed by the URL string alone | Keyed by the URL plus the request headers | Two sources, or two `Authorization` values, no longer share an entry |
| Response cache evicts oldest inserted first | Same | ADR 0003 says least recently used for caches; this one is memory only with a 90 second life, where age and recency coincide. Recorded here so the difference from the ADR is deliberate |
| `requestBrowserVerification` shows any address | Checks the source's hosts like `executeInWebView`; a refused address resolves `{error}` | Owner decision: a source should not make the app show arbitrary pages |
| Settings, source state and sessions in plain preferences, whose writes could not fail visibly | Secure settings, all state and session cookies in the `SecretStore`. Every write and removal returns an `Outcome`, and a removal takes the secret first (section 16) | Owner decision, ADR 0003. A locked keychain must not look like success, and an uninstall must not leave a token a reinstall would read |
| A `schedule` without a `url` rejected with a Dart cast error, and any scheme went to the HTTP package | Rejects `source` `The request needs a url.`, and a scheme other than http and https rejects `blocked` before a host is looked at | A source gets a readable reason, and a `file:` address never reaches a transport |
| A session with a blank user agent sent an empty `User-Agent` | A blank agent counts as absent | An empty agent reads as a script |
| Descrambler leaves the right and bottom strips black when the size is not a multiple of 5 | Copies the source first so the strips keep their pixels | A visible defect in Dart; the scrambler never moves those pixels |
| A `referer` convenience field loses to an explicit header of the exact same case only; an empty page `referer` is folded in | Names compare ignoring case; a blank `referer` is ignored | A lower case `referer` header should win and be written once |
| `chapterDisplayLabel` builds a string with a lock emoji | Not ported; `splitLockedChapterTitle` gives the parts | Presentation belongs to each UI |
| Descrambling on an isolate through `compute` | On `DispatcherProvider.default` | Kotlin's equivalent |
| A migration dropped sessions filed under a retired Chrome 128 agent | Not ported | A new app has none |
| `similarTo` sorts with Dart's unstable `List.sort` | A stable sort | Ties keep their merge order |
| A source's state in `shared_preferences`, any size | One JSON object per source in the `SecretStore`, at most 64 KB; a write over it is refused and the script's `state.store` rejects `source` | A source writes it unseen and the Android store rewrites every secret on each put, so one source must not slow or fill it |
| `clearSavedLoginsAndBrowserData` called the web view plugins directly | `SourceSessions.forgetAll` empties the sessions and the response cache and asks `WebViewHost.clearBrowserData`; it returns an `Outcome` | The web view lives in the UI layer, and a forgotten login must not come back from the shared cookie store |
| **Known gap, parity kept:** per site "Clear Saved Login" | `SourceSessions.forget` forgets the app's record only; the web view keeps that site's cookies, so a later solve can read them back | Dart did the same (`invalidate(origin)` alone). Clearing one origin's cookies is a per platform feature the UI slice can add if wanted |
| **Known gap, parity kept:** redirects | Both clients follow redirects without checking each hop against the source's allowlist | Owner decision; revisit with hop checks if wanted |
| **Parity kept:** an empty `hosts` list means unrestricted | Same | Owner decision |

## 19. Risks and open questions

1. **JavaScriptCore microtask draining.** The design needs `evaluateScript` to drain promise jobs before it returns.
   JavaScriptCore does this when the last API lock is released, which should hold, but only the Apple contract run
   proves it. flutter_js's own `executePendingJob()` is just an evaluate of an empty function, which hints the drain
   happens at an evaluate boundary but proves nothing. If it does not hold, the Apple runtime appends an evaluate of
   `Promise.resolve().then(function () {})` to force a drain, and the contract still holds. Highest risk item, first
   thing task `core-js-runtime` checks.
2. **Redirects** are followed without a hop check. Decided: parity, recorded in section 18. A source relying on a CDN
   redirect to an undeclared host keeps working, and a 302 can leave the allowlist.
3. **An empty `hosts` list is unrestricted.** Decided: parity. The allowlist is the only check a source's network access
   has, so a source that forgot to declare hosts can reach anything.
4. **Android release build.** quickjs-kt is JNI, so R8 must keep its native method classes. The library should ship
   consumer rules; confirm with a release build before shipping. Also its `.so` files on 16 KB page devices.
5. **Android execution and stack depth.** Nothing executes the Android QuickJS artifact in these tests, and the runtime
   does not set a stack limit. A deeply recursive source could crash instead of throwing on a small thread stack, and
   `Dispatchers.Default` moves a runtime between threads of different stack size. A device smoke run must load a source,
   search, and recurse deeply on a real device before the engine row in PORTING.md moves.
6. **Android host tests.** If a later test wants real QuickJS in `commonTest`, the build needs the dependency
   substitution of the Android library by the JVM one for the host test classpath (the library README has the snippet).
7. **Keychain.** An unsigned build hangs on Keychain access, a locked device fails reads with -25308, and the macOS direct
   build needs the login keychain, not the data protection one. A Keychain that cannot be read makes a secure setting look
   unset, so a source simply shows as logged out; it is logged, not hidden.
8. **Keystore restore.** A restored or reset Keystore makes sealed values unreadable. They read as absent and the reader is
   asked for the password again. The orchestrator excludes the secrets file from backup.
9. **Web view hosts do not exist yet.** Until a UI slice implements `WebViewHost`, no Cloudflare check can be cleared
   and no login captured, so sources behind Cloudflare fail with `Challenge`.

## 20. Integration checklist (orchestrator, after the tasks)

1. The composition roots (`androidApp` application class, `BoundlessApple.start`) list `commonModule`, `jsModule`,
   `networkModule`, `databaseModule`, `preferencesModule`, `securityModule`, `webViewHostModule` and `sourcesDataModule`,
   and gain `implementation(projects.core.js)`, `core.security` and `core.webview`. The `HttpTransport` is bound by
   `networkModule`.
2. `shared` adds `api(projects.core.webview)` and `export(projects.core.webview)` so Swift can implement `WebViewHost`
   and see `ChallengeSolver`, without exporting `data/sources`. The UI contract is its own module for exactly this.
3. The UI slice installs the platform `WebViewHost` into `WebViewHostRegistry` before the first source call, with all five
   methods (`clearBrowserData` included, section 13). That slice is not part of this plan.
4. Android manifest: exclude `files/secrets/v1.bin` from backup and data extraction.
5. Once `secret-store` is merged, delete `UnavailableSecretStore.kt` (`core/security` `commonMain`) and
   `UnavailableSecretStoreTest.kt` (`commonTest`). They are frozen files the task cannot touch, the Android and Apple
   platform modules stop using the placeholder when the task replaces them, and nothing else references it (grep first).
6. Run `./gradlew check`, the Apple tests (`macosArm64Test`, `iosSimulatorArm64Test`, signed, for `:core:js`,
   `:core:security`, `:core:network` and `:data:sources`), `:androidApp:assembleDebug` and a release build for R8. Run the
   Android device smoke of risk 5.
7. Update `docs/PORTING.md`: the Sources rows move from `todo` to `done` only as each is verified end to end. The rows for
   Cloudflare challenges, saved logins, the web view host, the JavaScript engine and secure storage wait for a device or a
   UI slice, as the note under the table says.

## 21. The work

### 21.1 The tasks

Twelve tasks. Each owns a disjoint set of paths; no task edits a path another owns. `Depends on` decides where a
worktree starts (21.2). Shared, frozen files, changed only by the architect or the orchestrator:
`settings.gradle.kts`, `gradle/libs.versions.toml`, `build-logic/**`, `data/sources/build.gradle.kts`, `core/common/**`,
`core/model/**`, `core/testing/**`, `core/webview/**`, migration `2.sqm`, `SourceTablesTest` and `QueryPlanSupport.kt` (the
recording driver the plan tests share), `core/js/src/commonMain/**`, `core/js/bundles/**`, `JsRuntimeContract.kt`,
`JsLibrariesTest.kt`, `core/security/src/commonMain` (except `sealed/`), `SecretStoreContract.kt` and the JVM store, the
`fakes/` and `contracts/` test folders, the files directly in `data/sources/.../` and in `.../webview/`,
`SourcesDataModule.kt`, `SourceLimits.kt`, `SecretKeys.kt`, and the signatures in every contract file, helpers such as
`stateSizeBytes` and `stateTooLarge` in `SourceStateStore.kt` included. `HostPolicy.kt` holds `checkAddress`,
`verifiedChallengeOrigin` and their texts, already built and tested, and is frozen like the rest. `UnavailableSecretStore.kt`
and its test are frozen too and go dead when `secret-store` lands, so the orchestrator deletes them after the merge
(section 20). A task adds to the contract files it owns but does not change a signature other tasks use. A task that
needs a new dependency or a schema change asks the orchestrator. Every module file a task fills (`HttpModule.kt`,
`ChallengeModule.kt`, `ScriptsModule.kt`, `HostPolicyModule.kt`, `EngineModule.kt`, `StateModule.kt`, `InstallModule.kt`,
`DescrambleModule.kt`, `RuntimeModule.kt`) already exists and is included by its parent, so no two tasks edit one wiring
file.

`ownedPaths` ending in `/**` are directories (a task may create files in them); `engine/*.kt` means the files directly
in `engine/`. A path marked new does not exist yet and the task creates it; every other path matches files that exist now.

| Id | Task | Depends on | Owns |
| --- | --- | --- | --- |
| `core-js-runtime` | JavaScriptCore runtime for Apple and hardening of the shared QuickJS runtime | none | `core/js/build.gradle.kts`<br>`core/js/src/jvmCommonMain/**`<br>`core/js/src/jvmTest/**`<br>`core/js/src/appleMain/**`<br>`core/js/src/appleTest/**` (new)<br>`core/js/src/commonTest/kotlin/moe/boundless/core/js/JsRuntimeStressContract.kt` (new) |
| `secret-store` | SecretStore for Android (Keystore AES-GCM) and Apple (Keychain) | none | `core/security/build.gradle.kts`<br>`core/security/src/androidMain/**`<br>`core/security/src/appleMain/**`<br>`core/security/src/appleTest/**` (new)<br>`core/security/src/commonMain/kotlin/moe/boundless/core/security/sealed/**` (new)<br>`core/security/src/commonTest/kotlin/moe/boundless/core/security/sealed/**` (new)<br>`core/security/src/jvmTest/kotlin/moe/boundless/core/security/sealed/**` (new) |
| `source-http` | Ktor transport, SourceHttpClient with cache and Cloudflare retry, rate lanes and their bindings | none | `core/network/**`<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/http/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/http/**`<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/http/**` (new) |
| `webview-challenge` | Challenge coordinator, session store, SourceSessions facade with the web view data clear, retry offer policy | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/webview/challenge/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/webview/challenge/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/webview/challenge/**` (new)<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/ChallengeSessionEntity.sq`<br>`core/database/src/jvmTest/kotlin/moe/boundless/core/database/ChallengeSessionQueryPlanTest.kt` (new) |
| `webview-scripts` | Web view script runner with its shim, and the browser verifier | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/webview/scripts/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/webview/scripts/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/webview/scripts/**` (new) |
| `persistence-installer` | Installed source, settings and capped state stores; installer, update sweep, remove with state first; restricted gate | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/state/**`<br>`data/sources/src/commonMain/kotlin/moe/boundless/data/sources/install/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/state/**` (new)<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/install/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/state/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/install/**` (new)<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/InstalledSourceEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/InstalledSourceCodeEntity.sq`<br>`core/database/src/commonMain/sqldelight/moe/boundless/core/database/sql/SourceSettingEntity.sq`<br>`core/database/src/jvmTest/kotlin/moe/boundless/core/database/InstalledSourceQueryPlanTest.kt`<br>`core/preferences/**` |
| `host-policy` | HostPolicy over the installed source: the allowlist security boundary | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/engine/policy/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/engine/policy/**` (new) |
| `engine-core` | Source engine core: prelude, outbox pump, call lifecycle, load and close, error mapping with the verified challenge origin | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/engine/*.kt`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/engine/*.kt`<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/engine/*.kt` |
| `engine-host` | Host channel handlers behind the App API, with end to end tests on real QuickJS | `engine-core` | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/engine/host/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/engine/host/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/engine/host/**` (new) |
| `image-descrambler` | Image descrambler: PRNGs, tile shuffle and per platform JPEG codec | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/descramble/**`<br>`data/sources/src/androidMain/kotlin/moe/boundless/data/sources/descramble/**` (new)<br>`data/sources/src/appleMain/kotlin/moe/boundless/data/sources/descramble/**` (new)<br>`data/sources/src/jvmMain/kotlin/moe/boundless/data/sources/descramble/**` (new)<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/descramble/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/descramble/**` (new)<br>`data/sources/src/appleTest/kotlin/moe/boundless/data/sources/descramble/**` (new) |
| `source-runtime` | SourceRuntime, InstalledSourceClient, JSON to model mapping, similar titles | none | `data/sources/src/commonMain/kotlin/moe/boundless/data/sources/runtime/**`<br>`data/sources/src/commonTest/kotlin/moe/boundless/data/sources/runtime/**` (new)<br>`data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/runtime/**` (new) |
| `source-integration` | Koin graph test and the end to end flow on real QuickJS | `core-js-runtime`, `secret-store`, `source-http`, `webview-challenge`, `webview-scripts`, `persistence-installer`, `host-policy`, `engine-core`, `engine-host`, `image-descrambler`, `source-runtime` | `data/sources/src/jvmTest/kotlin/moe/boundless/data/sources/integration/**` (new) |

### 21.2 Worktrees: at most two at a time

This machine has 16 GB of RAM, so the tasks run in **separate git worktrees, at most two at a time**, each building with
one Gradle process using the prefix below. The reason is not only memory: ten of the tasks edit the one `:data:sources`
module under `allWarningsAsErrors`, so one task's half written file would break every other task's compile in a shared
checkout, and concurrent Gradle runs in one checkout fight over locks and the Kotlin daemon.

The orchestrator commits this design as the baseline first (`git rev-parse HEAD` is `<baseline>`). **Where a worktree
starts depends on whether the task has a `Depends on`**, because a worktree must contain the code its tests run against:

- A task with **no** dependency (ten of the twelve) is created from `<baseline>`.
- A task **with** dependencies (`engine-host` needs `engine-core`, `source-integration` needs all eleven others) is created
  from the tip of the main branch **after its dependencies were merged into it**. `engine-host` runs
  `HandlersEndToEndTest` on the real `JsSourceEngine`, which does not exist in `<baseline>`, and `source-integration`
  wires eleven implementations that exist only on their task branches. A worktree cut from `<baseline>` would have none of
  that code and could neither compile nor test.

Per task, in the main checkout:

```bash
cd <your checkout>

# a task with no dependency: start from the baseline commit
git worktree add ../wt/<task> -b task/<id> <baseline>

# a task with dependencies: merge each finished dependency into the main branch first, in dependency order,
# then start from the main branch tip (HEAD of the main checkout)
git merge task/<dep>
git worktree add ../wt/<task> -b task/<id> HEAD

# either way
cp <briefs> ../wt/<task>/
cd <your checkout>
# work and commit here, on branch task/<id>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process <tasks>
```

`<task>` is the task id and `<id>` is the same id. `local.properties` is not in git, so it is copied. Only targeted
tasks run (`compileKotlinJvm`, `jvmTest`, `spotlessApply`, `spotlessCheck`, `verifySqlDelightMigration`), never `clean`,
never a native or Android build. Because each task owns disjoint paths, merging a branch back is a plain
`git merge task/<id>` in the main checkout, in dependency order, and it does not conflict. The Gradle build cache is on,
so a fresh worktree reuses compiled modules it did not change. Remove a worktree with `git worktree remove` once its
branch is merged.

Suggested pairs, which respect the dependencies and put the critical path first. **The orchestrator merges every task of
a round into the main branch, in dependency order, before it opens the next round**, so the tip each later worktree
starts from holds everything it needs:

| Round | Tasks | Worktree starts from |
| --- | --- | --- |
| 1 | `engine-core`, `source-http` | `<baseline>` |
| 2 | `engine-host`, `webview-challenge` | `engine-host`: the main tip after round 1 merged (`engine-core` in it). `webview-challenge`: `<baseline>`, or the same tip |
| 3 | `persistence-installer`, `webview-scripts` | `<baseline>` or the main tip |
| 4 | `host-policy`, `image-descrambler` | `<baseline>` or the main tip |
| 5 | `source-runtime`, `secret-store` | `<baseline>` or the main tip |
| 6 | `core-js-runtime` | `<baseline>` or the main tip |
| 7 | `source-integration` | the main tip after rounds 1 to 6 merged (all eleven dependencies in it) |

A task with no dependency may start from the main tip instead of `<baseline>`; both work, because the paths are disjoint.
`core-js-runtime`, `secret-store` and `image-descrambler` end with native or Android code that an agent cannot build, so
each ends with the exact tasks the orchestrator must run.

### 21.3 Dependency graph

```
independent: core-js-runtime, secret-store, source-http, webview-challenge, webview-scripts,
             persistence-installer, host-policy, image-descrambler, source-runtime, engine-core

engine-core => engine-host

every other task (the ten independent ones and engine-host) => source-integration
```

`source-runtime` needs no other task: it works against the engine, store and cache contracts and their fakes.
`engine-host` waits for `engine-core` because its end to end tests run the real engine, and `source-integration` for all
eleven others; the `dependsOn` array of each says so, and 21.2 says where their worktrees start. `source-integration` is
last because its Koin graph test needs every binding, and its end to end test (install a sample source, then browse, search,
read details, list chapters, fetch pages against a fake network, on real QuickJS) needs the stores, the engine, the
handlers, the HTTP client and the policy.

### 21.4 What each task ports and the tests it must write

Dart paths are relative to a local checkout. The full brief for each task, with the exact behaviour,
accompanies this document. A task is done when its Kotlin tests are green and the Dart tests it ports have a
counterpart.

**`core-js-runtime`**

- Ports: `third_party/flutter_js/lib/javascriptcore/jscore_runtime.dart`, `third_party/flutter_js/lib/quickjs/quickjs_runtime2.dart`, `lib/sources/js_engine/js_extension_engine.dart`
- Dart tests ported: `test/sources/js_engine/jscore_string_release_test.dart`
- Writes: appleTest JavaScriptCoreRuntimeTest : JsRuntimeContract with canInterrupt false
- Writes: appleTest JavaScriptCoreStringReleaseTest (macOS only, 800 evaluates of a 190 KB script grow under 40 MB)
- Writes: commonTest JsRuntimeStressContract (abstract) with QuickJsStressTest in jvmTest and JavaScriptCoreStressTest in appleTest

**`secret-store`**

- Ports: `lib/services/secure_storage.dart`, `lib/sources/source_state_store.dart`, `lib/state/extensions_store.dart`, `lib/sources/challenge/challenge_session_store.dart`
- Dart tests ported: none exist, so the Kotlin tests are new
- Writes: commonTest/jvmTest sealed: SealedFileSecretStoreTest : SecretStoreContract with a software AES-GCM sealer
- Writes: jvmTest sealed: tampered blob reads absent, a blob moved to another key reads absent, a half written file keeps the old value, prefix removal, concurrent puts
- Writes: appleTest: KeychainSecretStoreTest : SecretStoreContract (needs a signed run)
- The Android store keeps its one file at `files/secrets/v1.bin`, the path section 20 step 4 excludes from backup. A put rewrites the whole map under the lock, and a second put waits (test it with concurrent puts)

**`source-http`**

- Ports: `lib/sources/source_http_client.dart`, `lib/sources/js_engine/source_rate_limiter.dart`, `lib/sources/challenge/challenge_detection.dart`, `lib/sources/challenge/browser_identity.dart`
- Dart tests ported: `test/sources/source_http_client_test.dart`, `test/sources/source_http_client_cache_test.dart`, `test/sources/js_engine/source_rate_limiter_test.dart`
- `HttpModule.kt` binds `SourceHttpClient`, and `RateLanes` and `RateLaneStatuses` as one single instance
- Writes: core/network commonTest: KtorHttpTransportTest, TransportClientConfigTest (no cookies, no cache, no user agent plugin, per request timeout), ResponseTextTest (images, audio, video, fonts and octet-stream are always ISO-8859-1 even when the bytes are valid UTF-8; an unknown type tries UTF-8 first), ConnectionRecycleTest (the transport's own provider; the fetcher is untouched); appleTest: DarwinSessionConfigTest
- Writes: commonTest http: SourceHttpClientCacheTest, SourceHttpClientIdentityTest, SourceHttpClientChallengeTest (including a refused `ChallengeSessionStore.save`: the request is still answered and a Warning is recorded), SourceHttpClientCooldownTest, DefaultRateLaneTest, RateLaneStatusTest, HttpDateTest

**`webview-challenge`**

- Ports: `lib/sources/challenge/challenge_coordinator.dart`, `lib/sources/challenge/challenge_session.dart`, `lib/sources/challenge/challenge_session_store.dart`, `lib/sources/challenge/retry_offer_policy.dart`, `lib/widgets/challenge/challenge_solver_overlay.dart`, `lib/screens/settings/sources/source_login_screen.dart`, `lib/screens/settings/sources/extension_settings_screen.dart`
- Dart tests ported: `test/sources/challenge/retry_offer_policy_test.dart`. `test/sources/challenge_session_store_test.dart` is already covered by the frozen `ChallengeSessionStoreContract` (its `invalidateAll` case; the retired user agent case is not ported), which the real store subclasses
- `RetryOfferPolicy` is `public` with KDoc, the one public type of `webview/challenge`; its KDoc says the origin it is given must come from an `AppError.Challenge`, which the engine has verified against the source's allowed hosts, never from text a script chose
- `DefaultSourceSessions.forgetAll` follows section 12: sessions, then `WebViewHost.clearBrowserData` (through `WebViewHostRegistry`, waiting at most `SourceLimits.clearBrowserData`), then the response cache
- Writes: commonTest: ChallengeCoordinatorTest (a refused session save still resolves every waiter with the page and records a Warning), RetryOfferPolicyTest, DefaultSourceSessionsTest (`logIn` maps a refused save to `Failure(Storage)` and `hasSession` stays true; `forget` and `forgetAll` return the store's failure and keep the sessions; `forgetAll` asks the host to clear its browser data after the sessions, still clears it and empties the response cache when the sessions step failed, returns `Storage` when the host reports false or never answers within the budget, and returns the sessions failure when both fail)
- Writes: jvmTest: SqlChallengeSessionStoreTest : ChallengeSessionStoreContract (rows without cookies, cookies in FakeSecretStore, a refused save writes no row and still serves this run, a refused `invalidate` and `invalidateAll` change nothing, invalidateAll empties all three, observe; `reopenWithoutCookies` saves sessions, removes the cookie secrets and opens a new store over the same driver and secrets, so a row without cookies reads as absent in `sessionFor` and `observe` and `hasSession` is false)
- Writes: core/database jvmTest: ChallengeSessionQueryPlanTest (a lookup by origin searches, explained from the SQL a `RecordingSqlDriver` captured as `InstalledSourceQueryPlanTest` does; the queries of `ChallengeSessionEntity.sq` are yours to add to)

**`webview-scripts`**

- Ports: `lib/sources/challenge/webview_script_runner.dart`, `lib/sources/challenge/execute_in_webview_coordinator.dart`, `lib/sources/challenge/browser_verification_coordinator.dart`, `lib/widgets/challenge/execute_in_webview_overlay.dart`, `lib/widgets/challenge/browser_verification_sheet.dart`
- Dart tests ported: none exist, so the Kotlin tests are new
- Writes: commonTest: WebViewScriptRunnerTest (queue, cache, timeout from run start, failure not cached), BrowserVerificationCoordinatorTest
- Writes: jvmTest: ShimTest evaluating the shim on real QuickJS with a stub __boundlessPost

**`persistence-installer`**

- Ports: `lib/sources/source_state_store.dart`, `lib/state/extensions_store.dart`, and from `lib/sources/repo_client.dart` only `downloadSourceCode`. The catalog half of `repo_client.dart` and `settings_field.dart` are the done `SourceCatalogRepository` and `SettingsField`, with their tests
- Dart tests ported: `test/sources/source_state_store_test.dart`, `test/state/extensions_store_test.dart`
- Writes: jvmTest: SqlInstalledSourceStoreTest : InstalledSourceStoreContract, SqlSourceSettingsRepositoryTest : SourceSettingsRepositoryContract (+ secure value never in the table, a refused write writes nothing, a refused `clear` keeps the rows and the values), SecretSourceStateStoreTest : SourceStateStoreContract (+ nothing in SQLite, the whole state is one JSON object under `SecretKeys.state`, a refused write is a failure, a refused read fails the write instead of overwriting, an object that is not valid JSON reads as empty and the next write replaces it, two concurrent writes of different keys both survive, a refused `clearFor` fails and keeps the values). The cap cases are in the contract and must pass against the real store as well
- Writes: commonTest: SettingsSchemaJsonTest, DefaultSourceInstallerTest (including `remove`: state is cleared before settings; a refused state clear fails with `Storage`, touches no setting and leaves the source installed and loaded; a refused settings clear fails with `Storage` and the source stays installed and loaded; a second call after the store recovers finishes the job, remove then reinstall under the same id reads no old state or password, an unknown id clears leftover secrets and succeeds), LockedRestrictedContentGateTest, preferences autoUpdateSourcesOnLaunch test
- Writes: jvmTest: InstalledSourceQueryPlanTest kept green and extended for every query you add (ADR 0008), the way it is written now: call the generated query on a `RecordingSqlDriver` and explain the SQL it sent, never a copied string

**`host-policy`**

- Ports: `lib/sources/js_engine/installed_source_runtime.dart` and `_isHostAllowed` of `lib/sources/js_engine/js_extension_engine.dart`. `lib/sources/host_allowlist.dart` is the done `HostAllowlist` in `core/model`
- Dart tests ported: the host cases of `test/sources/js_engine/js_extension_engine_test.dart`. `host_allowlist_test.dart` is the done `HostAllowlistTest`
- Builds `InstalledSourceHostPolicy` only. `checkAddress` and `verifiedChallengeOrigin` are already in `HostPolicy.kt` and are not yours to change
- Writes: commonTest: InstalledSourceHostPolicyTest (fresh read, uninstalled, allow all, empty list, wildcards) and a test that runs `checkAddress` and `verifiedChallengeOrigin` against the real policy over addresses: userinfo, port, IPv6, case, trailing dot, other schemes, a removed source, an origin the reader narrowed between two calls

**`engine-core`**

- Ports: `lib/sources/js_engine/js_extension_engine.dart`
- Dart tests ported: `test/sources/js_engine/js_extension_engine_test.dart`, `test/sources/js_engine/js_engine_dispose_safety_test.dart`
- Writes: commonTest: JsSourceEngineTest with FakeJsRuntime (lifecycle, timeouts in virtual time, cancellation, close, console cap, and the error mapping table of section 11 including the typed errors below), PreludeTest data
- The error mapping table includes: `blocked` becomes `Blocked`, `notFound` becomes `NotFound`, `source` or no kind or an unknown kind becomes `Source`; a real challenge rejection (the origin is on the allowlist) stays `Challenge` and carries the parsed origin; **a forged origin off the allowlist** (`{kind: 'challenge', origin: 'https://phish.example'}`) becomes `Source`; a challenge origin with credentials in front of an allowed host (`https://allowed.example@phish.example`) becomes `Source`; a challenge with no origin, an origin that is not http or https, and an origin of a source removed meanwhile each become `Source`; the origin in the error is the parsed one (case, port and path normalised). Use `FakeHostPolicy` with an allowlist, so the check is the real `verifiedChallengeOrigin`
- Writes: jvmTest: OutboxProtocolTest grown into the real prelude (its kind and origin cases stay green), EnginePreludeTest (base64, atob, timers, kinds, and the rules section 7 gives the prelude: `schedule` normalisation, a request that cannot be stringified rejects `source` without poisoning the outbox, the `executeInWebView` defaults), EngineEndToEndTest (settings, state, chapter dates, CryptoJS, dispose safety, two engines)

**`engine-host`**

- Ports: `lib/sources/js_engine/js_extension_engine.dart` (the handlers) and `lib/sources/js_engine/source_rate_limiter.dart` (only what `rateLimit` configures)
- Dart tests ported: the handler cases of `test/sources/js_engine/js_extension_engine_test.dart`, the configure cases of `test/sources/js_engine/source_rate_limiter_test.dart` (the limiter itself is `source-http`'s), and the late reply cases of `test/sources/js_engine/js_engine_dispose_safety_test.dart`
- The request, web view and verify handlers each call `HostPolicy.checkAddress` and nothing else to parse or check a host, and apply the replies of the table in section 7
- The request handler sets the origin of a `Reject(Challenge)` from the address `checkAddress` allowed, never from the script's text; `stateStore` rejects `source` with the store's message for a refusal and for a write over the cap
- Writes: commonTest: one handler test per channel with fakes (RequestHandlerTest, RateLimitHandlerTest, StateHandlersTest, DescrambleHandlerTest, VerifyHandlerTest, WebViewHandlerTest), including for each of the three address handlers that a refused, non http or removed source address never reaches the http client, the scripts or the verifier
- Writes: jvmTest: HandlersEndToEndTest through the real JsSourceEngine on QuickJS

**`image-descrambler`**

- Ports: `lib/sources/image_descrambler.dart`
- Dart tests ported: none exist, so the Kotlin tests are new
- Writes: commonTest: PrngTest and TileOrderTest pinned to vectors produced by running the Dart functions, DescrambleHeadersTest (every skip rule), TileShuffleTest round trip with a fake codec, SignatureDetectionTest
- Writes: jvmTest: JvmRasterCodecTest and DefaultImageDescramblerTest round trip of a 100 by 100 gradient within JPEG tolerance
- Writes: appleTest: AppleRasterCodecTest (ImageIO and CoreGraphics round trip)

**`source-runtime`**

- Ports: `lib/sources/js_engine/installed_source_runtime.dart`, `lib/sources/js_engine/installed_source_models.dart` (the JSON mapping and the fallback headers), `lib/sources/source_client.dart`. `lib/sources/locked_chapter.dart` is done in `core/model`
- Dart tests ported: `test/sources/js_engine/installed_source_models_test.dart`, except its blank chapter name case, which is the done `SourceChapterTest`. `locked_chapter_test.dart` is the done `LockedChapterTest`
- The client runs with `NoChapterContentCache` as bound until the downloads slice, so `chapterPages` always asks the source
- Writes: commonTest: JsonSourceMapperTest, InstalledSourceClientTest (similarTo, including a failed getSearchTags that falls back to the plain search, two declared tags with the same label where the first has no `id` contributing no id and the second not being tried, a tag with a `name` and no `label` still matching, chapter pages cache, fallback headers), DefaultSourceRuntimeTest

**`source-integration`**

- Ports: nothing (new Kotlin code)
- Dart tests ported: `test/sources/js_engine/js_extension_engine_test.dart`
- Writes: jvmTest: SourcesGraphTest (Koin resolves SourceRuntime, SourceInstaller, SourceSessions, RateLaneStatuses, HostPolicy), SourceLifecycleEndToEndTest

### 21.5 Rules every task follows

- Work in your own worktree (21.2), one Gradle build at a time, only the targeted tasks, never `clean`, never a native,
  Android or `xcodebuild` build, never a destructive git command. Commit on the task branch when the work is green: the orchestrator merges branches, and a merge takes only what was committed.
- Touch only the paths you own. A frozen file, a new dependency or a schema change goes to the orchestrator.
- Style: no em dash, en dash or two hyphens as punctuation anywhere (code, comments, docs, strings). Comments are short and
  say why. Public API has KDoc and everything else is `internal`. Return `Outcome` and never throw across a module boundary
  (rethrow `CancellationException`). Test names are plain words, with no commas, dots, colons or parentheses inside the
  backticks, because Kotlin/Native rejects them. Never use `removeFirst`, `removeLast`, `getFirst` or `getLast`. Fakes,
  not mocks. Every behavior gets a `commonTest` test; a check that needs real QuickJS goes in `jvmTest`.
- End with a short report: what was built, the Gradle tasks run and their result, and what the orchestrator must still run
  on a device or with native builds.

## Per page pictures and descramble recipes

A `getChapterDetails` page is its address, or an object `{ uri, headers?, descramble? }`. `headers` are laid over the chapter's for that one picture. `descramble` is data, never code; a source that cannot say its recipe in these terms descrambles itself with `App.descrambleImage`.

`descramble: { xor?: { key: base64 }, tiles?: { cols, rows, order: int[cols*rows], flips?: int[cols*rows], crop?: bool or { width, height } } }`

- Order of work: the bytes are XORed with the repeating key first, then the decoded picture is cut into tiles and put back.
- A picture W by H is cut into `floor(W / cols)` by `floor(H / rows)` tiles, row by row from the top left. Tile `d` of the result is tile `order[d]` of the scrambled picture, mirrored as `flips[d]` says: 1 left to right, 2 top to bottom, 3 both.
- The strips on the right and at the bottom that no tile covers are copied unchanged, or dropped with `crop: true`, which makes the result exactly `tw * cols` by `th * rows`. `crop: { width, height }` instead cuts the picture to that size from the top left before the tiles are cut.
- Limits: `order` is a permutation of every tile, `flips` entries 0 to 3, 1 to 1024 tiles, a tile of at least one pixel, a key of 1 KB at most, a picture of at most 50 million pixels. A recipe that breaks a rule makes the chapter unreadable, not a jigsaw; a page that cannot be decoded fails like any other.
- A saved chapter is descrambled when it is downloaded and stored as a plain picture.

