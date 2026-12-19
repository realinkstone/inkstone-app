package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind

internal class DataStoreLibraryPreferences(
    private val store: DataStore<Preferences>,
) : LibraryPreferences {
    // Other keys share this file, so without this an unrelated write would refresh the Library.
    override val settings: Flow<LibrarySettings> = store.data.map { it.toLibrarySettings() }.distinctUntilChanged()

    override suspend fun update(change: (LibrarySettings) -> LibrarySettings) {
        // The change is applied to the value read inside the edit, so two writers of different fields cannot lose each other's.
        store.edit { preferences ->
            val current = preferences.toLibrarySettings()
            preferences.writeChanges(current, change(current))
        }
    }

    private fun Preferences.toLibrarySettings(): LibrarySettings {
        val defaults = LibrarySettings()
        val stored = StoredValues(this)
        return LibrarySettings(
            sort =
                LibrarySort(
                    key = stored.enum(SORT_KEY, LibrarySortKey.entries, defaults.sort.key),
                    descending = stored.flag(SORT_DESC, defaults.sort.descending),
                ),
            displayMode = stored.enum(DISPLAY_MODE, LibraryDisplayMode.entries, defaults.displayMode),
            density = stored.enum(DENSITY, LibraryGridDensity.entries, defaults.density),
            badges =
                LibraryBadges(
                    contentRating = stored.flag(BADGE_CONTENT_RATING, defaults.badges.contentRating),
                    readingStatus = stored.flag(BADGE_READING_STATUS, defaults.badges.readingStatus),
                    newChapters = stored.flag(BADGE_NEW_CHAPTERS, defaults.badges.newChapters),
                    unreadCount = stored.flag(BADGE_UNREAD_COUNT, defaults.badges.unreadCount),
                    downloadedCount = stored.flag(BADGE_DOWNLOADED_COUNT, defaults.badges.downloadedCount),
                    trackerScore = stored.flag(BADGE_TRACKER_SCORE, defaults.badges.trackerScore),
                    source = stored.flag(BADGE_SOURCE, defaults.badges.source),
                    inLibrary = stored.flag(BADGE_IN_LIBRARY, defaults.badges.inLibrary),
                    corners = BadgeCornerCodec.decode(stored.text(BADGE_CORNERS)),
                ),
            progressReadout = stored.enum(PROGRESS_READOUT, LibraryProgressReadout.entries, defaults.progressReadout),
            progressStyle = stored.enum(PROGRESS_STYLE, CardProgressStyle.entries, defaults.progressStyle),
            showExtraCardInfo = stored.flag(EXTRA_CARD_INFO, defaults.showExtraCardInfo),
            browseGridScale = LibrarySettings.clampBrowseScale(stored.decimal(BROWSE_GRID_SCALE) ?: defaults.browseGridScale),
            continueRailStyle = stored.enum(CONTINUE_RAIL_STYLE, ContinueRailStyle.entries, defaults.continueRailStyle),
            showFilterChips = stored.flag(SHOW_FILTER_CHIPS, defaults.showFilterChips),
            contentType = stored.enum(CONTENT_TYPE, LibraryContentType.entries, defaults.contentType),
            showContinueRail = stored.flag(SHOW_CONTINUE_RAIL, defaults.showContinueRail),
            showAllTab = stored.flag(SHOW_ALL_TAB, defaults.showAllTab),
            dismissedHealthKey = stored.text(DISMISSED_HEALTH_KEY)?.takeIf { it.isNotEmpty() },
            warnOnDuplicateAdd = stored.flag(WARN_ON_DUPLICATE_ADD, defaults.warnOnDuplicateAdd),
            upscaleCovers = stored.flag(UPSCALE_COVERS, defaults.upscaleCovers),
            openDownloadedWhenOffline = stored.flag(OPEN_DOWNLOADED_OFFLINE, defaults.openDownloadedWhenOffline),
        )
    }

    // Only the keys whose value moved are written, so a change names what it changes and nothing else is touched.
    private fun MutablePreferences.writeChanges(
        current: LibrarySettings,
        next: LibrarySettings,
    ) {
        setIfChanged(SORT_KEY, current.sort.key.name, next.sort.key.name)
        setIfChanged(SORT_DESC, current.sort.descending, next.sort.descending)
        setIfChanged(DISPLAY_MODE, current.displayMode.name, next.displayMode.name)
        setIfChanged(DENSITY, current.density.name, next.density.name)
        setIfChanged(BADGE_CONTENT_RATING, current.badges.contentRating, next.badges.contentRating)
        setIfChanged(BADGE_READING_STATUS, current.badges.readingStatus, next.badges.readingStatus)
        setIfChanged(BADGE_NEW_CHAPTERS, current.badges.newChapters, next.badges.newChapters)
        setIfChanged(BADGE_UNREAD_COUNT, current.badges.unreadCount, next.badges.unreadCount)
        setIfChanged(BADGE_DOWNLOADED_COUNT, current.badges.downloadedCount, next.badges.downloadedCount)
        setIfChanged(BADGE_TRACKER_SCORE, current.badges.trackerScore, next.badges.trackerScore)
        setIfChanged(BADGE_SOURCE, current.badges.source, next.badges.source)
        setIfChanged(BADGE_IN_LIBRARY, current.badges.inLibrary, next.badges.inLibrary)
        setIfChanged(BADGE_CORNERS, BadgeCornerCodec.encode(current.badges.corners), BadgeCornerCodec.encode(next.badges.corners))
        setIfChanged(PROGRESS_READOUT, current.progressReadout.name, next.progressReadout.name)
        setIfChanged(PROGRESS_STYLE, current.progressStyle.name, next.progressStyle.name)
        setIfChanged(EXTRA_CARD_INFO, current.showExtraCardInfo, next.showExtraCardInfo)
        setIfChanged(BROWSE_GRID_SCALE, current.browseGridScale, LibrarySettings.clampBrowseScale(next.browseGridScale))
        setIfChanged(CONTINUE_RAIL_STYLE, current.continueRailStyle.name, next.continueRailStyle.name)
        setIfChanged(SHOW_FILTER_CHIPS, current.showFilterChips, next.showFilterChips)
        setIfChanged(CONTENT_TYPE, current.contentType.name, next.contentType.name)
        setIfChanged(SHOW_CONTINUE_RAIL, current.showContinueRail, next.showContinueRail)
        setIfChanged(SHOW_ALL_TAB, current.showAllTab, next.showAllTab)
        setIfChanged(WARN_ON_DUPLICATE_ADD, current.warnOnDuplicateAdd, next.warnOnDuplicateAdd)
        setIfChanged(UPSCALE_COVERS, current.upscaleCovers, next.upscaleCovers)
        setIfChanged(OPEN_DOWNLOADED_OFFLINE, current.openDownloadedWhenOffline, next.openDownloadedWhenOffline)
        if (current.dismissedHealthKey != next.dismissedHealthKey) {
            next.dismissedHealthKey?.let { this[DISMISSED_HEALTH_KEY] = it } ?: remove(DISMISSED_HEALTH_KEY)
        }
    }

    private companion object {
        val SORT_KEY = stringPreferencesKey("library_sort_key")
        val SORT_DESC = booleanPreferencesKey("library_sort_desc")
        val DISPLAY_MODE = stringPreferencesKey("library_display_mode")
        val DENSITY = stringPreferencesKey("library_density")
        val BADGE_CONTENT_RATING = booleanPreferencesKey("library_badge_content_rating")
        val BADGE_READING_STATUS = booleanPreferencesKey("library_badge_reading_status")
        val BADGE_NEW_CHAPTERS = booleanPreferencesKey("library_badge_new_chapters")
        val BADGE_UNREAD_COUNT = booleanPreferencesKey("library_badge_unread_count")
        val BADGE_DOWNLOADED_COUNT = booleanPreferencesKey("library_badge_downloaded_count")
        val BADGE_TRACKER_SCORE = booleanPreferencesKey("library_badge_tracker_score")
        val BADGE_SOURCE = booleanPreferencesKey("library_badge_source")
        val BADGE_IN_LIBRARY = booleanPreferencesKey("library_badge_in_library")
        val BADGE_CORNERS = stringPreferencesKey("library_badge_corners")
        val PROGRESS_READOUT = stringPreferencesKey("library_progress_readout")
        val PROGRESS_STYLE = stringPreferencesKey("library_progress_style")
        val EXTRA_CARD_INFO = booleanPreferencesKey("library_extra_card_info")
        val BROWSE_GRID_SCALE = floatPreferencesKey("library_browse_grid_scale")
        val CONTINUE_RAIL_STYLE = stringPreferencesKey("library_continue_rail_style")
        val SHOW_FILTER_CHIPS = booleanPreferencesKey("library_show_filter_chips")
        val CONTENT_TYPE = stringPreferencesKey("library_content_type")
        val SHOW_CONTINUE_RAIL = booleanPreferencesKey("library_show_continue_rail")
        val SHOW_ALL_TAB = booleanPreferencesKey("library_show_all_tab")
        val DISMISSED_HEALTH_KEY = stringPreferencesKey("library_dismissed_health_key")
        val WARN_ON_DUPLICATE_ADD = booleanPreferencesKey("library_warn_on_duplicate_add")
        val UPSCALE_COVERS = booleanPreferencesKey("library_upscale_covers")
        val OPEN_DOWNLOADED_OFFLINE = booleanPreferencesKey("library_open_downloaded_when_offline")
    }
}

