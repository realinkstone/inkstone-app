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
 * Reads the reader settings from the stored document, leniently: a missing key, a value of the wrong type or an unknown enum name
 * takes the default. Used by [ReaderSettingsJson] only; the writing half is [ReaderSettingsWriter].
 */
internal object ReaderSettingsReader {
    fun titleFilterFrom(o: JsonObject): TitleColorFilter =
        TitleColorFilter.lenient(
            o.number("brightness"),
            o.number("contrast"),
            o.number("saturation"),
            o.bool("grayscale"),
            o.bool("invert"),
            o.bool("paperEffect"),
        )

    fun navFrom(root: JsonObject): ChapterNavigationSettings {
        val defaults = ChapterNavigationSettings()
        val transition = storedEnum(root.text("chapterTransitionMode"), ChapterTransitionMode.Manual)
        val legacyMode = ChapterNavigationSettings.legacyMode(transition, root.bool("longStripPullToChangeChapter") == true)
        val legacySkip = root.bool("skipChaptersMarkedRead")
        val map =
            root.obj("chapterNavigation")
                ?: return ChapterNavigationSettings(mode = legacyMode, skipReadChapters = legacySkip ?: defaults.skipReadChapters)
        return ChapterNavigationSettings(
            mode = storedEnum(map.text("mode"), legacyMode),
            pullSensitivity = storedEnum(map.text("pullSensitivity"), defaults.pullSensitivity),
            pullHaptics = map.bool("pullHaptics") ?: defaults.pullHaptics,
            preloadNextChapter = map.bool("preloadNextChapter") ?: defaults.preloadNextChapter,
            skipReadChapters = map.bool("skipReadChapters") ?: legacySkip ?: defaults.skipReadChapters,
        )
    }

    // A missing area reads as none, so a partial or newer blob never fails.
    fun gridFrom(o: JsonObject): ReaderTapGrid =
        ReaderTapGrid.of(
            TapGridArea.entries.associateWith { area ->
                val cell = o.obj(area.storedName)
                TapGridCell(
                    tap = storedEnum(cell?.text("tap"), TapGridAction.None),
                    longTap = storedEnum(cell?.text("longTap"), TapGridAction.None),
                )
            },
        )

