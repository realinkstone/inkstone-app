package moe.boundless.feature.settings.series

import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerPreset
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.core.preferences.ChapterListSettings

/** Everything the Series Page page shows: the cover banner, the synopsis and which page a series opens on. */
public data class SeriesPageUiState(
    val isLoaded: Boolean = false,
    val settings: SeriesPageSettings = SeriesPageSettings(),
    /** What the synopsis switch reads when the reader has not chosen: what the platform does. */
    val synopsisShown: Boolean = false,
    /** The Advanced rows are open. They start open when the numbers match no named effect. */
    val advancedOpen: Boolean = false,
    /** The chapter list choices every series page shares: its order, hiding read chapters and merging duplicates. */
    val chapters: ChapterListSettings = ChapterListSettings(),
) {
    /** The Range, Effect and Advanced rows show while the banner is on. */
    public val showsBannerOptions: Boolean get() = settings.bannerEnabled

    /** Only the half page banner can stay pinned, so only it offers the scroll switch. */
    public val offersScrollLink: Boolean get() = settings.bannerRange == SeriesBannerRange.Half

    /** The effect the three numbers stand for. */
    public val preset: SeriesBannerPreset get() = settings.bannerPreset
}

/** What the reader can do on the Series Page page. */
public sealed interface SeriesPageEvent {
    public data class SetBannerEnabled(
        val on: Boolean,
    ) : SeriesPageEvent

    public data class SetRange(
        val range: SeriesBannerRange,
    ) : SeriesPageEvent

    public data class SetPreset(
        val preset: SeriesBannerPreset,
    ) : SeriesPageEvent

    public data class SetScrollLinked(
        val on: Boolean,
    ) : SeriesPageEvent

    /** Sets one of the three numbers, held to 0 to 100. */
    public data class SetLook(
        val look: SeriesBannerLook,
    ) : SeriesPageEvent

    public data object RestoreBalanced : SeriesPageEvent

    public data object ToggleAdvanced : SeriesPageEvent

    public data class SetSynopsisExpanded(
        val on: Boolean,
    ) : SeriesPageEvent

    public data class SetDefaultPane(
        val pane: SeriesDefaultPane,
    ) : SeriesPageEvent

    /** A tap anywhere on a folded Info card opens it, not only its More button. */
    public data class SetTapToExpandInfo(
        val on: Boolean,
    ) : SeriesPageEvent

    /** Hide the chapters the reader finished, on every series page. */
    public data class SetChaptersHideRead(
        val on: Boolean,
    ) : SeriesPageEvent

    /** Show one chapter per number when a source lists a number twice, on every series page. */
    public data class SetChaptersMergeDuplicates(
        val on: Boolean,
    ) : SeriesPageEvent

    /** Put the highest chapter number first, on every series page. */
    public data class SetChaptersNewestFirst(
        val on: Boolean,
    ) : SeriesPageEvent
}
