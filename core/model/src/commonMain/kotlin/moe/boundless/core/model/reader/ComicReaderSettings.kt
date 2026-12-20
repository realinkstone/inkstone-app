package moe.boundless.core.model.reader

/**
 * Every comic reader preference, with the names, defaults and ranges of the Flutter `ComicReaderSettings` so the stored JSON
 * (preferences file, backup, iCloud copy) is the same document in both apps. The property names are the JSON keys. Immutable;
 * [ReaderSettingsJson] in `core/preferences` reads and writes it, and a missing or unknown key reads as the default.
 *
 * Long Strip is the default reading mode, not the pagedRtl of the React Native app: most of the catalog is webtoon style
 * (continuous vertical scroll), with right to left paged manga the minority. A source or a title can override the mode (see
 * [ReaderSettings.comicsFor]).
 */
public data class ComicReaderSettings(
    val readingMode: ComicReadingMode = ComicReadingMode.LongStrip,
    val doubleTapAnimationSpeed: DoubleTapAnimationSpeed = DoubleTapAnimationSpeed.Normal,
    val animatePageTransitions: Boolean = false,
    /** Paged modes turn with a page curl instead of a flat slide. The curl itself is a later feature. */
    val pageCurl: Boolean = true,
    val rotationLock: RotationLock = RotationLock.Automatic,
    val fullScreen: Boolean = true,
    /** Android, in Full Screen: pages fill the camera cutout too, so no black bar sits above them. */
    val showContentInCutout: Boolean = true,
    val keepScreenOn: Boolean = false,
    val showPageNumber: Boolean = true,
    val flashOnPageChange: Boolean = false,
    /** Percent, 50 to 150, 100 unchanged. */
    val brightness: Double = 100.0,
    /** Percent, 50 to 150, 100 unchanged. */
    val contrast: Double = 100.0,
    /** Percent, 0 to 100, 100 unchanged. */
    val saturation: Double = 100.0,
    val tintBlendMode: TintBlendMode = TintBlendMode.Normal,
    val grayscale: Boolean = false,
    val invert: Boolean = false,
    /** A warm paper cast on the page, applied after brightness and contrast. */
    val paperEffect: Boolean = false,
    val imageBackground: ImageBackground = ImageBackground.Black,
    /** Points, 0 to 24. The gap between pages in the modes that have one. */
    val pageSpacing: Double = 0.0,
    val chapterOrder: ChapterOrder = ChapterOrder.NewestFirst,
    val skipFilteredChapters: Boolean = false,
    val skipDuplicatedChapters: Boolean = false,
    /** Broadens duplicate grouping from the exact number to the whole number part, so 5.1 and 5.2 collapse into 5. */
    val skipSubChapters: Boolean = false,
    val alwaysShowChapterTransition: Boolean = true,
    val cacheAhead: CacheAhead = CacheAhead.Standard,
    val sharperPages: Boolean = false,
    /** Long strip only: sharpen each page with the on device upscaler. A later feature, the setting is stored now. */
    val upscaleWebtoonPages: Boolean = false,
    val tapZones: TapZones = TapZones.DefaultZones,
    val invertTapZones: Boolean = false,
    /** When true, [effectiveTapGrid] replaces [tapZones] for taps and long taps. */
    val customTapGridEnabled: Boolean = false,
    /** The custom layout, null until it is first edited or switched on. */
    val tapGrid: ReaderTapGrid? = null,
    val splitDoublePages: Boolean = false,
    /** Sample a few pages of a new chapter to decide long strip against paged for a title with no choice of its own. */
    val autoDetectWebtoon: Boolean = false,
    /** Null until the reader picks one, so a tablet keeps its own default. See [dualPageSpreadFor]. */
    val dualPageSpread: DualPageSpread? = null,
    val dualPageOnFoldable: Boolean = false,
    val spine: SpineStyle = SpineStyle.Soft,
    val spineWidth: SpineWidth = SpineWidth.Medium,
    val pageEdges: Boolean = false,
    val separateFirstPage: Boolean = false,
    val scaleType: ScaleType = ScaleType.FitWidth,
    /** How chapters follow each other. The one stored home of the choice, pull options, preload and skip read. */
    val chapterNavigation: ChapterNavigationSettings = ChapterNavigationSettings(),
    val zoomStartPosition: ZoomStartPosition = ZoomStartPosition.Automatic,
    val cropBorders: Boolean = false,
    /** Null follows [cropBorders], so a save from before the split crops both. */
    val cropBordersLongStrip: Boolean? = null,
    val autoDetectCropAmount: Boolean = false,
    /** Percent, 0 to 25. */
    val cropAmount: Double = 5.0,
    val pagedAutoZoomWidePages: Boolean = false,
    val pagedPanWideImages: Boolean = false,
    val pagedRotateWidePages: Boolean = false,
    val longStripAutoZoomWidePages: Boolean = false,
    val longStripPanWideImages: Boolean = false,
    val longStripRotateWidePages: Boolean = false,
    /** Android only: the volume buttons turn pages while a comic reader is in front. */
    val volumeKeysPageTurn: Boolean = false,
    /** Percent of the viewport a volume key scrolls a long strip, 10 to 100. */
    val volumeKeyScrollPercent: Int = 90,
    /** Flips volume keys, arrow keys, Space and Page Up or Down together. Tap zones keep their own invert. */
    val invertHardwareKeys: Boolean = false,
    /** Left and Right arrows mean physical left and right in a right to left paged mode. */
    val hardwareKeysFollowReadingDirection: Boolean = false,
    val verticalNavigatorModes: List<ComicReadingMode> = emptyList(),
    val tapToPauseInsteadOfHold: Boolean = false,
    val showActionsOnLongTap: Boolean = true,
    val autoDeleteReadChapters: Boolean = false,
    val dimmerEnabled: Boolean = false,
    /** Percent, 0 to 80. */
    val dimmerOpacity: Double = 40.0,
    val dimmerColor: DimmerColor = DimmerColor.Black,
    /** Points per second, 20 to 600. */
    val autoScrollSpeed: Double = 60.0,
    /** Seconds, 0 to 2. After auto scroll stops, a tap in this window is ignored so the lifting finger does not also turn a page. */
    val postScrollTapCooldown: Double = 0.5,
    /** Points, 0 to 800. Horizontal padding around each page in a long strip. */
    val longStripSidePadding: Double = 0.0,
    val menuHideSensitivity: HideSensitivity = HideSensitivity.Low,
    val doubleTapToZoom: Boolean = true,
    /** When true a zoom cannot go below 1x. */
    val disableZoomOut: Boolean = false,
    val endOfChapterAlignment: EndOfChapterAlignment = EndOfChapterAlignment.Center,
    val scrubberLabelStyle: ScrubberLabelStyle = ScrubberLabelStyle.PageCount,
    val bottomBarCenterSlot: BottomBarCenterSlot = BottomBarCenterSlot.AutoScrollButton,
    /** A thin line of chapter, page, clock and battery shown while the reader controls are hidden. */
    val infoBarEnabled: Boolean = false,
    val infoBarShowProgress: Boolean = true,
    val infoBarShowClock: Boolean = true,
    val infoBarShowBattery: Boolean = true,
    val infoBarLayout: InfoBarLayout = InfoBarLayout.Centered,
    /** Outlined text with no scrim, instead of text over a soft top gradient. */
    val infoBarTransparent: Boolean = true,
    /** Shows a small card with the new chapter's name briefly when the reader moves into it, in comics and in novels. */
    val chapterTitleCard: Boolean = false,
    val preloadPolicy: NetworkGate = NetworkGate.Always,
    /** Android only: flash on every page change and no page curl or animated transitions. Read through [EinkRefresh.active]. */
    val einkMode: Boolean = false,
    /** Flash on every Nth page turn, 1 to 10. */
    val flashEveryPages: Int = 1,
    /** Milliseconds the flash is held, 50 to 1000. */
    val flashDurationMs: Int = EinkRefresh.DEFAULT_HOLD_MILLIS,
    val flashColor: FlashColor = FlashColor.White,
    /** Plus and minus buttons that zoom a paged page. */
    val zoomButtons: Boolean = false,
    /** Long strip only: whether a two finger pinch or a double tap zooms a page. */
    val longStripPinchZoom: Boolean = true,
    /** A mouse wheel glides the strip along. A later feature, the setting is stored now. */
    val smoothWheelScroll: Boolean = true,
    /** Seconds between automatic page turns in the paged modes, 0 for off, otherwise 2 to 60. */
    val autoPageTurnSeconds: Int = 0,
    /** Auto scroll and auto page turn wait while the reader controls are shown. */
    val autoScrollPauseWithChrome: Boolean = false,
    /** In a scrolling reader, comic or novel: scrolling up shows the controls and scrolling down hides them. */
    val showControlsOnScrollUp: Boolean = false,
    /** Round buttons pinned to the reader, in pick order, at most four. */
    val floatingButtons: List<ReaderFloatingButton> = emptyList(),
    val floatingButtonLabels: Boolean = false,
) {
    /** The custom layout in force: the stored one, else the current preset. */
    public val effectiveTapGrid: ReaderTapGrid
        get() = tapGrid ?: ReaderTapGrid.fromPreset(tapZones, longTapMenu = showActionsOnLongTap)

    /**
     * True when scrolling up shows the controls and scrolling down hides them: the setting is on, or a custom tap grid has no
     * cell that toggles the controls, so a tap could never bring them back.
     */
    public val scrollRevealsChrome: Boolean
        get() =
            showControlsOnScrollUp ||
                (customTapGridEnabled && TapGridArea.entries.none { effectiveTapGrid.cell(it).tap == TapGridAction.ToggleControls })

    /** True while no spread mode has been picked. */
    public val dualPageSpreadIsDefault: Boolean get() = dualPageSpread == null

    /** The spread mode in effect: a tablet window pairs landscape pages by default. */
    public fun dualPageSpreadFor(tablet: Boolean): DualPageSpread =
        dualPageSpread ?: if (tablet) DualPageSpread.Landscape else DualPageSpread.Off

    /** Whether long strip pages are cropped. */
    public val cropLongStrip: Boolean get() = cropBordersLongStrip ?: cropBorders

    /** The old Chapter Transition value, derived from [chapterNavigation]. */
    public val chapterTransitionMode: ChapterTransitionMode get() = chapterNavigation.legacyTransition

    /** The old Pull to Change Chapter toggle, derived: true in Pull. */
    public val longStripPullToChangeChapter: Boolean get() = chapterNavigation.isPull

    /** The old Skip Chapters Marked Read, derived: the same value as Skip Read Chapters. */
    public val skipChaptersMarkedRead: Boolean get() = chapterNavigation.skipReadChapters

    /** Whether this layout is a long strip. */
    public val isLongStrip: Boolean get() = readingMode.isLongStrip

    /** The gap between long strip pages: the page spacing in the gaps layout, none in the other. */
    public val stripGap: Double get() = if (readingMode == ComicReadingMode.LongStripWithGaps) pageSpacing else 0.0

    /** The two e-ink derived switches, computed at read time and never written over the saved values. */
    public fun einkActive(supported: Boolean): Boolean = EinkRefresh.active(einkMode, supported)

    /** A copy with the slider and stepper fields held to their ranges, for a change that came from a screen or a backup. */
    public fun normalized(): ComicReaderSettings =
        copy(
            brightness = brightness.coerceIn(BRIGHTNESS_MIN, BRIGHTNESS_MAX),
            contrast = contrast.coerceIn(BRIGHTNESS_MIN, BRIGHTNESS_MAX),
            saturation = saturation.coerceIn(0.0, 100.0),
            pageSpacing = pageSpacing.coerceIn(0.0, MAX_PAGE_SPACING),
            cropAmount = cropAmount.coerceIn(0.0, MAX_CROP),
            volumeKeyScrollPercent = volumeKeyScrollPercent.coerceIn(MIN_VOLUME_SCROLL, 100),
            dimmerOpacity = dimmerOpacity.coerceIn(0.0, MAX_DIMMER),
            autoScrollSpeed = autoScrollSpeed.coerceIn(MIN_SCROLL_SPEED, MAX_SCROLL_SPEED),
            postScrollTapCooldown = postScrollTapCooldown.coerceIn(0.0, MAX_COOLDOWN),
            longStripSidePadding = longStripSidePadding.coerceIn(0.0, MAX_SIDE_PADDING),
            flashEveryPages = EinkRefresh.clampEvery(flashEveryPages),
            flashDurationMs = EinkRefresh.clampHoldMillis(flashDurationMs),
            autoPageTurnSeconds = clampAutoPageTurn(autoPageTurnSeconds),
            floatingButtons = floatingButtons.distinct().take(MAX_FLOATING_BUTTONS),
        )

    /** Ranges and the rules the old keys fold through. */
    public companion object {
        /** Lowest brightness and contrast percent. */
        public const val BRIGHTNESS_MIN: Double = 50.0

        /** Highest brightness and contrast percent. */
        public const val BRIGHTNESS_MAX: Double = 150.0

        /** Widest gap between pages in points. */
        public const val MAX_PAGE_SPACING: Double = 24.0

        /** Largest crop percent. */
        public const val MAX_CROP: Double = 25.0

        /** Smallest volume key scroll distance percent. */
        public const val MIN_VOLUME_SCROLL: Int = 10

        /** Strongest dimmer percent. */
        public const val MAX_DIMMER: Double = 80.0

        /** Slowest auto scroll in points per second. */
        public const val MIN_SCROLL_SPEED: Double = 20.0

        /** Fastest auto scroll in points per second. */
        public const val MAX_SCROLL_SPEED: Double = 600.0

        /** Longest tap cooldown after auto scroll, in seconds. */
        public const val MAX_COOLDOWN: Double = 2.0

        /** Widest long strip side padding in points. */
        public const val MAX_SIDE_PADDING: Double = 800.0

        /** An auto page turn interval: anything under 2 seconds is off, anything over 60 is 60. */
        public fun clampAutoPageTurn(seconds: Int): Int =
            if (seconds < 2) {
                0
            } else if (seconds > 60) {
                60
            } else {
                seconds
            }
    }
}