    fun comicsFrom(o: JsonObject): ComicReaderSettings {
        val d = ComicReaderSettings()
        val storedName = o.text("dualPageSpread")
        val stored = DualPageSpread.entries.firstOrNull { it.storedName == storedName }
        val chosen = o.bool("dualPageSpreadChosen") ?: (stored != null && stored != DualPageSpread.Off)
        return ComicReaderSettings(
            readingMode = storedEnum(o.text("readingMode"), d.readingMode),
            doubleTapAnimationSpeed = storedEnum(o.text("doubleTapAnimationSpeed"), d.doubleTapAnimationSpeed),
            animatePageTransitions = o.bool("animatePageTransitions") ?: d.animatePageTransitions,
            pageCurl = o.bool("pageCurl") ?: d.pageCurl,
            rotationLock = storedEnum(o.text("rotationLock"), d.rotationLock),
            fullScreen = o.bool("fullScreen") ?: d.fullScreen,
            showContentInCutout = o.bool("showContentInCutout") ?: d.showContentInCutout,
            keepScreenOn = o.bool("keepScreenOn") ?: d.keepScreenOn,
            showPageNumber = o.bool("showPageNumber") ?: d.showPageNumber,
            flashOnPageChange = o.bool("flashOnPageChange") ?: d.flashOnPageChange,
            brightness = o.number("brightness") ?: d.brightness,
            contrast = o.number("contrast") ?: d.contrast,
            saturation = o.number("saturation") ?: d.saturation,
            tintBlendMode = storedEnum(o.text("tintBlendMode"), d.tintBlendMode),
            grayscale = o.bool("grayscale") ?: d.grayscale,
            invert = o.bool("invert") ?: d.invert,
            paperEffect = o.bool("paperEffect") ?: d.paperEffect,
            imageBackground = storedEnum(o.text("imageBackground"), d.imageBackground),
            pageSpacing = o.number("pageSpacing") ?: d.pageSpacing,
            chapterOrder = storedEnum(o.text("chapterOrder"), d.chapterOrder),
            skipFilteredChapters = o.bool("skipFilteredChapters") ?: d.skipFilteredChapters,
            skipDuplicatedChapters = o.bool("skipDuplicatedChapters") ?: d.skipDuplicatedChapters,
            skipSubChapters = o.bool("skipSubChapters") ?: d.skipSubChapters,
            alwaysShowChapterTransition = o.bool("alwaysShowChapterTransition") ?: d.alwaysShowChapterTransition,
            cacheAhead = storedEnum(o.text("cacheAhead"), d.cacheAhead),
            sharperPages = o.bool("sharperPages") ?: d.sharperPages,
            upscaleWebtoonPages = o.bool("upscaleWebtoonPages") ?: d.upscaleWebtoonPages,
            tapZones = storedEnum(o.text("tapZones"), d.tapZones),
            invertTapZones = o.bool("invertTapZones") ?: d.invertTapZones,
            customTapGridEnabled = o.bool("customTapGridEnabled") ?: d.customTapGridEnabled,
            tapGrid = o.obj("tapGrid")?.let(::gridFrom),
            splitDoublePages = o.bool("splitDoublePages") ?: d.splitDoublePages,
            autoDetectWebtoon = o.bool("autoDetectWebtoon") ?: d.autoDetectWebtoon,
            dualPageSpread = if (chosen) stored else null,
            dualPageOnFoldable = o.bool("dualPageOnFoldable") ?: d.dualPageOnFoldable,
            spine = storedEnum(o.text("spine"), d.spine),
            spineWidth = storedEnum(o.text("spineWidth"), d.spineWidth),
            pageEdges = o.bool("pageEdges") ?: d.pageEdges,
            separateFirstPage = o.bool("separateFirstPage") ?: d.separateFirstPage,
            scaleType = storedEnum(o.text("scaleType"), d.scaleType),
            chapterNavigation = navFrom(o),
            zoomStartPosition = storedEnum(o.text("zoomStartPosition"), d.zoomStartPosition),
            cropBorders = o.bool("cropBorders") ?: d.cropBorders,
            cropBordersLongStrip = o.bool("cropBordersLongStrip"),
            autoDetectCropAmount = o.bool("autoDetectCropAmount") ?: d.autoDetectCropAmount,
            cropAmount = o.number("cropAmount") ?: d.cropAmount,
            pagedAutoZoomWidePages = o.bool("pagedAutoZoomWidePages") ?: d.pagedAutoZoomWidePages,
            pagedPanWideImages = o.bool("pagedPanWideImages") ?: d.pagedPanWideImages,
            pagedRotateWidePages = o.bool("pagedRotateWidePages") ?: d.pagedRotateWidePages,
            longStripAutoZoomWidePages = o.bool("longStripAutoZoomWidePages") ?: d.longStripAutoZoomWidePages,
            longStripPanWideImages = o.bool("longStripPanWideImages") ?: d.longStripPanWideImages,
            longStripRotateWidePages = o.bool("longStripRotateWidePages") ?: d.longStripRotateWidePages,
            volumeKeysPageTurn = o.bool("volumeKeysPageTurn") ?: d.volumeKeysPageTurn,
            volumeKeyScrollPercent =
                (
                    o.whole(
                        "volumeKeyScrollPercent",
                    ) ?: d.volumeKeyScrollPercent
                ).coerceIn(ComicReaderSettings.MIN_VOLUME_SCROLL, 100),
            invertHardwareKeys = o.bool("invertHardwareKeys") ?: d.invertHardwareKeys,
            hardwareKeysFollowReadingDirection = o.bool("hardwareKeysFollowReadingDirection") ?: d.hardwareKeysFollowReadingDirection,
            verticalNavigatorModes =
                o.array("verticalNavigatorModes")?.names()?.map { storedEnum(it, ComicReadingMode.PagedRtl) } ?: d.verticalNavigatorModes,
            tapToPauseInsteadOfHold = o.bool("tapToPauseInsteadOfHold") ?: d.tapToPauseInsteadOfHold,
            showActionsOnLongTap = o.bool("showActionsOnLongTap") ?: d.showActionsOnLongTap,
            autoDeleteReadChapters = o.bool("autoDeleteReadChapters") ?: d.autoDeleteReadChapters,
            dimmerEnabled = o.bool("dimmerEnabled") ?: d.dimmerEnabled,
            dimmerOpacity = o.number("dimmerOpacity") ?: d.dimmerOpacity,
            dimmerColor = storedEnum(o.text("dimmerColor"), d.dimmerColor),
            autoScrollSpeed = o.number("autoScrollSpeed") ?: d.autoScrollSpeed,
            postScrollTapCooldown = o.number("postScrollTapCooldown") ?: d.postScrollTapCooldown,
            longStripSidePadding = o.number("longStripSidePadding") ?: d.longStripSidePadding,
            menuHideSensitivity = storedEnum(o.text("menuHideSensitivity"), d.menuHideSensitivity),
            doubleTapToZoom = o.bool("doubleTapToZoom") ?: d.doubleTapToZoom,
            disableZoomOut = o.bool("disableZoomOut") ?: d.disableZoomOut,
            endOfChapterAlignment = storedEnum(o.text("endOfChapterAlignment"), d.endOfChapterAlignment),
            scrubberLabelStyle = storedEnum(o.text("scrubberLabelStyle"), d.scrubberLabelStyle),
            bottomBarCenterSlot = storedEnum(o.text("bottomBarCenterSlot"), d.bottomBarCenterSlot),
            infoBarEnabled = o.bool("infoBarEnabled") ?: d.infoBarEnabled,
            infoBarShowProgress = o.bool("infoBarShowProgress") ?: d.infoBarShowProgress,
            infoBarShowClock = o.bool("infoBarShowClock") ?: d.infoBarShowClock,
            infoBarShowBattery = o.bool("infoBarShowBattery") ?: d.infoBarShowBattery,
            infoBarLayout = storedEnum(o.text("infoBarLayout"), d.infoBarLayout),
            infoBarTransparent = o.bool("infoBarTransparent") ?: d.infoBarTransparent,
            chapterTitleCard = o.bool("chapterTitleCard") ?: d.chapterTitleCard,
            preloadPolicy = storedEnum(o.text("preloadPolicy"), d.preloadPolicy),
            einkMode = o.bool("einkMode") ?: d.einkMode,
            flashEveryPages = EinkRefresh.clampEvery(o.whole("flashEveryPages") ?: d.flashEveryPages),
            flashDurationMs = EinkRefresh.clampHoldMillis(o.whole("flashDurationMs") ?: d.flashDurationMs),
            flashColor = storedEnum(o.text("flashColor"), d.flashColor),
            zoomButtons = o.bool("zoomButtons") ?: d.zoomButtons,
            longStripPinchZoom = o.bool("longStripPinchZoom") ?: d.longStripPinchZoom,
            smoothWheelScroll = o.bool("smoothWheelScroll") ?: d.smoothWheelScroll,
            autoPageTurnSeconds = ComicReaderSettings.clampAutoPageTurn(o.whole("autoPageTurnSeconds") ?: d.autoPageTurnSeconds),
            autoScrollPauseWithChrome = o.bool("autoScrollPauseWithChrome") ?: d.autoScrollPauseWithChrome,
            showControlsOnScrollUp = o.bool("showControlsOnScrollUp") ?: d.showControlsOnScrollUp,
            floatingButtons = o.array("floatingButtons")?.names()?.let(::floatingButtonsOfNames) ?: emptyList(),
            floatingButtonLabels = o.bool("floatingButtonLabels") ?: d.floatingButtonLabels,
        )
    }

