package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Boundless 2's settings as the Flutter preference blobs of this app (backup 8.4): each function takes the part of RN's
 * `settings` object it owns and returns the blob under its store key, or null when the file has no such part. Field names
 * and defaults follow RN 2.37.0's `src/types/settings.ts`. A PIN is never in a file, so the lock and the parental blobs carry
 * none. Every enum maps through a table; a value the tables do not know leaves the field out and the default applies.
 */
internal object RnSettings {
    /** The Flutter store keys the blobs go under. */
    object Keys {
        const val LIBRARY = "library_preferences_store_v1"
        const val THEME = "app_theme_store_v1"
        const val READING = "reading_preferences_store_v1"
        const val CONTENT = "content_settings_store_v1"
        const val PARENTAL = "parental_controls_store_v1"
        const val APP_LOCK = "app_lock_store_v1"
        const val DOWNLOADS = "download_preferences_store_v1"
        const val LIBRARY_UPDATE = "library_update_preferences_store_v1"
    }

    /** RN's `adult` is `restricted` here; `safe` and `unknown` carry no rating. */
    fun contentRating(rating: JsonElement?): String? =
        when (rating.str()) {
            "adult" -> "restricted"
            "mature" -> "mature"
            else -> null
        }

    /** The theme blob from RN's `boundless.theme` state, RN's defaults filled in. */
    fun theme(theme: JsonObject?): JsonObject? {
        if (theme == null) return null
        return buildJsonObject {
            put("accentId", theme["accentId"].str() ?: "boundless")
            put("appearanceMode", theme["appearance"].str() ?: "system")
            put("ambientEffectId", theme["ambientEffectId"].str() ?: "none")
            put("iconVariantId", theme["iconVariantId"].str() ?: "boundless")
        }
    }

    /** The library blob from the saved library preferences and the flat `preferences` object of a backup. */
    fun library(p: JsonObject?): JsonObject? {
        if (p == null) return null
        val sortBy =
            when (p["sortMode"].str()) {
                "title" -> "title"
                "lastRead" -> "lastRead"
                "chapterCount" -> "chapterCount"
                "random" -> "random"
                "trackerMeanScore" -> "trackerScore"
                else -> "dateAdded"
            }
        return buildJsonObject {
            put("sortBy", sortBy)
            put("descending", !(p["sortAscending"].bool() ?: false))
            put("displayMode", if (p["displayMode"].str() == "list") "list" else "grid")
            put("gridDensity", p["gridDensity"].oneOf("compact", "medium", "large") ?: "medium")
            for (badge in BADGES) put(badge, p[badge].bool() ?: true)
        }
    }

    /** The reading blob: comics and novels, RN's defaults under whatever was saved. */
    fun reading(saved: JsonObject?): JsonObject? {
        if (saved == null) return null
        val r = READING_DEFAULTS + saved
        val c = COMIC_DEFAULTS + saved["comic"].obj()
        val n = NOVEL_DEFAULTS + saved["novel"].obj()
        return buildJsonObject {
            put("comics", comics(r, c))
            put("novels", novels(r, n))
        }
    }

    private fun comics(
        r: Map<String, JsonElement>,
        c: Map<String, JsonElement>,
    ): JsonObject =
        buildJsonObject {
            putOpt("readingMode", mode(c["defaultMode"]))
            put(
                "doubleTapAnimationSpeed",
                when (c["doubleTapAnimationSpeed"].str()) {
                    "off" -> "none"
                    "fast" -> "fast"
                    else -> "normal"
                },
            )
            putOpt("rotationLock", rotation(c["defaultRotation"]))
            putOpt("showPageNumber", r["showPageNumber"].bool())
            putOpt("brightness", c["colorFilterBrightness"].num())
            putOpt("contrast", c["colorFilterContrast"].num())
            putOpt("saturation", c["colorFilterSaturation"].num())
            putOpt("tintBlendMode", c["colorFilterTintBlendMode"])
            putOpt("grayscale", c["colorFilterGrayscale"].bool())
            putOpt("invert", c["colorFilterInvert"].bool())
            putOpt("imageBackground", r["imageBackground"])
            putOpt("pageSpacing", r["pageSpacing"].num())
            put("chapterOrder", if (r["chapterListOrder"].str() == "oldest") "oldestFirst" else "newestFirst")
            putOpt("cacheAhead", c["prefetchDepth"])
            putOpt("tapZones", tapZones(r["pagedTapZoneLayout"]))
            putOpt("invertTapZones", r["pagedInvertTapZones"].bool())
            putOpt("splitDoublePages", r["splitDoublePages"].bool())
            putOpt("dualPageSpread", c["dualPageSpreadMode"])
            putOpt("separateFirstPage", c["dualPageSeparateFirstPage"].bool())
            put("cropBorders", r["pagedCropBorders"].bool() == true || r["longStripCropBorders"].bool() == true)
            put("autoDetectCropAmount", r["pagedAutoCropBorders"].bool() == true || r["longStripAutoCropBorders"].bool() == true)
            putOpt("cropAmount", r["cropBordersPercent"].num())
            putOpt("volumeKeysPageTurn", c["volumeKeysNavigation"].bool())
            put("verticalNavigatorModes", JsonArray(c["verticalNavigatorModes"].list().mapNotNull { mode(it) }.map { JsonPrimitive(it) }))
            putOpt("dimmerColor", dimmerColor(c["dimmerColor"]))
            putOpt("dimmerOpacity", c["dimmerOpacity"].num())
            put("bottomBarCenterSlot", if (r["showProgressInsteadOfAutoScroll"].bool() == true) "progress" else "autoScrollButton")
            for (key in COMIC_SWITCHES) putOpt(key, c[key].bool())
            for (key in COMIC_NUMBERS) putOpt(key, c[key].num())
            putOpt("scaleType", c["scaleType"])
            putOpt("zoomStartPosition", c["zoomStartPosition"])
            putOpt("menuHideSensitivity", c["menuHideSensitivity"])
        }

