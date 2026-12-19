package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.reader.BottomBarCenterSlot
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ChapterTransitionMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.DoubleTapAnimationSpeed
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.EndOfChapterAlignment
import moe.boundless.core.model.reader.FlashColor
import moe.boundless.core.model.reader.HideSensitivity
import moe.boundless.core.model.reader.ImageBackground
import moe.boundless.core.model.reader.InfoBarLayout
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.ScrubberLabelStyle
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.SpineWidth
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.TintBlendMode
import moe.boundless.core.model.reader.TitleColorFilter
import moe.boundless.core.model.reader.ZoomStartPosition
import moe.boundless.core.model.reader.floatingButtonsOfNames
import moe.boundless.core.model.reader.storedEnum
import moe.boundless.core.model.reader.storedName
import kotlin.math.roundToInt

/**
 * Writes the reader settings as the stored document (see [ReaderSettingsJson]): the keys are the Dart field names and an enum is
 * its `name`. Used by [ReaderSettingsJson] only; the reading half is [ReaderSettingsReader].
 */
internal object ReaderSettingsWriter {
    // ---- Title colour filter ----

    fun titleFilterToJson(f: TitleColorFilter): JsonObject =
        buildJsonObject {
            put("brightness", f.brightness)
            put("contrast", f.contrast)
            put("saturation", f.saturation)
            put("grayscale", f.grayscale)
            put("invert", f.invert)
            put("paperEffect", f.paperEffect)
        }

    // ---- Chapter navigation and the tap grid ----

    fun navToJson(nav: ChapterNavigationSettings): JsonObject =
        buildJsonObject {
            put("mode", nav.mode.storedName)
            put("pullSensitivity", nav.pullSensitivity.storedName)
            put("pullHaptics", nav.pullHaptics)
            put("preloadNextChapter", nav.preloadNextChapter)
            put("skipReadChapters", nav.skipReadChapters)
        }

    /**
     * The navigation from a comic settings blob. A blob from before the setting has no `chapterNavigation` map, so the old
     * Chapter Transition, Pull to Change Chapter and Skip Chapters Marked Read keys decide. A map with a missing or unknown
     * piece takes that piece from the old keys too.
     */

    fun gridToJson(grid: ReaderTapGrid): JsonObject =
        buildJsonObject {
            for (area in TapGridArea.entries) {
                putJsonObject(area.storedName) {
                    put("tap", grid.cell(area).tap.storedName)
                    put("longTap", grid.cell(area).longTap.storedName)
                }
            }
        }

    // ---- Comics ----

