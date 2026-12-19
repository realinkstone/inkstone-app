package moe.boundless.feature.library.screen

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryCard

/**
 * Turns the rows of a page into the cards a view draws (design section 5.1). A cover is an [ImageRef] built from the row, never
 * bytes. The gate is applied again here, so a row the rules hid since the page was read is dropped, and a blurred cover stays
 * blurred until the reader reveals it for the screen.
 */
internal object LibraryCards {
    /**
     * Appends the cards of [rows] to [out], skipping a row whose key is in [seen] (a title can move across a page boundary
     * between two page calls, and a lazy list throws on a repeated key) and adding each new key to [seen].
     */
    fun appendTo(
        out: MutableList<LibraryCard>,
        seen: MutableSet<String>,
        rows: List<LibraryRow>,
        gate: LibraryGate,
        revealed: Set<String>,
    ) {
        for (row in rows) {
            val action = gate.actionOf(row)
            if (action == ContentAction.Hide || !seen.add(row.key)) continue
            out += card(row, blurred = action == ContentAction.Blur && row.key !in revealed)
        }
    }

    /** The card of one row. */
    fun card(
        row: LibraryRow,
        blurred: Boolean,
    ): LibraryCard =
        LibraryCard(
            key = row.key,
            series = row.series,
            title = row.title,
            sourceLabel = row.sourceLabel,
            cover = cover(row),
            coverBlurred = blurred,
            status = row.mangaStatus,
            rating = row.contentRating,
            newChapters = row.newChapterCount,
            unreadChapters = row.unreadCount,
            knownChapters = row.knownChapterCount,
            readChapters = row.readCount,
            progressPermille = row.progressPermille,
            pinned = row.pinned,
            medium = row.medium,
            trackerScore = row.trackerScore,
        )

    /** The Continue rail's cards for [rows], in order. */
    fun continueCards(
        rows: List<LibraryRow>,
        gate: LibraryGate,
        revealed: Set<String>,
    ): List<ContinueCard> {
        val out = ArrayList<ContinueCard>(rows.size)
        val seen = HashSet<String>()
        for (row in rows) {
            val action = gate.actionOf(row)
            if (action == ContentAction.Hide || !seen.add(row.key)) continue
            out +=
                ContinueCard(
                    key = row.key,
                    series = row.series,
                    title = row.title,
                    cover = cover(row),
                    coverBlurred = action == ContentAction.Blur && row.key !in revealed,
                    progressPermille = row.progressPermille,
                    newChapters = row.newChapterCount,
                )
        }
        return out
    }

    // A blank address is no cover: the view shows a placeholder instead of asking the image loader for nothing.
    private fun cover(row: LibraryRow): ImageRef? =
        row.coverUrl
            ?.takeIf {
                it.isNotBlank()
            }?.let { ImageRef(url = it, sourceId = row.series.sourceId, headers = row.coverHeaders) }
}
