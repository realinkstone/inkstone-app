package moe.boundless.data.tracking

import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackedEntrySnapshot
import moe.boundless.core.model.tracking.TrackerConnection
import moe.boundless.core.model.tracking.TrackerId

/** Everything the screens of tracking draw. */
public data class TrackingState(
    /** The accounts and links were read from the server. */
    val loaded: Boolean = false,
    /** The last read failed, so the page offers to try again. */
    val loadFailed: Boolean = false,
    /** A Boundless account is signed in. Trackers live on the account, so nothing connects without one. */
    val signedIn: Boolean = false,
    val connections: Map<TrackerId, TrackerConnection> = emptyMap(),
    val links: List<TrackingLink> = emptyList(),
    /** The tracker whose browser sign in is under way. */
    val connecting: TrackerId? = null,
    /** The last entry seen per title and tracker, by [TrackedEntrySnapshot.key]. */
    val entries: Map<String, TrackedEntrySnapshot> = emptyMap(),
    /** Titles whose entries are being read now. */
    val refreshing: Set<SeriesRef> = emptySet(),
    /** The score step the reader picked at a tracker that has one (MangaBaka). */
    val scoreSteps: Map<TrackerId, Int?> = emptyMap(),
) {
    public fun linksOf(series: SeriesRef): List<TrackingLink> = links.filter { it.series == series }

    public fun entryOf(
        series: SeriesRef,
        tracker: TrackerId,
    ): TrackedEntrySnapshot? = entries[TrackedEntrySnapshot.key(series.sourceId, series.mangaId, tracker)]
}

/** What a tracker's redirect brought back to `boundless://auth/<tracker>`. */
public data class TrackerCallback(
    val tracker: TrackerId,
    val code: String?,
    val error: String?,
    val state: String?,
    val issuer: String?,
)

/** A chapter as tracking sees it: its number and whether the reader finished it. */
public data class TrackChapter(
    val id: String,
    val number: Double,
    val isRead: Boolean,
)

/** What "mark up to here" did at one tracker. */
public enum class TrackerMarkOutcome { Updated, AlreadyThere, Failed }

public data class TrackerMark(
    val tracker: TrackerId,
    val outcome: TrackerMarkOutcome,
    val message: String? = null,
)

public data class MarkUpToResult(
    /** The chapters this call marked read. */
    val markedChapterIds: List<String>,
    val trackers: List<TrackerMark>,
)

/**
 * Tracking as the screens and the reader use it (the Flutter `TrackingStore`). It keeps the reader's tracker accounts and title
 * links on the Boundless Server, talks to the trackers with the adapters, keeps the last entry seen of every linked title and
 * never moves a tracker backward. Nothing throws: a failure is an `AppError` with a sentence to show.
 */
public interface TrackingService {
    public val state: StateFlow<TrackingState>

    /** Reads the accounts and links of the signed in reader. Signing out clears them. Calling it again reads again. */
    public suspend fun load()

    /**
     * Whether background reads of [tracker] are held back for a while: the phone has no network, or the tracker asked for a wait or is
     * down. A sweep that sees true leaves the tracker alone instead of asking for every title.
     */
    public suspend fun isPaused(tracker: TrackerId): Boolean = false

    /** Drops what the previous account had: the accounts, the links and the snapshots. */
    public suspend fun clear()

    // Connecting

    /** Starts a browser sign in: saves what the redirect must match and answers the page to open. */
    public suspend fun begin(tracker: TrackerId): Outcome<TrackerAuthChallenge>

    /** Finishes a browser sign in from the redirect. A redirect that does not match what [begin] kept is refused. */
    public suspend fun complete(callback: TrackerCallback): Outcome<Unit>

    /** The browser was closed without a redirect: nothing is under way any more. */
    public fun cancelConnecting()

    /** Signs in with an email or username and a password (Kitsu, MangaUpdates). */
    public suspend fun login(
        tracker: TrackerId,
        identifier: String,
        password: String,
    ): Outcome<Unit>

    /** Removes the account and every link of the tracker. */
    public suspend fun disconnect(tracker: TrackerId): Outcome<Unit>

    // Titles

    public suspend fun search(
        tracker: TrackerId,
        query: String,
    ): Outcome<List<TrackSearchResult>>

    /**
     * The reader's whole list at [tracker], read page by page and kept for ten minutes unless [force]. A tracker that cannot list
     * (see `TrackerAdapter.hasLibraryList`) answers a failure.
     */
    public suspend fun remoteLibrary(
        tracker: TrackerId,
        force: Boolean = false,
    ): Outcome<List<RemoteLibraryItem>>

    /**
     * Links a title to [mediaId]. Creates the entry when the tracker has none, with the reader's furthest finished chapter as its
     * progress. Otherwise the tracker's progress is pulled into the read marks, and the reader's is pushed when it is ahead.
     */
    public suspend fun bind(
        series: SeriesRef,
        tracker: TrackerId,
        mediaId: String,
        chapters: List<TrackChapter>,
    ): Outcome<Unit>

    /** Links every connected tracker that has an id in [ids] and no link yet. Answers each tracker with the failure, or null. */
    public suspend fun linkAll(
        series: SeriesRef,
        ids: Map<TrackerId, String>,
        chapters: List<TrackChapter>,
    ): List<Pair<TrackerId, String?>>

    public suspend fun unlink(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit>

    /** Reads every linked entry of the title, one at a time, at most once a minute unless [force]. */
    public suspend fun refresh(
        series: SeriesRef,
        force: Boolean = false,
    )

    /** Edits the remote entry. The snapshot changes first and is put back if the tracker refuses. */
    public suspend fun update(
        series: SeriesRef,
        tracker: TrackerId,
        patch: TrackEntryPatch,
    ): Outcome<Unit>

    /** Deletes the remote entry, then unlinks the title. */
    public suspend fun remove(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit>

    /** A chapter was finished: every linked tracker moves forward, never backward. */
    public suspend fun chapterFinished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int?,
    )

    /**
     * [chapterFinished] on the service's own scope, for a caller that must not wait on the trackers: the reader moving on to the next
     * chapter. A reader that closes at once does not cut the push short, and pushes of one title still run in turn, forward only.
     */
    public fun chapterFinishedLater(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int?,
    )

    /** The trackers "mark up to" would move: linked, connected and not waiting for a reconnect. */
    public fun markUpToTargets(series: SeriesRef): List<TrackerId>

    /** Marks every numbered chapter up to [number] read, then moves each target tracker forward. A tracker failure never undoes the marks. */
    public suspend fun markUpTo(
        series: SeriesRef,
        chapters: List<TrackChapter>,
        number: Double,
        totalChapters: Int?,
        trackers: Set<TrackerId>? = null,
    ): MarkUpToResult
}