    private fun novels(
        r: Map<String, JsonElement>,
        n: Map<String, JsonElement>,
    ): JsonObject =
        buildJsonObject {
            putOpt(
                "font",
                when (r["fontFamily"].str()) {
                    "system" -> "system"
                    "serif", "literata" -> "serif"
                    "monospaced" -> "monospaced"
                    "dyslexiaFriendly" -> "dyslexiaFriendly"
                    else -> null
                },
            )
            putOpt("fontSize", scaled(r["fontScale"]))
            putOpt("lineSpacing", r["lineSpacingScale"].num())
            putOpt("paragraphSpacing", r["paragraphSpacing"].num())
            putOpt("margins", scaled(r["horizontalMarginScale"]))
            putOpt("textBackground", r["textBackground"])
            putOpt("rotationLock", rotation(n["defaultRotation"]))
            putOpt("dimmerColor", dimmerColor(n["dimmerColor"]))
            putOpt("dimmerOpacity", n["dimmerOpacity"].num())
            for (key in NOVEL_SWITCHES) putOpt(key, n[key].bool())
        }

    /** The content blob: what to show, blur or hide by rating and by genre. */
    fun content(s: JsonObject?): JsonObject? {
        if (s == null) return null
        val library = LinkedHashMap<String, JsonElement>()
        val browse = LinkedHashMap<String, JsonElement>()
        for ((key, value) in s["ratingRules"].obj()) {
            val parts = key.split('.')
            if (parts.size != 2) continue
            val rating =
                when (parts[1]) {
                    "unknown" -> "unknown"
                    "mature" -> "mature"
                    "adult" -> "restricted"
                    else -> null
                }
            val action = value.oneOf("show", "blur", "hide")
            if (rating == null || action == null) continue
            if (parts[0] == "library") library[rating] = JsonPrimitive(action)
            if (parts[0] == "discover") browse[rating] = JsonPrimitive(action)
        }
        return buildJsonObject {
            put("libraryRatingActions", JsonObject(library))
            put("browseRatingActions", JsonObject(browse))
            put(
                "genreRules",
                JsonArray(
                    s["genreRules"].obj().mapNotNull { (genre, value) ->
                        value.oneOf("show", "blur", "hide")?.let { action ->
                            buildJsonObject {
                                put("genre", genre)
                                put("action", action)
                            }
                        }
                    },
                ),
            )
            put("unrestrictedUnlocked", false)
            put("showAdultSources", s["showAdultSources"].bool() ?: false)
        }
    }

    /** The parental controls blob; the PIN is never in a file. */
    fun parental(p: JsonObject?): JsonObject? {
        if (p == null) return null
        return buildJsonObject {
            put("isReadingHoursEnabled", p["isReadingHoursEnabled"].bool() ?: false)
            put("readingHoursStartMinute", p["readingHoursStartMinute"].long() ?: DEFAULT_HOURS_START)
            put("readingHoursEndMinute", p["readingHoursEndMinute"].long() ?: DEFAULT_HOURS_END)
            put(
                "blockedGenreKeywords",
                JsonArray(p["blockedGenreKeywords"].list().mapNotNull { it.textOrNull() }.map { JsonPrimitive(it) }),
            )
            put("failedAttempts", p["failedAttempts"].long() ?: 0L)
            put("lockedUntilMillis", p["lockedOutUntil"].long()?.let { JsonPrimitive(it) } ?: JsonNull)
        }
    }

