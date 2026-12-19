# Boundless for Windows

The Windows app is a Compose Desktop application on the JVM, in the module `desktopApp` ([ADR 0019](adr/0019-windows-compose-desktop.md)).
It runs the same state holders as every other platform and draws them with the same Liquid Glass kit as the Android app.

## What you need on the Windows machine

| Tool | Version | Why |
| --- | --- | --- |
| Windows | 10 (1809) or 11, x64 | the target. QuickJS ships a Windows x64 library only, so Windows on ARM runs the x64 build under emulation |
| JDK | 17, such as Temurin 17 | runs Gradle and is bundled into the installer by `jpackage` |
| WiX Toolset | 3.14, on `PATH` (`candle.exe` and `light.exe`) | `jpackage` makes the MSI with it |
| Android SDK | platform 37, build tools, command line tools | every library module applies the Android plugin, so Gradle needs the SDK even for the desktop build |
| Git | any | |

Set `JAVA_HOME` to the JDK 17 and `ANDROID_HOME` (or `sdk.dir` in `local.properties`) to the Android SDK. Accept the SDK licenses once:

```bat
%ANDROID_HOME%\cmdline-tools\latest\bin\sdkmanager.bat --licenses
```

## Commands

Run from the repository root, in a normal Command Prompt or PowerShell.

| Command | What it does |
| --- | --- |
| `gradlew.bat :desktopApp:run` | starts the app from the sources |
| `gradlew.bat :desktopApp:test` | the desktop tests (graph, window, image loader, secret store) |
| `gradlew.bat :core:security:jvmTest` | includes the DPAPI test, which only runs on Windows |
| `gradlew.bat :desktopApp:createDistributable` | the app folder with its own runtime, no installer |
| `gradlew.bat :desktopApp:packageMsi` | the installer, in `desktopApp\build\compose\binaries\main\msi` |
| `gradlew.bat :desktopApp:packageExe` | the same as a setup program (305 MB, not what the release page ships any more, see The web setup) |
| `scripts\build-websetup.ps1` | the web setup, `dist\Boundless-Setup.exe` (under 300 KB, see The web setup) |

The installer version is `3.4.<build>` (for 3.4.2 build 171, `3.4.171`), because an MSI upgrades only when one of its first three
parts grows and the build number is what grows with every release. The upgrade code is fixed in `desktopApp/build.gradle.kts` and must
never change: it is what makes a newer installer replace an older one.

The install is per user (no administrator needed) and puts a shortcut in the Start menu and on the desktop. `appVersion` and `appBuild` at the top
of `desktopApp/build.gradle.kts` are the only two numbers to change at a release: they feed the installer, the About page, the user agent and the
error reports. The window and taskbar icon come from `src/main/resources/icon.png`, the installer, the shortcuts and the executable carry
`icon.ico` (seven sizes, 16 to 256 pixels).

## Windows integration

| What | How it works |
| --- | --- |
| File types | The installer associates `.cbz`, `.cbr`, `.epub` and `.pdf` with Boundless (`fileAssociation` in `build.gradle.kts`, written for the user by the per user MSI and removed on uninstall). Explorer starts `Boundless.exe "<file>"`; a running app receives the path through the single instance socket and brings its window forward. The file waits in `OpenedFiles` and the app opens Local Files with a notice naming it. Importing the opened file itself belongs to the Local Files page, which takes the files with `OpenedFiles.drain()`. |
| Tray icon | While chapters download (`DownloadStore.observeQueue`), a tray icon shows with Show, Check for updates and Quit. Closing the window during a download keeps the app in the tray, and the app ends by itself when the downloads end. |
| Taskbar progress | The taskbar button shows the download progress (`java.awt.Taskbar`, no native code): a bar from the pages done, or the running bar before a chapter knows its page count. |
| Start with Windows | More, About, Windows: a switch that writes `HKCU\Software\Microsoft\Windows\CurrentVersion\Run` with the installed `Boundless.exe --minimized` (JNA, no administrator). A copy run from the sources has no launcher, so the switch says it needs the installed app. |
| Updates | The app checks the public releases at launch and from About, Check now. Download and install fetches the MSI of the newest release (an EXE if there is no MSI) into `%TEMP%\Boundless-update`, hashes it while it streams and compares the SHA-256 with the line for that file in the release's `SHA256SUMS.txt`. A mismatch deletes the file, and a release with no `SHA256SUMS.txt` is not downloaded at all. Only after a match does the Install now button appear; it starts `msiexec /i` (or the setup program) and the app ends so the installer can replace it. Every release must therefore attach `SHA256SUMS.txt` (the output of `sha256sum` or `Get-FileHash`, one line per file) beside the installer. |
| Discord Rich Presence | A card on the reader's Discord profile, as on the Mac (see "Discord Rich Presence" below). |
| Crashes | `installCrashHook` writes an uncaught exception, on any thread including the window thread, to the shared error journal; More, Error Log shows it and `logs` holds it. |
| High DPI and fonts | The JVM runs DPI aware (`-Dsun.java2d.dpiaware=true`), so a 125 or 150 percent display scales the window with the monitor it is on. Emoji are drawn by font fallback to Segoe UI Emoji; `--smoke` checks that the system answers for an emoji. |

The `boundless://` protocol and the web view are not part of this list: the accounts work registers the protocol and the web view has its own notes.

## Releasing the installers

