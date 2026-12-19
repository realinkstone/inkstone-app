# Accounts

Status: sign in, profile, Unrestricted Content, Discord and library sync of saved titles are built. What is not is listed at the end.

## What exists in the Flutter app

- Email and password only, against the Boundless Server Supabase project (the same one boundless.moe uses). No OAuth, no magic link.
- Sign in takes an email or a username. A username is turned into an email by `POST https://boundless.moe/api/app/resolve-identifier` with `{"identifier"}`, answered `{"email"}`.
- The password grant carries an hCaptcha token. The captcha runs in a web view loaded with `https://boundless.moe` as its base URL.
- The session is stored in the Keychain or Keystore, never in plain preferences. An anonymous user is not a signed in user: only a user with a non empty email counts.
- The profile is `GET https://boundless.moe/api/app/me` with `Authorization: Bearer <access token>`, answered `{user, rank, discordLinked}`. The user has a role, tags, a name style and a Patreon tier.
- Sign out is best effort on the network and always clears the local session.

## Decisions

1. **GoTrue over the app's own transport, no Supabase SDK.** Four calls are needed: password grant, refresh grant, logout, and later the user. They are plain JSON over `HttpTransport`, so the code is shared by Android, iOS and macOS and is tested with `FakeHttpTransport`. The publishable key in the Flutter source is public by design.
2. **The session lives in `SecretStore`** (Keychain on Apple, Keystore sealed file on Android) under one key, as JSON. A value that cannot be read is no session, never a crash.
3. **One refresh at a time.** A mutex guards the refresh. A session within 60 seconds of expiry is refreshed before use. A refusal by the server (400 or 401) ends the session. A network failure keeps it, so a reader offline stays signed in.
4. **The captcha is a UI step.** The shared code never sees a web view: the page always shows the check first, a sheet that takes no drags (a puzzle is dragged), and its token goes out with the sign in event. A person solves it, nothing here tries to get around it.
5. **Signed in means real.** `AccountSession.isSignedIn` is true only for a user with an email who is not anonymous.
6. **Profile is separate from session.** The session is what the token proves; the profile is a cached `/me` answer shown on the page. A failed `/me` does not sign the reader out.

## Modules

- `data:account`: `AccountRepository` (state flow of `AccountState`: signed out, signing in, signed in), `GoTrueClient`, `SessionStore`, `ProfileApi`, models, Koin module.
- `feature:settings`, package `account`: `AccountViewModel`, `AccountUiState`, events (SignIn, SignOut, ClearError), exposed to Apple through `Screens`.
- Android: Account page in the Settings hub, sign in form, hCaptcha sheet, profile card. Apple: the same in SwiftUI with a WKWebView sheet.

## Tests

Every call is tested against `FakeHttpTransport`: the password grant body and headers, the captcha field, error messages from GoTrue, refresh before expiry, a refused refresh signing out, an offline refresh keeping the session, anonymous users, username resolution, `/me` parsing with missing fields, sign out clearing the store even when the network fails. The view model is tested with a fake repository.

## Built

- Slice 1: sign in with the human check, session in the secret store, refresh, profile, sign out (Android and Apple).
- The real `AccountGate`: the mature floor lifts for a signed in reader. The account module binds it over the signed out default
  of `contentModule`, so it must be listed after it. The session is restored at launch in both roots, so the gate is right before
  the Account page is ever opened.
- Unrestricted content: the code from the Discord bot's `/unrestricted-content` is redeemed on the Account page. The profile's
  `advancedContentUnlocked` is written to the content preferences through `AdvancedContentSink` and cleared when nobody is
  signed in, so the restricted floor follows the account and nothing else.
- Discord: link with a code (`/discord/link-code`) and unlink (`/discord/unlink`).
- Library sync of saved titles, over the library backup's export and merge: Push, Push (Replace Cloud), Pull (Merge), Pull
  (Replace This Device). A removal is recorded (migration 6, `libraryTombstoneEntity`) and a push retires it in the cloud; a pull
  removes a title another device retired only when the retirement is newer than the title, and takes the cloud's row for a title
  already here when it is newer. A pulled title carries the name and medium of its installed source. A replace first makes the other side hold what it needs, then retires cloud titles
  (a tombstone, `deleted_at`) or removes local ones, and is refused from an empty source. A failure stops before any removal.

- Shelves: a push sends every shelf (`categories`, keyed by id) and which title is filed on which (`library_category_memberships`); a
  pull creates the cloud's shelves here (matched by name) and files the pulled titles on them.
- History and progress: a push sends the history rows (`reading_history`) and the finished chapters (`reading_progress`, `completed`, no
  reading time); a pull merges the cloud's rows through the history backup's merge (newer wins, the cap applies) and folds each
  chapter's `time_read_ms` into the history row. Titles opened from a file on this device (`local`) never travel.
- Sign up through `POST /api/app/register` (with the check, two email opt ins, a message under each field, the confirm your email
  notice, and a session when the site hands one back), profile edit (`POST /api/app/me/profile`) and Delete Account
  (`DELETE /api/app/me` with the password again), on Android and Apple.

## Not built yet

- Retiring a deleted shelf, an unfiled title or a removed history row in the cloud (they do not travel yet), pushing reading time (the Flutter app adds deltas with the `increment_reading_time` RPC),
  statistics, the Wi-Fi only switch and the durable retry queue of the Flutter engine.
- Comment posting, votes, reactions, reports and moderation. boundless.moe blocks some networks on its comments routes, so those
  calls need a device on a clean network.
- Profile accent picker (the page edits the name and bio), Sign Out and Erase This Device (there is no sync queue to clear, so it would equal Sign Out).

## Windows

The Windows app draws the same holders (`AccountViewModel`, `CommentsViewModel`, `ModerationViewModel`) in `desktopApp`, packages `ui/account`,
`ui/comments` and `ui/moderation`. What is written again for the desktop is the edge of the platform:

- **The human check.** The site key is registered to `https://boundless.moe`, so a page of the app cannot host the checkbox, and the app has no
  embedded browser yet (ADR 0019, W4). `ChromiumHumanCheck` starts Microsoft Edge, or Chrome, in its app mode on `https://boundless.moe/robots.txt`
  with a throwaway profile and a DevTools port on the loopback, replaces the page with hCaptcha's own checkbox and reads the token the page keeps
  while a person ticks the box. Nothing solves or skips it. The password never goes near the browser. With no Edge or Chrome the dialog says so.
  An embedded browser replaces this behind the same `HumanCheck` seam.
- **Session.** `AccountStartup` reads the stored session at launch (the content rules need it before any page opens) and starts the automatic sync of
  read marks, which also runs whenever the window comes to the front. The secret store seals the session with DPAPI.
- **Links.** `ProtocolRegistration` registers `boundless://` under `HKCU\Software\Classes` when the app runs from its installed launcher, and a second
  launch hands the link to the running window (`SingleInstance`). No sign in flow returns through a link: the auth server has no external provider
  and the check is read from the page, so nothing waits for a callback.
- **Password reset** is the site's page (`/forgot-password`), because it runs its own check.
- **Public profiles.** No platform has a public profile page in the app. A link to one opens it on the site; the reader's own opens the Profile page.
- **Wi-Fi only sync** is stored, and holds a sync back only when a Windows connection probe is bound as `DownloadNetwork`.
