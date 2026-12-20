# Inkstone for Windows

The Windows app is a Compose Desktop application on the JVM, in the module `desktopApp` ([ADR 0019](adr/0019-windows-compose-desktop.md)).
It runs the same state holders as the other platforms and draws them with the same kit.

## What you need on the Windows machine

| Tool | Version | Why |
| --- | --- | --- |
| Windows | 10 (1809) or 11, x64 | the target. Windows on ARM runs the x64 build under emulation |
| JDK | 17, such as Temurin 17 | runs Gradle and is bundled into the installer by `jpackage` |
| Android SDK | platform, build tools, command line tools | every library module applies the Android plugin, so Gradle needs the SDK even for the desktop build |
| Visual Studio Build Tools | 2022 or newer, MSBuild workload | the Roslyn `csc.exe` that builds Inkstone Setup |
| Git | any | |

Compose fetches WiX by itself for the MSI. Set `JAVA_HOME` to the JDK 17 and `ANDROID_HOME` (or `sdk.dir` in `local.properties`) to
the Android SDK.

## Commands

Run from the repository root.

| Command | What it does |
| --- | --- |
| `gradlew.bat :desktopApp:run` | starts the app from the sources |
| `gradlew.bat :desktopApp:test` | the desktop tests |
| `gradlew.bat :desktopApp:createDistributable` | the app folder with its own runtime, no installer |
| `gradlew.bat :desktopApp:packageMsi` | the MSI, in `desktopApp\build\compose\binaries\main\msi`, with the Inkstone art on its pages |
| `scripts\build-websetup.ps1` | Inkstone Setup, `dist\Inkstone-Setup.exe` (see below) |

`appVersion` and `appBuild` at the top of `desktopApp/build.gradle.kts` are the only two numbers to change at a release. The MSI
version is `<major>.<minor>.<build>` (for 0.1.0 build 193 it is `0.1.193`), because an MSI upgrades only when one of its first three
parts grows, and the build is what grows with every release. The upgrade code in the same file must never change: it is what makes a
newer MSI replace an older one. The install is per user, needs no administrator, and adds a Start menu entry and a desktop shortcut.

## What a release ships for Windows

The `windows` job of `.github/workflows/builds.yml` builds, on a Windows runner:

- `inkstone-v<version>-windows-x64.msi`, the full installer.
- `inkstone-v<version>-windows-x64-setup.exe`, Inkstone Setup: a small program (well under 1 MB) that fetches that MSI.
- `SHA256SUMS.txt`, one `sha256sum` line per file. Inkstone Setup and the app's own updater refuse a file whose hash is not listed.

The job also runs Inkstone Setup's self test and uploads its pictures of every screen as `inkstone-setup-screens`, so a change to the
window can be looked at without a Windows PC.

## Inkstone Setup

The sources are in `installer/websetup`: C# 5 on .NET Framework 4.8 with WPF, which every Windows 10 and 11 PC has, so the program
needs nothing installed first. `Window.xaml` is the window, `Ui.cs` drives it, `Core.cs` does the work, `Program.cs` reads the command
line. `scripts/build-websetup.ps1` compiles them with the Roslyn `csc.exe` that `vswhere` finds (or `-Csc <path>`), and embeds the
window, the app icon (`desktopApp/src/main/resources/icon.ico`) and the app's typefaces, Instrument Serif and Inter (SIL Open Font
License; `--licenses` prints both licences). Any compile error fails the script.

What a person sees:

1. One dark window with the Inkstone mark. It asks GitHub for the newest release of `realinkstone/inkstone-app` (the API first, the
   releases feed if the API is limited).
2. "Ready to install Inkstone", with the size, and a red Install button. An installed Inkstone turns it into Update (with the two
   versions side by side), or Open Inkstone and Reinstall when it is already current.
3. Six steps in a row (Check, Download, Verify, Prepare, Install, Done) under a thin progress line. The MSI is downloaded, its SHA-256
   is compared with the release's published hash (the API digest or the `SHA256SUMS.txt` line) and a file that does not match is
   deleted and never run. Inkstone is closed if it is open, the library is copied to `%LOCALAPPDATA%\Inkstone\setup-backups`, and
   `msiexec /qn` installs with no Windows Installer dialogs. The log of msiexec goes to `%TEMP%`.
4. "All set" with Open Inkstone. A failure says what happened in one line, offers Try again and Open log, and links to the Discord.

Fresh installs go to `%LOCALAPPDATA%\Programs\Inkstone`. Setup never installs into the data folder (see below) and moves an older
install that sits there into `Programs\Inkstone`.

| Command line | What it does |
| --- | --- |
| `Inkstone-Setup.exe` | the window |
| `/S` (or `--silent`) | installs or updates with no window; exit 0 done, 2 already current, 3 network trouble, any other code a failure |
| `--check` | prints what is installed and what the newest release is, changes nothing |
| `--verify-only` | downloads and checks the MSI, installs nothing |
| `--reinstall`, `--uninstall`, `--no-launch`, `--auto` | as the names say; `--auto` starts at once in the window |
| `--msi <file>` | installs a local MSI instead of downloading one |
| `--dir <folder>`, `--log <file>`, `--proxy <url>` | install folder, log file, HTTP proxy |
| `--selftest <folder>` | saves a PNG of every screen with made up values, used by CI |
| `--demo`, `--demo-fail` | the window with made up values, nothing installed |
| `--licenses`, `--help` | |