    fun comicsToJson(s: ComicReaderSettings): JsonObject =
        buildJsonObject {
            put("readingMode", s.readingMode.storedName)
            put("doubleTapAnimationSpeed", s.doubleTapAnimationSpeed.storedName)
            put("animatePageTransitions", s.animatePageTransitions)
            put("pageCurl", s.pageCurl)
            put("rotationLock", s.rotationLock.storedName)
            put("fullScreen", s.fullScreen)
            put("showContentInCutout", s.showContentInCutout)
            put("keepScreenOn", s.keepScreenOn)
            put("showPageNumber", s.showPageNumber)
            put("flashOnPageChange", s.flashOnPageChange)
            put("brightness", s.brightness)
            put("contrast", s.contrast)
            put("saturation", s.saturation)
            put("tintBlendMode", s.tintBlendMode.storedName)
            put("grayscale", s.grayscale)
            put("invert", s.invert)
            put("paperEffect", s.paperEffect)
            put("imageBackground", s.imageBackground.storedName)
            put("pageSpacing", s.pageSpacing)
            put("chapterOrder", s.chapterOrder.storedName)
            put("skipFilteredChapters", s.skipFilteredChapters)
            put("skipDuplicatedChapters", s.skipDuplicatedChapters)
            put("skipSubChapters", s.skipSubChapters)
            put("alwaysShowChapterTransition", s.alwaysShowChapterTransition)
            put("cacheAhead", s.cacheAhead.storedName)
            put("sharperPages", s.sharperPages)
            put("upscaleWebtoonPages", s.upscaleWebtoonPages)
            put("tapZones", s.tapZones.storedName)
            put("invertTapZones", s.invertTapZones)
            put("customTapGridEnabled", s.customTapGridEnabled)
            put("tapGrid", s.tapGrid?.let(::gridToJson) ?: JsonNull)
            put("splitDoublePages", s.splitDoublePages)
            put("autoDetectWebtoon", s.autoDetectWebtoon)
            put("dualPageSpread", (s.dualPageSpread ?: DualPageSpread.Off).storedName)
            put("dualPageSpreadChosen", s.dualPageSpread != null)
            put("dualPageOnFoldable", s.dualPageOnFoldable)
            put("spine", s.spine.storedName)
            put("spineWidth", s.spineWidth.storedName)
            put("pageEdges", s.pageEdges)
            put("separateFirstPage", s.separateFirstPage)
            put("scaleType", s.scaleType.storedName)
            put("chapterNavigation", navToJson(s.chapterNavigation))
            put("chapterTransitionMode", s.chapterTransitionMode.storedName)
            put("longStripPullToChangeChapter", s.longStripPullToChangeChapter)
            put("skipChaptersMarkedRead", s.skipChaptersMarkedRead)
            put("zoomStartPosition", s.zoomStartPosition.storedName)
            put("cropBorders", s.cropBorders)
            put("cropBordersLongStrip", s.cropBordersLongStrip)
            put("autoDetectCropAmount", s.autoDetectCropAmount)
            put("cropAmount", s.cropAmount)
            put("pagedAutoZoomWidePages", s.pagedAutoZoomWidePages)
            put("pagedPanWideImages", s.pagedPanWideImages)
            put("pagedRotateWidePages", s.pagedRotateWidePages)
            put("longStripAutoZoomWidePages", s.longStripAutoZoomWidePages)
            put("longStripPanWideImages", s.longStripPanWideImages)
            put("longStripRotateWidePages", s.longStripRotateWidePages)
            put("volumeKeysPageTurn", s.volumeKeysPageTurn)
            put("volumeKeyScrollPercent", s.volumeKeyScrollPercent)
            put("invertHardwareKeys", s.invertHardwareKeys)
            put("hardwareKeysFollowReadingDirection", s.hardwareKeysFollowReadingDirection)
            putJsonArray("verticalNavigatorModes") { s.verticalNavigatorModes.forEach { add(JsonPrimitive(it.storedName)) } }
            put("tapToPauseInsteadOfHold", s.tapToPauseInsteadOfHold)
            put("showActionsOnLongTap", s.showActionsOnLongTap)
            put("autoDeleteReadChapters", s.autoDeleteReadChapters)
            put("dimmerEnabled", s.dimmerEnabled)
            put("dimmerOpacity", s.dimmerOpacity)
            put("dimmerColor", s.dimmerColor.storedName)
            put("autoScrollSpeed", s.autoScrollSpeed)
            put("postScrollTapCooldown", s.postScrollTapCooldown)
            put("longStripSidePadding", s.longStripSidePadding)
            put("menuHideSensitivity", s.menuHideSensitivity.storedName)
            put("doubleTapToZoom", s.doubleTapToZoom)
            put("disableZoomOut", s.disableZoomOut)
            put("endOfChapterAlignment", s.endOfChapterAlignment.storedName)
            put("scrubberLabelStyle", s.scrubberLabelStyle.storedName)
            put("bottomBarCenterSlot", s.bottomBarCenterSlot.storedName)
            put("infoBarEnabled", s.infoBarEnabled)
            put("infoBarShowProgress", s.infoBarShowProgress)
            put("infoBarShowClock", s.infoBarShowClock)
            put("infoBarShowBattery", s.infoBarShowBattery)
            put("infoBarLayout", s.infoBarLayout.storedName)
            put("infoBarTransparent", s.infoBarTransparent)
            put("chapterTitleCard", s.chapterTitleCard)
            put("preloadPolicy", s.preloadPolicy.storedName)
            put("einkMode", s.einkMode)
            put("flashEveryPages", s.flashEveryPages)
            put("flashDurationMs", s.flashDurationMs)
            put("flashColor", s.flashColor.storedName)
            put("zoomButtons", s.zoomButtons)
            put("longStripPinchZoom", s.longStripPinchZoom)
            put("smoothWheelScroll", s.smoothWheelScroll)
            put("autoPageTurnSeconds", s.autoPageTurnSeconds)
            put("autoScrollPauseWithChrome", s.autoScrollPauseWithChrome)
            put("showControlsOnScrollUp", s.showControlsOnScrollUp)
            putJsonArray("floatingButtons") { s.floatingButtons.forEach { add(JsonPrimitive(it.storedName)) } }
            put("floatingButtonLabels", s.floatingButtonLabels)
        }