The release page carries three Windows files: the MSI (the real installer, about 290 MB), `SHA256SUMS.txt` (one line per file, the file the app's
updater and the web setup read) and the web setup `Boundless-Setup.exe` (under 300 KB), attached as `boundless-v<version>-windows-x64-setup.exe`
in place of the 305 MB jpackage exe. The web setup downloads the MSI from the same release, so the MSI must be attached under the name
`boundless-v<version>-windows-x64.msi`. Build the MSI with WiX on `PATH`: `gradlew.bat :desktopApp:packageMsi` (about three minutes when nothing
else changed), which writes `Boundless-3.4.<build>.msi` under `desktopApp\build\compose\binaries\main\msi`, and the web setup with
`scripts\build-websetup.ps1`. The copies for hand off go to `dist\` (ignored by git) with the `SHA256SUMS.txt` beside them. `packageExe` still
builds the 305 MB setup program for a machine that must install with no network, but it is no longer on the release page. For 3.4.2 build 171
the MSI and the old setup program are:

| File | Bytes | SHA-256 |
| --- | --- | --- |
| `Boundless-3.4.171.msi` | 304,149,171 | `d2b330fe10dbd242835891c7f2bffa9d7b39997effb62b6c81b0b99c369acbaf` |
| `Boundless-3.4.171.exe` | 305,077,248 | `10d89ab79ad66ad3bc837176ec0d18ce654e5901fb9791b5b6c22fae29d1515a` |

What was checked on these two files: the MSI installs per user and silently (`msiexec /i Boundless-3.4.171.msi /qn INSTALLDIR=<folder>`,
exit 0, no prompt), the installed `Boundless.exe --smoke` passes all 9 checks in 13 seconds, the installed app opens on an empty Library with
the glass sidebar, and `msiexec /x Boundless-3.4.171.msi /qn` removes the program folder, the Start menu and desktop shortcuts and the file
type registrations, and leaves the data folder alone. One thing it does not do: the app writes the `boundless://` registration
itself at its first start (`HKCU\Software\Classes\boundless`), so it stays and points at a program that is gone until that key is deleted.
The jpackage setup program (EXE) was built and hashed but not run. None of the installers, the web setup included, is code signed
(`Get-AuthenticodeSignature` says NotSigned), so Windows SmartScreen may warn on a first download.

## The web setup

`dist\Boundless-Setup.exe` is the program people download from the release page. It is a small native Windows program (C# on .NET Framework 4.8
with WPF, which Windows 10 1903 and Windows 11 include; 4.7.2 on 1809) with the Boundless look: a dark glass window with a slow aurora, the
animated infinity mark and pixel wordmark, a stage list (Check for updates, Download, Verify checksum, Close and back up, Install, All set) and a
progress wave. It finds the newest release of BoundlessReader/Boundless, shows what it found on a first screen with one big button, and only after
that click downloads the MSI with real progress, speed and time left, checks its SHA-256, closes a running Boundless, saves the library, runs
`msiexec` and offers to start the app. It needs no administrator rights (the one exception is the Visual C++ runtime, below).

Sources are in `installer\websetup` (`Core.cs` the engine, `Ui.cs` the window, `Program.cs` the command line, `app.manifest` for asInvoker, Windows 10
and 11, PerMonitorV2 and long paths). `scripts\build-websetup.ps1` compiles them with the Roslyn `csc.exe` of the Visual Studio Build Tools against the
framework in `C:\Windows\Microsoft.NET\Framework64\v4.0.30319` (no dotnet SDK is needed), takes the version `3.4.<build>` from
`desktopApp\build.gradle.kts`, embeds a trimmed `icon.ico` and the Bricolage Grotesque SemiBold font (compressed) and writes the exe to `dist\`.

What it does, in order:

1. Release: `https://api.github.com/repos/BoundlessReader/Boundless/releases?per_page=30`, the first release that is not a draft and has an asset
   named `boundless-v*-windows-x64.msi`. If the API refuses (rate limit) or cannot be reached, it reads `releases.atom` for the newest tag and uses
   `releases/download/<tag>/boundless-<tag>-windows-x64.msi` and `SHA256SUMS.txt` of that tag.
2. Installed version: the Uninstall keys of HKCU and HKLM named Boundless with an MsiExec uninstall string, else the ProductVersion of
   `Boundless.exe`, else the old Flutter app (`flutter_windows.dll`, always an update). The product version `3.4.<build>` is mapped to the release
   by the `version code <build>` line of the release notes, and builds are compared: not installed, update, same (offers Launch and Reinstall) or newer.
3. This PC: Windows 10 1809 or later, 1.5 GB free on the install drive, the Visual C++ runtime 14.28 or later in System32. A missing runtime is
   downloaded from `https://aka.ms/vs/17/release/vc_redist.x64.exe`, run only if Windows accepts the Authenticode signature and Microsoft Corporation
   signed it, and started elevated with `/install /quiet /norestart` (Windows asks once). The graphics driver and Edge or Chrome are checked and a note shown.
4. Download to `%TEMP%`, resumable inside a run (up to three retries with a range request), then SHA-256 against the release's `digest` field or its
   `SHA256SUMS.txt`. A mismatch stops with nothing installed; a release that publishes neither says "No checksum published" and goes on.
5. Close Boundless (`CloseMainWindow`, ten seconds, then kill) and copy `boundless.db` with its `-wal` and `-shm`, `window.properties`, `preferences`
   and `secrets` from `%LOCALAPPDATA%\Boundless` (or `BOUNDLESS_DATA_DIR`) to `backups\<time>-<version>`, keeping the newest five (`BOUNDLESS_BACKUPS`).
6. `msiexec /i "<msi>" /qn /norestart INSTALLDIR="<dir>" /l*v "<log>"`, into the folder of the existing install, else `%LOCALAPPDATA%\Programs\Boundless`.
   Exit codes 0, 3010 and 1641 are success, 1618 waits 15 seconds and tries again (three times). Anything else: close the app, `msiexec /x {ProductCode}`,
   delete a leftover folder that holds `Boundless.exe` or `flutter_windows.dll`, install once more, and if that fails read the `Error NNNN` lines of the
   msi log and show them. The library is never touched by the removal.

Every run writes a log (`%TEMP%\Boundless-setup-<time>.log`, or `--log`) with each step, the PC check and the tail of any failed msi log. A failure
shows in plain words with Retry, Open log and a link to the Discord.

Command line (a window program has no console; from PowerShell add `| Out-String` or use `Start-Process -Wait`, from cmd `start /wait`):

