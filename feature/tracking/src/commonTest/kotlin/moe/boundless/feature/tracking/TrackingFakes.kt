package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.RemoteLibraryPage
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.security.SecretStore
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.account.tracking.TrackingCloud
import moe.boundless.data.account.tracking.TrackingSnapshot
import moe.boundless.data.library.TrackerScores
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.tracking.LibraryChangesPage
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.data.tracking.TrackerAdapter
import moe.boundless.data.tracking.TrackerAuthChallenge
import moe.boundless.data.tracking.TrackerIdentity
import moe.boundless.data.tracking.TrackerRegistry
import moe.boundless.data.tracking.TrackerSignIn
import moe.boundless.data.tracking.TrackerSignInMethod
import moe.boundless.data.tracking.TrackerTokens
import kotlin.time.Instant

/** A tracker kept in memory: the reader's list, the calls that were made on it and the failures to inject. */
internal class FakeAdapter(
    override val id: TrackerId,
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectOnDevice,
) : TrackerAdapter {
    val entries = HashMap<String, TrackLibraryEntry>()
    val calls = mutableListOf<String>()
    var failWith: AppError? = null
    val failFor = HashMap<String, AppError>()
    var challenge: TrackerAuthChallenge? = null
    var exchange: Outcome<TrackerSignIn> = Outcome.Failure(AppError.InvalidInput("unscripted"))
    var refreshAnswers = ArrayDeque<Outcome<TrackerTokens>>()
    override var refreshes: Boolean = false
    var expired: (String) -> Boolean = { false }
    var step: Int? = null
    var loginAnswer: Outcome<TrackerSignIn> = Outcome.Failure(AppError.InvalidInput("unscripted"))

    // The change feed: pages answered in turn (an empty queue is a network failure), and the cursor each request carried.
    override var hasLibraryChanges: Boolean = false
    val feedAnswers = ArrayDeque<Outcome<LibraryChangesPage>>()
    val feedCursors = mutableListOf<String?>()
    var onFeedRequest: (String?) -> Unit = {}

    override suspend fun libraryChanges(
        token: String,
        cursor: String?,
    ): Outcome<LibraryChangesPage> {
        calls += "changes ${cursor ?: "-"}"
        feedCursors += cursor
        onFeedRequest(cursor)
        return feedAnswers.removeFirstOrNull() ?: Outcome.Failure(AppError.Network("unscripted"))
    }

    // The reader's whole list, served in pages of [listPageSize]; [searchAnswer] replaces the default one result.
    override val hasLibraryList: Boolean = true
    val listItems = mutableListOf<RemoteLibraryItem>()
    var listPageSize = 100
    var searchAnswer: ((String) -> List<TrackSearchResult>)? = null

    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        calls += "list ${cursor ?: "-"}"
        failWith?.let { return Outcome.Failure(it) }
        val from = cursor?.toIntOrNull() ?: 0
        val items = listItems.drop(from).take(listPageSize)
        val next = (from + listPageSize).takeIf { it < listItems.size }?.toString()
        return Outcome.Success(RemoteLibraryPage(items, next))
    }

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        calls += "search $query with $token"
        failWith?.let { return Outcome.Failure(it) }
        searchAnswer?.let { return Outcome.Success(it(query)) }
        return Outcome.Success(listOf(TrackSearchResult(id, "r1", "Result for $query")))
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        calls += "find $remoteId"
        failFor[remoteId]?.let { return Outcome.Failure(it) }
        failWith?.let { return Outcome.Failure(it) }
        return Outcome.Success(entries[remoteId])
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        calls += "create $remoteId $progress $status"
        failWith?.let { return Outcome.Failure(it) }
        entries[remoteId] = TrackLibraryEntry(remoteId, progress, status.name, null, null)
        return Outcome.Success(remoteId)
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        calls += "update $entryId $progress $status score=${options.score} done=${options.completedAt} start=${options.startedAt}"
        failWith?.let { return Outcome.Failure(it) }
        val old = entries.getValue(entryId)
        entries[entryId] =
            old.copy(
                progress = progress,
                status = status.name,
                score = options.score ?: old.score,
                completedAt =
                    options.completedAt ?: old.completedAt,
            )
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        calls += "delete $entryId"
        entries.remove(entryId)
        return Outcome.Success(Unit)
    }

    override fun parseStatus(wire: String): LocalTrackStatus? = LocalTrackStatus.entries.firstOrNull { it.name == wire }

    override fun authorize(): TrackerAuthChallenge? = challenge

    override suspend fun exchangeCode(
        code: String,
        verifier: String?,
    ): Outcome<TrackerSignIn> {
        calls += "exchange $code $verifier"
        return exchange
    }

    override suspend fun login(
        identifier: String,
        password: String,
    ): Outcome<TrackerSignIn> {
        calls += "login $identifier"
        return loginAnswer
    }

    override suspend fun refresh(refreshToken: String): Outcome<TrackerTokens> {
        calls += "refresh $refreshToken"
        return refreshAnswers.removeFirstOrNull() ?: Outcome.Failure(AppError.Http(400, "invalid_grant"))
    }

    override fun isExpired(
        expiresAt: String,
        now: Instant,
    ): Boolean = expired(expiresAt)

    override suspend fun scoreStep(token: String): Outcome<Int?> = Outcome.Success(step)
}

