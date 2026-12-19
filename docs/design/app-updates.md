# App updates

## Android and the App Store Mac build
About, Check for Updates asks `api.github.com/repos/BoundlessReader/Boundless/releases/latest` for the newest release
(`GithubReleaseChecker`, the Flutter `GithubUpdateChecker`). A tag loses `release-` and `v`; the first three dot parts compare as
numbers (`ReleaseVersions.isNewer`); a part that is not a number reads 0. The answer is Available (with the release page), Up to date or
Failed. `UpdateCenter` is a process wide single: the launch check and the check the reader asks for both land in it, so the banner and the
row agree. `AppUpdatesViewModel` is the state holder both screens use (named so to not clash with the Updates tab's).

- Android: a banner card over the top of the tabs (not over a pushed page, never the reader) names the release, has an Update button
  (below), and is dismissed for that version only (`UpdatePreferences.dismissedVersion`); the About row keeps showing "3.5.0 available"
  either way and answers a check in an alert, with the same Update button.
- iOS: nothing, the App Store updates the app.
- Mac App Store build: the About row only. It cannot run Sparkle (an unsandboxed updater is rejected).

## Mac direct download build
`apple/direct/project.yml` is a separate XcodeGen project, `BoundlessMacDirect`, with the Sparkle package, the sandbox off and
`SUFeedURL` / `SUPublicEDKey` in its Info.plist (the same feed and key as the Flutter app). It is separate so the package is only fetched
when this project is generated. `scripts/build-mac-direct.sh` generates and builds Release. `MacUpdater` starts Sparkle at launch when it
is linked and the app is not sandboxed, asks for a silent check, and the app menu gets Check for Updates under About; the About row
opens Sparkle's window instead of asking GitHub. Signing, notarizing, the dmg and the appcast item stay the owner's steps (see the Flutter
`scripts/build_macos_direct.sh`).

## Android: getting the update without a browser
`AppInstaller` (androidApp, `appupdate`). Play does not allow an app to install its own update, so the two builds differ:
- **GitHub APK build** (`:androidApp:assembleReleaseDirect`, the `releaseDirect` build type, `BuildConfig.SELF_UPDATE`): reads the release's
  assets (`UpdateInfo.assets`), picks the APK for the phone's processor (arm64, arm32, x86_64, else universal), downloads it with progress,
  checks it against the release's `SHA256SUMS.txt` (fails if the file or the line is missing), and hands it to `PackageInstaller`; the
  system asks the reader to confirm. The first time, the reader must allow Boundless to install apps (the page opens; Update again
  carries on). Its manifest overlay (`src/releaseDirect`) holds `REQUEST_INSTALL_PACKAGES` and the result receiver. The update has to be
  signed with the same key as the installed app, which the upload key signed APKs are.
- **Play build** (the plain `release` build, the AAB): no install permission. Update opens the Play listing (`market://`, then the https
  page) where the reader presses Update. The banner comes from the GitHub release check, so it can show before Play has the new version.

`scripts/make_apks.sh` (Boundless-Release-Scripts) now takes the `releaseDirect` APK; the AAB still comes from `bundleRelease`.

## Not done
- The feed is the Flutter app's; Sparkle will not update the Flutter app into this one (another bundle id), so the first KMP install is
  manual and a KMP appcast item must carry the KMP version.