| Option | Meaning |
| --- | --- |
| `/S`, `--silent` | no window. Exit codes: 0 done, 1 failed, 2 already up to date and nothing done, 3 no network (GitHub or the download unreachable) |
| `--auto` | start at once, without waiting on the first screen (the window still shows) |
| `--check` | print what is installed, the latest release, how they compare and the PC check; change nothing |
| `--reinstall` | repair: remove the product and install the same version again, the library is kept |
| `--uninstall` | remove Boundless with `msiexec /x`, the library is kept (asks first unless `/S`) |
| `--dir <path>` | install folder |
| `--msi <path>` | install this file and skip the download (no checksum for a local file, and the screen says so). A `Boundless.msi` or any `boundless*.msi` next to the setup exe is used the same way |
| `--log <path>` | log file |
| `--no-launch` | do not start Boundless at the end (`/S` starts it when the session is interactive) |
| `--demo` | the whole window with made up steps, nothing is downloaded or changed. `--demo-fresh`, `--demo-same`, `--demo-fail` pick the scene, `--demo-speed <factor>` slows it down |
| `--verify-only` | download the installer and check its SHA-256, then stop before closing the app or installing |
| `--proxy <url>` | use this proxy instead of the system one |
| `--no-motion`, `--no-api`, `--vc-force`, `--vc-dryrun`, `--fit <W>x<H>` | for testing: static window, skip the API, pretend the runtime is missing, check its signature but do not run it, pretend a small screen |

Esc (or the close button) while working asks whether to stop; during the `msiexec` step it only says that stopping is not safe. With Windows
animations off (`SystemParameters.ClientAreaAnimation`) every state is static. The window shrinks to fit a small or heavily scaled screen
(for instance 250 percent on a 1080p display) and the text stays vector. Controls carry accessible names and the status line is a polite live region.

What was checked on the web setup (3.4.171 build, 279 KB): it builds with `scripts\build-websetup.ps1`; `--check` reads the real release (3.4.2, build 171,
`boundless-v3.4.2-windows-x64.msi`, 290.1 MB) and the real install (same build), also through the Atom feed with `--no-api`; the window ran every scene
in `--demo` (first screen for update, fresh and same, download, install, done, failure) at 200 percent display scale, once at a simulated 250 percent on
1080p and once with animations off; a real download of the 290.1 MB MSI in the window, with speed and time left, matched the published SHA-256
(`d2b330fe...`); the Visual C++ runtime download passed `WinVerifyTrust` and the Microsoft signer check (`--vc-force --vc-dryrun`); the backup copied 2.0 MB and kept
the newest two of three; `/S` exits 2 when up to date and 3 with an unreachable network; Esc then Stop ends a run with exit 1. Not run for real, because
Boundless was open on the test PC: the `msiexec` install, the retry after a failed install and `--uninstall`. Treat those three as untested until they have been
run once on a spare PC.

## Where the app keeps things

`%LOCALAPPDATA%\Boundless`: `boundless.db` (library and history), `preferences`, `logs`, `cache\images`, `downloads`, `local_imports` (imported titles), `AutoBackups` and `temp` (scratch for imports and backups). The login
and tracker secrets are sealed with the Windows data protection API (DPAPI) of the signed in user, so another user, or the same files
on another machine, cannot read them. They live in `secrets` (a sealed file and a key that DPAPI wraps). `cache\human-check` is a throwaway
browser profile that exists only while the check that you are human is open. About, under More, opens these folders.

On a Mac or Linux the same app runs for development, in `~/Library/Application Support/Boundless Desktop` or `~/.local/share/Boundless Desktop`,
so it never touches the Mac app's data.

## When the app closes by itself

A report that the app "crashes" can be one of four things, and the app now tells them apart. Ask the user for the files in `logs`.

- An exception in a click handler or a composition. Compose Desktop's default answer is an error dialog and then closing the window, so
  one bad click ended the app. The guard (`resilience/ErrorGuard.kt`) writes it to `error_log.jsonl`, shows one quiet notice and keeps
  the window; a failure that repeats is counted, not written again, and a screen that will not stop failing is closed back to the
  library. A failure inside the render pass ends the redraw loop of that window, so the window is made again (at most twice a minute).
- A crash in native code (a graphics driver). The JVM leaves `hs_err_<pid>.log` beside the launcher, in `Programs\Boundless` for a per
  user install (`-XX:ErrorFile=$ROOTDIR/hs_err_%p.log`: the jpackage launcher expands `$ROOTDIR` but not `%LOCALAPPDATA%`, the data folder
  is another folder, and jpackage drops a backslash in a Java option, so the path has a forward slash; `createDistributable` fails if
  `Boundless.cfg` loses the option). The app moves the files into the data folder's `logs` at the next start and keeps the newest five.
  No heap dump, no minidump.
- The process was killed or died without a trace. A `running.marker` file exists while the app runs and goes at a clean exit (the JVM
  runs its shutdown hooks on a window close, Quit from the tray, a log off and a shutdown of Windows alike), so a marker at the next
  start means the last run died. Two markers are not a crash and say so in `startup.txt`: one older than the last start of Windows (a
  power loss or a blue screen) and one whose process is still closing as the next one begins. The app then draws with Skiko's
  `SOFTWARE_COMPAT` render API and says so; it stays that way (`render.properties`, `afterCrash=true`) until More > Advanced > Rendering
  is set to Automatic again. A start can also be forced with `--safe-render` or `BOUNDLESS_RENDER=software`. `SKIKO_RENDER_API` in the
  environment beats all of this, since Skiko reads it first.
- The app never starts: a native library that will not load, most often a missing Visual C++ runtime. The first touch of Skiko and JNA
  is caught and shown as a dialog with the error and `winget install Microsoft.VCRedist.2015+.x64` and
  https://aka.ms/vs/17/release/vc_redist.x64.exe. The installed runtime carries its own `vcruntime140.dll` and `msvcp140.dll`, and
  the Skiko, JNA and QuickJS libraries import only the Windows C runtime, so a PC that lacks the redistributable still starts.

`logs\startup.txt` is rewritten at every start: the version, Windows build, CPU, memory, the GPU with driver version and date, the render
API asked of Skiko and the one in use, Java, the display scale, the Visual C++ DLLs, the browser, how the last run ended and the crash
files. More > Copy Diagnostics puts that text and the last 40 lines of the error journal on the clipboard.

## First run on Windows: what to look at

0. Check the installed runtime first, with no window: from the install folder (or `desktopApp\build\compose\binaries\main\app\Boundless`)
   run `Boundless.exe --smoke`, then open `%LOCALAPPDATA%\Boundless\smoke.txt`. It starts the object graph over a throwaway folder and
   checks the database, the secret store (DPAPI), the JavaScript engine (QuickJS), the picture decoder (Skia), the emoji font, the HTTP client and the
   look service, and the browser (it starts the Edge or Chrome of the PC with a page out of sight, which takes a few seconds the first time, and reads a
   page it wrote itself). Every line must say `ok` and the last must say `All 9 checks passed.` The exit code is 0 only then. A `FAIL` line names
   the part of the trimmed runtime that is missing; the most likely one is the Microsoft Visual C++ runtime for the QuickJS library
   (install "Microsoft Visual C++ Redistributable 2015-2022 x64").