    fun novelsFrom(o: JsonObject): NovelReaderSettings {
        val d = NovelReaderSettings()
        // `paged` was the only paged value before right to left shipped, and it was always left to right.
        val rawMode = o.text("readingMode")
        val storedDark = storedEnum(o.text("darkPage"), d.darkPage)
        return NovelReaderSettings(
            readingMode = if (rawMode == "paged") NovelReadingMode.PagedLtr else storedEnum(rawMode, d.readingMode),
            lastPagedRtl = o.bool("lastPagedRtl") ?: d.lastPagedRtl,
            pageCurl = o.bool("pageCurl") ?: d.pageCurl,
            font = storedEnum(o.text("font"), d.font),
            fontSize = o.number("fontSize") ?: d.fontSize,
            lineSpacing = o.number("lineSpacing") ?: d.lineSpacing,
            paragraphSpacing = o.number("paragraphSpacing") ?: d.paragraphSpacing,
            margins = o.number("margins") ?: d.margins,
            textBackground = storedEnum(o.text("textBackground"), d.textBackground),
            animatePageTransitions = o.bool("animatePageTransitions") ?: d.animatePageTransitions,
            rotationLock = storedEnum(o.text("rotationLock"), d.rotationLock),
            fullScreen = o.bool("fullScreen") ?: d.fullScreen,
            keepScreenOn = o.bool("keepScreenOn") ?: d.keepScreenOn,
            showPageNumber = o.bool("showPageNumber") ?: d.showPageNumber,
            justify = o.bool("justify") ?: d.justify,
            skipChaptersMarkedRead = o.bool("skipChaptersMarkedRead") ?: d.skipChaptersMarkedRead,
            tapToPauseInsteadOfHold = o.bool("tapToPauseInsteadOfHold") ?: d.tapToPauseInsteadOfHold,
            showActionsOnLongTap = o.bool("showActionsOnLongTap") ?: d.showActionsOnLongTap,
            tapZones = storedEnum(o.text("tapZones"), d.tapZones),
            invertTapZones = o.bool("invertTapZones") ?: d.invertTapZones,
            autoDeleteReadChapters = o.bool("autoDeleteReadChapters") ?: d.autoDeleteReadChapters,
            dimmerEnabled = o.bool("dimmerEnabled") ?: d.dimmerEnabled,
            dimmerOpacity = o.number("dimmerOpacity") ?: d.dimmerOpacity,
            dimmerColor = storedEnum(o.text("dimmerColor"), d.dimmerColor),
            autoScrollSpeed = o.number("autoScrollSpeed") ?: d.autoScrollSpeed,
            marginsVertical =
                (
                    o.number(
                        "marginsVertical",
                    ) ?: d.marginsVertical
                ).coerceIn(NovelReaderSettings.MARGINS_VERTICAL_MIN, NovelReaderSettings.MARGINS_VERTICAL_MAX),
            firstLineIndent = o.bool("firstLineIndent") ?: d.firstLineIndent,
            dualPage = o.bool("dualPage") ?: d.dualPage,
            spine = storedEnum(o.text("spine"), d.spine),
            spineWidth = storedEnum(o.text("spineWidth"), d.spineWidth),
            pageEdges = o.bool("pageEdges") ?: d.pageEdges,
            autoDarkPage = o.bool("autoDarkPage") ?: d.autoDarkPage,
            darkPage = if (storedDark.isDark) storedDark else d.darkPage,
            showReadingStatus = o.bool("showReadingStatus") ?: d.showReadingStatus,
            markColor = storedEnum(o.text("markColor"), d.markColor),
            markStyle = storedEnum(o.text("markStyle"), d.markStyle),
            markSelectionOffered = o.bool("markSelectionOffered") ?: d.markSelectionOffered,
            customTapGrid = NovelReaderSettings.parseTapGrid(o.array("customTapGrid")?.names()),
            volumeKeysPageTurn = o.bool("volumeKeysPageTurn") ?: d.volumeKeysPageTurn,
            invertHardwareKeys = o.bool("invertHardwareKeys") ?: d.invertHardwareKeys,
            einkMode = o.bool("einkMode") ?: d.einkMode,
            flashOnPageChange = o.bool("flashOnPageChange") ?: d.flashOnPageChange,
            flashDurationMs =
                (
                    o.whole(
                        "flashDurationMs",
                    ) ?: d.flashDurationMs
                ).coerceIn(NovelReaderSettings.MIN_FLASH_MS, NovelReaderSettings.MAX_FLASH_MS),
            flashEveryPages = EinkRefresh.clampEvery(o.whole("flashEveryPages") ?: d.flashEveryPages),
            flashColor = storedEnum(o.text("flashColor"), d.flashColor),
            preloadPolicy = storedEnum(o.text("preloadPolicy"), d.preloadPolicy),
        )
    }
}
