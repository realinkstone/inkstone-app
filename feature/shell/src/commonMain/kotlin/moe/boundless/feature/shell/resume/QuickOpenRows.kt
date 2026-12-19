package moe.boundless.feature.shell.resume

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.feature.shell.QuickOpenRow

/**
 * Builds the rows of the Mac sidebar's two sections. A key is the Flutter `ValueKey` of the row, one per section, so a title in both
 * sections has two distinct keys.
 *
 * `QuickOpenRow` has no blur flag, so a title the rules blur is listed without its cover: the view draws its placeholder, and the
 * cover never shows unblurred.
 */
internal object QuickOpenRows {
    /** The key of the Continue Reading row of [series]. */
    fun continueKey(series: SeriesRef): String = "continue-${series.sourceId}|${series.mangaId}"

    /** The key of the Updates row of [series]. */
    fun updateKey(series: SeriesRef): String = "update-${series.sourceId}|${series.mangaId}"

    /** The Continue Reading row of the newest [record] of a title. */
    fun continueRow(
        record: HistoryRecord,
        gate: ShellGate,
    ): QuickOpenRow =
        QuickOpenRow(
            key = continueKey(record.series),
            series = record.series,
            title = record.title,
            cover = cover(record.coverUrl, record.series, null, gate.actionOf(record.series.sourceId, record.contentRating)),
            chapterLabel = record.chapterLabel,
            progress = record.progressFraction.coerceIn(0.0, 1.0),
        )

    /** The Updates row of [row], a library title with new chapters. */
    fun updateRow(
        row: LibraryRow,
        gate: ShellGate,
    ): QuickOpenRow =
        QuickOpenRow(
            key = updateKey(row.series),
            series = row.series,
            title = row.title,
            cover = cover(row.coverUrl, row.series, row.coverHeaders, gate.actionOf(row.series.sourceId, row.contentRating)),
            newChapterCount = row.newChapterCount,
        )

    private fun cover(
        url: String?,
        series: SeriesRef,
        headers: Map<String, String>?,
        action: ContentAction,
    ): ImageRef? {
        if (action == ContentAction.Blur || url.isNullOrBlank()) return null
        return ImageRef(url = url, sourceId = series.sourceId, headers = headers)
    }
}