1. The window opens with the glass sidebar and an empty Library. Dark, light and the accent follow Windows (Settings, Personalization,
   Colors) within a few seconds of a change, when Display is System in More, Appearance.
2. More, Appearance: every choice restyles the window at once. The "Windows accent" swatch is the system accent color.
3. More, About, Check now: finds the newest public release; Download and install fetches and verifies its installer, and Release page opens it in the browser. Windows, Start with Windows adds the app to the sign in programs (installed app only).
4. Start the app twice: the second start brings the first window forward and exits. Double click a `.cbz` in Explorer after the install: the running window comes forward and opens Local Files.
5. `gradlew.bat :core:security:jvmTest`: `DpapiKeyProtectorTest` must run (it is skipped elsewhere) and pass.
6. Close and reopen: the Display and Accent choices are kept.
7. Sign in (More, then Account): the check opens in an Edge window, you tick the box, the
   window closes and the page shows the profile. Close and reopen the app: you are still signed in. In the installed app the first start
   registers `boundless://` for the signed in user under `HKCU\Software\Classes\boundless`; a link clicked in a browser then opens the
   window that is already running. A run from the sources registers nothing.

## What is in this build

Library (covers and list, shelves, search, selection, bulk actions, Continue Reading rail, and from a selection the categories and
migrate questions), Browse, Search, History, Updates, Upcoming and Stats, More with its pages, the title page, the readers for comics and
novels, and the Reading settings. The version is 3.4.2 (build 171), the same behavior as the Android app of that release. Every page a
route can reach has its screen; the only text that still says "arrives in a later update" is the safety net for a route added in the
future, and no entry point reaches it today. What stays behind: CBR files cannot be imported (there is no RAR reader on Windows), the title page has no Export entry (the Downloads page has Artifact), there is no background service or notification while the window is closed, and a sheet that only the Android app draws in the novel reader shows a note.

Browse lists the installed sources down the side (a row of pills in a narrow window), with the Boundless page first, which says what the
app is and, with no source installed, leads to Sources. A source shows in place: its search field, its feeds as pills (right click pins
one to the front), the comics or novels switch of a source that has both, and the genre filter. The catalog is a grid of covers that
pages as it scrolls, or, in the List layout of the Appearance setting, one row of covers for each feed (the lead feed a spotlight, then a
ledger, plates or a sheet by the feed name) with See all. A click opens the title page, and a right click on a cover opens a menu: open,
add to or remove from the library, copy the title. A title already saved wears the In Library mark. A source also opens as a page of its
own from the menu of its row, and as the Route.SourceBrowse page that Search opens.

Search asks every installed source one query, four at a time, and groups what comes back by source, each source a block under a header
that opens its own page. The field takes the cursor when the tab opens and on Ctrl+F; a pause in typing searches, and Enter searches
at once. A source shows its block the moment it answers, a notice names the ones still out and the ones that failed (Try again asks every
source again, F5 does the same), and Cancel while nothing has answered stops the search. With the window 860 dp wide a list of the
sources runs beside the results, each with its icon and how far it has got: a click scrolls to its block, one that failed opens its page.
Empty, the field offers the recent searches (a click runs one, the cross removes it) and the saved titles that match what is typed show
above the results. The tune button opens Search Options: history, Match In, Type, Hide Sources With No Results and a switch for each
source. A cover opens its title page on a click, and a right click opens a menu: open, add to or remove from the library, copy the title.
There is no way to retry or stop one source alone: the state holder asks the sources as a set.

The title page (a click on a cover): the cover as a soft backdrop and the banner of the Series Page settings, the title, author, status,
score, tags and a synopsis that opens, the Continue or Start reading button, Add to library and Categories, the chapters (sorted,
searched, filtered by group, hide read, merge duplicates, as rows or as a grid of cells, with Chapters and Volumes where a source has
volumes), read marks, downloads, and from the menu Mark all read or unread, Migrate, Sources (the other places a title is read from, link
and unlink), the source's website, and Copy link, which puts a `boundless://series` link on the clipboard. From 840 dp wide the page is
two panes that scroll alone; narrower, one list with a Chapters or About switch under the details. The cover eases into the page color
under the bar at the top, so its buttons read over any picture. The details pane also holds the Tracking card and the About card.
Tracking lists each connected tracker with the entry it holds: a click links the title (a search that lists novels first for a novel,
and Hardcover among the eight trackers) or edits the status, the chapters read and the score, and a right click offers the tracker's
page and Unlink. About is what the databases know: the Scores card laid out as the ScoresStrip (a cell for each site, rankings, and
Breakdown with the other sites, the score bars and the lists), Details, Also known as, Genres and tags, staff, characters, related
titles and links. A click anywhere on Details, Also known as, Genres and tags or a character card opens or folds it, unless the
Series Page setting for that is off. The comments of a title open from the button in its bar. The Artifact export of a downloaded title is on the Downloads page; the title
page itself has no Export entry yet.

Updates, Upcoming and Stats are three tabs that Settings, Navigation switches on (they are off in a fresh install) and three pages
that a `boundless://updates`, `boundless://upcoming` or `boundless://stats` link, or a row of More, pushes over the window. Updates
lists the saved titles that gained chapters by the day they came, each with its count; the refresh button and F5 check the library
now. Upcoming lists when the next chapter of each title is likely to come (Late, a section for each day, Stalled) with a chip for how
far off it is and three bars for how sure the guess is; the settings button opens Upcoming settings, a right click on a title (or
Delete on the focused one) stops predicting it with an Undo, and the lists of shelves, sources and hidden titles are questions over the
page. Stats shows the time read, the streaks, the last two weeks as bars (the pointer over a bar reads the day and its time), the habits,
the comics and novels split and the most read titles. From a page 900 dp wide the cards of Stats and Upcoming settings stand in two
columns, and the lists of titles put two on a line once the page has room for two. A right click on a title offers Open title and Copy title.

