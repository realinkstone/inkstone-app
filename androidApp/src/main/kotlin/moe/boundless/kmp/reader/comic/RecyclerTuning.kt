package moe.boundless.kmp.reader.comic

import moe.boundless.core.model.reader.PerformanceTier

/** The recycler settings that follow the performance tier. */
internal object RecyclerTuning {
    private const val STRIP_STANDARD = 6
    private const val STRIP_LIGHT = 2
    private const val PAGED_STANDARD = 2
    private const val PAGED_LIGHT = 1

    /** The off screen views the recycler keeps bound for [tier]: a few rows of a strip, one or two cells of a pager. */
    fun viewCacheSize(
        tier: PerformanceTier,
        strip: Boolean,
    ): Int =
        when {
            strip && tier == PerformanceTier.Standard -> STRIP_STANDARD
            strip -> STRIP_LIGHT
            tier == PerformanceTier.Standard -> PAGED_STANDARD
            else -> PAGED_LIGHT
        }

    /** How far past the viewport rows are laid out, in dp for a strip (two screens, twice the Flutter scroll cache extent) and one cell for a pager. */
    const val STRIP_LOOKAHEAD_DP: Int = 1600

    /** The frames a viewport report waits for a layout request before it goes out anyway. */
    const val MAX_REPORT_DEFERRALS: Int = 3
}
