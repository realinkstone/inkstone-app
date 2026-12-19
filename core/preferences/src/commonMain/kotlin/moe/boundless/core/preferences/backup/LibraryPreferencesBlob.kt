package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.core.preferences.reader.text
import kotlin.math.round

/**
 * `library_preferences_store_v1` over [LibraryPreferences]: the sort, the layout, the eight badges and where each sits, the
 * progress readout and style, the extra card info, the Browse grid scale and Upscale Covers. The card fields with no home yet
 * (`gridExtentDp`, `gridColumns` and `chapterGrid`) ride in the retained blob. `showFilterChips`, `contentType`, `showContinueRail` and `showAllTab` are Kotlin only: never exported, never
 * changed by a restore.
 */
internal class LibraryPreferencesBlob(
    private val preferences: LibraryPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.LIBRARY, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("sortBy", BlobNames.librarySort.of(settings.sort.key))
            put("descending", settings.sort.descending)
            put("displayMode", BlobNames.libraryDisplay.of(settings.displayMode))
            put("gridDensity", BlobNames.libraryDensity.of(settings.density))
            put("showContentRatingBadge", settings.badges.contentRating)
            put("showReadingStatusBadge", settings.badges.readingStatus)
            put("showNewChaptersBadge", settings.badges.newChapters)
            put("showUnreadCountBadge", settings.badges.unreadCount)
            put("showDownloadedCountBadge", settings.badges.downloadedCount)
            put("showTrackerScoreBadge", settings.badges.trackerScore)
            put("showSourceBadge", settings.badges.source)
            put("showInLibraryBadge", settings.badges.inLibrary)
            put("showExtraCardInfo", settings.showExtraCardInfo)
            put("upscaleCovers", settings.upscaleCovers)
            put("progressReadout", BlobNames.libraryReadout.of(settings.progressReadout))
            put("progressStyle", BlobNames.cardProgressStyle.of(settings.progressStyle))
            put("browseGridScale", round(settings.browseGridScale * HUNDRED) / HUNDRED)
            put(
                "badgeCorners",
                buildJsonObject {
                    for ((kind, corner) in settings.badges.corners) {
                        put(BlobNames.posterBadgeKind.of(kind), BlobNames.posterBadgeCorner.of(corner))
                    }
                },
            )
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = LibrarySettings()
        preferences.update { current ->
            current.copy(
                sort =
                    LibrarySort(
                        key = BlobNames.librarySort.read(incoming.text("sortBy"), defaults.sort.key),
                        descending = incoming.flag("descending", defaults.sort.descending),
                    ),
                displayMode = BlobNames.libraryDisplay.read(incoming.text("displayMode"), defaults.displayMode),
                density = BlobNames.libraryDensity.read(incoming.text("gridDensity"), defaults.density),
                badges =
                    LibraryBadges(
                        contentRating = incoming.flag("showContentRatingBadge", defaults.badges.contentRating),
                        readingStatus = incoming.flag("showReadingStatusBadge", defaults.badges.readingStatus),
                        newChapters = incoming.flag("showNewChaptersBadge", defaults.badges.newChapters),
                        unreadCount = incoming.flag("showUnreadCountBadge", defaults.badges.unreadCount),
                        downloadedCount = incoming.flag("showDownloadedCountBadge", defaults.badges.downloadedCount),
                        trackerScore = incoming.flag("showTrackerScoreBadge", defaults.badges.trackerScore),
                        source = incoming.flag("showSourceBadge", defaults.badges.source),
                        inLibrary = incoming.flag("showInLibraryBadge", defaults.badges.inLibrary),
                        corners = cornersOf(incoming),
                    ),
                progressReadout = BlobNames.libraryReadout.read(incoming.text("progressReadout"), defaults.progressReadout),
                progressStyle = BlobNames.cardProgressStyle.read(incoming.text("progressStyle"), defaults.progressStyle),
                showExtraCardInfo = incoming.flag("showExtraCardInfo", defaults.showExtraCardInfo),
                upscaleCovers = incoming.flag("upscaleCovers", defaults.upscaleCovers),
                browseGridScale = LibrarySettings.clampBrowseScale(scaleOf(incoming) ?: defaults.browseGridScale),
            )
        }
    }

    // A kind or corner this build does not know, and a corner that is the default of its kind, are dropped.
    private fun cornersOf(incoming: JsonObject): Map<PosterBadgeKind, PosterBadgeCorner> {
        val stored = incoming["badgeCorners"] as? JsonObject ?: return emptyMap()
        return buildMap {
            for (kind in PosterBadgeKind.entries) {
                val name = (stored[BlobNames.posterBadgeKind.of(kind)] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val corner = BlobNames.posterBadgeCorner.read(name, LibraryBadges.defaultCorner(kind))
                if (corner != LibraryBadges.defaultCorner(kind)) put(kind, corner)
            }
        }
    }

    private fun scaleOf(incoming: JsonObject): Float? =
        (incoming["browseGridScale"] as? JsonPrimitive)
            ?.takeIf {
                !it.isString
            }?.doubleOrNull
            ?.toFloat()

    private companion object {
        const val HUNDRED = 100.0

        val FIELDS =
            setOf(
                "sortBy",
                "descending",
                "displayMode",
                "gridDensity",
                "showContentRatingBadge",
                "showReadingStatusBadge",
                "showNewChaptersBadge",
                "showUnreadCountBadge",
                "showDownloadedCountBadge",
                "showTrackerScoreBadge",
                "showSourceBadge",
                "showInLibraryBadge",
                "showExtraCardInfo",
                "upscaleCovers",
                "progressReadout",
                "progressStyle",
                "browseGridScale",
                "badgeCorners",
            )
    }
}
