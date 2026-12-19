package moe.boundless.core.model.tracking

/**
 * What the reader switched on for each tracker: linking a title by itself when the match is perfect, and moving the reading status
 * by itself. Both are off until the reader asks, and both are kept per tracker.
 */
public data class TrackAutomationSettings(
    val autoLink: Set<TrackerId> = emptySet(),
    val autoStatus: Set<TrackerId> = emptySet(),
    /** Days without reading before a title with chapters left becomes Dropped; 0 turns the rule off. */
    val dropAfterDays: Int = DEFAULT_DROP_DAYS,
    /**
     * When each tracker's Auto Update Status was switched on, in epoch milliseconds. The days of Drop After count from here at the
     * earliest, so switching it on never drops a title the reader has not read for a month in one go. A tracker with the switch on
     * and no time here (settings from before this was kept) is given one by [stampingStatusSince].
     */
    val autoStatusSince: Map<TrackerId, Long> = emptyMap(),
) {
    public fun autoLinks(tracker: TrackerId): Boolean = tracker in autoLink

    public fun autoStatuses(tracker: TrackerId): Boolean = tracker in autoStatus

    /** When [tracker]'s Auto Update Status was switched on, or null when it is off or the time was not kept. */
    public fun statusSince(tracker: TrackerId): Long? = if (tracker in autoStatus) autoStatusSince[tracker] else null

    /** The settings with every tracker that has Auto Update Status on and no time kept given [nowEpochMillis]; the same settings if none. */
    public fun stampingStatusSince(nowEpochMillis: Long): TrackAutomationSettings {
        val missing = autoStatus.filter { it !in autoStatusSince }
        return if (missing.isEmpty()) this else copy(autoStatusSince = autoStatusSince + missing.associateWith { nowEpochMillis })
    }

    /** Whether the sweep has anything to do. */
    public val anyOn: Boolean get() = autoLink.isNotEmpty() || autoStatus.isNotEmpty()

    /** The settings with [tracker]'s Auto Link set to [on]. */
    public fun withAutoLink(
        tracker: TrackerId,
        on: Boolean,
    ): TrackAutomationSettings = copy(autoLink = if (on) autoLink + tracker else autoLink - tracker)

    /** The settings with [tracker]'s Auto Update Status set to [on]. */
    public fun withAutoStatus(
        tracker: TrackerId,
        on: Boolean,
    ): TrackAutomationSettings =
        copy(
            autoStatus = if (on) autoStatus + tracker else autoStatus - tracker,
            // Switching it off forgets the time, so switching it on again starts the days over.
            autoStatusSince = if (on) autoStatusSince else autoStatusSince - tracker,
        )

    /** The choices of the Drop After setting. */
    public companion object {
        public const val DEFAULT_DROP_DAYS: Int = 30

        /** Off, then the days the page offers. */
        public val DROP_CHOICES: List<Int> = listOf(0, 14, 30, 60, 90)

        /** [days] as one of the choices: the nearest one at or above it, 0 for a negative number. */
        public fun clampDrop(days: Int): Int = if (days <= 0) 0 else DROP_CHOICES.firstOrNull { it >= days } ?: DROP_CHOICES.last()
    }
}

/** What the status rules read about one title. */
public data class StatusFacts(
    /** The status the tracker has now, or null when it is not known. */
    val current: LocalTrackStatus?,
    /** Chapters the reader finished. */
    val readCount: Int,
    /** The highest chapter total seen, or null before one is known. */
    val totalChapters: Int?,
    /** The source says the title is finished publishing. */
    val publicationCompleted: Boolean,
    /** When the reader last read it, 0 for never. */
    val lastReadAtEpochMillis: Long,
    val nowEpochMillis: Long,
    val dropAfterDays: Int,
    /** The statuses the tracker can hold. */
    val supported: List<LocalTrackStatus>,
    /** When Auto Update Status was switched on for this tracker, 0 when not known. The idle days count from here at the earliest. */
    val statusOnSinceEpochMillis: Long = 0L,
    /** A chapter was just finished. Only then does a status the reader set by hand (On Hold, Dropped) go back to Reading. */
    val justRead: Boolean = false,
)

