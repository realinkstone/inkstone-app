package moe.boundless.core.model.reader

/** The short texts of the information bar and the scrubber. Authored in English in shared code like the other message texts. */
public object ReaderLabels {
    /** `Ch. 3 of 40`. */
    public fun chapter(
        chapterIndex: Int,
        chapterCount: Int,
    ): String = "Ch. ${chapterIndex + 1} of $chapterCount"

    /** `3/40`: the chapter's place in the list, at the end of the dock of a reader that runs from chapter to chapter by itself. */
    public fun chapterPlace(
        chapterIndex: Int,
        chapterCount: Int,
    ): String = "${chapterIndex + 1}/$chapterCount"

    /** A paired cell reads `Pages 3-4 of 20`, a solo cell `Page 5 of 20`. Null for an empty cell or chapter. */
    public fun paged(
        cell: List<Int>,
        pageCount: Int,
    ): String? {
        if (cell.isEmpty() || pageCount <= 0) return null
        return if (cell.size ==
            1
        ) {
            "Page ${cell.single() + 1} of $pageCount"
        } else {
            "Pages ${cell.first() + 1}-${cell.last() + 1} of $pageCount"
        }
    }

    /** A continuous strip has no page total, so it reads as a percent. */
    public fun strip(fraction: Double): String = "${percent(fraction)}%"

    /** The whole percent of [fraction], held to 0 to 100. */
    public fun percent(fraction: Double): Int = kotlin.math.round(fraction.coerceIn(0.0, 1.0) * 100).toInt()

    /** The cell label of the page counter and the scrubber bubble: `5` for a solo cell, `3-4` for a pair. */
    public fun cell(cell: List<Int>): String = if (cell.size == 1) "${cell.single() + 1}" else "${cell.first() + 1}-${cell.last() + 1}"

    /**
     * iOS reports the battery in steps of five, so there a multiple of five is an estimate and reads `~55%`. Every other
     * platform reports exact values.
     */
    public fun battery(
        level: Int,
        estimates: Boolean,
    ): String = if (estimates && level % 5 == 0) "~$level%" else "$level%"

    /** The spoken form: `Battery about 55 percent, charging`. */
    public fun batterySpoken(
        level: Int,
        charging: Boolean,
        estimates: Boolean,
    ): String {
        val about = if (estimates && level % 5 == 0) "about " else ""
        return "Battery $about$level percent${if (charging) ", charging" else ""}"
    }
}