    /** The app lock blob; the PIN is never in a file. RN's 0 relocks at once and -1 never; here they are the other way round. */
    fun appLock(a: JsonObject?): JsonObject? {
        if (a == null) return null
        val grace =
            when (val minutes = a["gracePeriodMinutes"].long() ?: 0L) {
                0L -> GRACE_ALWAYS
                -1L -> GRACE_NEVER
                else -> minutes
            }
        return buildJsonObject {
            put("isEnabled", a["isEnabled"].bool() ?: false)
            put("useFaceOrTouchId", a["useBiometrics"].bool() ?: true)
            put("graceMinutes", grace)
            put("hideInAppSwitcher", a["hideInAppSwitcher"].bool() ?: false)
            put("failedAttempts", a["failedAttempts"].long() ?: 0L)
            put("lockedUntilMillis", a["lockedOutUntil"].long()?.let { JsonPrimitive(it) } ?: JsonNull)
        }
    }

    /** The download blob. A category filter has no home here and is counted by the caller through [downloadFilter]. */
    fun downloads(d: JsonObject?): JsonObject? {
        if (d == null) return null
        return buildJsonObject {
            put("downloadAhead", (d["autoDownloadAheadCount"].long() ?: 0L).coerceIn(0L, MAX_DOWNLOAD_AHEAD))
            put("autoDownloadNewChapters", d["autoDownloadNewChapters"].bool() ?: false)
            put("wifiOnlyForAutoDownloads", d["wifiOnlyForAutoDownloads"].bool() ?: false)
        }
    }

    /** Whether RN's download settings carry a category filter, which this app has no setting for. */
    fun downloadFilter(d: JsonObject?): Boolean = d?.get("autoDownloadCategoryIds").list().isNotEmpty()

    /** The library update blob. */
    fun libraryUpdate(u: JsonObject?): JsonObject? {
        if (u == null) return null
        return buildJsonObject {
            put("autoCheckEnabled", u["autoCheckEnabled"].bool() ?: false)
            put("checkIntervalHours", u["autoCheckIntervalHours"].long() ?: DEFAULT_CHECK_HOURS)
            put("notifyOnNewChapters", u["notifyOnNewChapters"].bool() ?: true)
            put("perTitleNotifications", u["perTitleNotifications"].bool() ?: false)
            put("hideNotificationContent", u["hideNotificationContent"].bool() ?: false)
            put("skipCompletedTitles", u["skipCompletedManga"].bool() ?: false)
            put("skipUnreadTitles", u["skipNeverReadManga"].bool() ?: false)
            put("wifiOnly", u["wifiOnlyForUpdates"].bool() ?: false)
            put("unmeteredOnly", u["unmeteredOnlyForUpdates"].bool() ?: false)
            put("smartSkip", u["smartSkipByPredictedInterval"].bool() ?: false)
        }
    }

    /** Whether RN's update settings exclude categories, which this app has no setting for. */
    fun updateExclusions(u: JsonObject?): Boolean = u?.get("excludedUpdateCategoryIds").list().isNotEmpty()

    private fun mode(mode: JsonElement?): String? =
        when (mode.str()) {
            "pagedLTR" -> "pagedLtr"
            "pagedRTL" -> "pagedRtl"
            "pagedVertical" -> "pagedVertical"
            "longStrip" -> "longStrip"
            "longStripGaps" -> "longStripWithGaps"
            else -> null
        }

    private fun rotation(lock: JsonElement?): String? =
        when (lock.str()) {
            "free" -> "automatic"
            "portrait", "lockedPortrait" -> "portrait"
            "landscape", "lockedLandscape" -> "landscape"
            else -> null
        }

    private fun tapZones(layout: JsonElement?): String? =
        when (layout.str()) {
            "defaultLayout" -> "defaultZones"
            "lShaped" -> "lShaped"
            "kindle" -> "kindleInspired"
            "edges" -> "edges"
            "rightLeft" -> "rightAndLeft"
            "disabled" -> "disabled"
            else -> null
        }

    private fun dimmerColor(hex: JsonElement?): String? =
        when (((hex as? JsonPrimitive)?.content ?: "null").uppercase()) {
            "#000000" -> "black"
            "#FF9500" -> "warm"
            "#D0021B" -> "red"
            "#0A84FF" -> "blue"
            else -> null
        }

    private fun JsonElement.textOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private const val GRACE_ALWAYS: Long = -1L
    private const val GRACE_NEVER: Long = 0L
    private const val DEFAULT_HOURS_START: Long = 960L
    private const val DEFAULT_HOURS_END: Long = 1200L
    private const val DEFAULT_CHECK_HOURS: Long = 12L
    private const val MAX_DOWNLOAD_AHEAD: Long = 5L

    private val BADGES =
        listOf(
            "showContentRatingBadge",
            "showReadingStatusBadge",
            "showNewChaptersBadge",
            "showUnreadCountBadge",
            "showDownloadedCountBadge",
        )

