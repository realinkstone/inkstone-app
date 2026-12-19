package moe.boundless.core.model.series

/** How far down the Info page the cover banner reaches: a tall banner behind the whole header, or a short one behind the header alone. */
public enum class SeriesBannerRange(
    public val storedName: String,
    /** Banner height over the width of the page it sits on. */
    public val heightFactor: Double,
) {
    Full("full", 1.2),
    Half("half", 0.6),
    ;

    public companion object {
        public fun of(
            storedName: String?,
            default: SeriesBannerRange,
        ): SeriesBannerRange = entries.firstOrNull { it.storedName == storedName } ?: default
    }
}

/** The three numbers a banner is drawn from, each 0 to 100. */
public data class SeriesBannerLook(
    val blur: Int,
    /** How much of the banner's height the fade to nothing takes. */
    val transition: Int,
    /** How opaque the banner is at its top edge. */
    val topOpacity: Int,
) {
    /** Gaussian sigma in logical pixels. */
    public val sigma: Double get() = blur * SIGMA_PER_STEP

    /** The opacity of the fade mask at the top edge, 0 to 1. */
    public val topAlpha: Float get() = topOpacity / PERCENT

    /** Where the fade reaches nothing, as a share of the banner's height. */
    public val fadeEnd: Float get() = transition / PERCENT

    public companion object {
        public const val MIN: Int = 0
        public const val MAX: Int = 100
        private const val SIGMA_PER_STEP = 0.24
        private const val PERCENT = 100f

        public fun clamped(
            blur: Int,
            transition: Int,
            topOpacity: Int,
        ): SeriesBannerLook = SeriesBannerLook(blur.coerceIn(MIN, MAX), transition.coerceIn(MIN, MAX), topOpacity.coerceIn(MIN, MAX))

        /** How opaque a pinned banner is once the page has scrolled [offset], for a banner [height] tall. */
        public fun pinnedOpacity(
            offset: Float,
            height: Float,
        ): Float = if (height <= 0f) 0f else (1f - offset / height).coerceIn(0f, 1f)
    }
}

/** A named blur, transition and opacity combination. [Custom] is whatever the three sliders hold when they match no named one. */
public enum class SeriesBannerPreset(
    public val look: SeriesBannerLook?,
) {
    Clear(SeriesBannerLook(blur = 12, transition = 50, topOpacity = 95)),
    Balanced(SeriesBannerLook(blur = 35, transition = 100, topOpacity = 90)),
    Soft(SeriesBannerLook(blur = 60, transition = 100, topOpacity = 85)),
    Custom(null),
}

/** Which page a series opens on. */
public enum class SeriesDefaultPane(
    public val storedName: String,
) {
    Info("info"),
    Read("read"),
    Last("last"),
    ;

    public companion object {
        public fun of(
            storedName: String?,
            default: SeriesDefaultPane,
        ): SeriesDefaultPane = entries.firstOrNull { it.storedName == storedName } ?: default
    }
}

/**
 * How the series page looks and where it opens: the cover banner behind the Info page header, whether the synopsis starts expanded,
 * which page a series opens on and whether a tap anywhere on an Info card folds it. One setting for every title (the Flutter
 * `SeriesPageStore`, plus the card tap).
 */
public data class SeriesPageSettings(
    val bannerEnabled: Boolean = false,
    val bannerRange: SeriesBannerRange = SeriesBannerRange.Full,
    val bannerLook: SeriesBannerLook = requireNotNull(SeriesBannerPreset.Balanced.look),
    val bannerScrollLinked: Boolean = true,
    /** Null keeps the platform default: expanded on the Mac only. */
    val synopsisExpandedByDefault: Boolean? = null,
    val defaultPane: SeriesDefaultPane = SeriesDefaultPane.Info,
    /** The page (0 Info, 1 Read) a series was left on. */
    val lastPane: Int = PANE_INFO,
    /** Whether a tap anywhere on a folded Info card opens or folds it, and not only a tap on its More button. */
    val tapToExpandInfo: Boolean = true,
) {
    /** Derived from the three numbers, never stored. */
    public val bannerPreset: SeriesBannerPreset
        get() = SeriesBannerPreset.entries.firstOrNull { it.look == bannerLook } ?: SeriesBannerPreset.Custom

    /** Full always moves with the page; only Half can stay pinned. */
    public val bannerScrollsWithContent: Boolean get() = bannerRange == SeriesBannerRange.Full || bannerScrollLinked

    /** The page index (0 Info, 1 Read) a series opens on. */
    public val initialPane: Int
        get() =
            when (defaultPane) {
                SeriesDefaultPane.Info -> PANE_INFO
                SeriesDefaultPane.Read -> PANE_READ
                SeriesDefaultPane.Last -> lastPane
            }

    /** Whether the synopsis starts expanded, given what the platform does when the reader has not chosen. */
    public fun synopsisExpanded(platformDefault: Boolean): Boolean = synopsisExpandedByDefault ?: platformDefault

    /** These settings with a named preset's numbers; Custom keeps the numbers it has. */
    public fun withPreset(preset: SeriesBannerPreset): SeriesPageSettings = preset.look?.let { copy(bannerLook = it) } ?: this

    public companion object {
        public const val PANE_INFO: Int = 0
        public const val PANE_READ: Int = 1

        /** A page index the reader can reopen on: Comments is not a place to come back to. */
        public fun isReopenable(page: Int): Boolean = page == PANE_INFO || page == PANE_READ
    }
}
