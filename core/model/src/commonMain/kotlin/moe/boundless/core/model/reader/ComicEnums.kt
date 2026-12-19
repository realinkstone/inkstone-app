package moe.boundless.core.model.reader

/** How a comic is laid out. */
public enum class ComicReadingMode {
    PagedLtr,
    PagedRtl,
    PagedVertical,
    LongStrip,
    LongStripWithGaps,
    ;

    /** Both continuous scroll layouts. */
    public val isLongStrip: Boolean get() = this == LongStrip || this == LongStripWithGaps

    /** The two horizontal paged layouts, the ones that have a reading direction. */
    public val isHorizontalPaged: Boolean get() = this == PagedLtr || this == PagedRtl

    /** Every layout that turns cells instead of scrolling a strip: the two horizontal ones and the vertical one. */
    public val isPaged: Boolean get() = !isLongStrip
}

/** How fast a double tap zoom animates. */
public enum class DoubleTapAnimationSpeed(
    /** Milliseconds, zero for none. */
    public val millis: Int,
) {
    None(0),
    Normal(200),
    Fast(100),
}

/** The colour behind a page. New values go at the end so an older build reads them back as black. */
public enum class ImageBackground(
    private val fixedBackground: Int,
    private val fixedForeground: Int,
) {
    Black(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
    Dim(0xFF1C1C1E.toInt(), 0xFFFFFFFF.toInt()),
    White(0xFFFFFFFF.toInt(), 0xFF111111.toInt()),
    Auto(0xFF1C1C1E.toInt(), 0xFFFFFFFF.toInt()),
    Theme(0xFF1C1C1E.toInt(), 0xFFFFFFFF.toInt()),
    ;

    /** Automatic and Follow Theme have no fixed colour of their own. */
    public val isDynamic: Boolean get() = this == Auto || this == Theme

    /** The fixed colour, or for the two dynamic ones the dim colour shown before a colour is known. */
    public val background: Int get() = fixedBackground

    /** The ink drawn on [background]. */
    public val foreground: Int get() = fixedForeground

    /**
     * The page colour and the ink on it. Follow Theme takes the app's own colours, Automatic takes [sampled] (the page's edge
     * colour) and falls back to the dim colour until there is one.
     */
    public fun resolve(
        themeBackground: Int,
        themeForeground: Int,
        sampled: Int? = null,
    ): PageColors =
        when (this) {
            Theme -> PageColors(themeBackground, themeForeground)
            Auto -> (sampled ?: background).let { PageColors(it, inkOver(it)) }
            else -> PageColors(background, foreground)
        }

    /** The page colour and the ink drawn on it, as ARGB. */
    public data class PageColors(
        val background: Int,
        val foreground: Int,
    )

    /** White ink on a dark page, near black ink on a light one. */
    public companion object {
        /** The ink that reads on [page]. */
        public fun inkOver(page: Int): Int = if (luminanceOf(page) > INK_SWITCH) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()

        private const val INK_SWITCH = 0.35
    }
}

/** The order the chapter sheet lists chapters in. */
public enum class ChapterOrder {
    NewestFirst,
    OldestFirst,
}

/** How many pages ahead of the one on screen are fetched. */
public enum class CacheAhead {
    Minimal,
    Standard,
    Generous,
    WholeChapter,
    ;

    /** How many of [remaining] pages this setting fetches ahead: 3, 8, 20 or all. */
    public fun count(remaining: Int): Int =
        when (this) {
            Minimal -> MINIMAL
            Standard -> STANDARD
            Generous -> GENEROUS
            WholeChapter -> remaining
        }.coerceAtMost(remaining).coerceAtLeast(0)

    private companion object {
        const val MINIMAL = 3
        const val STANDARD = 8
        const val GENEROUS = 20
    }
}

/** Where the end of chapter block (comment, preview, Next) sits across a long strip. */
public enum class EndOfChapterAlignment {
    Left,
    Center,
    Right,
}

/** What the progress scrubber's label shows. A long strip always shows a percent whatever this says. */
public enum class ScrubberLabelStyle {
    Percentage,
    PageCount,
}

/** What sits in the middle of the bottom bar of a long strip. A paged reader always shows the page counter there. */
public enum class BottomBarCenterSlot {
    AutoScrollButton,
    Progress,
}

/** Whether two pages show side by side. The pairing itself is a later feature, the setting is stored now. */
public enum class DualPageSpread {
    Off,
    Landscape,
    Always,
}

/** How eagerly the chrome hides itself after the last activity. */
public enum class HideSensitivity(
    /** Milliseconds of quiet before the chrome hides, or null to never hide on its own. */
    public val delayMillis: Long?,
) {
    Lowest(null),
    Low(30_000L),
    High(4_000L),
    Highest(2_000L),
}

/** How a paged page is scaled into its cell. */
public enum class ScaleType {
    FullScreen,
    Stretch,
    FitWidth,
    FitHeight,
    OriginalSize,
    SmartFit,
}

/** Which side a zoomed page starts at. */
public enum class ZoomStartPosition {
    Automatic,
    Left,
    Right,
    Centre,
}

/** How the information bar arranges its segments. */
public enum class InfoBarLayout {
    Centered,
    Split,
}
