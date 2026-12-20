<p align="center">
  <img src="docs/assets/banner.png" alt="Inkstone: a free, open source manga, novel, anime and drama app for Android, macOS, Windows and Linux" width="100%">
</p>

<p align="center">
  <a href="https://github.com/realinkstone/inkstone-app/releases/latest"><img alt="Latest version" src="https://img.shields.io/github/v/release/realinkstone/inkstone-app?style=flat-square&label=latest&color=c8402f&labelColor=1a1712&cacheSeconds=1800"></a>
  <a href="https://github.com/realinkstone/inkstone-app/releases/latest"><img alt="Downloads" src="https://img.shields.io/github/downloads/realinkstone/inkstone-app/total?style=flat-square&label=downloads&color=3a332b&labelColor=1a1712&cacheSeconds=1800"></a>
  <img alt="Android" src="https://img.shields.io/badge/-Android-3a332b?style=flat-square&logo=android&logoColor=f8f3e7">
  <img alt="macOS" src="https://img.shields.io/badge/-macOS-3a332b?style=flat-square&logo=apple&logoColor=f8f3e7">
  <img alt="Windows" src="https://img.shields.io/badge/-Windows-3a332b?style=flat-square&logo=data:image/svg%2bxml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI+PHBhdGggZmlsbD0iI2Y4ZjNlNyIgZD0iTTMgNS41IDEwLjUgNC40djcuMUgzek0xMS41IDQuMyAyMSAzdjguNWgtOS41ek0zIDEyLjVoNy41djcuMUwzIDE4LjV6TTExLjUgMTIuNUgyMVYyMWwtOS41LTEuM3oiLz48L3N2Zz4=">
  <img alt="Linux" src="https://img.shields.io/badge/-Linux-3a332b?style=flat-square&logo=linux&logoColor=f8f3e7">
  <a href="LICENSE"><img alt="Licence: GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-3a332b?style=flat-square&labelColor=1a1712"></a>
  <a href="https://inkstone.web.app"><img alt="Website" src="https://img.shields.io/badge/website-inkstone.web.app-f8f3e7?style=flat-square&labelColor=1a1712"></a>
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
a DMG for macOS 14 and newer on Apple silicon (signed and notarised by Apple), an MSI or setup EXE
for Windows 10 and 11, a DEB for Linux, and an APK for Android 8.0 and newer.
The desktop app checks this page for a newer release and offers it, checked against the release's
`SHA256SUMS.txt`.

Inkstone for iPhone and iPad is coming soon to TestFlight and the App Store, thanks to
[@realwuji](https://github.com/realwuji), a Boundless developer. Until it is out, a listing there
that uses its name or icon is not ours; see [TRADEMARKS.md](TRADEMARKS.md).

## Getting started

1. Install Inkstone and open it.
2. Add a repository: paste its address under **Extensions**, or press **Add to Inkstone** on the
   repository's website. Community repositories are listed at
   [inkstone.web.app](https://inkstone.web.app).
3. Install the sources you want, then open **Browse**.

On the desktop, sites that need a real browser open in the Chrome or Edge already on your
computer. Where neither is installed, Inkstone downloads a Chromium component the first time it
needs one.

Inkstone does not include, endorse or host any content. What a source shows comes from the site it
reads. The app's Disclaimer, Copyright, Terms and Privacy pages are under **You**.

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

The name Inkstone, the ink drop mark and the app icon are not covered by that licence. Publishing a
build under them on TestFlight, the App Store or any other store needs permission, and a fork needs
its own name, icon and app ids. [TRADEMARKS.md](TRADEMARKS.md) has the details.
