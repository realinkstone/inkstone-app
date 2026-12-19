# Security: App Lock, Parental Controls, Source Safety

The three locks of the Flutter app, ported once for Android and Apple. This page records the shape, so a later slice does not have to
rediscover it.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| Lockout ladder, `AppLockSettings`, `ScreenshotPolicy` | `core/model/security` | pure rules, no IO |
| `PinVault` | `core/security` | salted SHA-256 of a PIN in the `SecretStore`, keys `app_lock_pin_hash_v1` and so on, same as Flutter |
| `SecureRandomBytes` | `core/security` | the salt and the OAuth/PKCE randomness, bound by each platform |
| `AppLockPreferences`, `LockoutStore`, `AppLockBlob` | `core/preferences` | the settings and the lockout state; the backup blob `app_lock_store_v1` |
| `PinGuard`, `PinEntry`, `AppLockGate`, view models | `feature/security` | the state machines; `DeviceAuth` is the seam each platform fills |
| `AndroidDeviceAuth`, `LockOverlay`, pages | `androidApp/.../security`, `settings/applock` | platform `BiometricPrompt`, the overlay, the App Lock page |
| `AppleDeviceAuth`, `LockOverlay.swift`, pages | `shared/appleMain`, `apple/.../Features/Security` | LocalAuthentication, the overlay, the page |

## Rules that are easy to break

- A PIN is a credential: hash and salt live in the secret store, never in preferences or a backup. A backup carries the switches
  (`BlobSanitizer` forces them off when the device has no PIN and the blob does not ask for a new one) and never a lockout.
- The lockout (5 wrong PINs: 30 s, then 1 min, 5 min, 15 min, 30 min) is stored, so quitting the app does not reset it. A guess during
  a lockout is refused before the PIN is read.
- The gate starts covered. Until the stored settings are read the overlay is up, so a locked app never shows a frame of its content.
- A PIN with no saved settings is from an earlier install (the Keychain outlives an uninstall) and is cleared at launch.
- Android's system sheet pauses the activity, so a pause counts as leaving only while no authentication is in flight.
- With a lock on and no PIN record to check, the only way in is Reset App Lock (a biometric success does the same): the lock turns off.

## Parental Controls

- The settings (reading hours, blocklist) are in `ParentalControlsPreferences`; the PIN is a second `PinVault` under the namespace
  `parental_controls`, with its own lockout. `ParentalSession` holds the unlock for the run of the app and is never stored.
- The rules reach every screen through `ContentRules`: it carries the blocklist and `readingHoursOpen`. `ContentAccess` re-reads the
  window at each edge of it (one delay to the next edge, not a poll), and the limits and the window arrive as one value, so a change
  of the hours never reaches a screen with the old window.
- A keyword that matches a title's genres hides it outright (`ContentRules.actionFor(..., genres)`), below every floor and setting. It
  is applied where the genres are at hand: Browse and Search results, the Library grid and its opener, the series page, the reader,
  History reopen and the shell's resume. A History row or a Continue row has no genres, so it is judged when the title is opened.
- Every chapter open comes through `ReaderOpener`, so the reading window and the keywords hold there for every entry point. Browse
  and Search show a closed state outside the window (`ReadingHoursGate`).

## Source Safety

- `TitleSafety` (Safe, Mature, Restricted) is the strictest of the declared rating, the effective rating of the title's source (the
  reader's override included) and whether a Parental Controls keyword flags its genres. `SafetyLens` answers "does this surface hide a
  title known only by source id, rating and genres" for the Library, History, the Updates feed and notifications, and is equal for two
  lenses that see alike, so a change that moves no decision costs no refresh.
- Library hide and hidden sources remove a title from the grid and its counts and from the extra tabs, and never block opening it from
  Browse or History (`LibraryGate.hiddenFromShelf`, unlike the content Hide). History and Continue and the Updates feed use their own
  level. Update Notifications maps to the existing blurred notification (counted, never named, secret), and a title the Library hides sends none.
- Incognito: `IncognitoSession` now carries leases (a hold for one reading) and the answers to the Ask question for the launch. The
  reader decides at open, before the history row and the reading clock start: Never or a safe title does nothing, Always takes a lease,
  Ask shows the question on the reader (`ReaderUiState.incognitoAsk`) and waits. A dismissal closes the reader. Switching incognito off
  while a lease is held opts that reading out. `OpenReaderSafety` holds the safety of the open readers for the Android screenshot policy.
- "Pause Tracker and Cloud Progress" holds the finish of a chapter read in incognito back from the account and the trackers (the
  reader's `ProgressWriter`), and any push through `TrackingService` (`IncognitoPushPause`). A push held back is not retried later.
- Only the surfaces this app has are listed on the page: Update Notifications, History and Continue, Updates Feed. Discord presence and
  the home screen widget have levels in the settings, which a backup carries, and join the page when those features exist.
- A History row or a Continue row has no genres, so a title that only a keyword flags is judged when it is opened, not in the list.

## Deviations from Flutter

- The Android biometric name is "Biometrics", not "Face ID".
- Reset Parental Controls from the locked page asks the device passcode first. Flutter resets after a confirmation alone, which lets
  anyone holding the phone clear the controls.
- The "Use biometric" row and button appear only when the device has a biometric to ask.
- There is no `TitleSafetyIndex` (the device-local memory of titles that resolved to Mature through genre rules), because genre rules
  of the Content settings are not ported yet. A rating on a record and the rating of the source decide the outward surfaces.
