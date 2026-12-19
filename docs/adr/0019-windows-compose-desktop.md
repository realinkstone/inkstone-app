# 0019. Windows: Compose Desktop on the JVM

Status: accepted. Amends the JVM line of [ADR 0007](0007-platform-targets.md): the JVM target is still where the fast tests run, and is now also
the target of one product, the Windows app.

## Context

Windows is the one platform the Flutter app shipped that the native rebuild does not. The native rule of [ADR 0001](0001-native-ui-on-a-shared-kotlin-core.md)
is a native UI toolkit over the shared Kotlin core. Three ways to get a Windows app were weighed:

- **WinUI 3 in C#** over a Kotlin/Native `mingwX64` library. The most native, and the most work: a second language, a C interop layer for every
  screen holder, and no way to run it on the Mac or Linux the code is written on.
- **Kotlin/Native `mingwX64` with Compose.** Compose Multiplatform has no Windows native target; it renders Windows through the JVM.
- **Compose Desktop on the JVM.** The shared modules already build for the `jvm` target. The integration tests already build the real
  object graph on it (real SQLite file, real QuickJS, real library, sources, series, history, settings and shell holders), with only the
  network and a few platform edges replaced. Compose Desktop draws with Skia, the same engine as Android's Compose, and `jpackage`
  makes an installer.

## Decision

**The Windows app is a Compose Desktop application on the JVM, in the module `desktopApp`.** It is a thin renderer of the same state
holders (`ScreenViewModel<State, Event>`) every other platform renders, plus a composition root that supplies the platform edges.

- **Module.** `desktopApp` applies the `boundless.desktop.app` convention plugin (Kotlin JVM, the Compose compiler, Compose Multiplatform,
  serialization, ktlint, strict warnings). It depends on every `core`, `data` and `feature` module through their `jvm` variant.
- **Composition root.** `DesktopGraph` binds the production modules and overrides the JVM test edges: the database file and the
  preferences and logs folders under the user's data folder, the secret store, the HTTP transport, the image loader and the web view host.
- **Data folder.** Windows: `%LOCALAPPDATA%\Boundless`. macOS and Linux (development only): the platform's usual folder. One resolver,
  `DesktopPaths`, is the only code that knows.
- **Secrets.** Windows keeps values sealed with DPAPI (`CryptProtectData`, the current user's key) in a file under the data folder. Other
  hosts use a file sealed with a per install key, for development only.
- **Look.** The Liquid Glass look of [ADR 0018](0018-flutter-look-in-native-apps.md), painted tier (the one Android draws): the shared
  accent palettes, the dark, light and AMOLED themes, glass surfaces over the ambient backdrop. The look service resolves it for
  `LookPlatform.Windows` from what the registry says (dark mode, accent color, high contrast, transparency).
- **One kit with Android.** The theme and the painted glass components of the Android app that use no Android API (`ui/theme`, `ui/panel`,
  `navigation/TabGlyph.kt`) are compiled into `desktopApp` from their source by the `sharedKit` task, so the two looks cannot drift and a
  fix to a component reaches both. Four things they name belong to the platform and are written again for the desktop in
  `desktopApp/src/main/kotlin/moe/boundless/kmp`: the shadow mask (Android keeps its own in `ShadowMask.kt`, the one seam added to the
  Android source), the artwork backdrop, the reduce motion read and the cover flight mark. Files that need Android resources, Coil or
  an Android dialog (`SectionEyebrow`, `PanelSheet`, `PanelDialog`, `AppBackground`, `SettingsMenuRow`) or a Material 3 signature the
  Compose Multiplatform build does not have (`PanelTopBar`) stay out. A shared UI module replaces `sharedKit` when the Android app can
  move its kit without risk to a release. The screens themselves are written for the desktop, from the same kit and the same state holders.
- **Window.** The window keeps the system title bar, so Windows keeps snap layouts, resize borders and the system menu. Only the content
  is drawn by the app.
- **Installer.** `./gradlew :desktopApp:packageMsi` (and `packageExe`) on a Windows machine with JDK 17 and the WiX Toolset 3. Not
  possible on another host: `jpackage` makes only the installer of the machine it runs on.
- **Updates.** The shared `GithubReleaseChecker` offers a new release; the installer is downloaded from the release page. No Sparkle.

## The browser

The sources need a real browser for Cloudflare checks, page scripts and logins (`docs/design/source-engine.md`, section 13). Windows
answers `WebViewHost` with the Microsoft Edge (or Google Chrome) that every Windows 10 and 11 PC already has, driven through the
DevTools protocol, and keeps an embedded Chromium (JCEF, the `me.friwi:jcef-api` artifact with its natives from
`jcef-natives-windows-amd64`) only as an optional download for the PC that has neither. This reverses the first design, which
carried the Chromium in the installer: that was 322 MB of the 525 MB install and 163 MB of the 290 MB MSI. Edge was rejected then for
reasons that turned out to be answerable:

- *The version is ours.* A clearance cookie is bound to the user agent, not to a build of Chromium. Every page of the host presents
  the same reduced Chrome agent (`Chrome/<major>.0.0.0`, the major of the installed browser) with matching client hints, set through
  `Emulation.setUserAgentOverride`, and the app's own requests present that agent too. Edge is evergreen, so its major moves with
  Windows Update; the agent follows it because the host reads the major from the browser's version folder at start.
- *It works offline.* Edge is installed with Windows, so there is no runtime to download and a locked down machine behaves like any
  other. Only the rare PC without Edge or Chrome needs the component, and says so when it downloads it.
- *A page can run with no window at all.* `--headless=new` is the full browser with no window, so a script a source runs never takes
  the keyboard from what the reader is typing in. The first design needed a Java class inside JCEF's package for the same thing.
- *It reads and writes cookies and runs a script in a page through the same API.* `Network.getCookies`, `Runtime.evaluate` and
  `Page.addScriptToEvaluateOnNewDocument`; the Runtime domain is never enabled, because a page can tell when something listens to it,
  and `navigator.webdriver` stays false (`--disable-blink-features=AutomationControlled`).

How it is built: `DesktopWebViewHost` (the contract) turns each request into a run on one thread (`CheckRun`, `ScriptRun`, `PageRun`)
that drives a `BrowserPage`. `CdpPage` is the page of the Edge or Chrome of the PC and `JcefPage` the page of the component; the runs
cannot tell them apart. `ChromiumRuntime` starts the *background* browser (headless, a persistent profile under `browser\profile`,
closed 45 seconds after its last page) and one *window* browser for each window the reader sees (app mode, a throwaway profile). A
browser keeps its profile locked, so the two cannot share a store: the cookies are copied into the window when it opens and back
into the background browser when it closes. Markup given with a base address (`loadHtml`) is served through the Fetch domain as the
answer for the base address, so the page has that origin and its cookies and no request for the document goes out. A window of
another program cannot hold a Done button, so `PageBar` is a small window of the app that is owned by the browser's window (Win32
`GWLP_HWNDPARENT`, so it stays above it and minimizes with it) and follows its top edge. Everything the background browser keeps is
one folder, which "clear saved logins and browser data" closes and deletes. The DevTools port listens on the loopback only, on a
port the browser picks, and the socket's address is read from the browser's own `DevToolsActivePort` file; a browser left running by
a crash is written down by process id and start time and taken down by the next start before it opens the same profile.

