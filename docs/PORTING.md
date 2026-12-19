# Porting map

How the Flutter app (`boundless-app`, `lib/`) maps onto this codebase, and what is done. The Flutter app stays the
reference for behavior until a slice is marked done here, and its tests describe what the Kotlin code must do.

## Rules for a port

1. Port behavior, not structure. The Flutter `screens`, `widgets`, `services` and `state` folders do not carry over;
   each feature is rebuilt in the layers of [ARCHITECTURE.md](../ARCHITECTURE.md).
2. Read the Dart tests first. Port them as `commonTest` tests, then write the Kotlin until they pass.
3. Domain types are plain Kotlin data classes in `core/model`. A Dart class that mixed wire format and domain
   (`RepoSourceListing.fromJson`) becomes a DTO in `data/*` plus a mapper.
4. Where the Dart code threw, the Kotlin code returns an `Outcome`. Where it crashed on bad input, the Kotlin code
   skips the bad item and keeps the rest.
5. Update the table below in the same change.

## Feature tracker

Progress is counted in features that work for the reader, not in lines. Each row is one feature; State is `done`
(works on every platform, tested), `partial` (works but not complete) or `todo`. `scripts/porting-progress.py` counts
the rows. Update the row in the same change that ships the feature.

| Area | Feature | State |
| --- | --- | --- |
| Foundation | Build system, convention plugins, formatting gate | done |
| Foundation | Dependency injection, error and result types | done |
| Foundation | Database with migrations, typed preferences | done |
| Foundation | Performance tooling: baseline profile, benchmarks, tracing | partial |
| Foundation | Liquid Glass design system (Apple) | done |
| Sources | Repository catalog: fetch, parse, filter, sort | done |
| Sources | Saved repositories | done |
| Sources | JavaScript engine per platform with host API | done |
| Sources | Source HTTP client: cache, allowlist, rate limit | done |
| Sources | Source state and settings stores | done |
| Sources | Secure storage: Android Keystore and Apple Keychain | done |
| Sources | Install, update and remove sources | done |
| Sources | Per-source settings screen | done |
| Sources | Cloudflare challenge and webview scripts | partial |
| Sources | Saved logins and security check sessions | partial |
| Sources | Security Checks page: status board, verify in the browser, keep sites verified | partial |
| Sources | Web view host per platform: Android WebView, WKWebView | partial |
| Sources | Image descrambling, locked chapters | done |
| Sources | Local sources: CBZ, CBR, EPUB, PDF, MOBI, text | done |
| Sources | Local EPUB import: a chapter per book chapter (contents, spine, headings), books picked together a title each | done |
| Sources | Local folders as sources (watched folders) | partial |
| Browse | Browse feeds per source | done |
| Browse | Search across sources | done |
| Library | Library: add, remove, covers, grid and list | done |
| Library | Categories, filters, sort | done |
| Library | Continue reading row | done |
| Library | Update checks and new chapter notifications | done |
| Library | Reading history | done |
| Library | Open Downloaded When Offline: the Library and History start on Downloaded with no connection | done |
| Library | Updates feed options: Updates Feed Limit, Group Updates by Date, Clear Updates Feed (with the New badges) | done |
| Library | Read marks and progress | done |
| Library | Card appearance: badge corners, progress style, tracker score, source and in library badges, extra card info, grid size | done |
| Library | Merge duplicates (same words, spine of linked sources, undo), find missing sources in the saved repositories | done |
| Library | Migrate a title to another source, health banner for missing sources | done |
| Series | Series page: details, chapter list, filters | done |
| Series | Chapter bookmarks: star a chapter, Bookmarked filter in the Library (no multi select star yet) | partial |
| Series | Edit Details (own display title, raised content rating) and custom covers (photo, camera, file; carried by Library Migration) | partial |
| Series | Volumes | partial |
| Series | Metadata from trackers and the About card | done |
| Series | Tracking links and sync | done |
| Series | Comments, reactions, spoiler protection | done |
| Reader | Comics: long strip | done |
| Reader | Comics: paged and right to left | done |
| Reader | Comics: dual page spread, split pages | done |
| Reader | Comics and novels: page curl (sheet turns and the spine turn of a spread) | done |
| Reader | Comics: zoom, taps, keys and gestures | done |
| Reader | Comics: image processing (crop, background, color filter, webtoon detection) | done |
| Reader | Reading settings: screens and quick sheet | done |
| Reader | Chapter navigation: buttons, pull, auto, infinite | done |
| Reader | Novels: scroll and paged reading | done |
| Reader | Novels: fonts, themes, notes, highlights, bookmarks | done |
| Reader | Novels: find in chapter, share as card | done |
| Reader | Novels: text replacement rules (find and replace as you read, per title and per source switches, import and export) | partial |
| Reader | Live translation of comic pages and novel chapters | partial |
| Reader | Upscaling pages and covers | partial |
| Reader | Smooth mouse wheel scrolling | done |
| Reader | Share a page | partial |
| Downloads | Download queue and offline reading | done |
| Downloads | Export to CBZ and EPUB | done |
| Backup | Backup and restore | done |
| Backup | Auto backup, iCloud snapshots and auto sync, Handoff | partial |
| Backup | Import from Mihon and Paperback | done |
| Backup | Import from the old React Native app | done |
| Account | Sign in, profile | done |
| Account | Library sync across devices | partial |
| Account | Comments, reports, moderation | done |
| Tracking | AniList, MyAnimeList, Kitsu, MangaBaka and the rest | partial |
| Platform | Home screen widgets (Apple) | partial |
| Platform | Notifications and reading reminders | partial |
| Platform | Discord Rich Presence (Mac) | partial |
| Platform | App updates: Sparkle on Mac, in-app on Android | partial |
| Platform | App lock, parental controls, source safety, incognito | done |
| Platform | Appearance: themes, icons, battery saver, cover panorama | done |
| Platform | Flutter look: tokens, Normal and Liquid Glass, Appearance page | done |
| Platform | Tab shell: layout editing, sidebar and drawer, back | done |
| Platform | Deep links and home screen shortcuts | done |
| Platform | Statistics, upcoming releases | done |
| Platform | Statistics options: Collect Reading Statistics, Period, Type, Time of Day, Estimated Reading Time Left (period and hours go by the last read time; no Sync Statistics) | partial |
| Platform | Tracker Library, Auto Link and Auto Update Status (see `design/tracker-library.md`): the reader's whole list at every tracker, links by a perfect title match, status by how far the reader is; adapter reads not checked against live accounts | partial |
| Platform | First run onboarding | done |
| Platform | Network: connection test, Wi-Fi only sync, treat as online | done |
| Platform | Settings search, error log, storage and reading cache | done |
| Platform | iPhone Duo support | partial |
| Platform | Push notifications (client) | partial |

