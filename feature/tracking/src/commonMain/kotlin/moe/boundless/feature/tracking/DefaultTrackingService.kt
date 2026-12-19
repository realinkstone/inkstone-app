package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.EntryPatches
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.PullableChapter
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackPatchException
import moe.boundless.core.model.tracking.TrackPullPlan
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackedEntrySnapshot
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerConnection
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.normalizeTrackerScore
import moe.boundless.data.account.tracking.TrackingCloud
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.TrackerScores
import moe.boundless.data.tracking.HARDCOVER_ISSUER
import moe.boundless.data.tracking.LibraryChange
import moe.boundless.data.tracking.MarkUpToResult
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.data.tracking.TrackerAdapter
import moe.boundless.data.tracking.TrackerAuthChallenge
import moe.boundless.data.tracking.TrackerCallback
import moe.boundless.data.tracking.TrackerMark
import moe.boundless.data.tracking.TrackerMarkOutcome
import moe.boundless.data.tracking.TrackerRegistry
import moe.boundless.data.tracking.TrackerSignIn
import moe.boundless.data.tracking.TrackerTokens
import moe.boundless.data.tracking.TrackingService
import moe.boundless.data.tracking.TrackingState
import kotlin.time.Clock

private const val MANGABAKA_ISSUER = "https://mangabaka.org/auth"
private const val REFRESH_THROTTLE_MS = 60_000L
private const val SCORE_STEP_REFRESH_MS = 24 * 60 * 60 * 1000L
private const val SCORE_STEP_RETRY_MS = 5 * 60 * 1000L
private const val SPEAK_KEY_LENGTH = 80
private const val REMOTE_LIST_TTL_MS = 10 * 60 * 1000L
private const val REMOTE_LIST_MAX_PAGES = 100
private const val FEED_AUTO_INTERVAL_MS = 15 * 60 * 1000L
private const val FEED_REFRESH_INTERVAL_MS = 60_000L
private const val FEED_DEFAULT_BACKOFF_SECONDS = 60
private const val FEED_MAX_PAGES = 200
private const val TOO_MANY = 429
private const val NOT_FOUND = 404
private const val BAD_REQUEST = 400
private const val MS_PER_SECOND = 1000L
private const val ROTATED_SAVE_TRIES = 3
private const val ROTATED_SAVE_FIRST_WAIT_MS = 1_000L

/** Progress numbers past this are a date or an id, not a chapter. */
private const val MAX_PLAUSIBLE_PROGRESS = 20_000
private const val PROGRESS_JUMP_SLACK = 1_000

/**
 * The Flutter `TrackingStore`, over the data layer: accounts and links live on the Boundless Server, the trackers are reached with
 * the adapters, and every edit of one title at one tracker runs in turn, so two pushes can never cross. [pushPaused] holds a push
 * back for a title (Incognito with trackers paused); a held push is not retried. A tracker with a change feed (MangaBaka) has the whole
 * list read in one walk instead of a request a title; see `docs/design/tracking.md`.
 */