Packaging: the installer carries no browser. `unpackBrowser` still unpacks the natives (322 MB) at build time, and `webViewPackage`
zips them as `boundless-webview-<chromium>-windows-x64.zip` with a `SHA256SUMS.txt` line for the release. A PC without Edge or Chrome
downloads that zip on the first page it needs (`WebViewDownload`: the newest release that carries it, an address only on the release
host or GitHub, the SHA-256 checked before a byte is unpacked, no entry allowed outside the folder), unpacks it into
`%LOCALAPPDATA%\Boundless\webview\jcef` and runs it through JCEF. Another host builds and runs the same way: it uses the Edge or
Chrome it finds.

## What is not shared and is written again for the desktop

| Piece | Why | Milestone |
| --- | --- | --- |
| The reader (comic strip and pages, novel pages) | the other readers are `RecyclerView`, UIKit and AppKit renderers | W3 |
| Web view for security checks and logins | Android WebView, WKWebView | W4, built (the PC's Edge or Chrome through DevTools, JCEF as an optional download, see "The browser") |
| Downloads in the background, notifications | WorkManager, `UNUserNotificationCenter` | W4 |
| App Lock | BiometricPrompt, LocalAuthentication | W4 (Windows Hello) |
| Local folders and files, drag and drop | system pickers | W4 |
| Upscaling, on device translation | LiteRT, Core ML, ML Kit | not planned |

## Milestones

- **W1.** The module, the graph, the data folder, the secret store, the window with its navigation, the Library, Settings and About.
  Runs with `./gradlew :desktopApp:run` on any host. Headless Compose tests.
- **W2.** Browse, Search, Series, History, Sources and the repository catalog, so a title can be found, saved and its chapters listed.
- **W3.** The reader.
- **W4.** Web view, downloads, notifications, App Lock, files.
- **W5.** Installer polish, signing, protocol and file registration, Windows widgets of the taskbar (jump list), the release job.

## Consequences

- A Windows build can be made and tested on the machine the code is written on, except the installer and the DPAPI path.
- The app needs a JRE: the installer bundles one (`jlink` through `jpackage`, `--compress 2`), 44 MB. The browser is the PC's own, so the installer carries none
  (the whole app image is 130 MB, it was 525 MB with a Chromium of its own), and the MSI is 98.6 MB (103,412,200 bytes for 3.4.171, it was 290 MB). Checked: `createDistributable` and
  `packageMsi` succeed, and `Boundless.exe --smoke` from the image passes all 9 checks with Microsoft Edge 156 loading a page.
- The shared modules gain a second JVM consumer, so a change that breaks the `jvm` variant now breaks a product, not only a test.