Sources (from More, from an empty Browse or Search, and from a `boundless://addrepo` link) lists the installed sources and the saved
repositories, side by side from 920 dp wide. A source opens its settings on a click and has a menu (also on a right click) with pin,
move up and down (Alt and an arrow moves the one that has the focus), check for update, settings and remove, which asks first. Where
Android swipes a row to remove or pin it, Delete on the focused source asks to remove it and P pins or unpins it, and Delete on a
repository forgets it, as its cross does. The address field takes a repository address or a pasted `boundless://addrepo?url=` link; nothing is saved until the three
statements of the terms are ticked. A repository opens its catalog, which lists what it offers with Install or Update on each row;
Ctrl+F searches it and F5 asks the repository again. A source's settings page shows the form the source declares (text boxes that
commit on Enter or when they lose focus, a secret that is never shown again and can be removed, switches and pills), Enabled, Always
incognito, the content rating, the network switch and Remove. Logging in to a source's website opens the browser described under The browser below; where no browser is available (a build without
it, or a test graph) the Account card says so instead of offering a button.

The Library menu (the three dots in its header) and More lead to Manage categories (create, rename, delete after a question, reorder by
dragging the handle, with the menu or with Alt and an arrow, and each shelf's three options), Library updates (Update All with its
progress, F5, the interval, the skip rules, the shelves a check includes and the last check), Merge duplicates (groups with a switch
each, merge after a question, undo), Missing sources (what the saved repositories offer for the sources the Library lacks, install and
migrate) and Migrate (the Library and the title page ask which source to move to, on one scrolling page that lists every source, then
the page searches it, sorts the titles into Found, Review and Not Found and moves the ones kept). When titles come from a source that
is not installed, a banner under the Library header says how many and offers Find (the Missing sources page), Migrate (the Migrate
question for those titles) and Dismiss, which holds until the set of missing sources changes; the Library menu has Find missing sources
too, so a dismissed banner is no dead end. Auto-check runs inside the app: a check about twenty seconds after the app starts when the last one is older than
the interval, then one each interval while the app stays open. There is no background service when the window is closed, and the
notification, Wi-Fi only and metered rules of the Android page are left out because Windows posts no notification yet and does not
tell the app what kind of connection it has.

The data pages (Route.Downloads, DownloadQueue, LocalFiles, Storage, Backup, ErrorLog and Network, under `ui/downloads`, `ui/local`, `ui/storage`,
`ui/backup`, `ui/errorlog` and `ui/network`):

- Downloads: the saved size, the queue, the rules of the engine (Concurrent Series, the cellular rules for a PC with a modem, Auto-Download,
  Download Ahead and the speed settings), the downloaded titles with Artifact and Delete, Verify, Clean Up, Download All Missing, Artifact from a
  Novel and Delete All. From 980 dp wide the titles sit beside the settings. The Artifact dialog writes a CBZ, an EPUB, a PDF or a zip of
  pictures for a comic, and an EPUB, a web page or a text file for a novel, then asks where to save it. The engine runs for the life of the
  window and the notification area shows the chapter that moves (see the downloads design, section 4).
- Download Queue: rows in processing order, a drag handle (or Move up, Move down and Move to top in the right click menu), Retry, Cancel,
  Pause All, Retry Failed and Clear Failed.
- Local Files: import files (the file dialog, or drop them on the page) or a folder, rename, delete, the watched Library Folders (a folder is
  read where it lies), EPUB per chapter, picture EPUBs as comics, MOBI, text and pictures, PDF (drawn with PDFBox). A CBR is reported as not
  importable yet: there is no RAR reader on Windows.
- Storage: the Reading Cache limit (kept at launch and when it changes) and Clear, the breakdown with a share bar, and the real folders, each
  opens in Explorer. F5 measures again.
- Backup: export (the parts, an optional password), import (Boundless, Mihon, Paperback), Back Up Now, automatic backups (checked 15 seconds
  after launch and then every quarter of an hour while the app runs), the snapshot history and the restore flow.
- Error Log: the entries with their level, count and source, Copy report, Save report to a text file and Clear.
- Network: the connection test, Sync Only on Wi-Fi, Treat This Device as Online and the Security Checks list. The browser that finishes a
  check is the browser of "The browser" below, so Verify is always on: a PC with no Edge or Chrome downloads the browser component the first time. There is no proxy, DNS over HTTPS or timeout setting: the Android
  page has none either, and the app uses the connection of Windows as it is.


Accounts: the Profile page signs in (an email or a username and a password, and a check that you are human), makes an account, shows
and edits the profile, redeems an Unrestricted Content code, links Discord, signs out and deletes the account. The Account Sync page pushes
and pulls the library (titles, shelves and reading), each as a merge or a replace, and keeps the switches for Sync Automatically and
Sync Only on Wi-Fi. The session is read at launch from the secret store, renewed when its token is about to end, and kept across restarts.
The check that you are human is hCaptcha, which only works from a page on boundless.moe, so it opens in a window of Microsoft Edge (or
Google Chrome) of its own, with a throwaway profile; you tick the box there and the window closes by itself. A password reset happens on
the site (Forgot your password opens it). The comments page reads a title's room signed out and, signed in, posts, replies, votes, reacts,
reports, blocks and deletes your own, with spoiler protection and the chapter filters. The moderation panel opens for the creator account
only, with the sections of the website: Overview, Reports, Held, Comments, Standing, Log and Accounts, and one account's page. A link
`https://boundless.moe/u/NAME` opens your own Profile page when it names you, and that person's page on the site otherwise.

## Bookmarks, Edit Details and offline start

The three Library features of 3.4.3 run on the shared state holders; the Windows screens are the following.

- **Starred chapters.** A right click on a chapter row has Star chapter or Remove star; the gold star (`0xFFF5C451`) sits beside the name
  in the list row and in the grid cell. With chapters picked, the selection bar and the right click menu of the picks have Star chapters
  and Remove stars (one event for each chapter, over the holder's atomic update of the stars). The Library has a Filters dialog (Sources,
  Status, Type and Bookmarked, with Clear) behind the filter button of its header, the Bookmarked line of the Library menu, and the
  progress chips (All, Unread, Started, Completed, Downloaded, Tracked) under the shelves while the setting that shows the filter chips
  is on (it is by default).
