package moe.boundless.data.backup.importers.mihon

import moe.boundless.core.model.backup.TrackerNames

/**
 * The field numbers of Mihon's `eu.kanade.tachiyomi.data.backup.models` (Backup, BackupManga, BackupChapter,
 * BackupCategory, BackupSource, BackupHistory, BackupTracking), and the few tables the converter reads them through. Each
 * default follows Mihon's own: a field at its default is left out of the file.
 */
internal object MihonSchema {
    /** The `importSource` of a converted file and the name of the app. */
    const val APP_NAME: String = "Mihon"

    /** The prefix of the source id a title is filed under; no installed source has it. */
    const val SOURCE_PREFIX: String = "mihon-"

    /** The label of a source the backup's source list does not name. */
    const val UNKNOWN_SOURCE_LABEL: String = "Mihon source"

    /** The subtitle of a history row whose chapter the backup no longer lists. */
    const val UNKNOWN_CHAPTER_LABEL: String = "Chapter"

    /** The id prefix of the shelves made from the file's categories. */
    const val CATEGORY_ID_PREFIX: String = "mihon-category-"

    /** The most bytes one manga message may take. A larger one is counted unreadable, never held. */
    const val MAX_MESSAGE_BYTES: Long = 32L * 1024 * 1024

    /** Mihon's id for its Local source, which has no extension to open a title with. */
    const val LOCAL_SOURCE_ID: Long = 0L

    // Backup.
    const val BACKUP_MANGA: Int = 1
    const val BACKUP_CATEGORIES: Int = 2
    const val BACKUP_SOURCES: Int = 101
    const val BACKUP_PREFERENCES: Int = 104
    const val BACKUP_SOURCE_PREFERENCES: Int = 105
    const val BACKUP_EXTENSION_REPOS: Int = 106

    // BackupManga.
    const val MANGA_SOURCE: Int = 1
    const val MANGA_URL: Int = 2
    const val MANGA_TITLE: Int = 3
    const val MANGA_ARTIST: Int = 4
    const val MANGA_AUTHOR: Int = 5
    const val MANGA_GENRES: Int = 7
    const val MANGA_STATUS: Int = 8
    const val MANGA_THUMBNAIL: Int = 9
    const val MANGA_DATE_ADDED: Int = 13
    const val MANGA_CHAPTERS: Int = 16
    const val MANGA_CATEGORIES: Int = 17
    const val MANGA_TRACKING: Int = 18
    const val MANGA_FAVORITE: Int = 100
    const val MANGA_HISTORY: Int = 104

    // BackupChapter.
    const val CHAPTER_URL: Int = 1
    const val CHAPTER_NAME: Int = 2
    const val CHAPTER_READ: Int = 4
    const val CHAPTER_BOOKMARK: Int = 5
    const val CHAPTER_LAST_PAGE: Int = 6
    const val CHAPTER_NUMBER: Int = 9

    // BackupHistory.
    const val HISTORY_URL: Int = 1
    const val HISTORY_LAST_READ: Int = 2
    const val HISTORY_DURATION: Int = 3

    // BackupTracking. The `mediaId` in field 100 replaced the int32 `mediaIdInt` in field 3.
    const val TRACK_SYNC: Int = 1
    const val TRACK_MEDIA_ID_LEGACY: Int = 3
    const val TRACK_MEDIA_ID: Int = 100

    // BackupCategory.
    const val CATEGORY_NAME: Int = 1
    const val CATEGORY_ORDER: Int = 2

    // BackupSource.
    const val SOURCE_NAME: Int = 1
    const val SOURCE_ID: Int = 2

    /** The latest time a Dart `DateTime`, and so a Flutter file, can hold. A later one is no time at all. */
    const val MAX_TIME_MILLIS: Long = 8_640_000_000_000_000L

    /** Mihon's tracker ids (`TrackerManager`) by this app's tracker names. Komga, Kavita, Suwayomi and MangaDex's list track a server this app has no tracker for. */
    val trackers: Map<Long, String> =
        mapOf(
            1L to TrackerNames.MAL,
            2L to TrackerNames.ANILIST,
            3L to TrackerNames.KITSU,
            4L to TrackerNames.SHIKIMORI,
            5L to TrackerNames.BANGUMI,
            7L to TrackerNames.MANGAUPDATES,
        )

    /**
     * Mihon's `SManga` status ints this app knows by name. Licensed (3) says nothing about whether it is still coming, so it
     * stays unknown.
     */
    fun statusName(status: Long): String? =
        when (status) {
            1L -> "Ongoing"
            2L, 4L -> "Completed"
            5L -> "Cancelled"
            6L -> "Hiatus"
            else -> null
        }

    /** Where Mihon source [sourceId] (a 64 bit Tachiyomi source id) is filed. */
    fun extensionId(sourceId: Long): String = "$SOURCE_PREFIX$sourceId"
}
