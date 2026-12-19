package moe.boundless.feature.reader.session.chapters

import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.feature.reader.rules.LandingPlace
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.ReaderOpening
import moe.boundless.feature.reader.session.StepCause

/** Where the chapter a step, a jump or a reload loads is put on screen. */
internal sealed interface StepLanding {
    /** The position the history holds for the chapter, as an open resumes it (a read or finished chapter starts again). */
    data object Saved : StepLanding

    /** Where the reader is now, for a reload: the share the tracker last heard. */
    data class Keep(
        val fraction: Double,
    ) : StepLanding

    /** The end of the chapter, for backing into a novel chapter by a gesture. */
    data object End : StepLanding

    /** A page of a comic, from the Pages grid. */
    data class Page(
        val page: Int,
    ) : StepLanding
}

/** A [StepLanding] worked out before the pages arrive. */
internal data class ResolvedLanding(
    /** The share the viewport lands on, 0 for the top. */
    val fraction: Double,
    /** The page to land on, or null. */
    val page: Int?,
    /** The position the tracker holds in place of an unlanded 0, or null when nothing is to be protected. */
    val seed: Double?,
)

/** The rules that turn a [StepLanding] into a [LandingPlace]. Pure. */
internal object StepLandings {
    /**
     * Works [landing] out. [position] is the history position of the chapter (read only for [StepLanding.Saved]), [markedRead]
     * whether the chapter is read, which with a position near its end starts it again.
     */
    fun resolve(
        landing: StepLanding,
        position: ReadingPosition?,
        markedRead: Boolean,
    ): ResolvedLanding =
        when (landing) {
            StepLanding.Saved -> {
                val start = ReaderOpening.landing(position, markedRead)
                ResolvedLanding(start.fraction, null, if (start.isSeed) start.fraction else null)
            }

            is StepLanding.Keep -> {
                ResolvedLanding(landing.fraction.coerceIn(0.0, 1.0), null, null)
            }

            StepLanding.End -> {
                ResolvedLanding(1.0, null, null)
            }

            is StepLanding.Page -> {
                ResolvedLanding(0.0, landing.page, null)
            }
        }

    /**
     * Where the viewport lands once the chapter has [pageCount] pages. A page asked for wins for a comic and is clamped into the
     * chapter; everything else is the shared rule of the first open, so a paged comic lands on the cell its share stands for.
     */
    fun place(
        resolved: ResolvedLanding,
        kind: ReaderKind,
        pagedComic: Boolean,
        pageCount: Int,
    ): LandingPlace? {
        val page = resolved.page
        if (page != null) {
            if (kind != ReaderKind.Comic || pageCount <= 0) return null
            return LandingPlace(page = page.coerceIn(0, pageCount - 1), fraction = null)
        }
        return ReaderOpening.landingPlace(kind, pagedComic, pageCount, resolved.fraction)
    }

    /**
     * Whether backing into a chapter lands on its end: a novel reached by a gesture (key, pull, auto advance) continues from
     * the end of the chapter before, as the Flutter prose reader does. The buttons and the tap zones open the top.
     */
    fun landsAtEnd(
        kind: ReaderKind,
        forward: Boolean,
        cause: StepCause,
    ): Boolean =
        kind == ReaderKind.Novel &&
            !forward &&
            (cause == StepCause.Key || cause == StepCause.Pull || cause == StepCause.AutoAdvance || cause == StepCause.InfiniteScroll)
}