    // ---- Novels ----

    fun novelsToJson(s: NovelReaderSettings): JsonObject =
        buildJsonObject {
            put("readingMode", s.readingMode.storedName)
            put("lastPagedRtl", s.lastPagedRtl)
            put("pageCurl", s.pageCurl)
            put("font", s.font.storedName)
            put("fontSize", s.fontSize)
            put("lineSpacing", s.lineSpacing)
            put("paragraphSpacing", s.paragraphSpacing)
            put("margins", s.margins)
            put("textBackground", s.textBackground.storedName)
            put("animatePageTransitions", s.animatePageTransitions)
            put("rotationLock", s.rotationLock.storedName)
            put("fullScreen", s.fullScreen)
            put("keepScreenOn", s.keepScreenOn)
            put("showPageNumber", s.showPageNumber)
            put("justify", s.justify)
            put("skipChaptersMarkedRead", s.skipChaptersMarkedRead)
            put("tapToPauseInsteadOfHold", s.tapToPauseInsteadOfHold)
            put("showActionsOnLongTap", s.showActionsOnLongTap)
            put("tapZones", s.tapZones.storedName)
            put("invertTapZones", s.invertTapZones)
            put("autoDeleteReadChapters", s.autoDeleteReadChapters)
            put("dimmerEnabled", s.dimmerEnabled)
            put("dimmerOpacity", s.dimmerOpacity)
            put("dimmerColor", s.dimmerColor.storedName)
            put("autoScrollSpeed", s.autoScrollSpeed)
            put("marginsVertical", s.marginsVertical)
            put("firstLineIndent", s.firstLineIndent)
            put("dualPage", s.dualPage)
            put("spine", s.spine.storedName)
            put("spineWidth", s.spineWidth.storedName)
            put("pageEdges", s.pageEdges)
            put("autoDarkPage", s.autoDarkPage)
            put("darkPage", s.darkPage.storedName)
            put("showReadingStatus", s.showReadingStatus)
            put("markColor", s.markColor.storedName)
            put("markStyle", s.markStyle.storedName)
            put("markSelectionOffered", s.markSelectionOffered)
            val grid = s.customTapGrid
            if (grid ==
                null
            ) {
                put("customTapGrid", JsonNull)
            } else {
                putJsonArray("customTapGrid") { grid.forEach { add(JsonPrimitive(it.storedName)) } }
            }
            put("volumeKeysPageTurn", s.volumeKeysPageTurn)
            put("invertHardwareKeys", s.invertHardwareKeys)
            put("einkMode", s.einkMode)
            put("flashOnPageChange", s.flashOnPageChange)
            put("flashDurationMs", s.flashDurationMs)
            put("flashEveryPages", s.flashEveryPages)
            put("flashColor", s.flashColor.storedName)
            put("preloadPolicy", s.preloadPolicy.storedName)
        }
}
