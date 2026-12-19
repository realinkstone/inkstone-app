package moe.boundless.core.model.tracking

/** One title found by a tracker's search. */
public data class TrackSearchResult(
    val tracker: TrackerId,
    val remoteId: String,
    val title: String,
    val coverUrl: String? = null,
    val totalChapters: Int? = null,
    /** The tracker's mean score, normalized to 0 to 10 whatever its own scale. */
    val meanScore: Double? = null,
    val year: Int? = null,
    val format: String? = null,
)

/** One entry of the reader's list at a tracker. */
public data class TrackLibraryEntry(
    val libraryEntryId: String,
    val progress: Int,
    /** The tracker's own wire status, decoded by that adapter. */
    val status: String,
    /** The score in the tracker's own scale, or null when none is set (never 0). */
    val score: Int?,
    /** yyyy-MM-dd, or null. */
    val completedAt: String?,
    val meanScore: Double? = null,
    /** yyyy-MM-dd, where the tracker reports a start date. */
    val startedAt: String? = null,
)

/** The extras an update may carry beside progress and status. Dates are yyyy-MM-dd; a tracker that cannot save one ignores it. */
public data class UpdateLibraryEntryOptions(
    val score: Int? = null,
    val completedAt: String? = null,
    val startedAt: String? = null,
)

/** A partial edit to one remote entry. Null fields stay as they are. */
public data class TrackEntryPatch(
    val status: LocalTrackStatus? = null,
    val progress: Int? = null,
    /** In the tracker's own scale. */
    val score: Int? = null,
    /** Sends the tracker's "no score" value instead of [score]. */
    val clearScore: Boolean = false,
    val startedAt: String? = null,
    val completedAt: String? = null,
) {
    public val isEmpty: Boolean
        get() = status == null && progress == null && score == null && !clearScore && startedAt == null && completedAt == null
}

/** What an adapter's update call receives for a patch. */
public data class ResolvedEntryUpdate(
    val progress: Int,
    val status: LocalTrackStatus,
    val options: UpdateLibraryEntryOptions,
)

/** A patch that cannot be applied, with the sentence to show. */
public class TrackPatchException(
    message: String,
) : Exception(message)

/** The pure rules that turn a patch and the entry now into the update an adapter sends (the Flutter `entry_patch.dart`). */
public object EntryPatches {
    /**
     * Merges [patch] over [current]. With [today], moving to Completed fills an empty finish date and moving to Reading fills an
     * empty start date. [parseStatus] is the adapter's decoding of the wire status.
     */
    public fun apply(
        tracker: TrackerId,
        current: TrackLibraryEntry?,
        patch: TrackEntryPatch,
        parseStatus: (String) -> LocalTrackStatus,
        today: String? = null,
    ): ResolvedEntryUpdate {
        if (current == null) throw TrackPatchException("${tracker.displayName} has no entry for this title.")
        val requested = patch.status
        if (requested != null && requested !in tracker.statuses) {
            throw TrackPatchException("${tracker.displayName} has no ${requested.label} status.")
        }
        val currentStatus = parseStatus(current.status)
        val status = requested ?: currentStatus
        val progress = patch.progress ?: current.progress
        val score = if (patch.clearScore) 0 else patch.score?.coerceIn(tracker.scoreMin, tracker.scoreMax)
        var startedAt = patch.startedAt
        var completedAt = patch.completedAt
        if (today != null && requested != null && requested != currentStatus) {
            if (requested == LocalTrackStatus.Completed && completedAt == null && current.completedAt == null) completedAt = today
            if (requested == LocalTrackStatus.Reading && startedAt == null && current.startedAt == null) startedAt = today
        }
        return ResolvedEntryUpdate(progress.coerceAtLeast(0), status, UpdateLibraryEntryOptions(score, completedAt, startedAt))
    }
}

/** A tracker the reader has connected, as the `tracking_accounts` table holds it. Tokens are credentials, so [toString] never prints them. */
public class TrackerAccount(
    public val tracker: TrackerId,
    public val accessToken: String,
    public val refreshToken: String? = null,
    /** ISO-8601 in UTC, or null for a token that never expires. */
    public val expiresAt: String? = null,
    public val trackerUserId: String? = null,
    public val trackerUsername: String? = null,
    /** The tracker refused the token, so the reader has to connect again. */
    public val needsReauth: Boolean = false,
) {
    public fun copy(
        accessToken: String = this.accessToken,
        refreshToken: String? = this.refreshToken,
        expiresAt: String? = this.expiresAt,
        needsReauth: Boolean = this.needsReauth,
    ): TrackerAccount = TrackerAccount(tracker, accessToken, refreshToken, expiresAt, trackerUserId, trackerUsername, needsReauth)

    override fun equals(other: Any?): Boolean =
        other is TrackerAccount &&
            tracker == other.tracker &&
            accessToken == other.accessToken &&
            refreshToken == other.refreshToken &&
            expiresAt == other.expiresAt &&
            trackerUserId == other.trackerUserId &&
            trackerUsername == other.trackerUsername &&
            needsReauth == other.needsReauth

    override fun hashCode(): Int =
        listOf(tracker, accessToken, refreshToken, expiresAt, trackerUserId, trackerUsername, needsReauth).hashCode()

    override fun toString(): String = "TrackerAccount(tracker=$tracker, user=$trackerUsername, needsReauth=$needsReauth, tokens=hidden)"
}

/** The last remote entry seen for one linked title at one tracker, so the series page draws tracking at once and offline. [onList] false means the tracker answered and has no entry. */
public data class TrackedEntrySnapshot(
    val mediaId: String,
    val onList: Boolean,
    val fetchedAtEpochMillis: Long,
    val wireStatus: String? = null,
    val status: LocalTrackStatus? = null,
    val progress: Int? = null,
    /** In the tracker's own scale, or null when unset. */
    val score: Int? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
) {
    /** The snapshot after [patch] went through, as the series page shows it before the tracker answers. */
    public fun with(patch: TrackEntryPatch): TrackedEntrySnapshot =
        copy(
            status = patch.status ?: status,
            progress = patch.progress ?: progress,
            score = if (patch.clearScore) null else patch.score ?: score,
            startedAt = patch.startedAt ?: startedAt,
            completedAt = patch.completedAt ?: completedAt,
        )

    public companion object {
        /** The snapshot of [entry] (null: not on the list) at [now]. [parseStatus] is the adapter's decoding of the wire status. */
        public fun of(
            mediaId: String,
            entry: TrackLibraryEntry?,
            parseStatus: (String) -> LocalTrackStatus?,
            now: Long,
        ): TrackedEntrySnapshot =
            if (entry == null) {
                TrackedEntrySnapshot(mediaId, onList = false, fetchedAtEpochMillis = now)
            } else {
                TrackedEntrySnapshot(
                    mediaId = mediaId,
                    onList = true,
                    fetchedAtEpochMillis = now,
                    wireStatus = entry.status,
                    status = parseStatus(entry.status),
                    progress = entry.progress,
                    score = entry.score,
                    startedAt = entry.startedAt,
                    completedAt = entry.completedAt,
                )
            }

        /** The key of a title at a tracker in a map of snapshots. */
        public fun key(
            sourceId: String,
            mangaId: String,
            tracker: TrackerId,
        ): String = "$sourceId|$mangaId|${tracker.storedName}"
    }
}

/** A tracker the reader has connected, without its tokens. */
public data class TrackerConnection(
    val tracker: TrackerId,
    val username: String?,
    /** The tracker refused the token: the reader has to connect again. */
    val needsReauth: Boolean,
)