internal class DefaultTrackingService(
    private val cloud: TrackingCloud,
    private val registry: TrackerRegistry,
    private val marks: ReadMarks,
    private val scores: TrackerScores,
    private val pending: PendingAuth,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    private val pushPaused: (SeriesRef) -> Boolean = { false },
    /** Whether Auto Update Status owns the status of [TrackerId]: a finished chapter then pushes progress only. */
    private val statusAutomated: (TrackerId) -> Boolean = { false },
) : TrackingService {
    private val mutable = MutableStateFlow(TrackingState())
    override val state: StateFlow<TrackingState> = mutable.asStateFlow()

    // The accounts with their tokens never leave this class: the state holds only the connections.
    private var accounts: Map<TrackerId, TrackerAccount> = emptyMap()
    private val gate = Mutex()
    private val chains = HashMap<String, Mutex>()
    private val refreshLocks = HashMap<TrackerId, Mutex>()
    private val lastRefresh = HashMap<SeriesRef, Long>()
    private val pause = TrackerPause { nowMs() }
    private val scoreStepAt = HashMap<TrackerId, Long>()
    private val remoteLists = HashMap<TrackerId, Pair<Long, List<RemoteLibraryItem>>>()
    private val unsaved = MutableStateFlow<Map<TrackerId, TrackerAccount>>(emptyMap())

    // The change feed. Every map here is touched under [gate] and a replica only under its tracker's feed lock.
    private val replicas = HashMap<TrackerId, FeedReplica>()
    private val feedLocks = HashMap<TrackerId, Mutex>()
    private val feedBlockedUntil = HashMap<TrackerId, Long>()
    private val feedFailureLogged = HashSet<TrackerId>()
    private val writtenAt = HashMap<String, Long>()

    // Loading

    override suspend fun load() {
        if (!cloud.isSignedIn()) {
            clear()
            return
        }
        when (val read = cloud.load()) {
            is Outcome.Failure -> {
                errorLog.record("Tracking could not be loaded: ${read.error.message}", LogLevel.Error)
                mutable.update { it.copy(loaded = true, loadFailed = true, signedIn = true) }
            }

            is Outcome.Success -> {
                // A rotated token the cloud has not taken yet is newer than the row it still holds.
                setAccounts(
                    read.value.accounts
                        .associateBy { it.tracker }
                        .mapValues { (tracker, row) -> unsaved.value[tracker] ?: row },
                )
                mutable.update { it.copy(loaded = true, loadFailed = false, signedIn = true, links = read.value.links) }
                scope.launch { refreshAllScores() }
            }
        }
    }

    override suspend fun clear() {
        gate.withLock {
            accounts = emptyMap()
            replicas.clear()
            feedBlockedUntil.clear()
            feedFailureLogged.clear()
            writtenAt.clear()
            remoteLists.clear()
            unsaved.value = emptyMap()
        }
        lastRefresh.clear()
        mutable.value = TrackingState()
    }

    // Re-reads each linked title's score once after sign in, so the Library badges are current. A tracker with a change feed is read
    // in one walk; the rest, and a feed that fails for a reason a title by title read may not share, go one title at a time. A tracker
    // that fails is left alone for the rest of the pass and logged once, so a service that is down does not fill the Error Log with a line a title.
    private suspend fun refreshAllScores() {
        val failures = LinkedHashMap<TrackerId, ScoreFailure>()
        val fed = HashSet<TrackerId>()
        val feedTried = HashSet<TrackerId>()
        for (link in mutable.value.links) {
            val tracker = TrackerId.of(link.tracker) ?: continue
            if (accounts[tracker] == null) continue
            // A tracker paused before this pass is left alone; one that failed during it counts the titles it skipped below.
            if (failures[tracker] == null && pause.isPaused(tracker)) continue
            val adapter = registry.of(tracker)
            if (adapter.hasLibraryChanges && feedTried.add(tracker)) {
                when (val synced = syncFeed(tracker, FEED_AUTO_INTERVAL_MS)) {
                    is Outcome.Success -> {
                        fed += tracker
                        if (!synced.value) applyReplicaToUnseen(tracker)
                    }

                    is Outcome.Failure -> {
                        if (!fallsBack(tracker, synced.error)) failures[tracker] = ScoreFailure(null, synced.error.message)
                    }
                }
            }
            if (tracker in fed) continue
            failures[tracker]?.let {
                it.skipped++
                continue
            }
            // Links are account wide and the Boundless Player shares the account: a title this app does not hold is not looked up.
            if (!scores.isSaved(link.series)) continue
            val token = (validToken(tracker) as? Outcome.Success)?.value ?: continue
            val account = accounts[tracker] ?: continue
            when (val found = guarded(tracker) { adapter.findEntry(token, account.trackerUserId.orEmpty(), link.trackerMediaId) }) {
                is Outcome.Failure -> {
                    // A title the tracker does not know is that title's failure only: the rest of the pass goes on.
                    if ((found.error as? AppError.Http)?.status == NOT_FOUND) continue
                    failures[tracker] = ScoreFailure(link.series.mangaId, found.error.message)
                }

                is Outcome.Success -> {
                    writeSnapshot(link.series, tracker, link.trackerMediaId, found.value)
                    found.value?.let { cacheScore(link.series, tracker, it.score) }
                }
            }
        }
        // A feed that was refused is logged where it failed; the rest are logged here.
        for ((tracker, failure) in failures) {
            if (failure.firstTitle == null) continue
            val rest = if (failure.skipped == 0) "" else " ${failure.skipped} more titles were not tried."
            // The tracker's own words often end their sentence already.
            val reason = failure.message.trimEnd().trimEnd('.')
            errorLog.record(
                "Tracking could not refresh the score of ${failure.firstTitle} at ${tracker.displayName}: $reason.$rest",
                LogLevel.Warning,
            )
        }
    }

    private class ScoreFailure(
        val firstTitle: String?,
        val message: String,
        var skipped: Int = 0,
    )

    // Connecting

    override suspend fun begin(tracker: TrackerId): Outcome<TrackerAuthChallenge> {
        requireSignedIn().let { if (it is Outcome.Failure) return it }
        val challenge =
            registry.of(tracker).authorize()
                ?: return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} signs in with a password, not the browser."))
        pending.keep(tracker, challenge.verifier, challenge.state, nowMs())
        mutable.update { it.copy(connecting = tracker) }
        return Outcome.Success(challenge)
    }

    override fun cancelConnecting() {
        mutable.update { it.copy(connecting = null) }
    }

    override suspend fun complete(callback: TrackerCallback): Outcome<Unit> {
        val tracker = callback.tracker
        val code = callback.code
        mutable.update { it.copy(connecting = null) }
        if (callback.error != null || code == null) {
            if (tracker == TrackerId.MangaBaka || tracker == TrackerId.Hardcover) pending.clear(tracker)
            return if (callback.error !=
                null
            ) {
                Outcome.Failure(AppError.InvalidInput("${tracker.displayName}: ${callback.error}"))
            } else {
                Outcome.Success(Unit)
            }
        }
        requireSignedIn().let { if (it is Outcome.Failure) return it }
        val adapter = registry.of(tracker)
        // Single use and checked before anything leaves the device: a redirect with no sign in begun here, with another state or
        // after the expiry is a link someone else opened, and its code would link the reader's account to theirs.
        val verifier = takePending(callback)
        val account: TrackerAccount =
            when (tracker) {
                TrackerId.AniList, TrackerId.Bangumi, TrackerId.Shikimori -> {
                    if (verifier == null) return unverified(tracker)
                    (cloud.exchangeCode(tracker, code).orReturn { return it })
                }

                TrackerId.MyAnimeList, TrackerId.MangaBaka, TrackerId.Hardcover -> {
                    if (verifier == null || verifier.isEmpty()) return unverified(tracker)
                    val signIn = adapter.exchangeCode(code, verifier).orReturn { return it }
                    accountOf(tracker, signIn).also { saveAccount(it).let { saved -> if (saved is Outcome.Failure) return saved } }
                }

                TrackerId.Kitsu, TrackerId.MangaUpdates -> {
                    return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} signs in with email and password, not this way."))
                }
            }
        setAccounts(accounts + (tracker to account))
        scope.launch { refreshScoreStep(tracker, force = true) }
        return Outcome.Success(Unit)
    }

    /**
     * Spends the pending sign in of [callback]'s tracker. The PKCE verifier (empty for a tracker that has none) when the redirect
     * carries the state that was sent and arrives in time, else null.
     */
    private suspend fun takePending(callback: TrackerCallback): String? {
        val tracker = callback.tracker
        val expectedState = pending.state(tracker)
        val verifier = pending.verifier(tracker)
        val startedAt = pending.startedAt(tracker)
        pending.clear(tracker)
        val issuer =
            when (tracker) {
                TrackerId.Hardcover -> HARDCOVER_ISSUER
                TrackerId.MangaBaka -> MANGABAKA_ISSUER
                else -> null
            }
        if (!PendingAuth.isFresh(startedAt, nowMs())) return null
        if (!PendingAuth.matches(expectedState, callback.state, callback.issuer, issuer)) return null
        return verifier.orEmpty()
    }

    private fun unverified(tracker: TrackerId): Outcome.Failure =
        Outcome.Failure(AppError.InvalidInput("${tracker.displayName} sign-in could not be verified. Try again."))

    override suspend fun login(
        tracker: TrackerId,
        identifier: String,
        password: String,
    ): Outcome<Unit> {
        requireSignedIn().let { if (it is Outcome.Failure) return it }
        val adapter = registry.of(tracker)
        val signIn = adapter.login(identifier.trim(), password).orReturn { return it }
        val account = accountOf(tracker, signIn)
        saveAccount(account).let { if (it is Outcome.Failure) return it }
        setAccounts(accounts + (tracker to account))
        return Outcome.Success(Unit)
    }

    override suspend fun disconnect(tracker: TrackerId): Outcome<Unit> {
        unsaved.update { it - tracker }
        setAccounts(accounts - tracker)
        dropFeed(tracker)
        gate.withLock { remoteLists.remove(tracker) }
        mutable.update { state ->
            state.copy(
                links = state.links.filterNot { it.tracker == tracker.storedName },
                entries = state.entries.filterKeys { !it.endsWith("|${tracker.storedName}") },
                scoreSteps = state.scoreSteps - tracker,
            )
        }
        if (!cloud.isSignedIn()) return Outcome.Success(Unit)
        val removed = cloud.removeTracker(tracker)
        if (removed is Outcome.Failure) {
            errorLog.record(
                "Tracking could not disconnect ${tracker.displayName}: ${removed.error.message}",
                LogLevel.Error,
            )
        }
        return removed
    }

    // Titles

    override suspend fun search(
        tracker: TrackerId,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val token = validToken(tracker).orReturn { return it }
        return guarded(tracker) { registry.of(tracker).search(token, query.trim()) }
    }

    override suspend fun remoteLibrary(
        tracker: TrackerId,
        force: Boolean,
    ): Outcome<List<RemoteLibraryItem>> {
        val cached = gate.withLock { remoteLists[tracker] }
        if (!force && cached != null && nowMs() - cached.first < REMOTE_LIST_TTL_MS) return Outcome.Success(cached.second)
        val adapter = registry.of(tracker)
        if (!adapter.hasLibraryList) return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} cannot list your library."))
        val token = validToken(tracker).orReturn { return it }
        val userId = accounts[tracker]?.trackerUserId ?: return notConnected(tracker)
        val items = ArrayList<RemoteLibraryItem>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = guarded(tracker) { adapter.listLibrary(token, userId, cursor) }.orReturn { return it }
            items += page.items
            cursor = page.next
            pages++
        } while (cursor != null && pages < REMOTE_LIST_MAX_PAGES)
        val read = items.distinctBy { it.remoteId }
        gate.withLock { remoteLists[tracker] = nowMs() to read }
        return Outcome.Success(read)
    }

    override suspend fun bind(
        series: SeriesRef,
        tracker: TrackerId,
        mediaId: String,
        chapters: List<TrackChapter>,
    ): Outcome<Unit> {
        requireSignedIn().let { if (it is Outcome.Failure) return it }
        val adapter = registry.of(tracker)
        val token = validToken(tracker).orReturn { return it }
        val account = accounts[tracker] ?: return notConnected(tracker)
        val userId = account.trackerUserId
        val existing: TrackLibraryEntry? =
            if (userId == null) {
                null
            } else {
                guarded(tracker) { adapter.findEntry(token, userId, mediaId) }.orReturn { return it }
            }
        val hasRead = chapters.any { it.isRead }
        val localProgress = if (hasRead) TrackPullPlan.furthestRead(chapters.filter { it.isRead }.map { it.number }) else 0
        var snapshot: TrackedEntrySnapshot? = null
        if (existing == null) {
            val status = if (hasRead) LocalTrackStatus.Reading else LocalTrackStatus.PlanToRead
            guarded(tracker) { adapter.createEntry(token, mediaId, localProgress, status) }.orReturn { return it }
            noteWritten(tracker, mediaId)
            snapshot =
                TrackedEntrySnapshot(mediaId, onList = true, fetchedAtEpochMillis = nowMs(), status = status, progress = localProgress)
        }
        val link = TrackingLink(series, tracker.storedName, mediaId)
        cloud.saveLink(link).let { if (it is Outcome.Failure) return it }
        mutable.update { state -> state.copy(links = state.links.filterNot { it.series == series && it.tracker == link.tracker } + link) }
        if (existing != null) {
            cacheScore(series, tracker, existing.score)
            val toMark =
                TrackPullPlan.chaptersToMarkComplete(
                    existing.progress.toDouble(),
                    chapters.map {
                        PullableChapter(it.id, it.number, it.isRead)
                    },
                )
            if (toMark.isNotEmpty()) marks.markRead(series, toMark, ReadOrigin.Backfill)
            snapshot = TrackedEntrySnapshot.of(mediaId, existing, adapter::parseStatus, nowMs())
            if (localProgress > existing.progress) {
                val current = adapter.parseStatus(existing.status)
                val status = if (current == LocalTrackStatus.PlanToRead) LocalTrackStatus.Reading else current ?: LocalTrackStatus.Reading
                guarded(tracker) { adapter.updateEntry(token, existing.libraryEntryId, localProgress, status) }.orReturn { return it }
                noteWritten(tracker, mediaId)
                snapshot = snapshot.copy(status = status, progress = localProgress)
            }
        }
        snapshot?.let { put(series, tracker, it) }
        return Outcome.Success(Unit)
    }

    override suspend fun linkAll(
        series: SeriesRef,
        ids: Map<TrackerId, String>,
        chapters: List<TrackChapter>,
    ): List<Pair<TrackerId, String?>> {
        val state = mutable.value
        val candidates =
            TrackerId.entries.filter { tracker ->
                ids[tracker] != null &&
                    tracker != TrackerId.Bangumi &&
                    state.connections[tracker]?.needsReauth == false &&
                    state.linksOf(series).none { it.tracker == tracker.storedName }
            }
        return candidates.map { tracker ->
            val result = bind(series, tracker, ids.getValue(tracker), chapters)
            tracker to (result as? Outcome.Failure)?.error?.message
        }
    }

    override suspend fun unlink(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit> {
        mutable.update { state ->
            state.copy(
                links = state.links.filterNot { it.series == series && it.tracker == tracker.storedName },
                entries = state.entries - TrackedEntrySnapshot.key(series.sourceId, series.mangaId, tracker),
            )
        }
        if (!cloud.isSignedIn()) return Outcome.Success(Unit)
        val removed = cloud.removeLink(series, tracker)
        if (removed is Outcome.Failure) {
            errorLog.record(
                "Tracking could not unlink ${series.mangaId} from ${tracker.displayName}: ${removed.error.message}",
                LogLevel.Error,
            )
        }
        return removed
    }

    override suspend fun refresh(
        series: SeriesRef,
        force: Boolean,
    ) {
        val now = nowMs()
        val last = lastRefresh[series]
        if (!force && last != null && now - last < REFRESH_THROTTLE_MS) return
        val state = mutable.value
        val links =
            state.linksOf(series).mapNotNull { link -> TrackerId.of(link.tracker)?.let { it to link } }.filter { (tracker, _) ->
                state.connections[tracker]?.needsReauth ==
                    false
            }
        val ready = links.filterNot { (tracker, _) -> pause.isPaused(tracker) }
        if (ready.isEmpty()) return
        lastRefresh[series] = now
        for ((tracker, _) in ready) scope.launch { refreshScoreStep(tracker) }
        mutable.update { it.copy(refreshing = it.refreshing + series) }
        try {
            // A tracker with a feed answers from its replica, which one request keeps current for every title. A feed that is rate
            // limited or refuses the token leaves the title alone; any other failure reads the title itself.
            val fed = HashSet<TrackerId>()
            val held = HashSet<TrackerId>()
            for ((tracker, _) in links) {
                if (!registry.of(tracker).hasLibraryChanges) continue
                when (val synced = syncFeed(tracker, if (force) 0L else FEED_REFRESH_INTERVAL_MS)) {
                    is Outcome.Success -> {
                        fed += tracker
                    }

                    is Outcome.Failure -> {
                        if (!fallsBack(tracker, synced.error)) held += tracker
                    }
                }
            }
            for ((tracker, link) in links) {
                if (tracker in held) continue
                chained(series, tracker) {
                    val read = if (tracker in fed) feedRead(tracker, link.trackerMediaId) else null
                    val found: Outcome<TrackLibraryEntry?> =
                        if (read != null) {
                            Outcome.Success(read.entry)
                        } else {
                            val adapter = registry.of(tracker)
                            val token = (validToken(tracker) as? Outcome.Success)?.value ?: return@chained
                            val userId = accounts[tracker]?.trackerUserId.orEmpty()
                            guarded(tracker) { adapter.findEntry(token, userId, link.trackerMediaId) }
                        }
                    when (found) {
                        is Outcome.Failure -> {
                            noteReadFailure(tracker, "refresh", found.error)
                        }

                        is Outcome.Success -> {
                            writeSnapshot(series, tracker, link.trackerMediaId, found.value)
                            found.value?.let { cacheScore(series, tracker, it.score) }
                        }
                    }
                }
            }
        } finally {
            mutable.update { it.copy(refreshing = it.refreshing - series) }
        }
    }

    override suspend fun update(
        series: SeriesRef,
        tracker: TrackerId,
        patch: TrackEntryPatch,
    ): Outcome<Unit> {
        if (patch.isEmpty) return Outcome.Success(Unit)
        return when (val done = updateResolved(series, tracker, optimistic = patch) { patch }) {
            is Outcome.Failure -> done
            is Outcome.Success -> Outcome.Success(Unit)
        }
    }

    // The patch is chosen from the live remote entry inside the link's chain. A resolver that answers null leaves the entry alone.
    // Success carries the patch that was sent, or null when nothing was.
    private suspend fun updateResolved(
        series: SeriesRef,
        tracker: TrackerId,
        optimistic: TrackEntryPatch?,
        resolve: (TrackLibraryEntry) -> TrackEntryPatch?,
    ): Outcome<TrackEntryPatch?> {
        val link =
            linkOf(series, tracker) ?: return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} is not linked to this title."))
        val adapter = registry.of(tracker)
        val before = mutable.value.entryOf(series, tracker)
        if (optimistic != null && before != null && before.onList) put(series, tracker, before.with(optimistic))
        var confirmedMissing = false
        val result =
            chained(series, tracker) {
                val token = validToken(tracker).orReturn { return@chained it }
                val userId = accounts[tracker]?.trackerUserId.orEmpty()
                val current = guarded(tracker) { adapter.findEntry(token, userId, link.trackerMediaId) }.orReturn { return@chained it }
                if (current == null) {
                    confirmedMissing = true
                    writeSnapshot(series, tracker, link.trackerMediaId, null)
                    return@chained Outcome.Failure(AppError.NotFound("This title is no longer on your ${tracker.displayName} list."))
                }
                val patch = resolve(current)
                if (patch == null) {
                    writeSnapshot(series, tracker, link.trackerMediaId, current)
                    return@chained Outcome.Success(null)
                }
                val resolved =
                    try {
                        EntryPatches.apply(tracker, current, patch, { wire ->
                            adapter.parseStatus(wire)
                                ?: throw TrackPatchException("${tracker.displayName} sent a status this app does not know.")
                        }, today = today())
                    } catch (e: TrackPatchException) {
                        return@chained Outcome.Failure(AppError.InvalidInput(e.message ?: "The edit could not be made."))
                    }
                guarded(tracker) {
                    adapter.updateEntry(token, current.libraryEntryId, resolved.progress, resolved.status, resolved.options)
                }.orReturn { return@chained it }
                noteWritten(tracker, link.trackerMediaId)
                val sameStatus = adapter.parseStatus(current.status) == resolved.status
                put(
                    series,
                    tracker,
                    TrackedEntrySnapshot(
                        mediaId = link.trackerMediaId,
                        onList = true,
                        fetchedAtEpochMillis = nowMs(),
                        wireStatus = if (sameStatus) current.status else null,
                        status = resolved.status,
                        progress = resolved.progress,
                        score = if (patch.clearScore) null else resolved.options.score ?: current.score,
                        startedAt = resolved.options.startedAt ?: current.startedAt,
                        completedAt = resolved.options.completedAt ?: current.completedAt,
                    ),
                )
                if (patch.score != null && !patch.clearScore) cacheScore(series, tracker, resolved.options.score, overwrite = true)
                Outcome.Success(patch)
            }
        if (result is Outcome.Failure && before != null && !confirmedMissing) put(series, tracker, before)
        return result
    }

    override suspend fun remove(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit> {
        val link =
            linkOf(series, tracker) ?: return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} is not linked to this title."))
        val adapter = registry.of(tracker)
        val deleted =
            chained(series, tracker) {
                val token = validToken(tracker).orReturn { return@chained it }
                val userId = accounts[tracker]?.trackerUserId.orEmpty()
                val current = guarded(tracker) { adapter.findEntry(token, userId, link.trackerMediaId) }.orReturn { return@chained it }
                if (current != null) guarded(tracker) { adapter.deleteEntry(token, current.libraryEntryId) }.orReturn { return@chained it }
                noteWritten(tracker, link.trackerMediaId)
                Outcome.Success(Unit)
            }
        if (deleted is Outcome.Failure) return deleted
        return unlink(series, tracker)
    }

    override fun chapterFinishedLater(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int?,
    ) {
        scope.launch { runDetached(onFailure = {}) { chapterFinished(series, chapterNumber, totalChapters) } }
    }

    override suspend fun chapterFinished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int?,
    ) {
        if (pushPaused(series)) return
        val links = mutable.value.linksOf(series).mapNotNull { link -> TrackerId.of(link.tracker)?.let { it to link } }
        if (links.isEmpty()) return
        val progress = kotlin.math.floor(chapterNumber).toInt()
        // A source that numbers its chapters by date finishes "20240101", and a push only goes forward: it would pin the entry there.
        if (totalChapters != null && totalChapters > 0 && chapterNumber > totalChapters * 2L + PROGRESS_JUMP_SLACK) return
        val finished = totalChapters != null && totalChapters > 0 && chapterNumber >= totalChapters
        val ownStatus = if (finished) LocalTrackStatus.Completed else LocalTrackStatus.Reading
        for ((tracker, link) in links) {
            val pushed =
                chained(series, tracker) {
                    val adapter = registry.of(tracker)
                    val token = validToken(tracker).orReturn { return@chained it }
                    val userId = accounts[tracker]?.trackerUserId.orEmpty()
                    val current = guarded(tracker) { adapter.findEntry(token, userId, link.trackerMediaId) }.orReturn { return@chained it }
                    writeSnapshot(series, tracker, link.trackerMediaId, current)
                    if (current == null) return@chained Outcome.Success(Unit)
                    cacheScore(series, tracker, current.score)
                    // With Auto Update Status on, the status is the rules' to move, so only the progress goes out here.
                    val automated = statusAutomated(tracker)
                    val status = if (automated) adapter.parseStatus(current.status) ?: ownStatus else ownStatus
                    // Only forward: a position behind the tracker's, or equal and not a completion, is left alone.
                    // A number far past anything the tracker holds and past a plausible chapter is an id or a date, not a chapter.
                    val far = progress > MAX_PLAUSIBLE_PROGRESS && progress > current.progress + (totalChapters ?: 0) + PROGRESS_JUMP_SLACK
                    if (far) return@chained Outcome.Success(Unit)
                    val shouldPush =
                        progress > current.progress || (!automated && status == LocalTrackStatus.Completed && progress == current.progress)
                    if (!shouldPush) return@chained Outcome.Success(Unit)
                    guarded(tracker) { adapter.updateEntry(token, current.libraryEntryId, progress, status) }.orReturn { return@chained it }
                    noteWritten(tracker, link.trackerMediaId)
                    mutable.value.entryOf(series, tracker)?.let { put(series, tracker, it.copy(status = status, progress = progress)) }
                    Outcome.Success(Unit)
                }
            if (pushed is Outcome.Failure) {
                errorLog.record(
                    "Tracking could not push progress to ${tracker.displayName}: ${pushed.error.message}",
                    LogLevel.Warning,
                )
            }
        }
    }

    override fun markUpToTargets(series: SeriesRef): List<TrackerId> {
        val state = mutable.value
        return state.linksOf(series).mapNotNull { TrackerId.of(it.tracker) }.filter { state.connections[it]?.needsReauth == false }
    }

    override suspend fun markUpTo(
        series: SeriesRef,
        chapters: List<TrackChapter>,
        number: Double,
        totalChapters: Int?,
        trackers: Set<TrackerId>?,
    ): MarkUpToResult {
        val plan = TrackPullPlan.chaptersUpTo(number, chapters.map { PullableChapter(it.id, it.number, it.isRead) })
        if (plan.toMark.isNotEmpty()) marks.markRead(series, plan.toMark, ReadOrigin.Backfill)
        val targets = markUpToTargets(series).filter { trackers == null || it in trackers }
        val results =
            coroutineScope {
                targets.map { tracker -> async { markTrackerUpTo(series, tracker, number, totalChapters) } }.awaitAll()
            }
        return MarkUpToResult(plan.toMark, results)
    }

    private suspend fun markTrackerUpTo(
        series: SeriesRef,
        tracker: TrackerId,
        number: Double,
        totalChapters: Int?,
    ): TrackerMark {
        val adapter = registry.of(tracker)

        fun patchFor(
            progress: Int,
            status: LocalTrackStatus?,
        ) = TrackPullPlan.markUpToPatch(number, progress, status, tracker.statuses, totalChapters)
        val cached = mutable.value.entryOf(series, tracker)
        val cachedProgress = cached?.progress
        val optimistic = if (cached != null && cached.onList && cachedProgress != null) patchFor(cachedProgress, cached.status) else null
        return when (
            val done =
                updateResolved(series, tracker, optimistic) { current -> patchFor(current.progress, adapter.parseStatus(current.status)) }
        ) {
            is Outcome.Failure -> {
                errorLog.record(
                    "Tracking could not mark up to chapter $number at ${tracker.displayName}: ${done.error.message}",
                    LogLevel.Warning,
                )
                TrackerMark(tracker, TrackerMarkOutcome.Failed, done.error.message)
            }

            is Outcome.Success -> {
                TrackerMark(tracker, if (done.value == null) TrackerMarkOutcome.AlreadyThere else TrackerMarkOutcome.Updated)
            }
        }
    }

    // Tokens

    private suspend fun validToken(tracker: TrackerId): Outcome<String> {
        saveUnsaved(tracker)
        val account = accounts[tracker] ?: return notConnected(tracker)
        val adapter = registry.of(tracker)
        val expires = account.expiresAt
        if (!adapter.refreshes || expires == null || !adapter.isExpired(expires, clock.now())) return Outcome.Success(account.accessToken)
        // One refresh per tracker at a time: a rotated token is single use.
        val lock = gate.withLock { refreshLocks.getOrPut(tracker) { Mutex() } }
        return lock.withLock {
            val fresh = accounts[tracker] ?: return@withLock notConnected(tracker)
            val freshExpires = fresh.expiresAt
            if (freshExpires != null && !adapter.isExpired(freshExpires, clock.now())) return@withLock Outcome.Success(fresh.accessToken)
            refreshToken(tracker, fresh, adapter)
        }
    }

    private suspend fun refreshToken(
        tracker: TrackerId,
        account: TrackerAccount,
        adapter: TrackerAdapter,
    ): Outcome<String> {
        val sent =
            account.refreshToken
                ?: return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} session expired; please reconnect."))
        var base = account
        val first = adapter.refresh(sent)
        val tokens: TrackerTokens
        when (first) {
            is Outcome.Success -> {
                tokens = first.value
            }

            is Outcome.Failure -> {
                // Another device on this account may have rotated the token first.
                val row = (cloud.account(tracker) as? Outcome.Success)?.value
                val rotated = row?.refreshToken?.takeIf { it.isNotEmpty() && it != sent }
                if (row == null || rotated == null) {
                    if (refreshRejected(first.error)) markNeedsReauth(tracker)
                    return first
                }
                setAccounts(accounts + (tracker to row))
                val rowExpires = row.expiresAt
                if (rowExpires != null && !adapter.isExpired(rowExpires, clock.now())) return Outcome.Success(row.accessToken)
                when (val retry = adapter.refresh(rotated)) {
                    is Outcome.Success -> {
                        tokens = retry.value
                    }

                    is Outcome.Failure -> {
                        if (refreshRejected(retry.error)) markNeedsReauth(tracker)
                        return retry
                    }
                }
                base = row
            }
        }
        val updated =
            base.copy(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken,
                expiresAt = tokens.expiresAt,
                needsReauth = false,
            )
        setAccounts(accounts + (tracker to updated))
        // Saved before the call returns, so the other devices see the rotated token as soon as possible. The old refresh token is
        // spent by now, so a refused save is tried again, and when it never works the new one stays in memory for this session.
        saveRotated(updated)
        return Outcome.Success(updated.accessToken)
    }

    private suspend fun saveRotated(account: TrackerAccount) {
        var wait = ROTATED_SAVE_FIRST_WAIT_MS
        repeat(ROTATED_SAVE_TRIES) { attempt ->
            if (saveAccount(account) is Outcome.Success) {
                unsaved.update { it - account.tracker }
                return
            }
            if (attempt < ROTATED_SAVE_TRIES - 1) {
                delay(wait)
                wait *= 2
            }
        }
        unsaved.update { it + (account.tracker to account) }
        errorLog.record(
            "The new ${account.tracker.displayName} token could not be saved and is kept for this session only. It is saved again at the next refresh.",
            LogLevel.Error,
        )
    }

    /** An account whose rotated token the cloud refused, saved again before the next token is handed out. */
    private suspend fun saveUnsaved(tracker: TrackerId) {
        val account = unsaved.value[tracker] ?: return
        if (accounts[tracker] == null) return
        if (saveAccount(account) is Outcome.Success) unsaved.update { it - tracker }
    }

    private fun refreshRejected(error: AppError): Boolean =
        (error is AppError.Http && (error.status == 400 || error.status == 401)) || error.message.contains("invalid_grant")

    // Runs [block]. An unauthorized answer marks the account as needing the reader to connect again.
    private suspend fun <T> guarded(
        tracker: TrackerId,
        pausing: Boolean = true,
        block: suspend () -> Outcome<T>,
    ): Outcome<T> {
        val result = block()
        if (result is Outcome.Failure) {
            if (registry.of(tracker).isAuthError(result.error)) markNeedsReauth(tracker)
            // No network, a wait the tracker asked for, or a tracker that is down: the rest of the library is not asked one by one.
            // The change feed is left out: it has its own wait, and a title by title read may work where a feed walk did not.
            if (pausing) TrackerPause.restFor(result.error)?.let { rest -> pause.pause(tracker, rest) }
        }
        return result
    }

    // A failure of one title's read: written once a minute for the same words, and a tracker that was paused by it says so once.
    private suspend fun noteReadFailure(
        tracker: TrackerId,
        what: String,
        error: AppError,
    ) {
        val rest = TrackerPause.restFor(error)
        val key =
            if (rest !=
                null
            ) {
                "${tracker.storedName}:paused"
            } else {
                "${tracker.storedName}:$what:${error.message.take(SPEAK_KEY_LENGTH)}"
            }
        if (!pause.shouldSpeak(key)) return
        val tail = if (rest != null) " Paused for $rest s." else ""
        errorLog.record("Tracking could not $what ${tracker.displayName}: ${error.message}.$tail", LogLevel.Warning)
    }

    override suspend fun isPaused(tracker: TrackerId): Boolean = pause.isPaused(tracker)

    private suspend fun markNeedsReauth(tracker: TrackerId) {
        val account = accounts[tracker] ?: return
        if (account.needsReauth) return
        setAccounts(accounts + (tracker to account.copy(needsReauth = true)))
        // Best effort: the flip above already drives the screens.
        cloud.markNeedsReauth(tracker)
    }

    private suspend fun refreshScoreStep(
        tracker: TrackerId,
        force: Boolean = false,
    ) {
        val adapter = registry.of(tracker)
        if (tracker != TrackerId.MangaBaka || accounts[tracker] == null) return
        if (pause.isPaused(tracker)) return
        val last = scoreStepAt[tracker]
        if (!force && last != null && nowMs() - last < SCORE_STEP_REFRESH_MS) return
        val token = (validToken(tracker) as? Outcome.Success)?.value ?: return
        when (val step = guarded(tracker) { adapter.scoreStep(token) }) {
            is Outcome.Failure -> {
                // Not asked again for every title that is opened: a failure that is not the network's own waits five minutes.
                scoreStepAt[tracker] = nowMs() - SCORE_STEP_REFRESH_MS + SCORE_STEP_RETRY_MS
                noteReadFailure(tracker, "read the score format of", step.error)
            }

            is Outcome.Success -> {
                scoreStepAt[tracker] = nowMs()
                mutable.update { it.copy(scoreSteps = it.scoreSteps + (tracker to step.value)) }
            }
        }
    }

    // The change feed

    // The reader's whole list at one tracker as its change feed last left it, with the cursor that goes with it. Both live in memory
    // only: a cursor that outlived its replica would skip every title that had not changed. [coveredAtMs] is when the walk that
    // last completed began, so a write of ours after it is newer than anything in [entries].
    private class FeedReplica(
        val userId: String?,
        val entries: HashMap<String, TrackLibraryEntry>,
        var cursor: String,
        var coveredAtMs: Long,
        var syncedAtMs: Long,
    )

    private class FeedRead(
        val entry: TrackLibraryEntry?,
    )

    // Brings the tracker's replica up to date, unless a walk finished less than [minIntervalMs] ago. Success carries whether it walked.
    // One walk per tracker at a time. A cursor the tracker refuses starts the list over.
    private suspend fun syncFeed(
        tracker: TrackerId,
        minIntervalMs: Long,
    ): Outcome<Boolean> =
        feedLock(tracker).withLock {
            val account = accounts[tracker] ?: return@withLock notConnected(tracker)
            val now = nowMs()
            val blocked = gate.withLock { feedBlockedUntil[tracker] }
            if (blocked != null && now < blocked) {
                val wait = ((blocked - now + MS_PER_SECOND - 1) / MS_PER_SECOND).toInt()
                return@withLock Outcome.Failure(AppError.Http(TOO_MANY, "${tracker.displayName} asked to wait", wait))
            }
            var replica = gate.withLock { replicas[tracker] }
            if (replica != null && replica.userId != account.trackerUserId) {
                dropFeed(tracker)
                replica = null
            }
            if (replica != null && now - replica.syncedAtMs < minIntervalMs) return@withLock Outcome.Success(false)
            val token = validToken(tracker).orReturn { return@withLock it }
            val startedAt = nowMs()
            var done =
                if (replica == null) bootstrapFeed(tracker, token, account, startedAt) else pullFeed(tracker, token, replica, startedAt)
            if (done is Outcome.Failure && replica != null && isCursorRejected(done.error)) {
                dropFeed(tracker)
                done = bootstrapFeed(tracker, token, account, startedAt)
            }
            when (done) {
                is Outcome.Success -> {
                    gate.withLock { feedFailureLogged -= tracker }
                    Outcome.Success(true)
                }

                is Outcome.Failure -> {
                    noteFeedFailure(tracker, done.error)
                    done
                }
            }
        }

    // Pages after the replica's cursor, each applied before its cursor is kept, so a walk that stops leaves the replica at the last
    // page it finished.
    private suspend fun pullFeed(
        tracker: TrackerId,
        token: String,
        replica: FeedReplica,
        startedAt: Long,
    ): Outcome<Unit> {
        val adapter = registry.of(tracker)
        repeat(FEED_MAX_PAGES) {
            val page = guarded(tracker, pausing = false) { adapter.libraryChanges(token, replica.cursor) }.orReturn { return it }
            applyFeedPage(tracker, replica, page.changes, startedAt)
            replica.cursor = page.cursor
            if (!page.more) {
                replica.coveredAtMs = startedAt
                replica.syncedAtMs = nowMs()
                return Outcome.Success(Unit)
            }
        }
        return Outcome.Failure(AppError.Parse("${tracker.displayName}: the change feed did not end"))
    }

    // Reads the whole list into a new replica and swaps it in only when the last page is in, so a walk that stops leaves the old one
    // and no half list. The linked titles are settled from it at once, a title the list lacks included.
    private suspend fun bootstrapFeed(
        tracker: TrackerId,
        token: String,
        account: TrackerAccount,
        startedAt: Long,
    ): Outcome<Unit> {
        val adapter = registry.of(tracker)
        val staged = HashMap<String, TrackLibraryEntry>()
        var cursor: String? = null
        var pages = 0
        do {
            if (++pages > FEED_MAX_PAGES) return Outcome.Failure(AppError.Parse("${tracker.displayName}: the change feed did not end"))
            val page = guarded(tracker, pausing = false) { adapter.libraryChanges(token, cursor) }.orReturn { return it }
            for (change in page.changes) {
                when (change) {
                    is LibraryChange.Upsert -> staged[change.remoteId] = change.entry
                    is LibraryChange.Delete -> staged.remove(change.remoteId)
                }
            }
            cursor = page.cursor
        } while (page.more)
        val replica = FeedReplica(account.trackerUserId, staged, cursor, startedAt, nowMs())
        gate.withLock { replicas[tracker] = replica }
        for (link in linksAt(tracker)) settle(link, tracker, replica.entries[link.trackerMediaId], startedAt)
        // What changed while the list was being read comes back from the end cursor. A failure here leaves the list as read.
        val delta = pullFeed(tracker, token, replica, startedAt)
        if (delta is Outcome.Failure) blockFor(tracker, delta.error)
        return Outcome.Success(Unit)
    }

    private suspend fun applyFeedPage(
        tracker: TrackerId,
        replica: FeedReplica,
        changes: List<LibraryChange>,
        startedAt: Long,
    ) {
        val links = linksAt(tracker).groupBy { it.trackerMediaId }
        for (change in changes) {
            val entry = (change as? LibraryChange.Upsert)?.entry
            if (entry != null) replica.entries[change.remoteId] = entry else replica.entries.remove(change.remoteId)
            for (link in links[change.remoteId].orEmpty()) settle(link, tracker, entry, startedAt)
        }
    }

    // Writes what the feed says about a linked title, unless a write of ours came after the walk began: the feed may not have it yet.
    private suspend fun settle(
        link: TrackingLink,
        tracker: TrackerId,
        entry: TrackLibraryEntry?,
        startedAt: Long,
    ) {
        if (writtenSince(tracker, link.trackerMediaId, startedAt)) return
        if (!scores.isSaved(link.series)) return
        writeSnapshot(link.series, tracker, link.trackerMediaId, entry)
        entry?.let { cacheScore(link.series, tracker, it.score) }
    }

    // A pass that did not walk still gives a title linked since the last one its first snapshot.
    private suspend fun applyReplicaToUnseen(tracker: TrackerId) {
        for (link in linksAt(tracker)) {
            if (mutable.value.entryOf(link.series, tracker) != null) continue
            if (!scores.isSaved(link.series)) continue
            val read = feedRead(tracker, link.trackerMediaId) ?: continue
            writeSnapshot(link.series, tracker, link.trackerMediaId, read.entry)
            read.entry?.let { cacheScore(link.series, tracker, it.score) }
        }
    }

    // What the replica holds for the title, or null when it cannot answer: there is none, or a write of ours is newer than it.
    private suspend fun feedRead(
        tracker: TrackerId,
        mediaId: String,
    ): FeedRead? =
        feedLock(tracker).withLock {
            val replica = gate.withLock { replicas[tracker] } ?: return@withLock null
            if (writtenSince(tracker, mediaId, replica.coveredAtMs)) null else FeedRead(replica.entries[mediaId])
        }

    // A rate limited feed or one that refuses the token would be refused title by title too, so those do not fall back.
    private fun fallsBack(
        tracker: TrackerId,
        error: AppError,
    ): Boolean = !(error is AppError.Http && error.status == TOO_MANY) && !registry.of(tracker).isAuthError(error)

    // A 400 on a request that carried a cursor is the tracker refusing the cursor.
    private fun isCursorRejected(error: AppError): Boolean = error is AppError.Http && error.status == BAD_REQUEST

    // Holds the feed back for the wait a 429 asked for, or a minute when it did not say.
    private suspend fun blockFor(
        tracker: TrackerId,
        error: AppError,
    ) {
        if (error !is AppError.Http || error.status != TOO_MANY) return
        val seconds = error.retryAfterSeconds ?: FEED_DEFAULT_BACKOFF_SECONDS
        gate.withLock { feedBlockedUntil[tracker] = nowMs() + seconds * MS_PER_SECOND }
    }

    // Logged once until the feed works again, so a feed that is down does not fill the Error Log.
    private suspend fun noteFeedFailure(
        tracker: TrackerId,
        error: AppError,
    ) {
        blockFor(tracker, error)
        if (!gate.withLock { feedFailureLogged.add(tracker) }) return
        val tail = if (fallsBack(tracker, error)) " Reading titles one at a time." else ""
        errorLog.record("Tracking could not read the ${tracker.displayName} change feed: ${error.message}.$tail", LogLevel.Warning)
    }

    private suspend fun dropFeed(tracker: TrackerId) {
        gate.withLock {
            replicas.remove(tracker)
            feedBlockedUntil.remove(tracker)
            feedFailureLogged.remove(tracker)
        }
    }

    private suspend fun feedLock(tracker: TrackerId): Mutex = gate.withLock { feedLocks.getOrPut(tracker) { Mutex() } }

    private fun linksAt(tracker: TrackerId): List<TrackingLink> = mutable.value.links.filter { it.tracker == tracker.storedName }

    private suspend fun noteWritten(
        tracker: TrackerId,
        mediaId: String,
    ) {
        gate.withLock { writtenAt[writeKey(tracker, mediaId)] = nowMs() }
    }

    // True when a write of ours to the title came at or after [since]. A tie counts, because the feed cannot be shown to have it.
    private suspend fun writtenSince(
        tracker: TrackerId,
        mediaId: String,
        since: Long,
    ): Boolean = gate.withLock { (writtenAt[writeKey(tracker, mediaId)] ?: -1L) >= since }

    private fun writeKey(
        tracker: TrackerId,
        mediaId: String,
    ): String = "${tracker.storedName}|$mediaId"

    // Small helpers

    private fun requireSignedIn(): Outcome<Unit> =
        if (cloud.isSignedIn()) {
            Outcome.Success(
                Unit,
            )
        } else {
            Outcome.Failure(AppError.InvalidInput("Sign in to your Boundless account to use trackers."))
        }

    private fun <T> notConnected(tracker: TrackerId): Outcome<T> =
        Outcome.Failure(AppError.InvalidInput("${tracker.displayName} is not connected."))

    private fun accountOf(
        tracker: TrackerId,
        signIn: TrackerSignIn,
    ): TrackerAccount =
        TrackerAccount(
            tracker,
            signIn.tokens.accessToken,
            signIn.tokens.refreshToken,
            signIn.tokens.expiresAt,
            signIn.identity.userId,
            signIn.identity.username,
        )

    private suspend fun saveAccount(account: TrackerAccount): Outcome<Unit> {
        val saved = cloud.saveAccount(account)
        if (saved is Outcome.Failure) {
            errorLog.record(
                "Tracking could not save the ${account.tracker.displayName} account: ${saved.error.message}",
                LogLevel.Error,
            )
        }
        return saved
    }

    private suspend fun setAccounts(next: Map<TrackerId, TrackerAccount>) {
        gate.withLock { accounts = next }
        mutable.update { state ->
            state.copy(
                connections =
                    next.mapValues { (tracker, account) ->
                        TrackerConnection(tracker, account.trackerUsername, account.needsReauth)
                    },
                signedIn = cloud.isSignedIn(),
            )
        }
    }

    private fun linkOf(
        series: SeriesRef,
        tracker: TrackerId,
    ): TrackingLink? = mutable.value.links.firstOrNull { it.series == series && it.tracker == tracker.storedName }

    private suspend fun <T> chained(
        series: SeriesRef,
        tracker: TrackerId,
        block: suspend () -> T,
    ): T {
        val lock = gate.withLock { chains.getOrPut(TrackedEntrySnapshot.key(series.sourceId, series.mangaId, tracker)) { Mutex() } }
        return lock.withLock { block() }
    }

    private fun put(
        series: SeriesRef,
        tracker: TrackerId,
        snapshot: TrackedEntrySnapshot,
    ) {
        val key = TrackedEntrySnapshot.key(series.sourceId, series.mangaId, tracker)
        mutable.update { it.copy(entries = it.entries + (key to snapshot)) }
    }

    private fun writeSnapshot(
        series: SeriesRef,
        tracker: TrackerId,
        mediaId: String,
        entry: TrackLibraryEntry?,
    ) = put(series, tracker, TrackedEntrySnapshot.of(mediaId, entry, registry.of(tracker)::parseStatus, nowMs()))

    private suspend fun cacheScore(
        series: SeriesRef,
        tracker: TrackerId,
        score: Int?,
        overwrite: Boolean = false,
    ) {
        val normalized = normalizeTrackerScore(score, tracker) ?: return
        scores.note(series, normalized, overwrite)
    }

    private fun nowMs(): Long = clock.now().toEpochMilliseconds()

    private fun today(): String = clock.todayIn(zone).toString()

    private inline fun <T> Outcome<T>.orReturn(early: (Outcome.Failure) -> Nothing): T =
        when (this) {
            is Outcome.Failure -> early(this)
            is Outcome.Success -> value
        }
}