- **Edit Details.** The title page menu has Edit details (the display title, up to 120 characters, with the original as the hint, and a
  content rating that can only be raised) and Cover. In the Library a right click on a cover, or the Edit details button of a selection
  of one title, opens the same dialog. The Cover dialog takes a JPG, PNG or WebP with the Windows file dialog, a picture on the
  clipboard (a copied picture or a picture file copied in Explorer, also Ctrl+V), or a picture file dropped on the dialog; the picture
  is decoded with Skia, turned upright by its EXIF origin, scaled to at most 1200 pixels wide and written as a JPEG at quality 90, then
  moved by the shared `CustomCovers` into `preferences\custom_covers` under a new name each time. Reset to original cover deletes it.
  There is no camera entry: a webcam photo is a file the camera program saved, which the file dialog and the drop take. The cover is for
  a saved title, as on Android; the title and the rating also work for a title that is not saved. The custom cover shows on the title
  page, in the Library cards and Continue rail and in History; Browse and Search results do not show it (the shared code does not apply
  it there either).
- **Open Downloaded When Offline.** The switch is on the Library Cards page (Offline) and in the History sort and filter dialog. The
  shared Library and History holders ask `DownloadNetwork` once per launch, after the first list; the Windows answer is the adapters of the
  PC (an adapter that is up, not virtual, with an address that is not link local), so a PC with no usable adapter starts both tabs on
  Downloaded. A VPN or a router without internet is answered by the switch, and by Treat This Device as Online.

## How a window is filled

Every list, grid and shelf of the app is laid out by one rule (`ui/common/FitLayout.kt`, `FitMath` for the numbers, `FitGrid` and
`FitShelf` for the composables), so a window of any width is used to its edges. The columns come from the width and the narrowest a tile
may be; the tile is then stretched so the columns fill the row to the pixel (the pixels that do not divide go to the first tiles); a
widest tile keeps covers from becoming posters, and past it a column is added instead. The gaps never change, the last row keeps the
tile width and sits at the left, and a row is as tall as the cover shape makes it. A shelf shows as many tiles as fit and scrolls on
past them; a shelf with fewer tiles than columns stretches them up to the cap and ends short of the edge. The rule runs the Browse feeds
(the spotlight, the ranked row, the ledger, plates and sheets), the See all and cover grids, Search results and the saved titles panel,
History, the Library grid, list and Continue Reading shelf, the chapters pane of a title page (cells or rows) and the groups of More.
The tests are `FitMathTest` (every width from 360 to 3840 dp), `FitLayoutTest`, `BrowseFitTest` and `SeriesFitTest` (windows of 720,
1000, 1280, 1600, 1920 and 2560 dp), and `WideShotsTest` draws Browse at those widths into `build/ui-shots`.

## The readers

A click on a chapter opens `Route.Reader`. One state holder opens the chapter and says what the title is, then the comic reader or the
novel reader draws it, so the chapter is opened once. The holder lives in `ReaderSessions` while the reader is on the stack: a page
pushed over the reader (Reading settings, Comments) takes it out of the composition, and the reader that comes back is the same holder, still
on the chapter it had stepped to, so the history is not written twice. Closing the reader writes the last progress.

Full screen: F11 takes the whole screen from any page and gives it back, and the button of the reader does the same. The window takes
off its own frame and covers its monitor (`NativeFullscreen`, a style change and one `SetWindowPos`, so there is no second window, no
change of the display mode, and the window behind the pages has the colour of the app for the frame before they are drawn), and leaving puts back the style and the exact bounds, maximized or not. Escape gives the
screen back before it closes the reader, but a panel or a question that is in front goes first. The size of the normal window is not
overwritten while the screen is taken, so the next run opens at the size it had. Java's own full screen is only the fallback: on Windows
it keeps the title bar. F11 has one handler, `FullscreenKeys` (the shell and the reader do not read the key), and every way in and out ends
in `FullscreenSwitch`. The flag of the full screen and the exact bounds to give back live above the window (`FullscreenFlag`), so the window
that the crash resilience makes again after a dead redraw loop takes the screen again by itself and still gives back the bounds of the
first one.

Comics and webtoons: the long strip or the pager, as the settings ask, and a switch between the two keeps the page in view. On the strip
the wheel scrolls, Ctrl and the wheel zoom, a drag moves it, and a click goes to the tap zones (the 3 by 3 grid of the settings, which has
an editor). On the pager the wheel turns pages, Ctrl and the wheel zoom, and a drag pans or swipes. A right click on a page opens its
actions. The page tools of the settings are drawn by the desktop renderers: dual page spreads, split double pages, border crop, the color
filter, the page background, zoom limits, a pull past the end of a chapter to step to the next or the last one, and auto scroll (the pace is
carried from frame to frame, so a 120 Hz display is not slower than its setting). A tall page is cut into tiles so it never needs one huge
bitmap. The controls over the pages are the close button and the actions along the top, the dock along the bottom, the rail on the
right edge of a strip, the pinned buttons, the toast, the title card and, while the controls are hidden, the information bar. A strip
shows a divider between chapters and an end card after the last one, and a locked chapter shows its countdown. The Chapters panel (with
its Pages tab of thumbnails), Jump to page, the actions of a page, the Source Safety question and the quick settings open over the reader;
the quick settings panel on the right has All settings, which pushes the Reading settings pages.

Novels: paged or scrolling text with the look of the Novel settings (font, size, spacing, margins, page color, justify, indent, spread),
which the Appearance panel changes in place; Ctrl and Plus or Minus step the font size and Ctrl+B toggles a bookmark. Find in chapter, the
marks panel (notes, highlights and bookmarks) and the Share as Card request are built; the card is the quote with its title and chapter, as
text, because Windows has no card renderer yet. A sheet that only the Android app draws shows the note "This part of the reader is not
available in the Windows app yet", never a dead button.

