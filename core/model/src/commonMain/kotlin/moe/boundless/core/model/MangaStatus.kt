package moe.boundless.core.model

/** Where a title is in its release, as far as the source says. Most sources say nothing, which is [Unknown]. */
public enum class MangaStatus {
    Ongoing,
    Completed,
    Hiatus,
    Cancelled,
    Unknown,
}

/**
 * Reads a source's free text status. [raw] always wins because it can tell a hiatus from a cancellation. A source that
 * sends only `completed: true` and no status text, as some grid payloads do, is [MangaStatus.Completed] through
 * [fallbackCompleted], so a cover can carry a badge before the details are opened.
 */
public fun parseMangaStatus(
    raw: String?,
    fallbackCompleted: Boolean = false,
): MangaStatus =
    when (raw?.uppercase()) {
        "ONGOING" -> MangaStatus.Ongoing
        "COMPLETED", "COMPLETE", "FINISHED" -> MangaStatus.Completed
        "HIATUS", "ON HIATUS" -> MangaStatus.Hiatus
        "CANCELLED", "CANCELED", "DROPPED" -> MangaStatus.Cancelled
        else -> if (fallbackCompleted) MangaStatus.Completed else MangaStatus.Unknown
    }

/** How long a title may have gone without a new chapter before a tracker's word that it is stalled is believed over the source's. */
public const val STALL_GRACE_MILLIS: Long = 45L * 24 * 60 * 60 * 1000

/**
 * The status a title shows when a tracker or database ([tracker]) knows more than the source: a source that still says Ongoing, or
 * says nothing, loses to a tracker that says Hiatus or Cancelled, and an unknown status takes the tracker's word whatever it is. A
 * source's Completed or Cancelled is final. A stalled word is not believed when a chapter came out within [STALL_GRACE_MILLIS] of
 * [nowMillis] ([latestChapterAtMillis]), because then the tracker is the one that is behind.
 */
public fun effectiveStatus(
    source: MangaStatus,
    tracker: MangaStatus,
    latestChapterAtMillis: Long? = null,
    nowMillis: Long = 0L,
): MangaStatus {
    if (tracker == MangaStatus.Unknown || tracker == source) return source
    val stalled = tracker == MangaStatus.Hiatus || tracker == MangaStatus.Cancelled
    val freshChapter = latestChapterAtMillis != null && nowMillis - latestChapterAtMillis in 0 until STALL_GRACE_MILLIS
    return when (source) {
        MangaStatus.Completed, MangaStatus.Cancelled -> source
        MangaStatus.Hiatus -> if (tracker == MangaStatus.Cancelled && !freshChapter) tracker else source
        MangaStatus.Ongoing -> if (stalled && !freshChapter) tracker else source
        MangaStatus.Unknown -> if (stalled && freshChapter) source else tracker
    }
}

/**
 * The status the Library shows for a saved title, the word its series page shows: [effectiveStatus] of the [source] word and what
 * a tracker or database said ([tracker], at [answeredAtMillis]), judged as of the later of that answer and the newest chapter
 * ([latestChapterAtMillis], 0 or less when unknown). A chapter that came out after the answer is fresh, so the source's word wins
 * again once a title resumes; with no answer the source's word stands.
 */
public fun libraryStatus(
    source: MangaStatus,
    tracker: MangaStatus,
    latestChapterAtMillis: Long,
    answeredAtMillis: Long?,
): MangaStatus {
    if (tracker == MangaStatus.Unknown || answeredAtMillis == null) return source
    val latest = latestChapterAtMillis.takeIf { it > 0L }
    return effectiveStatus(source, tracker, latest, nowMillis = maxOf(answeredAtMillis, latest ?: 0L))
}
