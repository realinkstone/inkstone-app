package moe.boundless.core.model.design

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceContentRating

/**
 * The traffic light palette every "fine, caution, blocked" signal shares (the Flutter `status_tones.dart`): a source's content
 * rating, a title's publication status and a verification error. A badge keeps its text label; the tone is extra.
 */
public object StatusTones {
    /** Safe, Ongoing. */
    public const val SAFE_GREEN: Int = 0xFF3DBE6C.toInt()

    /** Mature, Hiatus. */
    public const val CAUTION_ORANGE: Int = 0xFFE8A33D.toInt()

    /** Restricted, Cancelled, errors. */
    public const val DANGER_RED: Int = 0xFFF1595E.toInt()

    /** Completed. */
    public const val COMPLETED_BLUE: Int = 0xFF4A90E2.toInt()

    /** A rating nobody declared. */
    public const val UNKNOWN_RATING: Int = 0xFF9AA0A6.toInt()

    /** The alpha of a rating pill's fill; its border and text are the full tone. */
    public const val PILL_FILL_ALPHA: Double = 0.14

    /** The tone of a source's rating: Safe green, Mature orange, Restricted red. */
    public fun ratingTone(rating: SourceContentRating): Int =
        when (rating) {
            SourceContentRating.Safe -> SAFE_GREEN
            SourceContentRating.Mature -> CAUTION_ORANGE
            SourceContentRating.Restricted -> DANGER_RED
        }

    /** The word for a source's rating, as the rating pill shows it. */
    public fun ratingLabel(rating: SourceContentRating): String =
        when (rating) {
            SourceContentRating.Safe -> "Safe"
            SourceContentRating.Mature -> "Mature"
            SourceContentRating.Restricted -> "Restricted"
        }

    /** The tone of one title's rating: Mature orange, Restricted red, and [UNKNOWN_RATING] for an undeclared one. */
    public fun contentRatingTone(rating: ContentRating): Int =
        when (rating) {
            ContentRating.Unknown -> UNKNOWN_RATING
            ContentRating.Mature -> CAUTION_ORANGE
            ContentRating.Restricted -> DANGER_RED
        }

    /** The tone of a publication status, or null for [MangaStatus.Unknown], which gets no badge at all. */
    public fun statusTone(status: MangaStatus): Int? =
        when (status) {
            MangaStatus.Ongoing -> SAFE_GREEN
            MangaStatus.Completed -> COMPLETED_BLUE
            MangaStatus.Hiatus -> CAUTION_ORANGE
            MangaStatus.Cancelled -> DANGER_RED
            MangaStatus.Unknown -> null
        }

    /** The badge word for a publication status, or null for [MangaStatus.Unknown]. */
    public fun statusLabel(status: MangaStatus): String? =
        when (status) {
            MangaStatus.Ongoing -> "Ongoing"
            MangaStatus.Completed -> "Completed"
            MangaStatus.Hiatus -> "Hiatus"
            MangaStatus.Cancelled -> "Cancelled"
            MangaStatus.Unknown -> null
        }
}
