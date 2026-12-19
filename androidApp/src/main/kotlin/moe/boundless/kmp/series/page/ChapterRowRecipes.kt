package moe.boundless.kmp.series.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ResumeAction
import moe.boundless.kmp.R

/** The numbers of a chapter row (`_ChapterRow`, design 7.3). Pure, so a test pins them. */
internal object ChapterRowRecipes {
    /** The gap between two rows: Normal rows stand apart as cards, and so do the glass tiles. Each row keeps half of it. */
    const val ROW_GAP_DP = 8

    /** A read row dims its content to this, never its card or glass. */
    const val READ_ALPHA = 0.55f

    /** The ring of the row Continue opens, in the accent tint. */
    const val RESUME_RIM_DP = 1.5f

    /** The read check and the status icons, the lock beside a countdown, and the chevron that ends a row. */
    const val ICON_DP = 16
    const val LOCK_DP = 11
    const val CHEVRON_DP = 20

    /** The gap between the parts of a row, and the size of the name and of the line under it. */
    const val NUMBER_GAP_DP = 12
    const val TITLE_SP = 14f

    /** The room the number takes: a 36 square in Normal, a 52 wide numeral in Liquid Glass, which goes quiet once read. */
    const val NUMBER_BOX_DP = 36
    const val NUMERAL_WIDTH_DP = 52
    const val NUMERAL_TRACKING_SP = -0.6f
    const val READ_NUMERAL_ALPHA = 0.45

    /** The size of the number: 12 in Normal; in Liquid Glass 21, or 15 for one longer than four characters ("100.5"). */
    fun numberSp(
        liquidGlass: Boolean,
        characters: Int,
    ): Float =
        when {
            !liquidGlass -> 12f
            characters > 4 -> 15f
            else -> 21f
        }

    const val META_SP = 11.5f

    /** The gold star beside the name of a starred chapter (the Flutter `0xFFF5C451`), its size and its gap to the name. */
    const val STAR_ARGB = 0xFFF5C451L
    const val STAR_DP = 14
    const val STAR_GAP_DP = 6

    /** The gap over the meta line and over the progress bar. */
    const val META_GAP_DP = 2
    const val BAR_GAP_DP = 6

    /** The padding of a row: start, top, end, bottom. Normal 12 all round (12 by 9 compact); Liquid Glass 16, 13, 10, 13. */
    fun paddingDp(
        liquidGlass: Boolean,
        compact: Boolean,
    ): List<Int> =
        when {
            liquidGlass -> if (compact) listOf(16, 10, 10, 10) else listOf(16, 13, 10, 13)
            compact -> listOf(12, 9, 12, 9)
            else -> listOf(12, 12, 12, 12)
        }

    /** How strongly the content of a row draws: dimmed for a chapter that is read, unless Continue opens it. */
    fun contentAlpha(
        isRead: Boolean,
        isResume: Boolean,
    ): Float = if (isRead && !isResume) READ_ALPHA else 1f
}

/** What the Continue button says: a title, and the chapter it opens as the line under it. */
@Immutable
internal data class ResumeCopy(
    /** Takes the percent as its first argument when [percent] is not null. */
    @StringRes val titleRes: Int,
    val percent: Int?,
    val subtitle: String,
)

/** The copy of the button for this action: "Start reading", "Continue", or "Continue, 45%", over the chapter's name. */
internal fun ResumeAction.buttonCopy(): ResumeCopy {
    val percent = savedPercent()
    val title =
        when {
            percent != null -> R.string.series_continue_title_percent
            isContinue -> R.string.series_continue_title
            else -> R.string.series_start_title
        }
    return ResumeCopy(title, percent, chapterTitle)
}

/** What sits in the Continue slot: nothing, a button that waits for the chapters, or the button. */
@Immutable
internal sealed interface ResumeSlot {
    /** No button: the title has no chapter to open. */
    data object None : ResumeSlot

    /** The chapters are on their way, so the button is there, waiting. */
    data object Loading : ResumeSlot

    /** The button for [resume]. */
    @Immutable
    data class Ready(
        val resume: ResumeAction,
    ) : ResumeSlot
}

/** The slot for [resume] while the list in [chapters] is, or is not, still loading its first rows. */
internal fun resumeSlot(
    resume: ResumeAction?,
    chapters: ChapterListState,
): ResumeSlot =
    when {
        resume != null -> ResumeSlot.Ready(resume)
        chapters.isLoading && chapters.rows.isEmpty() -> ResumeSlot.Loading
        else -> ResumeSlot.None
    }

/** The number of details items for [slot]: the header block, and the Continue slot when it holds something. */
internal fun infoItemCount(slot: ResumeSlot): Int = if (slot == ResumeSlot.None) 1 else 2

/** The numbers of the Chapters header (`_buildChaptersHeaderRow`). */
internal object HeaderRecipes {
    /** The title, "Chapters · N", at 17. */
    const val TITLE_SP = 17f

    /** The filter, sort and search glyphs, 20, in the muted ink. */
    const val ICON_DP = 20

    /** The dot that says a filter is on. */
    const val BADGE_DP = 8
}
