<p align="center">
  <img src="docs/assets/banner.png" alt="Inkstone: a free, open source manga, novel, anime and drama app for Android, macOS, Windows and Linux" width="100%">
</p>

<p align="center">
  <a href="https://github.com/realinkstone/inkstone-app/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/realinkstone/inkstone-app?include_prereleases&style=flat-square&color=c8402f&label=release"></a>
  <a href="LICENSE"><img alt="Licence: GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-1a1712?style=flat-square"></a>
  <img alt="Platforms" src="https://img.shields.io/badge/Android%20%C2%B7%20macOS%20%C2%B7%20Windows%20%C2%B7%20Linux-1a1712?style=flat-square">
  <img alt="Kotlin Multiplatform and Compose" src="https://img.shields.io/badge/Kotlin%20Multiplatform-Compose-1a1712?style=flat-square&logo=kotlin&logoColor=f8f3e7">
  <a href="https://inkstone.web.app"><img alt="Website" src="https://img.shields.io/badge/inkstone.web.app-f8f3e7?style=flat-square"></a>
</p>

<h1 align="center">Inkstone</h1>

<p align="center">
  <b>A free and open source reader and player for manga, manhwa, light novels, anime and drama.</b><br>
  One quiet app for Android and desktop. No account, no cloud, no tracking: your library stays on your device.
</p>

---

Inkstone reads comics and novels and plays video from **extensions**: small scripts that read a site
and hand the app its titles, chapters, pages and streams. The app itself hosts nothing and ships with
no sources. You add a repository you trust, install the extensions you want, and everything after that
happens between your device and the sites you chose.

It is a fork of Boundless Reader, rebuilt as a lighter, minimalist
app with its own look, and it runs the same extensions with the same contract.

## Why Inkstone

- **Everything in one library.** Manga, manhwa, manhua, webtoons, web novels, light novels, anime,
  films and drama, side by side, each opening in the reader or player made for it.
- **100% local.** No sign-in, no sync server, no push service, no analytics. Backups are files you
  keep, made by hand or on a schedule into a folder you pick.
- **Made to be read.** Paged and long strip comics, a novel reader with real type settings, and a
  video player with subtitles, audio tracks, skip intro and outro, speed and episode lists.
- **Honest with sites.** When a site asks a person to pass a Cloudflare check, Inkstone opens the
  site in a plain window so you pass it yourself. It never solves or hides from a check.
- **Yours to move.** Imports libraries from Boundless Reader, Sumizuri, Mihon, AnyMex and Mangayomi
  backups, and exports its own.

## Features

| | |
|---|---|
| **Library** | Shelves for comics, novels and video, categories, sorting and filters, unread badges, a Pick up again card |
| **Updates** | Saved titles that gained chapters, grouped by day, with Check now |
| **Upcoming** | When each saved title should get its next chapter, worked out from its past release dates |
| **Browse and search** | Every installed source's feeds, genre filters, one search across all sources, cover quality per source |
| **Comic reader** | Paged, right to left, long strip, zoom, crop borders, preloading, cut panels and face aware covers |
| **Novel reader** | Fonts, size, spacing, margins, themes, text replacement, scroll or pages |
| **Video player** | HLS and MP4, subtitles (SRT, VTT, ASS), audio languages, servers, speed, skip intro, next episode |
| **Play on a TV** | AirPlay on Mac, and on every desktop, TVs and media players on your network (DLNA and UPnP) |
| **Downloads** | Chapters for offline reading, saved into a folder you choose |
| **Backups** | Manual and automatic, reading and video settings included, nothing sent anywhere |
| **Content rating** | Restricted titles and sources stay hidden until you choose to show them |
| **Look** | Ink and paper: light and dark, Instrument Serif headlines, a vermilion seal accent |

## Download

Builds are published on the [Releases](https://github.com/realinkstone/inkstone-app/releases) page:
an APK for Android 8.0 and newer, a DMG for macOS, an MSI or EXE for Windows and a DEB for Linux.
The desktop app checks this page for a newer release and offers it, checked against the release's
`SHA256SUMS.txt`.

## Getting started

1. Install Inkstone and open it.
2. Add a repository: paste its address under **Extensions**, or press **Add to Inkstone** on the
   repository's website. Community repositories are listed at
   [inkstone.web.app](https://inkstone.web.app).
3. Install the sources you want, then open **Browse**.

Inkstone does not include, endorse or host any content. What a source shows comes from the site it
reads. The app's Disclaimer, Copyright, Terms and Privacy pages are under **You**.

## Build from source

You need JDK 17, and for Android the Android SDK (`local.properties` with `sdk.dir`).

```bash
./gradlew :desktopApp:run              # run the desktop app
./gradlew :androidApp:assembleDebug    # Android debug build, installs as app.web.inkstone.debug
./gradlew :desktopApp:packageDmg       # or packageMsi, packageExe, packageDeb
```

Desktop data lives in an `Inkstone` folder in your system's app data place. Set
`BOUNDLESS_DATA_DIR` to use another folder while testing, so a test run never touches your library.

On the desktop, sites that need a real browser use the Chrome or Edge already on your computer.
Where neither is installed, Inkstone downloads a Chromium component the first time it needs one.

## How it is built

Kotlin Multiplatform with Compose Multiplatform for the interface. The source engine runs
extensions in QuickJS, with the same `App` bridge Boundless Reader uses, so an extension written for
one runs in the other. [ARCHITECTURE.md](ARCHITECTURE.md) explains the layers and
[CONTRIBUTING.md](CONTRIBUTING.md) the rules for a change. The extension contract is
[docs/design/source-engine.md](docs/design/source-engine.md), and a guide to writing extensions is at
[inkstone.web.app](https://inkstone.web.app).

```
androidApp/   Android app
desktopApp/   macOS, Windows and Linux app
ui/ink/       Inkstone's design system: colours, type, motion, components
ui/inkstone/  Inkstone's screens, shared by Android and desktop
feature/      screen logic, one module per area, tested in common code
data/         sources, library, downloads, backups, storage
core/         models, networking, database, security
```

## Contributing

Issues and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first. Requests
to add a source belong to the repository that hosts it, not to this app.

## Licence

Inkstone is free software under the [GNU General Public License v3.0](LICENSE). It is a fork of
Boundless Reader. Bundled fonts (Inter, IBM Plex Mono, Instrument Serif) are under the SIL Open Font
License, see `ui/ink/licenses`.