    private val COMIC_SWITCHES =
        listOf(
            "animatePageTransitions",
            "fullScreen",
            "showContentInCutout",
            "keepScreenOn",
            "flashOnPageChange",
            "skipChaptersMarkedRead",
            "skipFilteredChapters",
            "skipDuplicatedChapters",
            "alwaysShowChapterTransition",
            "sharperPages",
            "pagedAutoZoomWidePages",
            "pagedPanWideImages",
            "pagedRotateWidePages",
            "longStripAutoZoomWidePages",
            "longStripPanWideImages",
            "longStripRotateWidePages",
            "tapToPauseInsteadOfHold",
            "showActionsOnLongTap",
            "autoDeleteReadChapters",
            "dimmerEnabled",
            "doubleTapToZoom",
            "disableZoomOut",
        )

    private val COMIC_NUMBERS = listOf("postScrollTapCooldown", "longStripSidePadding")

    private val NOVEL_SWITCHES =
        listOf(
            "animatePageTransitions",
            "keepScreenOn",
            "showPageNumber",
            "skipChaptersMarkedRead",
            "tapToPauseInsteadOfHold",
            "showActionsOnLongTap",
            "autoDeleteReadChapters",
            "dimmerEnabled",
        )

    private fun defaults(vararg pairs: Pair<String, Any>): Map<String, JsonElement> =
        pairs.associate { (key, value) ->
            key to
                when (value) {
                    is Boolean -> JsonPrimitive(value)
                    is Number -> JsonPrimitive(value)
                    is String -> JsonPrimitive(value)
                    else -> JsonArray(emptyList())
                }
        }

    private val READING_DEFAULTS =
        defaults(
            "fontFamily" to "system",
            "fontScale" to 1.0,
            "lineSpacingScale" to 1.0,
            "paragraphSpacing" to 14,
            "horizontalMarginScale" to 1.0,
            "textBackground" to "paper",
            "imageBackground" to "black",
            "pageSpacing" to 0,
            "showProgressInsteadOfAutoScroll" to false,
            "pagedTapZoneLayout" to "defaultLayout",
            "pagedInvertTapZones" to false,
            "chapterListOrder" to "newest",
            "splitDoublePages" to false,
            "showPageNumber" to true,
            "pagedCropBorders" to false,
            "longStripCropBorders" to false,
            "cropBordersPercent" to 5,
            "pagedAutoCropBorders" to false,
            "longStripAutoCropBorders" to false,
        )

    private val COMIC_DEFAULTS =
        defaults(
            "defaultMode" to "longStripGaps",
            "doubleTapAnimationSpeed" to "normal",
            "animatePageTransitions" to true,
            "prefetchDepth" to "standard",
            "sharperPages" to false,
            "defaultRotation" to "free",
            "fullScreen" to true,
            "showContentInCutout" to false,
            "keepScreenOn" to true,
            "flashOnPageChange" to false,
            "skipChaptersMarkedRead" to false,
            "skipFilteredChapters" to false,
            "skipDuplicatedChapters" to false,
            "alwaysShowChapterTransition" to true,
            "scaleType" to "fitWidth",
            "zoomStartPosition" to "automatic",
            "pagedAutoZoomWidePages" to false,
            "pagedPanWideImages" to false,
            "pagedRotateWidePages" to false,
            "postScrollTapCooldown" to 0.5,
            "longStripSidePadding" to 0,
            "menuHideSensitivity" to "high",
            "longStripAutoZoomWidePages" to false,
            "longStripPanWideImages" to false,
            "longStripRotateWidePages" to false,
            "doubleTapToZoom" to true,
            "disableZoomOut" to false,
            "volumeKeysNavigation" to false,
            "verticalNavigatorModes" to emptyList<String>(),
            "tapToPauseInsteadOfHold" to false,
            "showActionsOnLongTap" to true,
            "autoDeleteReadChapters" to false,
            "dimmerEnabled" to false,
            "dimmerOpacity" to 40,
            "dimmerColor" to "#000000",
            "colorFilterBrightness" to 100,
            "colorFilterTintBlendMode" to "normal",
            "colorFilterGrayscale" to false,
            "colorFilterInvert" to false,
            "colorFilterSaturation" to 100,
            "colorFilterContrast" to 100,
            "dualPageSpreadMode" to "off",
            "dualPageSeparateFirstPage" to true,
        )

    private val NOVEL_DEFAULTS =
        defaults(
            "animatePageTransitions" to true,
            "defaultRotation" to "free",
            "keepScreenOn" to true,
            "showPageNumber" to true,
            "skipChaptersMarkedRead" to false,
            "tapToPauseInsteadOfHold" to false,
            "showActionsOnLongTap" to true,
            "autoDeleteReadChapters" to false,
            "dimmerEnabled" to false,
            "dimmerOpacity" to 40,
            "dimmerColor" to "#000000",
        )
}