/** The server rows in memory. */
internal class FakeCloud : TrackingCloud {
    var signedIn = true
    var failLoad: AppError? = null
    val accounts = HashMap<TrackerId, TrackerAccount>()
    val links = mutableListOf<TrackingLink>()
    val reauth = mutableListOf<TrackerId>()
    val calls = mutableListOf<String>()
    var exchangeAnswer: Outcome<TrackerAccount> = Outcome.Failure(AppError.InvalidInput("unscripted"))

    override fun isSignedIn(): Boolean = signedIn

    override suspend fun load(): Outcome<TrackingSnapshot> {
        failLoad?.let { return Outcome.Failure(it) }
        return Outcome.Success(TrackingSnapshot(accounts.values.toList(), links.toList()))
    }

    override suspend fun account(tracker: TrackerId): Outcome<TrackerAccount?> = Outcome.Success(accounts[tracker])

    /** The next saves that fail, one each, as a server that is down would. */
    var saveFailures = 0

    override suspend fun saveAccount(account: TrackerAccount): Outcome<Unit> {
        calls += "save ${account.tracker.storedName} ${account.accessToken}/${account.refreshToken}"
        if (saveFailures > 0) {
            saveFailures -= 1
            return Outcome.Failure(AppError.Network("offline"))
        }
        accounts[account.tracker] = account
        return Outcome.Success(Unit)
    }

    override suspend fun markNeedsReauth(tracker: TrackerId): Outcome<Unit> {
        reauth += tracker
        return Outcome.Success(Unit)
    }

    override suspend fun removeTracker(tracker: TrackerId): Outcome<Unit> {
        calls += "remove ${tracker.storedName}"
        accounts.remove(tracker)
        links.removeAll { it.tracker == tracker.storedName }
        return Outcome.Success(Unit)
    }

    override suspend fun saveLink(link: TrackingLink): Outcome<Unit> {
        links.removeAll { it.series == link.series && it.tracker == link.tracker }
        links += link
        return Outcome.Success(Unit)
    }

    override suspend fun removeLink(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit> {
        links.removeAll { it.series == series && it.tracker == tracker.storedName }
        return Outcome.Success(Unit)
    }

    override suspend fun exchangeCode(
        tracker: TrackerId,
        code: String,
    ): Outcome<TrackerAccount> = exchangeAnswer
}

internal class RecordingScores : TrackerScores {
    val notes = mutableListOf<Triple<SeriesRef, Double, Boolean>>()
    val foreign = HashSet<SeriesRef>()

    override suspend fun isSaved(series: SeriesRef): Boolean = series !in foreign

    override suspend fun note(
        series: SeriesRef,
        score: Double?,
        overwrite: Boolean,
    ): Outcome<Boolean> {
        if (score != null) notes += Triple(series, score, overwrite)
        return Outcome.Success(true)
    }
}

internal class MemorySecrets : SecretStore {
    val values = HashMap<String, String>()

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> {
        values[key] = value
        return Outcome.Success(Unit)
    }

    override suspend fun get(key: String): Outcome<String?> = Outcome.Success(values[key])

    override suspend fun remove(key: String): Outcome<Unit> {
        values.remove(key)
        return Outcome.Success(Unit)
    }

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> {
        values.keys.removeAll { it.startsWith(prefix) }
        return Outcome.Success(Unit)
    }
}

internal fun signIn(
    access: String = "tok",
    refresh: String? = "ref",
    expires: String? = null,
    user: String = "u9",
    name: String = "reader",
) = TrackerSignIn(TrackerTokens(access, refresh, expires), TrackerIdentity(user, name))

internal val SERIES = SeriesRef("ext", "m1")

internal class Rig(
    scope: CoroutineScope,
    val paused: Boolean = false,
    kinds: List<TrackerId> = listOf(TrackerId.MyAnimeList, TrackerId.MangaBaka, TrackerId.AniList),
    val log: InMemoryErrorLog = InMemoryErrorLog(),
    automated: (TrackerId) -> Boolean = { false },
) {
    val cloud = FakeCloud()
    val marks = FakeReadMarks()
    val scores = RecordingScores()
    val secrets = MemorySecrets()
    val adapters = kinds.associateWith { FakeAdapter(it) }
    val clock = FakeClock(Instant.parse("2026-10-22T10:00:00Z"))
    val service =
        DefaultTrackingService(
            cloud = cloud,
            registry = TrackerRegistry(adapters),
            marks = marks,
            scores = scores,
            pending = PendingAuth(secrets),
            errorLog = log,
            clock = clock,
            scope = scope,
            zone = kotlinx.datetime.TimeZone.UTC,
            pushPaused = { paused },
            statusAutomated = automated,
        )

    fun adapter(tracker: TrackerId = TrackerId.MyAnimeList) = adapters.getValue(tracker)

    fun connect(tracker: TrackerId = TrackerId.MyAnimeList) {
        cloud.accounts[tracker] = TrackerAccount(tracker, "tok-${tracker.storedName}", "ref", null, "u1", "reader")
    }

    fun link(
        tracker: TrackerId = TrackerId.MyAnimeList,
        media: String = "77",
        series: SeriesRef = SERIES,
    ) {
        cloud.links += TrackingLink(series, tracker.storedName, media)
    }
}

internal fun chapters(
    read: Int = 0,
    count: Int = 10,
): List<TrackChapter> =
    (1..count).map {
        TrackChapter("c$it", it.toDouble(), it <= read)
    }
