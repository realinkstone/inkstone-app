# The Inkstone name and icon

Inkstone's code is free software under the [GNU General Public License v3.0](LICENSE). You may read,
change, build and share it on the licence's terms. This page is about something the licence does not
hand out: the name **Inkstone**, the ink drop mark and the app icon.

## Official builds

Official builds are published only on this repository's
[Releases](https://github.com/realinkstone/inkstone-app/releases) page and linked from
[inkstone.web.app](https://inkstone.web.app).

**Inkstone for iPhone and iPad is coming soon to TestFlight and the App Store**, thanks to
[@realwuji](https://github.com/realwuji), a Boundless developer. Until it is out, Inkstone is on no
store. After that, the only official listing is the one linked from this repository and
[inkstone.web.app](https://inkstone.web.app). Any other listing that uses the Inkstone name or icon
is not ours. Please report it in an issue.

## What needs permission

Ask first, in an issue on this repository, before you:

- publish a build of Inkstone or of a fork on TestFlight, the App Store, Google Play, the Microsoft
  Store, the Mac App Store or any other store or beta service under the name Inkstone, with the
  Inkstone icon or mark, or under the app id `app.web.inkstone`
- run a listing, website or account that could make people think a build is the official app

## What you can do without asking

- Build Inkstone and install it on your own devices, including with your own Apple developer
  account for personal use.
- Share a fork under its own name and icon, and say it is based on Inkstone.
- Name Inkstone in articles, reviews, tutorials and comparisons.

## Making a fork

Before you share a fork, give it its own identity:

- a new name in the app and its store or release pages
- a new icon: replace `iosApp/Inkstone/Assets.xcassets/AppIcon.appiconset`, `desktopApp/mac/` and
  the Android launcher icons
- new app ids: `applicationId` in `androidApp/build.gradle.kts`, `bundleID` in
  `desktopApp/build.gradle.kts` and `PRODUCT_BUNDLE_IDENTIFIER` in `iosApp/project.yml`

## How this fits the licence

GPL v3 section 7 lets authors add two kinds of terms to their code: they may decline to grant rights
to their trade names and marks (7e), and they may require changed versions to be marked as different
from the original (7c). The terms on this page are made under that section for the code Inkstone's
authors wrote. They do not limit what the licence lets you do with the code itself.