/** The rules that pick a reading status from how far the reader is (the Auto Update Status option). */
public object TrackStatusRules {
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    /**
     * The status to move the tracker to, or null to leave it. Nothing read yet changes nothing. Every chapter read is Completed
     * when the title has finished publishing and Reading while it still runs, and a Completed one is never taken back down for
     * that. Chapters left and nothing read for [StatusFacts.dropAfterDays] days is Dropped, but only from Reading or Plan to Read:
     * a status the reader set by hand (On Hold, Completed, Dropped) is not touched by the clock. The days count from the last read or
     * from the day the switch was turned on, whichever is later. Otherwise a title being read is Reading.
     */
    public fun decide(facts: StatusFacts): LocalTrackStatus? {
        if (facts.readCount <= 0) return null
        val total = facts.totalChapters?.takeIf { it > 0 }
        val allRead = total != null && facts.readCount >= total
        val current = facts.current
        val wanted =
            when {
                allRead && facts.publicationCompleted -> LocalTrackStatus.Completed

                allRead -> if (current == LocalTrackStatus.Completed) null else LocalTrackStatus.Reading

                isIdle(facts) -> if (current in IDLE_FROM) LocalTrackStatus.Dropped else null

                // A sweep leaves On Hold and Dropped as the reader set them; finishing a chapter is what resumes a title.
                current in HELD && !facts.justRead -> null

                else -> LocalTrackStatus.Reading
            }
        return wanted?.takeIf { it != current && it in facts.supported }
    }

    private val HELD = setOf(LocalTrackStatus.OnHold, LocalTrackStatus.Dropped)
    private val IDLE_FROM = setOf(null, LocalTrackStatus.Reading, LocalTrackStatus.PlanToRead, LocalTrackStatus.Repeating)

    private fun isIdle(facts: StatusFacts): Boolean =
        facts.dropAfterDays > 0 &&
            facts.lastReadAtEpochMillis > 0L &&
            facts.nowEpochMillis - maxOf(facts.lastReadAtEpochMillis, facts.statusOnSinceEpochMillis) > facts.dropAfterDays * DAY_MS
}

/** The rules that call two titles the same without asking. */
public object TrackTitleMatch {
    /** [title] as the match compares it: lower case, letters and digits only, one space between words. */
    public fun normalize(title: String): String {
        val out = StringBuilder(title.length)
        var space = false
        for (ch in title.lowercase()) {
            if (ch.isLetterOrDigit()) {
                if (space && out.isNotEmpty()) out.append(' ')
                out.append(ch)
                space = false
            } else {
                space = true
            }
        }
        return out.toString()
    }

    /** Whether [a] and [b] read the same once normalized. Two titles with nothing to compare never match. */
    public fun same(
        a: String,
        b: String,
    ): Boolean {
        val left = normalize(a)
        return left.isNotEmpty() && left == normalize(b)
    }

    /**
     * The one search result whose title is [title], or null when none is or when two different titles are. With [novel] set, a result
     * of the other kind never matches: a novel and its comic often share a name.
     */
    public fun perfect(
        title: String,
        results: List<TrackSearchResult>,
        novel: Boolean? = null,
    ): TrackSearchResult? {
        val hits = results.filter { sameKind(it.format, novel) && same(title, it.title) }.distinctBy { it.remoteId }
        return hits.singleOrNull()
    }

    /** The one entry of a tracker list that has [title] among its names, or null when none does or when two entries do. */
    public fun perfect(
        title: String,
        items: List<RemoteLibraryItem>,
        novel: Boolean? = null,
    ): RemoteLibraryItem? {
        val hits = items.filter { item -> sameKind(item.format, novel) && item.names.any { same(title, it) } }.distinctBy { it.remoteId }
        return hits.singleOrNull()
    }

    /** A format the tracker left out is no evidence either way. */
    private fun sameKind(
        format: String?,
        novel: Boolean?,
    ): Boolean = novel == null || format.isNullOrBlank() || TrackFormats.isNovel(format) == novel
}

/** One title of the reader's list at a tracker, as the Tracker Library page shows it. */
public data class RemoteLibraryItem(
    val tracker: TrackerId,
    val remoteId: String,
    /** The id of the list entry, or null where the tracker has none. */
    val entryId: String?,
    val title: String,
    /** The other names of the title: native, English, synonyms. */
    val altTitles: List<String> = emptyList(),
    val coverUrl: String? = null,
    val status: LocalTrackStatus? = null,
    val progress: Int = 0,
    val totalChapters: Int? = null,
    /** In the tracker's own scale, or null when none is set. */
    val score: Int? = null,
    val format: String? = null,
) {
    /** Every name the title goes by. */
    public val names: List<String> get() = listOf(title) + altTitles
}

/** One page of the reader's list at a tracker: its titles, and where the next page starts or null at the end. */
public data class RemoteLibraryPage(
    val items: List<RemoteLibraryItem>,
    val next: String? = null,
)
