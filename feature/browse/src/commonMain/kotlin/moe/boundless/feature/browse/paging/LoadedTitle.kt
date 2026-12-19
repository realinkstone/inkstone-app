package moe.boundless.feature.browse.paging

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.design.SpotlightLook
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.feature.browse.TitleCard

/**
 * What the pager keeps of a title the source returned. Not the [SourceManga]: its synopsis and author would sit in memory for up
 * to 8,000 titles only so the cards can be drawn again when the content rules change, and a card needs neither (design section
 * 6.1). The [tags] stay, as the list the source gave: a Parental Controls keyword can start matching them later, and the cards
 * are then drawn again.
 */
internal class LoadedTitle(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val contentRating: ContentRating?,
    val statusText: String?,
    val completed: Boolean,
    val chapterCount: Int?,
    val tags: List<String>,
    /** The synopsis and the score, kept only for the few titles of a feed section, whose lead card shows them. Null in the pager. */
    val summary: String? = null,
    val score: Double? = null,
    /** Whether this record was made for a feed section, so its card may carry the genres, the score and the synopsis. */
    val forLeadCard: Boolean = false,
    /** The wide art and the logo, kept like the synopsis only for a feed section's titles. */
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
)

/**
 * The slim record of this title. With [withBlurb] it also keeps the synopsis and the score, for the lead card of a feed section: a
 * section holds one page of one feed, not the thousands of titles of a grid, so the synopsis costs next to nothing there.
 */
internal fun SourceManga.toLoadedTitle(withBlurb: Boolean = false): LoadedTitle =
    LoadedTitle(
        id = mangaId,
        title = title,
        coverUrl = image,
        coverHeaders = headers,
        contentRating = contentRating,
        statusText = status,
        completed = completed,
        chapterCount = chapterCount,
        tags = tags,
        summary = if (withBlurb) summary else null,
        score = if (withBlurb) communityRating else null,
        forLeadCard = withBlurb,
        backdropUrl = if (withBlurb) backdrop else null,
        logoUrl = if (withBlurb) logo else null,
    )

/** How much of the synopsis a card is handed; the view cuts it to its lines. */
internal const val BLURB_CHARS: Int = 360

/**
 * The start of a synopsis for a card: its lines run together, cut at a word. Null for a blank synopsis. The view puts the ellipsis,
 * so a cut here leaves none.
 */
internal fun blurbOf(summary: String?): String? {
    val flat = summary?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }?.joinToString(" ") ?: return null
    if (flat.isEmpty()) return null
    if (flat.length <= BLURB_CHARS) return flat
    val cut = flat.lastIndexOf(' ', BLURB_CHARS)
    return flat.substring(0, if (cut > BLURB_CHARS / 2) cut else BLURB_CHARS).trimEnd()
}

/** Turns a title into the card the grid draws. [coverBlurred] is decided by the content rules, not by the title. */
internal typealias TitleCardMapper = (title: LoadedTitle, coverBlurred: Boolean) -> TitleCard

/**
 * The mapping of the source [sourceId]. A cover address that is blank is no cover: the view shows a placeholder instead of
 * asking the image loader for nothing.
 */
internal fun titleCardMapper(sourceId: String): TitleCardMapper =
    { title, coverBlurred ->
        TitleCard(
            mangaId = title.id,
            title = title.title,
            cover =
                title.coverUrl?.takeIf { it.isNotBlank() }?.let {
                    ImageRef(
                        url = it,
                        sourceId = sourceId,
                        headers = title.coverHeaders,
                    )
                },
            coverBlurred = coverBlurred,
            chapterCount = title.chapterCount,
            status = parseMangaStatus(title.statusText, fallbackCompleted = title.completed),
            rating = title.contentRating,
            // The score, the genres and the synopsis are told only over a cover that shows.
            score = if (coverBlurred) null else title.score,
            genres = if (coverBlurred || !title.forLeadCard) emptyList() else genresOf(title.tags),
            blurb = if (coverBlurred) null else blurbOf(title.summary),
            // A hidden cover hides the wide art and the logo with it.
            backdrop =
                if (coverBlurred) {
                    null
                } else {
                    title.backdropUrl?.let {
                        ImageRef(
                            url = it,
                            sourceId = sourceId,
                            headers = title.coverHeaders,
                        )
                    }
                },
            logo =
                if (coverBlurred) {
                    null
                } else {
                    title.logoUrl?.let {
                        ImageRef(
                            url = it,
                            sourceId = sourceId,
                            headers = title.coverHeaders,
                        )
                    }
                },
        )
    }

/** The first few genres, trimmed, with the blank ones and the repeats left out. */
internal fun genresOf(tags: List<String>): List<String> =
    tags
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(SpotlightLook.GENRES_SHOWN)