Reading settings (`Route.ReadingSettings`, from the reader's quick panel and from More) are the Reading settings pages for comics and for
novels, with the document the Android app keeps, so a title or a source can override the defaults. A change applies to an open reader at once.

## Soft edges: the progressive blur

Where content scrolls under an edge it dissolves into a progressive blur, as the Mac app does (`ProgressiveBlur` in
`GlassSurface.swift`): the blur radius grows toward the edge, sharp inside and strongest at the edge, and the content fades into the page
behind it. It is the edge of each scrolling container: the lists and grids of the pushed pages (`listEdgeFade`, `gridEdgeFade`,
`scrollEdgeFade`), the Library, Browse, Search and History grids, the title page lists, the More hub and the settings pages
(`progressiveFadingEdges`). Over the reader the pages blur toward the top and the bottom of the window while the controls are in, in step
with their slide (`underChrome`, for comics and novels). Behind a dialog a pushed page is only dimmed.

Nothing that is a control is ever under the blur. The effect records and replays everything under its modifier, so the modifier goes on
the scrolling container itself and never on a parent that also holds a control that stays in place. A pushed page (`PushedPage`) puts no
blur or fade over its content as a whole, not even behind a dialog: the Merge button of Merge Duplicates, the Move button of Migration,
the search field of a catalog and the segmented switch of a settings page sit beside their list, not in it, so they are drawn as they are
(`PushedPageBlurTest` draws a page with the blur and with the painted fade, with and without a dialog open, and compares the pixels of
the bar). The sidebar tab list has
no blur and no fade: it takes all the room the header and the foot leave and scrolls plainly only when the window is too short. In the
reader the blur wraps the pages only, so the zoom buttons, the pull hint, the selection bar and the dialogs stay out of the layer. A list
with a header pinned just under its top fade (the chapters header of a title page) lets the blur end where the fade ends (`topReach`).
A row, a card or a button that is an item of the scrolling container scrolls under the edge like any item, and the bottom blur is gone
at the end of the list (`EdgeReach`, also for the title page lists through `rememberBottomFade`).

How it is drawn (`ui/common/EdgeBlur.kt`): the scrolling content is recorded once into a `GraphicsLayer` and drawn from it, as it is in the
middle, and again inside each edge's band (48 to 96 dp, the fade plus 32 dp of reach), clipped to the band, through one SkSL runtime effect
(`ImageFilter.makeRuntimeShader`). The effect gets the sharp content and three blurred copies (Skia blurs of growing radius, 11 dp at the
edge) and mixes the two neighbours the distance to the edge calls for, so the radius grows smoothly, and multiplies in the fade. The
strength of an edge (how much has scrolled under it) moves the mix and costs nothing to change: the filters and paints are built once for a
density and the edges, and a frame only sets a paint's alpha. The work is the size of the bands, not the window. The Skia layer
structure and the shader are covered by pixel tests (`EdgeBlurModifierTest`).

It falls back to the painted fade (the old mask) when: More, Appearance, Progressive Blur is set to Painted fade only (kept in
`blur.properties`, default On); Reduce Visual Effects is on or Windows has animations off; Skiko draws on the processor (compatibility
mode, `SKIKO_RENDER_API` or `skiko.renderApi` naming a software API); the shader does not compile on the machine; or the frame guard
(`BlurGuard`) steps down. The guard times the draw of the bands on every frame that has one, judges windows of 30 frames by their upper
quartile against a budget of 3 ms, and two windows in a row over it step down from three blurred copies to one and then to the painted
fade, without a visible change of the content. It is not saved: the blur is tried again on the next start. It measures the time the
frame spends issuing the band's drawing, which is the whole cost on the processor and a lower bound on a graphics card, whose execution
the process cannot time; a card that is too slow to keep its frames shows in the frame times, not in the guard. `BOUNDLESS_PERF` adds the
band numbers to the wheel probe's lines.

Measured with the wheel probe on the Library of 252 titles (an Intel Arc 140T, Direct3D, 2.0 display scale, 2360 by 1560 px, 8 to 14
scrolls of 22 notches each): the painted fade gives 10.8 ms a frame on average (median 10.4, 95th percentile 15.9), the progressive blur
12.8 ms (median 11.7, 95th percentile 17.7), and 4 percent of the frames are over 20 ms in both. The drawing of the bands costs the frame
0.03 to 0.05 ms of processor time; the rest of the 2 ms is the graphics card running the blurs.

## Discord Rich Presence

The Windows app shows what the reader is reading on their Discord profile, with the same words, cards and rules as the Mac app. It needs
the Discord desktop app to be open on the same PC; with Discord closed nothing happens, nothing is logged and nothing is shown. It works in
the MSI and the EXE because the app is not sandboxed: it talks to Discord over the local named pipe `\\.\pipe\discord-ipc-0` (up to `-9`
for several Discord installs), and nothing leaves the PC but what Discord's own app receives there.

What is shown: while a chapter is on screen, "Reading <title>", the chapter, a timer for how long the title has been open, the cover (only
when a plain request for it loads as an image, otherwise the Boundless icon), "Boundless via <source>", and two buttons, Read on Boundless
(a `boundless://series` link) and Download Boundless. With no reader open, the card follows the tab in front: Library (also Updates,
Upcoming and Stats), Browse, Search, History, and Settings for More. A page pushed over a tab keeps that tab's card. Closing the reader
brings the tab card back, and the card is taken away when the window closes or the app quits (including Quit from the tray), within a
second and a half so quitting is never slowed.

What is not shown: nothing while history is paused (Incognito, including a title held in Incognito by the Source Safety rule), and
nothing for a title the Discord level of Source Safety hides. Source Safety, Outward surfaces, lists "Discord presence" as its first
level, as it does on the Mac. The reader window losing the focus puts the tab card back, as the Mac app does when it goes to the
background, and coming back to the reader shows the chapter again.

To turn it off: More, Discord, Show Reading Activity. The switch takes the card away at once and shows it again when turned on. The
settings search (the field in More and Ctrl+K) finds it too, by "discord", "reading activity" or "rich presence", and shows the switch
itself among the results, so it flips there. Join Community in More, Support, is the Discord invite; there is no second one in the
Discord group.

How it works: `platform/discord` holds the wire format (`DiscordWire`, the same frames as the Mac's `DiscordWire.swift`), the pipe client
(`DiscordIpcClient` over `NamedPipes`, JNA) and the Koin module that replaces the quiet defaults of the shared code, listed after the
shell, reader and security modules. All decisions (the switch, the Source Safety level, the cover check, the timer, the tab card) are
the shared `DiscordPresenceService`; the desktop readers go through the shared reader holder, which calls it. The client never reads from
a pipe that has nothing waiting (a blocking read on a synchronous pipe handle would hold up its own writes): it looks with
`PeekNamedPipe` every few milliseconds. Unlike the Mac client, one that has a card to show and found no Discord looks again about every
15 seconds, so the card appears when Discord starts later, and it sends the latest card again after every reconnect. The wire keeps to
what Discord validates, because one field over a limit makes it refuse the whole card: a line under two characters is left out, a line
over 128 is cut (not through a surrogate pair), and a card carries at most two buttons, none with a label over 32 or an address over 512
characters. A pipe handle is closed on every path: a handshake that fails or throws, a write that fails, a close that itself fails and
the end of the client's scope.

Tests: the wire format, the client against a fake Discord (a named pipe server in the test sources: handshake, the exact `SET_ACTIVITY`
JSON, a clear, ping and pong, a closed pipe, Discord not running, a Discord that starts later), the tab to card mapping, the cover check,
the real object graph with a fake wire (a comic and a novel chapter, closing, Incognito, the Discord level of Source Safety, the switch),
the graph's own bindings (the Windows client, vetter and presence seam replace the quiet defaults), the whole window over that graph (the
tab card at startup and on every change of tab, the switch in More and in the search) and the exit against a Discord that never answers.
A real Discord was not part of these runs.

## The browser

Security checks, scripts a source runs in a page, and logins use the Microsoft Edge (or Google Chrome) that the PC already has, driven
through the DevTools protocol (see ADR 0019, "The browser"). The installer carries no browser: the MSI is 98.6 MB (103,412,200 bytes for 3.4.171; it was 290 MB with a
Chromium of its own) and the install folder is 130 MB (it was 525 MB). Nothing starts at launch. The first page a source needs
starts a browser with no window (`--headless=new`, a profile of its own under `%LOCALAPPDATA%\Boundless\browser\profile`), which takes a
second or two and closes again 45 seconds after the last page is done. A check runs there, out of sight; if the site wants the reader
(a box to tick), a window of Edge in its app mode (no tabs, no address bar) opens over the app, with a bar of the app above it that
says "Security check for <site>", gives the help line and, for a page or a login, holds the Done button. The window closes by itself
when the check is passed. "Log in" on a source opens "Log in to <site>": log in, then click Done. A browser keeps its profile locked,
so the window has a profile of its own that goes with it, and the cookies are copied into it when it opens and back into the
background browser when it closes. Every page presents Chrome's reduced user agent for the Chromium major of the installed browser
(`Chrome/156.0.0.0`) with matching client hints, so the clearance a check earns is the agent the app's own requests carry.
"Clear saved logins and browser data" closes the background browser and deletes its folder (one that Windows still holds is deleted at
the next start). The app never solves a CAPTCHA by itself: a box to tick is always left to the reader.

A PC with neither Edge nor Chrome (a Windows N image, a stripped one) gets an optional component instead: Boundless's own Chromium
through JCEF, downloaded the first time a page is wanted from the release as `boundless-webview-<chromium>-windows-x64.zip` (about
158 MB), checked against the release's `SHA256SUMS.txt`, and unpacked into `%LOCALAPPDATA%\Boundless\webview\jcef`. The line at the
foot of the window says what is happening: that this PC has no Edge or Chrome, that the download is under way with its progress, and
whether it worked. `gradlew :desktopApp:webViewChecksum` makes the zip (the `webViewPackage` task) and `build/webview/SHA256SUMS.txt` for a release; the zip is
never part of the MSI.

`BrowserProbeTest` drives the real browser against a local site through the whole `WebViewHost` contract (checks, scripts, login, a
page, clearing), once for the Edge or Chrome of the PC and once for the component; it opens real windows, so it runs only with
`BOUNDLESS_BROWSER_PROBE=1` in the environment (the second run also unpacks the component). `ChromiumHostTest` and `WebViewPackageTest`
cover the rest without a browser.

What the installer carries, and why it is this size (3.4.171). The Chromium is out (322 MB of the install, 163 MB of the MSI). The rest was
trimmed without losing a feature: the `SlimJar` transform of `build-logic` changes the jars of the runtime class path the packager
reads (the test class path is not changed) so `material-icons-extended` keeps the 231 icon classes the compiled app names (36 MB to
0.6 MB), `sqlite-jdbc` keeps only its Windows x64 library (11.4 MB to 0.8 MB, the kept library is compared byte for byte), `jna` and
`quickjs-jvm` likewise (1.9 MB to 0.3 MB and 2.2 MB to 0.6 MB); `verifyIcons` fails the build if a class names an icon that is no
longer in the packaged class path; and the jlink runtime is made with `--compress 2` (68 MB to 44 MB; the Compose plugin keeps that
setting internal, so the build reaches it by name). The jars are 62 MB (they were 111 MB), the runtime 44 MB, Skia's library and ICU
data 23 MB. The MSI keeps jpackage's MSZIP cabinet: a `main.wxs` that asks for LZX is not honored because the Compose plugin empties
the resource folder jpackage reads at the start of the task (LZX would save about 10 MB more). `Boundless.exe --smoke` from the
image passes all 9 checks, with `Microsoft Edge 156 loaded a page` for the browser.

## Keys

Ctrl+1 to Ctrl+9 pick a tab, Ctrl+F searches the Library, the chapters of a title, the source in Browse or the sources in Search, F5 or Ctrl+R checks for new chapters or refreshes a
title, a source, a catalog, the sources for an update or the search, Esc backs out (selection, a question, a page, the text of a search, an open menu), right click on a cover starts a selection in the Library and opens its menu in Browse and Search. On a title page: Ctrl click or Shift click
begins picking chapters, right click on a chapter opens its menu. Ctrl+PageDown and Ctrl+PageUp (or Ctrl+Tab and Ctrl+Shift+Tab) page through
the Boundless page and the sources of Browse, in the order of the list.

In the readers the arrow keys, Space, Page Up, Page Down, Home, End and Enter go to the holder, which resolves them against the
reading mode and the keys of the settings (the volume keys are not the reader's), Ctrl with Plus, Minus and Zero zoom a comic, Esc closes
a panel, then the full screen, then the reader, F11 takes the whole screen, and a key chord with Alt or the Windows key is left to the system. In a novel
Ctrl and Plus or Minus step the font size and Ctrl+B toggles a bookmark.
