package moe.boundless.feature.library

import moe.boundless.core.model.MangaStatus
import kotlin.math.roundToInt

/**
 * What the extra info line under a grid title says: the status, the chapter count and the tracker score, whichever the Library
 * knows (the Flutter `cardExtraInfo`). The platform words the status and the chapter count in its own language and joins the parts.
 */
public data class CardInfo(
    /** The status, or null while it is unknown. */
    val status: MangaStatus?,
    /** The known chapter count, or null while it is unknown or zero. */
    val chapters: Int?,
    /** The score to one decimal place, as "8.5". */
    val score: String?,
) {
    /** The info of [card], or null when it knows none of the three, which leaves the line out. */
    public companion object {
        public fun of(card: LibraryCard): CardInfo? {
            val info =
                CardInfo(
                    status = card.status.takeIf { it != MangaStatus.Unknown },
                    chapters = card.knownChapters?.takeIf { it > 0 },
                    score = card.trackerScore?.let(::scoreText),
                )
            return info.takeIf { it.status != null || it.chapters != null || it.score != null }
        }

        /** [score] with one decimal place and always a dot, whatever the language of the device. */
        public fun scoreText(score: Double): String {
            val tenths = (score * TENTHS).roundToInt()
            return "${tenths / TENTHS.toInt()}.${tenths % TENTHS.toInt()}"
        }

        private const val TENTHS = 10.0
    }
}