/**
 * One snapshot of the preferences file read without trusting its types. A key that holds another type than its reader expects
 * (a later build wrote it, or the file was edited) reads as missing, so the caller's default applies instead of a crash.
 */
internal class StoredValues(
    preferences: Preferences,
) {
    private val values: Map<Preferences.Key<*>, Any> = preferences.asMap()

    /** The switch under [key], or [default] when it is missing or not a switch. */
    fun flag(
        key: Preferences.Key<Boolean>,
        default: Boolean,
    ): Boolean = values[key] as? Boolean ?: default

    /** The number under [key], or null when it is missing or not an Int. */
    fun number(key: Preferences.Key<Int>): Int? = values[key] as? Int

    /** The text under [key], or null when it is missing or not text. */
    fun text(key: Preferences.Key<String>): String? = values[key] as? String

    /** The decimal under [key], or null when it is missing or not a Float. */
    fun decimal(key: Preferences.Key<Float>): Float? = values[key] as? Float

    /** The entry of [entries] named by the text under [key], or [default] when it is missing, unknown or not text. */
    fun <E : Enum<E>> enum(
        key: Preferences.Key<String>,
        entries: List<E>,
        default: E,
    ): E {
        val name = values[key] as? String
        return entries.firstOrNull { it.name == name } ?: default
    }
}

