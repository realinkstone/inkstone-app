package moe.boundless.core.model.tracking

/** A local chapter as the pull plan sees it. Matches by [chapterId], never by number, so duplicate numbers are each judged. */
public data class PullableChapter(
    val chapterId: String,
    val number: Double,
    val alreadyCompleted: Boolean,
)

/** What marking up to a chapter number would do to a title's chapter list. */
public data class ChaptersUpTo(
    /** Ids numbered 1 or more and at most the number that are not read yet. */
    val toMark: List<String>,
    /** Numbered chapters at most the number that were already read. */
    val alreadyRead: Int,
    /** Chapters with no real number, never swept in however large the number is. */
    val unnumbered: Int,
)

/** The pure rules of syncing progress with a tracker (the Flutter `pull_plan.dart`). */
public object TrackPullPlan {
    /** The chapter ids a remote progress of [remoteProgress] marks read. Idempotent. */
    public fun chaptersToMarkComplete(
        remoteProgress: Double,
        chapters: List<PullableChapter>,
    ): List<String> = chapters.filter { it.number <= remoteProgress && !it.alreadyCompleted }.map { it.chapterId }

    /** What "mark up to chapter [number]" does. */
    public fun chaptersUpTo(
        number: Double,
        chapters: List<PullableChapter>,
    ): ChaptersUpTo {
        val real = chapters.filter { !it.number.isNaN() && it.number > 0.0 }
        return ChaptersUpTo(
            toMark = chaptersToMarkComplete(number, real),
            alreadyRead = real.count { it.number <= number && it.alreadyCompleted },
            unnumbered = chapters.size - real.size,
        )
    }

    /**
     * The one tracker edit for "mark up to chapter [number]", or null when the entry is already at or past it and needs no status
     * change. Never lowers progress. Completed once the number reaches a real [totalChapters], Reading when the entry was Plan to
     * Read or had no status, otherwise unchanged.
     */
    public fun markUpToPatch(
        number: Double,
        currentProgress: Int,
        currentStatus: LocalTrackStatus?,
        supportedStatuses: List<LocalTrackStatus>,
        totalChapters: Int? = null,
    ): TrackEntryPatch? {
        val progress = kotlin.math.floor(number).toInt()
        val wanted =
            when {
                totalChapters != null && totalChapters > 0 && progress >= totalChapters -> LocalTrackStatus.Completed
                currentStatus == null || currentStatus == LocalTrackStatus.PlanToRead -> LocalTrackStatus.Reading
                else -> null
            }
        val status = wanted?.takeIf { it != currentStatus && it in supportedStatuses }
        val advances = progress > currentProgress
        if (!advances && status == null) return null
        return TrackEntryPatch(progress = if (advances) progress else null, status = status)
    }

    /** The highest number of [readNumbers], floored, or 0 when empty: the first progress a newly linked title is given. */
    public fun furthestRead(readNumbers: Iterable<Double>): Int =
        readNumbers.fold(0) { furthest, n -> maxOf(furthest, kotlin.math.floor(n).toInt()) }
}