## Name map

| Dart | Kotlin |
| --- | --- |
| `RepoSourceListing` | `SourceListing` |
| `SourceContentRating` (`safe`, `mature`, `restricted`) | `SourceContentRating` (`Safe`, `Mature`, `Restricted`) |
| `RepoException` | `AppError` inside `Outcome.Failure` |
| `fetchRepoSources` | `SourceCatalogRepository.fetchSources` |
| `visibleSourceListings`, `sortedSourceListings` | `List<SourceListing>.visible`, `.sortedForBrowsing` |
| `SettingsField` (one class, nullable fields) | sealed `SettingsField` with one type per kind |
| `InstalledExtension` | `InstalledSource` (the code is stored apart) |
| `InstalledSourceManga`, `InstalledSourceChapter`, `InstalledSourceChapterPages`, `InstalledSourceFeed` | `SourceManga`, `SourceChapter`, `ChapterContent`, `SourceFeed` |
| `SourceClient`, `InstalledSourceClient` | `SourceClient` interface, implemented over a loaded engine |
| `InstalledSourceRuntime` | `SourceRuntime` |
| `JsExtensionEngine` | `SourceEngine`, with the `App` functions as `HostChannelHandler`s |
| `SourceHttpClient`, `SourceRateLimiter` | `SourceHttpClient`, `RateLane` |
| `SourceStateStore` | `SourceStateStore`, one JSON object per source in the `SecretStore`, capped at 64 KB (Dart kept them in preferences, uncapped) |
| `ExtensionsStore` install, update, remove, settings | `SourceInstaller`, `InstalledSourceRepository`, `SourceSettingsRepository`; secure fields in the `SecretStore`; remove and clear return `Outcome`, secrets first |
| `ChallengeCoordinator` and the WebView overlays | shared coordinators plus the `WebViewHost` the UI implements, in `core/webview` |
| `ChallengeCoordinator.pending` | `ChallengeSolver.pendingOrigins` |
| `ChallengeSessionStore`, `SourceLoginScreen` | `ChallengeSessionStore` (SQLite, cookies in the `SecretStore`; save and forget return `Outcome`, `Storage` when the keystore refuses), `SourceSessions` for screens (`logIn`, `forget`, `forgetAll` fail with `Storage` the same way), `WebViewHost.captureLogin` and `WebViewHost.clearBrowserData` (what `clearSavedLoginsAndBrowserData` did to the web view) |
| `BrowserIdentity` | `WebViewHost.userAgent` |
| `SourceRateLimiter.isPaced`, `declaredInterval`, `pausedUntil`, `strikes` | `RateLaneStatus`, read through `RateLaneStatuses` |
| `SourceHttpClient.recycleConnections` | `HttpTransport.recycleConnections` |
| `hostMatchesPattern`, `isHostAllowed` | same names, in `core/model`, fed by `parseWebUrl` |
| `parseLockedChapterCountdown`, `splitLockedChapterTitle` | same names, in `core/model`. `chapterDisplayLabel` is not ported: each UI draws its own lock icon |
| `JsExtensionException`, `SourceHttpException` | `AppError.Source`, `Network`, `Challenge`, `Blocked`, `NotFound`, `Storage` |
| `LibraryItem` (a saved title) | `LibraryEntry` (everything stored), `LibraryRow` (what a card draws), `NewLibraryEntry` (what the series page hands over); keyed by `SeriesRef`, listed by `libraryKey` |
| `LibraryStore` | `LibraryRepository` (edits) and `LibraryPages` (lists), over migration 3; `noteChapterCount` is `ChapterCounts.observe` applied by `applyObservations` and `noteViewed` |
| `Category`, `CategoryStore` | `Category`, `CategoryRepository`; `sortMode` strings are `CategorySortMode.storedName`; `manualOrder` is `position` on a membership |
| `sortLibraryItems`, `applyLibraryFilters`, `matchesProgressFilter`, `selectContinueReading`, `sortSpecFor` | `LibraryOrdering`, `LibraryOrder.resolve`; the database answers the same questions with indexes |
| `unreadCountOf`, `readingProgressOf`, `isCompleted` | `LibraryStats`, kept in columns by `SeriesStats` |
| `ReadChaptersStore` | `ReadMarks` (`SqlReadMarks`); `markRead(countsTowardGoal: false)` is `ReadOrigin.Backfill` |
| `HistoryStore`, `HistoryEntry`, `shouldRecordHistory`, `IncognitoStore` | `ReadingHistory` and `ReadingRecorder`, `HistoryRecord`, `shouldRecordHistory`, `IncognitoSession` |
| `resolveChapter`, `computeResumeTarget`, `openTargetFor`, `shownProgressOf` | `ResumeResolver.resolve`, `resumeTarget`, `openTarget`, `shownProgress` |
| `groupHistoryByRecency`, `recencyBucket` | the grouping package of `feature/history` and `RecencyBucket` |
| `LibraryUpdateSweeper`, `checkLibraryForUpdates`, `runLibraryUpdateBackgroundCheck` | `LibraryUpdateRunner` (one use case; the trigger decides the rules) |
| `LibraryUpdatePreferencesStore`, `LibraryPreferencesStore`, `HistoryPreferencesStore` | `LibraryUpdatePreferences`, `LibraryPreferences`, `HistoryPreferences` over DataStore; the Library surface content actions are `LibraryContentPreferences`, which follows the Content settings page |
| `decideLibraryUpdateSkipReason`, `planLibraryUpdateNotifications` | the skip rules and `NewChaptersNotifications` in `feature/library`; `launchSweepDue` is `UpdateSchedule.launchDue` |
| `estimateReleaseCadence`, `ReleasePredictionStore` | `ReleaseCadence`, `releaseEstimateEntity` |
| `LibraryUpdateStatusStore` | `LibraryUpdateStatusStore` (one row) |
| `TabIconKind`, `kShellTabs`, `NavLayoutStore`, `normalizedTabOrder`, `visibleShellTabs`, `shellTabIndex` | `AppTab` (`settings` is More's stored name), `NavLayout` with `NavLayoutPreferences`, `ShellTabs` |
| `SidebarPreference`, `SidebarHintStore`, `kSidebarBreakpoint`, `sidebarAvailable`, `windowFitsSidebar` | `SidebarPreference` with `SidebarPreferences`, `SidebarLayout`, `ShellChrome` |
| `RootShell`, `MacRootShell`, `ShellNavigationScope` | `ShellViewModel` and its `ShellUiState.chrome`; each platform's `AppShell` draws it |
| the root `_BackGuard` and `_onBack` | `RootBackPolicy` |
| `TabSwitchRequests`, `shortcutTabsFor`, `initQuickActions` | `TabSwitchRequests`, `ShellTabs.shortcutTabs`, the shortcut publisher of each shell |
| `handleDeepLink`, `DeepLinkEffects`, `initDeepLinks` | `AppLinkParser`, `LinkRouter`, `AppLinkRequests`, performed by `ShellViewModel` |
| `continueReadingTarget`, `continueReadingEntries`, `updatedLibraryItems`, `QuickOpenSections` | `ContinueReading.target`, `.entries`, `.updatedTitles`; the Mac sections in `ShellUiState.quickOpen` |
| `SettingsScreen` rows (the More tab), `NavigationScreen` | `SettingsRow` and `SettingsDestination`, `NavigationSettingsViewModel` |
| `SearchScreen`, `matchesSearchQuery`, `sourcesToSearch`, `SearchPreferencesStore`, `SearchHistoryStore`, `librarySuggestions` | `SearchViewModel`, `SearchMatching.matches`, `SearchSettings.sourcesToSearch`, `SearchPreferences`, `SearchHistory` with `RecentSearches`, `SearchMatching.suggestions` |
| `InstalledSourceReaderScreen`, `InstalledSourceProseReaderScreen` | `ReaderViewModel`, one holder for both kinds (`ReaderUiState.kind`) with six controllers behind it; the screens are the platform renderers (ADR 0016, 0017) |
| `ComicReaderSettings`, `NovelReaderSettings`, `ReadingPreferencesStore` | `ComicReaderSettings`, `NovelReaderSettings`, `ReaderSettings` with `ReaderPreferences`; one stored document with the Flutter key `reading_preferences_store_v1` |
| `ReaderTapGrid`, `tap_zone_navigation.dart` | `ReaderTapGrid`, `TapZoneMap` |
| `ChapterNavigationSettings`, `_stepChapter`, `_stepTarget` | `ChapterNavigationSettings`, `ChapterNavigator`, `ChapterTransitions` |
| `ReaderChapterList` | `ReaderChapterList` with `ReaderChapterOptions` |
| `LongStripOffsets` | `StripGeometry` |
| `PreloadGate` | `PreloadGate` with the `PageWarmer`, `NetworkClassSource` and `ReaderDevice` seams |
| `BorderCropScanner`, `PageColorFilter`, `WebtoonDetector`, the background sampler | `BorderCrop`, `PageColorFilter`, `WebtoonDetection`, `PageBackgroundSample` over a `PixelGrid`; tiling is `PageDecoding` |
| `ReaderStatusService`, `ReadingClock`, `reader_progress_cadence.dart` | `BatteryProbe`, `ReadingClock`, `ProgressCadence` and `ProgressTracker` |
| `EinkRefresh` | `EinkRefresh`, `FlashCounter` |
| `ReaderFloatingButton`, `ReaderKeyDirection`, `reader_keyboard_shortcuts.dart` | `ReaderFloatingButton`, `resolveKeyForward`, `ReaderKeyMap` |
| `prose_pagination.dart`, `prose_find.dart`, `prose_decorations.dart`, `prose_indent.dart` | `ProsePagination`, `ProseFind`, `ProseDecorations`, `ProseText.indentParagraphs`; positions are `ProseAnchor` and progress is `ProseDocument.fractionOf` |
| `NovelMarksStore`, `novel_marks_anchor.dart` | `NovelMarks` (`SqlNovelMarks`, migration 4), `MarkAnchors` |
| `ReaderV4Chrome`, `ReaderNavCapsule`, `ReaderProgressScrubber`, `ReaderInfoBar`, `ReaderStatusFooter` | the native chrome of each platform over `ReaderUiState`; the label rules are `ReaderLabels` |
| `ReaderChapterSheet`, `ReaderPagesGrid`, the page thumbnail options of `ChapterListPreferencesStore` | `ChapterSheetState` with its Pages tab and `SheetsController`; `ChapterListSettings.pageThumbSize` and `pageThumbAspect`; the sheets are native |
| `arrangeMarks`, `novel_marks_sheet.dart` | `MarksArrangement` and `ReaderSheet.Marks`; the sheet is native |
| `NovelExcerptCard`, `excerptQuote`, `NovelExcerptSheet` | `ExcerptCard` (the text and size rules), `ShareCardRequest` and `ReaderSheet.ShareCard`; the editor and the drawing are native |
| `ReadingSettingDefs`, `ReadingSettingsScreen`, `ReaderQuickSettingsSheet` | `SettingRow` tables (`ComicSpecs`, `NovelSpecs`) in `ReadingSettingsViewModel`; the pages and the sheet are native |
| `AppTheme`, `AppThemeStore` (`app_theme_store_v1`) | `AppearanceSettings` over `AppearancePreferences`, the `AppThemeBlob` adapter for a backup (fields Kotlin does not map ride in `RetainedBlobs`), and `LookService` with `LookEnvironmentHub`, which resolve them with the OS state into the `ResolvedLook` both UIs draw with |
| `AccentTheme`, the accent list, `systemAccentSeed` | `AccentPalette`, `AccentPalettes` (the old `cosmicOrange` id reads as `nova`; `materialYou` stays the stored Wallpaper id) |
| `PanelTokens`, `PanelTheme`, `PanelTextStyles` | `SurfaceTokens` (Dark, AMOLED, Light) and `PanelType` in `core/model`; `PanelTheme` on Android and `Look` with `PanelFont` on Apple are built once from the look |
| `ChromeFinish` | `ChromeFinish` (what the reader chose: Normal or Liquid Glass) and `GlassTier` (what is drawn: `Flat`, `Painted`, `Real`), decided by `LookResolver` |
| `PanelCard`, `GlassSurface`, `SettingsRow` | the look aware kit of the same names: `androidApp/.../ui/panel` and `apple/Shared/Sources/DesignSystem/Panel` (`GlassSurface` is `panelSurface(.card)` on Apple); the full map is section 5 of [design/flutter-look.md](design/flutter-look.md) |

## Rows that wait for a device check (2026-10-23)

Everything above is built on every platform and covered by the JVM, Android unit, Kotlin Native and Apple suites. A row stays
`partial` while something in it has not been seen working on a real device or site:

- **Cloudflare challenge, saved logins, Security Checks page, web view host**: the hosts, the status board and the page are
  written and tested against fakes. Clearing a real Cloudflare check in each host, and a login, is still to be tried.
- **Local folders as sources**: the scanner and both folder backends are tested against fakes; adding, scanning, rescanning and
  reconnecting a real folder has not been run on a phone, a Mac or an iPhone.
- **Page curl**: seen working on the Honor (Android 14). The Metal shader compiles on the simulator; a finger on an iPhone and a
  trackpad on a Mac have not been tried. Spine and spread curls are not built.
- **Live translation**: needs a device run with real packs on Android and iOS 18; gaps in design/translation.md.
- **iCloud snapshots, auto sync and Handoff**: need the iCloud container capability on the App ID and two devices.
- **Widgets, Discord Rich Presence, app updates, notifications**: written, waiting for a device run (widgets need the App Groups
  capability on the portal).
- **Library sync, trackers**: a few gaps listed in the parity notes (reading time push, shelf tombstones, MangaUpdates direct).

- **Merge duplicates and linked sources, volumes**: built on both platforms and covered by unit tests; not yet run by hand on the
  Honor or an iPhone.
- **Page and cover upscaling**: Real-ESRGAN anime x2 through LiteRT (Android) and Core ML (Apple), tiling and cache tested; the
  speed gate and the output on a phone have not been run yet.
- **iPhone Duo**: the cover display (466 x 678 points, 84 point strip on the right) is checked on the iOS 27.1 simulator: tab
  pages stop at the strip, onboarding takes the window insets, the reader chrome stays in the safe width. The expanded display
  is not in the simulator; the shell and the reader follow the window width (`WindowClass`, tested), but it has not been seen.
- **Push notifications**: the shared client (opt-in preference, `device_tokens` registration through the signed in account,
  `PushRegistration`, the page switch) is tested, Android has Firebase Messaging, and iPhone and iPad have it through the
  Firebase package (`SwiftPush`). It starts Firebase with the Flutter project's own options, so a message only reaches a build
  whose id is `moe.boundless` (the Flutter apps' registration). Checked on the Duo simulator up to getting a token; no message
  has been delivered yet. Owner side: the APNs auth key (Key ID 22VQ7J25RV, file in `~/.boundless-keys`) uploaded to Firebase for
  development and production. The `FCM_SERVICE_ACCOUNT_JSON` secret is already set in Supabase. Mac has no push.

The designs behind each slice are in [design/](design/).
