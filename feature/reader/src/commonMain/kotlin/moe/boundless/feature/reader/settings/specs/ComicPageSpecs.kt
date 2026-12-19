package moe.boundless.feature.reader.settings.specs

import moe.boundless.core.model.reader.BottomBarCenterSlot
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
import moe.boundless.core.model.reader.MAX_FLOATING_BUTTONS
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.ScrubberLabelStyle
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.SpineWidth
import moe.boundless.core.model.reader.TintBlendMode
import moe.boundless.core.model.reader.ZoomStartPosition
import moe.boundless.core.model.reader.storedName
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.settings.SettingOption
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingSpec
import moe.boundless.feature.reader.settings.SettingValue
import moe.boundless.feature.reader.settings.Specs

/** The picks that are on offer on this device: Rotate Screen means nothing where the window cannot lock its orientation. */
internal fun ComicReaderSettings.pickedFloatingButtons(device: ReaderDevice): List<ReaderFloatingButton> =
    floatingButtons.filter {
        it !=
            ReaderFloatingButton.RotateScreen ||
            !device.rotationLockIgnored
    }

/** The comic rows about what a page looks like and how the reader behaves while it is open. */
internal object ComicPageSpecs {
    val display: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.choice(
                "rotationLock",
                RotationLock.entries,
                { it.rotationLock },
                { s, v -> s.copy(rotationLock = v) },
                offered = { !it.rotationLockIgnored },
            ),
            Specs.toggle("fullScreen", { it.fullScreen }, { s, v -> s.copy(fullScreen = v) }),
            Specs.toggle("keepScreenOn", { it.keepScreenOn }, { s, v -> s.copy(keepScreenOn = v) }),
            Specs.toggle("showPageNumber", { it.showPageNumber }, { s, v -> s.copy(showPageNumber = v) }, offered = notOnDesktop),
            Specs.toggle(
                "showContentInCutout",
                { it.showContentInCutout },
                { s, v -> s.copy(showContentInCutout = v) },
                offered = { it.supportsCutoutChoice },
            ),
            Specs.choice(
                "scrubberLabelStyle",
                ScrubberLabelStyle.entries,
                { it.scrubberLabelStyle },
                { s, v -> s.copy(scrubberLabelStyle = v) },
                offered = notOnDesktop,
            ),
            Specs.toggle("infoBarEnabled", { it.infoBarEnabled }, { s, v -> s.copy(infoBarEnabled = v) }),
            Specs.toggle(
                "infoBarShowProgress",
                { it.infoBarShowProgress },
                { s, v -> s.copy(infoBarShowProgress = v) },
                enabled = { s, _ -> s.infoBarEnabled },
            ),
            Specs.toggle(
                "infoBarShowClock",
                { it.infoBarShowClock },
                { s, v -> s.copy(infoBarShowClock = v) },
                enabled = { s, _ -> s.infoBarEnabled },
            ),
            Specs.toggle(
                "infoBarShowBattery",
                { it.infoBarShowBattery },
                { s, v -> s.copy(infoBarShowBattery = v) },
                enabled = { s, _ -> s.infoBarEnabled },
                offered = notOnDesktop,
            ),
            Specs.choice(
                "infoBarLayout",
                InfoBarLayout.entries,
                { it.infoBarLayout },
                { s, v -> s.copy(infoBarLayout = v) },
                enabled = { s, _ -> s.infoBarEnabled },
            ),
            Specs.toggle(
                "infoBarTransparent",
                { it.infoBarTransparent },
                { s, v -> s.copy(infoBarTransparent = v) },
                enabled = { s, _ -> s.infoBarEnabled },
            ),
        )

    // The spine rows only mean something where two pages can sit side by side, and the width and edges only for a Prominent spine.
    val pageTurning: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.toggle("animatePageTransitions", { it.animatePageTransitions }, { s, v -> s.copy(animatePageTransitions = v) }),
            Specs.toggle("pageCurl", { it.pageCurl }, { s, v -> s.copy(pageCurl = v) }, offered = { it.supportsPageCurl }),
            Specs.choice(
                "spine",
                SpineStyle.entries,
                { it.spine },
                { s, v -> s.copy(spine = v) },
                shown = { s, d -> s.spreadPossible(d) },
                offered = notOnDesktop,
            ),
            Specs.choice(
                "spineWidth",
                SpineWidth.entries,
                { it.spineWidth },
                { s, v -> s.copy(spineWidth = v) },
                shown = { s, d -> s.spreadPossible(d) && s.spine == SpineStyle.Prominent },
                offered = notOnDesktop,
            ),
            Specs.toggle(
                "pageEdges",
                { it.pageEdges },
                { s, v -> s.copy(pageEdges = v) },
                shown = { s, d -> s.spreadPossible(d) && s.spine == SpineStyle.Prominent },
                offered = notOnDesktop,
            ),
        )

    // The tuning follows the flash: on with the plain switch, or with e-ink mode on a device that has it.
    val eink: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.toggle("einkMode", { it.einkMode }, { s, v -> s.copy(einkMode = v) }, offered = androidOnly),
            Specs.toggle("flashOnPageChange", { it.flashOnPageChange }, { s, v -> s.copy(flashOnPageChange = v) }),
            Specs.intSlider(
                "flashEveryPages",
                EinkRefresh.MIN_EVERY_PAGES,
                EinkRefresh.MAX_EVERY_PAGES,
                1,
                { it.flashEveryPages },
                { s, v -> s.copy(flashEveryPages = v) },
                enabled = { s, d -> s.flashTuningOn(d) },
            ),
            Specs.intSlider(
                "flashDurationMs",
                EinkRefresh.MIN_HOLD_MILLIS,
                EinkRefresh.MAX_HOLD_MILLIS,
                10,
                { it.flashDurationMs },
                { s, v -> s.copy(flashDurationMs = v) },
                enabled = { s, d -> s.flashTuningOn(d) },
            ),
            Specs.choice(
                "flashColor",
                FlashColor.entries,
                { it.flashColor },
                { s, v -> s.copy(flashColor = v) },
                enabled = { s, d -> s.flashTuningOn(d) },
            ),
        )

    val readingMode: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.choice("readingMode", ComicReadingMode.entries, { it.readingMode }, { s, v -> s.copy(readingMode = v) }),
            Specs.choice(
                "doubleTapAnimationSpeed",
                DoubleTapAnimationSpeed.entries,
                { it.doubleTapAnimationSpeed },
                { s, v -> s.copy(doubleTapAnimationSpeed = v) },
                offered = notOnDesktop,
            ),
            Specs.toggle("autoDetectWebtoon", { it.autoDetectWebtoon }, { s, v -> s.copy(autoDetectWebtoon = v) }),
        )

    val colorFilter: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.slider(
                "brightness",
                ComicReaderSettings.BRIGHTNESS_MIN,
                ComicReaderSettings.BRIGHTNESS_MAX,
                1.0,
                { it.brightness },
                { s, v -> s.copy(brightness = v) },
            ),
            Specs.slider(
                "contrast",
                ComicReaderSettings.BRIGHTNESS_MIN,
                ComicReaderSettings.BRIGHTNESS_MAX,
                1.0,
                { it.contrast },
                { s, v -> s.copy(contrast = v) },
            ),
            Specs.slider("saturation", 0.0, 100.0, 1.0, { it.saturation }, { s, v -> s.copy(saturation = v) }),
            Specs.choice("tintBlendMode", TintBlendMode.entries, { it.tintBlendMode }, { s, v -> s.copy(tintBlendMode = v) }),
            Specs.toggle("grayscale", { it.grayscale }, { s, v -> s.copy(grayscale = v) }),
            Specs.toggle("invert", { it.invert }, { s, v -> s.copy(invert = v) }),
            Specs.toggle("paperEffect", { it.paperEffect }, { s, v -> s.copy(paperEffect = v) }),
            Specs.toggle("dimmerEnabled", { it.dimmerEnabled }, { s, v -> s.copy(dimmerEnabled = v) }),
            Specs.slider(
                "dimmerOpacity",
                0.0,
                ComicReaderSettings.MAX_DIMMER,
                5.0,
                { it.dimmerOpacity },
                { s, v -> s.copy(dimmerOpacity = v) },
                enabled = { s, _ -> s.dimmerEnabled },
            ),
            Specs.choice(
                "dimmerColor",
                DimmerColor.entries,
                { it.dimmerColor },
                { s, v -> s.copy(dimmerColor = v) },
                enabled = { s, _ -> s.dimmerEnabled },
            ),
        )

    val background: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.choice("imageBackground", ImageBackground.entries, { it.imageBackground }, { s, v -> s.copy(imageBackground = v) }),
            Specs.slider(
                "pageSpacing",
                0.0,
                ComicReaderSettings.MAX_PAGE_SPACING,
                1.0,
                { it.pageSpacing },
                { s, v -> s.copy(pageSpacing = v) },
            ),
        )

    val readingBehavior: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.toggle(
                "alwaysShowChapterTransition",
                { it.alwaysShowChapterTransition },
                { s, v -> s.copy(alwaysShowChapterTransition = v) },
            ),
            Specs.toggle("chapterTitleCard", { it.chapterTitleCard }, { s, v -> s.copy(chapterTitleCard = v) }),
            Specs.slider(
                "autoScrollSpeed",
                ComicReaderSettings.MIN_SCROLL_SPEED,
                ComicReaderSettings.MAX_SCROLL_SPEED,
                1.0,
                { it.autoScrollSpeed },
                { s, v -> s.copy(autoScrollSpeed = v) },
            ),
            Specs.toggle(
                "autoScrollPauseWithChrome",
                { it.autoScrollPauseWithChrome },
                { s, v -> s.copy(autoScrollPauseWithChrome = v) },
            ),
            Specs.toggle(
                "showControlsOnScrollUp",
                { it.showControlsOnScrollUp },
                { s, v -> s.copy(showControlsOnScrollUp = v) },
                offered = { it.supportsScrollReveal },
            ),
            // 0 is Off; a step to 1 reads as Off too, as the Flutter slider that starts at 1 does.
            Specs.intSlider("autoPageTurnSeconds", 0, 60, 1, { it.autoPageTurnSeconds }, { s, v -> s.copy(autoPageTurnSeconds = v) }),
            Specs.choice(
                "menuHideSensitivity",
                HideSensitivity.entries,
                { it.menuHideSensitivity },
                { s, v -> s.copy(menuHideSensitivity = v) },
            ),
        )

    // Dual Page Spread is every device's row (a phone in landscape pairs too); Pair Pages on Unfolded Foldables is Android's.
    val dualPageSpread: SettingSpec<ComicReaderSettings> =
        SettingSpec(
            "dualPageSpread",
            { s, d ->
                SettingRow.Choice(
                    "dualPageSpread",
                    DualPageSpread.entries.map { SettingOption(it.storedName) },
                    s.dualPageSpreadFor(tablet = d.isLargeWindow).storedName,
                )
            },
            { s, v ->
                DualPageSpread.entries
                    .firstOrNull { v is SettingValue.Option && it.storedName == v.id }
                    ?.let { s.copy(dualPageSpread = it) } ?: s
            },
        )

    val paged: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.toggle("splitDoublePages", { it.splitDoublePages }, { s, v -> s.copy(splitDoublePages = v) }),
            dualPageSpread,
            Specs.toggle(
                "dualPageOnFoldable",
                { it.dualPageOnFoldable },
                { s, v -> s.copy(dualPageOnFoldable = v) },
                offered = androidHardware,
            ),
            Specs.toggle("separateFirstPage", { it.separateFirstPage }, { s, v -> s.copy(separateFirstPage = v) }),
            Specs.choice("scaleType", ScaleType.entries, { it.scaleType }, { s, v -> s.copy(scaleType = v) }),
            Specs.choice(
                "zoomStartPosition",
                ZoomStartPosition.entries,
                { it.zoomStartPosition },
                { s, v -> s.copy(zoomStartPosition = v) },
            ),
            // An old save crops both: turning the paged crop off first pins the strip to what it showed.
            Specs.toggle(
                "cropBorders",
                { it.cropBorders },
                { s, v -> s.copy(cropBordersLongStrip = s.cropBordersLongStrip ?: s.cropBorders, cropBorders = v) },
            ),
            Specs.toggle("cropBordersLongStrip", { it.cropLongStrip }, { s, v -> s.copy(cropBordersLongStrip = v) }),
            Specs.toggle(
                "autoDetectCropAmount",
                { it.autoDetectCropAmount },
                { s, v -> s.copy(autoDetectCropAmount = v) },
                enabled = { s, _ -> s.cropBorders || s.cropLongStrip },
            ),
            Specs.slider(
                "cropAmount",
                0.0,
                ComicReaderSettings.MAX_CROP,
                1.0,
                { it.cropAmount },
                { s, v -> s.copy(cropAmount = v) },
                enabled = { s, _ -> s.cropBorders || s.cropLongStrip },
            ),
            Specs.toggle("pagedAutoZoomWidePages", { it.pagedAutoZoomWidePages }, { s, v -> s.copy(pagedAutoZoomWidePages = v) }),
            Specs.toggle("pagedPanWideImages", { it.pagedPanWideImages }, { s, v -> s.copy(pagedPanWideImages = v) }),
            Specs.toggle("pagedRotateWidePages", { it.pagedRotateWidePages }, { s, v -> s.copy(pagedRotateWidePages = v) }),
            Specs.toggle(
                "longStripAutoZoomWidePages",
                { it.longStripAutoZoomWidePages },
                { s, v -> s.copy(longStripAutoZoomWidePages = v) },
            ),
            Specs.toggle("longStripPanWideImages", { it.longStripPanWideImages }, { s, v -> s.copy(longStripPanWideImages = v) }),
            Specs.toggle("longStripRotateWidePages", { it.longStripRotateWidePages }, { s, v -> s.copy(longStripRotateWidePages = v) }),
            Specs.slider(
                "longStripSidePadding",
                0.0,
                ComicReaderSettings.MAX_SIDE_PADDING,
                1.0,
                { it.longStripSidePadding },
                { s, v -> s.copy(longStripSidePadding = v) },
            ),
            Specs.choice(
                "endOfChapterAlignment",
                EndOfChapterAlignment.entries,
                { it.endOfChapterAlignment },
                { s, v -> s.copy(endOfChapterAlignment = v) },
            ),
            Specs.toggle("longStripPinchZoom", { it.longStripPinchZoom }, { s, v -> s.copy(longStripPinchZoom = v) }),
            // A wheel to speak of is a desktop pointer's.
            Specs.toggle(
                "smoothWheelScroll",
                { it.smoothWheelScroll },
                { s, v -> s.copy(smoothWheelScroll = v) },
                offered = androidHardware,
            ),
        )

    val navigation: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.slider(
                "postScrollTapCooldown",
                0.0,
                ComicReaderSettings.MAX_COOLDOWN,
                0.1,
                { it.postScrollTapCooldown },
                { s, v -> s.copy(postScrollTapCooldown = v) },
            ),
            Specs.toggle("doubleTapToZoom", { it.doubleTapToZoom }, { s, v -> s.copy(doubleTapToZoom = v) }),
            Specs.toggle("disableZoomOut", { it.disableZoomOut }, { s, v -> s.copy(disableZoomOut = v) }),
            Specs.choice(
                "bottomBarCenterSlot",
                BottomBarCenterSlot.entries,
                { it.bottomBarCenterSlot },
                { s, v -> s.copy(bottomBarCenterSlot = v) },
            ),
            Specs.toggle("zoomButtons", { it.zoomButtons }, { s, v -> s.copy(zoomButtons = v) }),
        )

    val actions: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.custom(
                "floatingButtons",
                { s, d -> SettingRow.FloatingButtons("floatingButtons", s.pickedFloatingButtons(d), MAX_FLOATING_BUTTONS) },
            ),
            Specs.toggle("floatingButtonLabels", { it.floatingButtonLabels }, { s, v -> s.copy(floatingButtonLabels = v) }),
        )
}
