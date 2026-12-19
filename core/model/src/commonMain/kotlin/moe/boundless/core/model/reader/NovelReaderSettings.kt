package moe.boundless.core.model.reader

/**
 * Every novel reader preference, with the names and defaults of the Flutter `NovelReaderSettings`. The property names are the
 * JSON keys of the stored document, so the backup importer copies them. Immutable; [ReaderSettingsJson] reads and writes it.
 * A font size, margin or spacing is a percent or a multiplier the layout multiplies, never a point size, so the same value
 * reads the same on every device and window.
 */
public data class NovelReaderSettings(
    val readingMode: NovelReadingMode = NovelReadingMode.Scroll,
    /** Which paged direction Paged returns to after a switch through Scroll. */
    val lastPagedRtl: Boolean = false,
    val pageCurl: Boolean = true,
    val font: NovelFont = NovelFont.System,
    /** Percent of the platform's body size, 100 default. */
    val fontSize: Double = 100.0,
    /** Multiplier on the font's own line height, 1 default. */
    val lineSpacing: Double = 1.0,
    /** Points between paragraphs, 14 default. */
    val paragraphSpacing: Double = 14.0,
    /** Percent of the reading measure, 100 default. */
    val margins: Double = 100.0,
    val textBackground: TextBackground = TextBackground.Paper,
    val animatePageTransitions: Boolean = false,
    val rotationLock: RotationLock = RotationLock.Automatic,
    val fullScreen: Boolean = true,
    val keepScreenOn: Boolean = false,
    val showPageNumber: Boolean = true,
    val justify: Boolean = false,
    val skipChaptersMarkedRead: Boolean = false,
    val tapToPauseInsteadOfHold: Boolean = false,
    val showActionsOnLongTap: Boolean = true,
    val tapZones: TapZones = TapZones.DefaultZones,
    val invertTapZones: Boolean = false,
    val autoDeleteReadChapters: Boolean = false,
    val dimmerEnabled: Boolean = false,
    val dimmerOpacity: Double = 40.0,
    val dimmerColor: DimmerColor = DimmerColor.Black,
    /** Points per second in Scroll mode. */
    val autoScrollSpeed: Double = 30.0,
    /** Percent of the vertical padding, 50 to 150, 100 default. */
    val marginsVertical: Double = 100.0,
    /** Indents the first line of a paragraph the way a printed book does. */
    val firstLineIndent: Boolean = false,
    val dualPage: Boolean = true,
    val spine: SpineStyle = SpineStyle.Soft,
    val spineWidth: SpineWidth = SpineWidth.Medium,
    val pageEdges: Boolean = false,
    /** Switches to [darkPage] while the app is in dark appearance. */
    val autoDarkPage: Boolean = false,
    val darkPage: TextBackground = TextBackground.Dark,
    /** A line with the chapter name and the position at the foot of the page, shown while the toolbar is hidden. */
    val showReadingStatus: Boolean = false,
    val markColor: MarkColor = MarkColor.Yellow,
    val markStyle: MarkStyle = MarkStyle.Highlighter,
    /** Whether the highlight action has been offered on a selection yet. */
    val markSelectionOffered: Boolean = false,
    /** The custom tap layout as nine tap actions in [TapGridArea] order, or null to use [tapZones]. */
    val customTapGrid: List<TapGridAction>? = null,
    val volumeKeysPageTurn: Boolean = false,
    val invertHardwareKeys: Boolean = false,
    val einkMode: Boolean = false,
    val flashOnPageChange: Boolean = false,
    val flashDurationMs: Int = DEFAULT_FLASH_MS,
    val flashEveryPages: Int = 1,
    val flashColor: FlashColor = FlashColor.White,
    val preloadPolicy: NetworkGate = NetworkGate.Always,
) {
    /** The custom grid as a tap grid, or null when none is set. Long taps do nothing in a custom novel grid. */
    public val effectiveTapGrid: ReaderTapGrid?
        get() {
            val grid = customTapGrid ?: return null
            return ReaderTapGrid.of(TapGridArea.entries.associateWith { TapGridCell(tap = grid[it.ordinal]) })
        }

    /** The page in force: [darkPage] while Auto Dark Page is on and the app is dark, else [textBackground]. */
    public fun effectiveBackground(appIsDark: Boolean): TextBackground = if (autoDarkPage && appIsDark) darkPage else textBackground

    /** A copy with the appearance fields back at their defaults and the behavior fields left alone. */
    public fun resetAppearance(): NovelReaderSettings {
        val d = NovelReaderSettings()
        return copy(
            font = d.font,
            fontSize = d.fontSize,
            lineSpacing = d.lineSpacing,
            paragraphSpacing = d.paragraphSpacing,
            margins = d.margins,
            justify = d.justify,
            textBackground = d.textBackground,
            dimmerEnabled = d.dimmerEnabled,
            dimmerOpacity = d.dimmerOpacity,
            dimmerColor = d.dimmerColor,
            marginsVertical = d.marginsVertical,
            firstLineIndent = d.firstLineIndent,
            autoDarkPage = d.autoDarkPage,
            darkPage = d.darkPage,
        )
    }

    /** A copy switched between Scroll and Paged. Paged goes back to the direction it last had. */
    public fun withLayout(paged: Boolean): NovelReaderSettings =
        copy(
            readingMode =
                if (paged) {
                    if (lastPagedRtl) NovelReadingMode.PagedRtl else NovelReadingMode.PagedLtr
                } else {
                    NovelReadingMode.Scroll
                },
        )

    /** A copy with the text one step larger or smaller (the top bar buttons), held to [FONT_SIZE_MIN] to [FONT_SIZE_MAX]. */
    public fun withFontStep(increase: Boolean): NovelReaderSettings =
        copy(
            fontSize =
                (
                    fontSize +
                        if (increase) FONT_SIZE_STEP else -FONT_SIZE_STEP
                ).coerceIn(FONT_SIZE_MIN, FONT_SIZE_MAX),
        )

    /** A copy with the paged direction set. Does nothing in Scroll, which has no direction. */
    public fun withDirection(rtl: Boolean): NovelReaderSettings =
        if (!readingMode.isPaged) {
            this
        } else {
            copy(readingMode = if (rtl) NovelReadingMode.PagedRtl else NovelReadingMode.PagedLtr, lastPagedRtl = rtl)
        }

    /** A copy with the numeric fields held to their ranges and the dark page choice held to a dark page. */
    public fun normalized(): NovelReaderSettings =
        copy(
            marginsVertical = marginsVertical.coerceIn(MARGINS_VERTICAL_MIN, MARGINS_VERTICAL_MAX),
            flashDurationMs = flashDurationMs.coerceIn(MIN_FLASH_MS, MAX_FLASH_MS),
            flashEveryPages = EinkRefresh.clampEvery(flashEveryPages),
            darkPage = if (darkPage.isDark) darkPage else TextBackground.Dark,
        )

    /** Defaults, ranges and the stored shapes. */
    public companion object {
        /** The novel reader's default flash hold in milliseconds. */
        public const val DEFAULT_FLASH_MS: Int = 300

        /** Shortest flash hold. The same as the comic reader's, because one E-Ink tuning row on General writes both. */
        public const val MIN_FLASH_MS: Int = EinkRefresh.MIN_HOLD_MILLIS

        /** Longest flash hold. */
        public const val MAX_FLASH_MS: Int = EinkRefresh.MAX_HOLD_MILLIS

        /** What one press of the font buttons of the top bar changes, in percent. */
        public const val FONT_SIZE_STEP: Double = 10.0

        /** Smallest size the font buttons reach. */
        public const val FONT_SIZE_MIN: Double = 80.0

        /** Largest size the font buttons reach. */
        public const val FONT_SIZE_MAX: Double = 160.0

        /** Smallest vertical margins percent. */
        public const val MARGINS_VERTICAL_MIN: Double = 50.0

        /** Largest vertical margins percent. */
        public const val MARGINS_VERTICAL_MAX: Double = 150.0

        /** The keys Reset Novel Reader Settings puts back. The behavior keys are exempt: a reset never changes how pages turn. */
        public val RESET_KEYS: Set<String> =
            setOf(
                "font",
                "fontSize",
                "lineSpacing",
                "paragraphSpacing",
                "margins",
                "justify",
                "textBackground",
                "dimmerEnabled",
                "dimmerOpacity",
                "dimmerColor",
                "marginsVertical",
                "firstLineIndent",
                "autoDarkPage",
                "darkPage",
            )

        /** The nine tap actions of a preset, in [TapGridArea] order. */
        public fun gridFromPreset(preset: TapZones): List<TapGridAction> {
            val grid = ReaderTapGrid.fromPreset(preset)
            return TapGridArea.entries.map { grid.cell(it).tap }
        }

        /** Stored names as a tap grid: null unless there are exactly nine and every one is known. */
        public fun parseTapGrid(names: List<String>?): List<TapGridAction>? {
            if (names == null || names.size != TapGridArea.entries.size) return null
            val grid = ArrayList<TapGridAction>(names.size)
            for (name in names) {
                grid.add(TapGridAction.entries.firstOrNull { it.storedName == name } ?: return null)
            }
            return grid
        }
    }
}
