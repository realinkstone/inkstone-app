package moe.boundless.kmp.navigation

import kotlinx.serialization.Serializable
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.reader.settings.ReadingSettingsKind

/*
 * The routes of the one NavHost (ADR 0015). A route is named for where it goes and ends in Dest, so it never clashes with the
 * screen composable of the same name (SeriesRoute draws SeriesDest). TabsDest is the start destination and never leaves the back
 * stack: every other route is a sibling pushed over it and covers the bar and the sidebar. The argument routes are plain data: the
 * screens get their state holders through Koin with these arguments as parameters, which survives process death.
 */

/** The tab scaffold: the five tabs with their bar or sidebar. The one start destination, never popped. */
@Serializable
internal data object TabsDest

/** One source's browse screen. */
@Serializable
internal data class SourceBrowseDest(
    val sourceId: String,
)

/** The full merged catalogue, opened sorted by [order] (a `CatalogOrder` name) and filtered by [tag] (blank for none). */
@Serializable
internal data class CatalogueGridDest(
    val order: String,
    val tag: String = "",
)

/** A title's page. The two ids are the parts of a [SeriesRef], flattened because a route argument is a primitive. */
@Serializable
internal data class SeriesDest(
    val sourceId: String,
    val mangaId: String,
)

/**
 * The migration page: [titleKeys] are the library keys of the titles, one per line, because a route argument is a primitive, and
 * [targetId] is the source they move to.
 */
@Serializable
internal data class MigrationDest(
    val titleKeys: String,
    val targetId: String,
    /** Narrow the titles to the ones the target plainly replaces, when any are (the Library health banner). */
    val matchTarget: Boolean = false,
)

/** Manage Categories, opened from the Library menu. */
@Serializable
internal data object CategoriesDest

/** The sources the Library lacks and what the saved repositories offer for them, opened from the Library banner. */
@Serializable
internal data object MissingSourcesDest

/** Merge Duplicates, opened from the Library menu. */
@Serializable
internal data object MergeDuplicatesDest

/** The Library Updates page, opened from the Library menu and from the More hub. */
@Serializable
internal data object LibraryUpdatesDest

/** The Sources page: installed sources and repositories. [prefillRepoUrl] fills the add field when a link carried an address. */
@Serializable
internal data class SourcesDest(
    val prefillRepoUrl: String? = null,
)

/** The catalog of the repository at [url]. */
@Serializable
internal data class RepoCatalogDest(
    val url: String,
)

/** The settings of one installed source. */
@Serializable
internal data class SourceSettingsDest(
    val sourceId: String,
)

/** The Navigation page: the tabs, their order and the switches around them. */
@Serializable
internal data object NavigationSettingsDest

/** The Appearance page: accent, display, UI theme and font, opened from the More hub. */
@Serializable
internal data object AppearanceDest

/** The Content page: how a title of each rating is shown, opened from the More hub. */
@Serializable
internal data object ContentSettingsDest

/** The Source Preferences page: updating sources on launch and clearing saved logins, opened from the More hub. */
@Serializable
internal data object SourcePreferencesDest

/** The Account Sync page: pushing and pulling the library with boundless.moe, opened from the Sync group of the More hub. */
@Serializable
internal data object AccountSyncDest

/** The Leaderboards page: the Discord, chapters, reading time and streak boards of boundless.moe, opened from the Stats tab. */
@Serializable
internal data object LeaderboardDest

/** The Profile page: signing in to boundless.moe and the reader's own profile, opened from the card at the top of the More hub. */
@Serializable
internal data object ProfileDest

/** The Updates page: the titles that gained chapters. Pushed by the Settings row and by a link; the tab is the same screen. */
@Serializable
internal data object UpdatesDest

/** The Upcoming page: when the next chapters are due. Pushed by the Settings row and by a link; the tab is the same screen. */
@Serializable
internal data object UpcomingDest

/** The Upcoming settings page: what the Upcoming tab predicts and leaves out. */
@Serializable
internal data object UpcomingSettingsDest

/** The Stats page: time read, streaks and habits. Pushed by the Settings row and by a link; the tab is the same screen. */
@Serializable
internal data object StatsDest

/** The Downloads page: settings, storage and the downloaded titles, opened from the More hub and by the downloads notification. */
@Serializable
internal data object DownloadsDest

/** The Download Queue page, opened from the Downloads page. */
@Serializable
internal data object DownloadQueueDest

/** The Tracking page: the trackers the reader connects, opened from the More hub. */
@Serializable
internal data object TrackingDest

/** The Tracker Library page: the reader's whole list at one tracker, opened from the Tracking page. */
@Serializable
internal data class TrackerLibraryDest(
    val tracker: String,
)

/** The Local Files page: the titles imported from files, and importing more, opened from the More hub. */
@Serializable
internal data object LocalFilesDest

/** The Servers page: the servers the reader hosts and reads from, opened from the More hub. */
@Serializable
internal data object ServersDest

/** The Storage page: what the app keeps by kind and the Reading Cache limit, opened from the Local Files page. */
@Serializable
internal data object StorageDest

/** The Notifications page: push notifications and the two reading reminders, opened from the More hub. */
@Serializable
internal data object NotificationsDest

/** The Permissions page: what the system lets the app do, with the way to allow it, opened from the More hub. */
@Serializable
internal data object PermissionsDest