The log is `%TEMP%\Inkstone-setup-<date and time>.log` unless `--log` says otherwise.

## The MSI's own pages

Someone who opens the MSI itself gets the Windows Installer pages, dressed in the Inkstone art: `desktopApp/windows/msi-dialog.bmp`
(493 by 312, the first and last page: a dark plate on the left with the mark, paper where Windows writes the text) and
`msi-banner.bmp` (493 by 58, the strip along the top of the other pages, with the app icon on the right). `render-msi-bitmaps.sh` draws
both from `msi-dialog.svg` and `msi-banner.svg` (it needs resvg and ImageMagick); commit the BMPs, the build only reads them.

They are put in after the MSI is made. jpackage would read them from a `main.wxs` in its resource folder, but the Compose task empties
that folder right before jpackage runs, and a second `--resource-dir` in `freeArgs` loses to the Compose one, which comes later on the
command line. So `packageMsi` and `packageReleaseMsi` end by running `desktopApp/windows/brand-msi.ps1`, which replaces the
`WixUI_Bmp_Dialog` and `WixUI_Bmp_Banner` streams of the MSI's Binary table through the Windows Installer COM object and reads them
back. `packageExe` is not branded; the release does not ship its EXE.

## Where the app keeps things

`%LOCALAPPDATA%\Inkstone` holds the library database, `preferences`, `logs`, `cache`, `downloads`, `local_imports`, `AutoBackups`,
`temp` and `secrets` (logins and tracker tokens, sealed with the Windows data protection API of the signed in user, so another user or
another PC cannot read them). About, under More, opens these folders. On a Mac or Linux the app runs for development in its own folder
and never touches the Mac app's data.

The data folder has the same name as the folder jpackage installs to by default (`%LOCALAPPDATA%\<app name>`). An MSI uninstall
removes its install folder with everything in it, and a major upgrade runs that uninstall for the old version, so an install in the
data folder would lose the library on the next update. Inkstone Setup avoids this (it installs to `Programs\Inkstone`, and when it
meets an install in the data folder it moves the library aside around msiexec and puts it back), and the MSI's default install folder
should be set to `Programs\Inkstone` too (`installationPath` in the `windows {}` block of `desktopApp/build.gradle.kts`).

## When the app closes by itself

Ask for the files in `logs`. `logs\startup.txt` is rewritten at every start: the version, Windows build, CPU, memory, GPU and driver,
the render API, Java, the display scale, the Visual C++ DLLs, the browser, how the last run ended and any crash files. More > Copy
Diagnostics puts that and the end of the error journal on the clipboard.

- An exception in a click handler or a composition is written to the error journal, shown once as a quiet notice, and the window
  stays (`resilience/ErrorGuard.kt`).
- A crash in native code leaves `hs_err_<pid>.log` beside the launcher; the app moves it into `logs` at the next start.
- A run that died leaves `running.marker`; the next start then draws in software and says so, until More > Advanced > Rendering is set
  to Automatic again. `--safe-render` forces that for one start (`resilience/RenderMode.kt` also names an environment variable).
- A native library that will not load (most often a missing Visual C++ runtime) is shown as a dialog with the fix.

`Inkstone.exe --smoke` (from the install folder or `desktopApp\build\compose\binaries\main\app\Inkstone`) checks the database, secret
store, JavaScript engine, picture decoder, emoji font, HTTP client and browser with no window, writes `smoke.txt` in the data folder,
and exits 0 only when every check passes.

## The browser

Security checks, scripts a source runs in a page, and logins use the Microsoft Edge (or Google Chrome) the PC already has, driven
through the DevTools protocol (ADR 0019). The installer carries no browser. Nothing starts at launch: the first page a source needs
starts a browser with no window and a profile of its own under the data folder, which closes again 45 seconds after the last page. A
check that wants a person (a box to tick) opens a window of Edge in app mode over the app, with a bar that names the site; it closes
by itself once the check is passed. The app never solves a CAPTCHA by itself.

A PC with neither Edge nor Chrome gets an optional component instead: a Chromium through JCEF, downloaded the first time a page is
wanted, checked against the release's `SHA256SUMS.txt` and unpacked into the data folder. `gradlew :desktopApp:webViewChecksum` makes
the zip (the `webViewPackage` task) and its checksum line for a release; the zip is never part of the MSI.

The MSI stays small because the runtime is trimmed: the `SlimJar` transform of `build-logic` keeps only the icon classes the app names
and only the Windows x64 native libraries of SQLite, JNA and QuickJS, `verifyIcons` fails the build if a needed icon is gone, and the
jlink runtime is compressed.