/** Writes [next] under [key] only when it differs from [current], the value the reader saw. */
internal fun <T> MutablePreferences.setIfChanged(
    key: Preferences.Key<T>,
    current: T,
    next: T,
) {
    if (current != next) this[key] = next
}

/**
 * The badge corners the reader moved, as one text: `Pinned=BottomRight;Source=TopLeft`. A name this build does not know, a corner it
 * does not know and a malformed piece are dropped, so a file from a newer build still reads.
 */
internal object BadgeCornerCodec {
    fun encode(corners: Map<PosterBadgeKind, PosterBadgeCorner>): String =
        PosterBadgeKind.entries.filter { it in corners }.joinToString(";") { "${it.name}=${corners.getValue(it).name}" }

    fun decode(text: String?): Map<PosterBadgeKind, PosterBadgeCorner> {
        if (text.isNullOrEmpty()) return emptyMap()
        val kinds = PosterBadgeKind.entries.associateBy { it.name }
        val corners = PosterBadgeCorner.entries.associateBy { it.name }
        return buildMap {
            for (piece in text.split(';')) {
                val (kind, corner) = piece.split('=', limit = 2).takeIf { it.size == 2 } ?: continue
                val resolvedKind = kinds[kind] ?: continue
                val resolvedCorner = corners[corner] ?: continue
                if (resolvedCorner != LibraryBadges.defaultCorner(resolvedKind)) put(resolvedKind, resolvedCorner)
            }
        }
    }
}