/** The Library Cards page: how Library titles are laid out and what a card says about progress, opened from Appearance. */
@Serializable
internal data object LibraryCardsDest

/** The Card Badges page: which badges a cover carries and where each sits, opened from Appearance. */
@Serializable
internal data object CardBadgesDest

/** The Series Page page: the cover banner behind a title's Info page, the synopsis and which page a title opens on, opened from Appearance. */
@Serializable
internal data object SeriesPageDest

/** The Network page: the connection test and Sync Only on Wi-Fi, opened from the More hub. */
@Serializable
internal data object NetworkDest

/** The Live Translation page: the languages, the packs on the device and the saved translations, opened from the More hub. */
@Serializable
internal data object TranslationDest

/** The Text Replacement page: find and replace rules for novel text, opened from the Novels reading settings and from the reader's sheet. */
@Serializable
internal data object TextReplaceDest

/** The Download Location page: where saved chapters are kept, opened from the Downloads page. */
@Serializable
internal data object DownloadsFolderDest

/** The Google Drive backup page: sign in, back up now and restore, opened from the More hub. */
@Serializable
internal data object DriveBackupDest

/** The Text to Speech page: the voice, speed, pauses and what is read, opened from the More hub. */
@Serializable
internal data object TextToSpeechDest

/** The Background page: library artwork behind the glass, opened from Appearance. */
@Serializable
internal data object BackgroundDest

/** The Cover Panorama page: a large softly blurred cover behind series pages that can drift, opened from Appearance. */
@Serializable
internal data object CoverPanoramaDest

/** The Search Settings page, opened from the More hub: find a setting by name and go to its page. */
@Serializable
internal data object SettingsSearchDest

/** The Languages page: the language of the app's own words, opened from the More hub. */
@Serializable
internal data object LanguageDest

/** The Error Log page: the problems the app recorded, to share with support, opened from the More hub. */
@Serializable
internal data object ErrorLogDest

/** The Source Safety page: what the outward surfaces and the Library hide, and incognito, opened from the More hub. */
@Serializable
internal data object SourceSafetyDest

/** The Parental Controls page: reading hours and the genre blocklist behind a PIN, opened from the More hub. */
@Serializable
internal data object ParentalControlsDest

/** The App Lock page: the lock and its PIN, opened from the More hub. */
@Serializable
internal data object AppLockDest

/** The Backup and Restore page, opened from the More hub. */
@Serializable
internal data object BackupDest

/** The creator's moderation panel, opened from the Account page. */
@Serializable
internal data object ModerationDest

/**
 * The reader of one chapter. The three ids are the parts of a [ChapterRef], flattened because a route argument is a primitive.
 * The chapter stepped to is kept apart, in the entry's saved state, so this route always names the chapter the reader opened on.
 */
@Serializable
internal data class ReaderDest(
    val sourceId: String,
    val mangaId: String,
    val chapterId: String,
)

/**
 * The Reading settings page, pushed over the tabs or over a reader. [kind] is the name of a [ReadingSettingsKind], a string
 * because it must survive the route round trip on every device; an unknown name reads as Comics.
 */
@Serializable
internal data class ReadingSettingsDest(
    val kind: String = ReadingSettingsKind.Comics.name,
)

/** The comments of a title, opened from a chapter: the reader's Comments button pushes this over the reader. */
@Serializable
internal data class CommentsDest(
    val sourceId: String,
    val mangaId: String,
    val chapterId: String,
)

/** The comments of the thread a shared link names, `boundless.moe/series/THREAD`, read by its id alone. */
@Serializable
internal data class ThreadCommentsDest(
    val threadId: String,
)

/** The comments page of [chapter]. */
internal fun ChapterRef.toCommentsDest(): CommentsDest =
    CommentsDest(sourceId = series.sourceId, mangaId = series.mangaId, chapterId = chapterId)

/** The chapter whose comments the page shows. */
internal fun CommentsDest.toRef(): ChapterRef =
    ChapterRef(series = SeriesRef(sourceId = sourceId, mangaId = mangaId), chapterId = chapterId)

/** The route that opens the page of this title. */
internal fun SeriesRef.toDest(): SeriesDest = SeriesDest(sourceId = sourceId, mangaId = mangaId)

/** The title this route opens. */
internal fun SeriesDest.toRef(): SeriesRef = SeriesRef(sourceId = sourceId, mangaId = mangaId)

/** The route that opens the reader on this chapter. */
internal fun ChapterRef.toDest(): ReaderDest = ReaderDest(sourceId = series.sourceId, mangaId = series.mangaId, chapterId = chapterId)

/** The chapter this route opens the reader on. */
internal fun ReaderDest.toRef(): ChapterRef = ChapterRef(series = SeriesRef(sourceId = sourceId, mangaId = mangaId), chapterId = chapterId)

/** The route that opens the Reading settings page on this kind. */
internal fun ReadingSettingsKind.toDest(): ReadingSettingsDest = ReadingSettingsDest(kind = name)

/** The kind this route opens on: Comics for a name no kind has. */
internal fun ReadingSettingsDest.toKind(): ReadingSettingsKind =
    ReadingSettingsKind.entries.firstOrNull { it.name == kind } ?: ReadingSettingsKind.Comics
