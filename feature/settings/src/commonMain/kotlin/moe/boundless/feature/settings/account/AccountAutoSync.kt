package moe.boundless.feature.settings.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.preferences.AccountSyncPreferences
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.sync.ReadStateCloud
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.library.AccountStreakSource
import moe.boundless.data.library.NoAccountStreak
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.library.ReadMarks
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps the account's read marks in step on its own while Automatic Sync is on and a reader is signed in: every chapter marked read or
 * unread goes to the account a few seconds later, and the marks other devices made are brought when the app comes to the front and now
 * and then, with the account's streak. A mark that could not be sent waits and goes with the next one. A sync waits when Sync Only on Wi-Fi is on and the link is
 * mobile data. Failures go to the error log; the next change or the next visit tries again.
 *
 * The cursor of what was brought starts the moment the first sync runs, so the first pull never rewrites a library the reader made
 * before; Pull on the Account Sync page still merges everything.
 */
public class AccountAutoSync internal constructor(
    private val accounts: AccountRepository,
    private val readMarks: ReadMarks,
    private val cloud: ReadStateCloud,
    private val preferences: AccountSyncPreferences,
    private val network: NetworkPreferences,
    private val link: DownloadNetwork,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
    private val streaks: AccountStreakSource = NoAccountStreak,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.default),
) {
    private val pendingLock = Mutex()
    private val syncLock = Mutex()
    private val pending = LinkedHashMap<Pair<SeriesRef, String>, ReadMarkChange>()
    private val wake = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var started = false

    /** Starts following. A second call does nothing. */
    @OptIn(FlowPreview::class)
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            runDetached(onFailure = ::log) {
                // Marks a closed app never sent come back, so reading offline and quitting loses nothing.
                val kept = PendingMarks.decode(preferences.current().pendingMarks)
                if (kept.isNotEmpty()) {
                    pendingLock.withLock {
                        for (change in kept) {
                            val key = change.series to change.chapterIds.first()
                            if (key !in pending) pending[key] = change
                        }
                    }
                    wake.tryEmit(Unit)
                }
            }
        }
        scope.launch {
            runDetached(onFailure = ::log) {
                readMarks.changes.collect { change ->
                    pendingLock.withLock { remember(change) }
                    save()
                    wake.tryEmit(Unit)
                }
            }
        }
        scope.launch {
            runDetached(onFailure = ::log) { wake.debounce(QUIET).collect { send() } }
        }
        scope.launch {
            runDetached(onFailure = ::log) {
                // What waits for one reader is never sent for another, and a new reader starts their own cursor. The app starting again as
                // the same reader is not a new reader: the cursor stays, or what other devices did while it was closed never arrives.
                accounts.state
                    .filter { it !is AccountState.Loading }
                    .map { (it as? AccountState.SignedIn)?.session?.userId }
                    .distinctUntilChanged()
                    .collect { reader ->
                        if (reader == preferences.current().cursorOwner) return@collect
                        pendingLock.withLock { pending.clear() }
                        save()
                        preferences.update { it.copy(readCursorEpochMillis = null, cursorOwner = reader) }
                    }
            }
        }
        scope.launch {
            runDetached(onFailure = ::log) {
                while (true) {
                    delay(PULL_EVERY)
                    sync()
                }
            }
        }
    }

    /** The app came to the front: send what waits and bring what other devices did. */
    public fun foregrounded() {
        scope.launch { runDetached(onFailure = ::log) { sync() } }
    }

    private suspend fun sync() {
        send()
        pull()
        // The streak is the account's own and costs one small read, so it is brought whether or not the marks are.
        streaks.refresh()
    }

    // A later mark of a chapter replaces an earlier one, so a read and an unread in a row send only the last.
    private fun remember(change: ReadMarkChange) {
        for (chapter in change.chapterIds) {
            pending[change.series to chapter] = ReadMarkChange(change.series, listOf(chapter), change.read, change.atEpochMillis)
        }
        while (pending.size > MAX_PENDING) pending.remove(pending.keys.first())
    }

    // The marks that wait are kept on the device, so an app closed before they went still sends them next time.
    private suspend fun save() {
        val json = pendingLock.withLock { PendingMarks.encode(pending.values.toList()) }
        preferences.update { it.copy(pendingMarks = json) }
    }

    private suspend fun send() {
        if (!wanted()) return
        syncLock.withLock {
            val batch = pendingLock.withLock { pending.values.toList() }
            if (batch.isEmpty()) return
            when (val sent = cloud.push(batch)) {
                is Outcome.Failure -> {
                    errorLog.record("Sending the read marks to your account failed. ${sent.error.message}", LogLevel.Warning)
                }

                is Outcome.Success -> {
                    // A mark made while this one was on its way stays for the next send.
                    pendingLock.withLock {
                        for (done in batch) {
                            val key = done.series to done.chapterIds.first()
                            if (pending[key]?.atEpochMillis == done.atEpochMillis) pending.remove(key)
                        }
                    }
                    save()
                }
            }
        }
    }

    private suspend fun pull() {
        if (!wanted()) return
        syncLock.withLock {
            val now = clock.now().toEpochMilliseconds()
            val cursor = preferences.current().readCursorEpochMillis
            if (cursor == null) {
                preferences.update { it.copy(readCursorEpochMillis = now) }
                return
            }
            val brought =
                when (val read = cloud.pull((cursor - OVERLAP.inWholeMilliseconds).coerceAtLeast(0L))) {
                    is Outcome.Failure -> {
                        errorLog.record("Bringing the read marks of your account failed. ${read.error.message}", LogLevel.Warning)
                        return
                    }

                    is Outcome.Success -> {
                        read.value
                    }
                }
            val waiting = pendingLock.withLock { pending.keys.toSet() }
            for ((series, marks) in brought.bySeries) {
                // A chapter this device changed and has not sent yet is this device's word, not the account's.
                val fresh = marks.filter { (series to it.chapterId) !in waiting }
                if (fresh.isEmpty()) continue
                val applied = readMarks.applyRemote(series, fresh)
                if (applied is Outcome.Failure) {
                    errorLog.record("Applying the read marks of your account failed. ${applied.error.message}", LogLevel.Warning)
                    return
                }
            }
            // The cursor follows what the server last showed, never this device's clock: a clock ahead of the server's would put the
            // cursor past rows that had not arrived yet. A visit that brought nothing leaves it where it was.
            if (brought.newestEpochMillis > cursor) preferences.update { it.copy(readCursorEpochMillis = brought.newestEpochMillis) }
        }
    }

    // The reader's current choices, read afresh each time so a switch turned off stops the next sync.
    private suspend fun wanted(): Boolean {
        val signedIn = (accounts.state.value as? AccountState.SignedIn)?.session?.isSignedIn == true
        if (!signedIn || !preferences.current().auto) return false
        val net = network.current()
        return !(net.syncWifiOnly && link.refresh() == NetworkClass.Cellular)
    }

    private fun log(failure: Exception) {
        errorLog.record("The account sync stopped: ${failure.message ?: failure}", LogLevel.Warning)
    }

    private companion object {
        val QUIET = 3.seconds
        val PULL_EVERY = 5.minutes

        // The cursor is the newest time a row reached the server. That is one clock, so devices cannot disagree about it; what is left is
        // a write that began before another and committed after it, a matter of moments, so the next pull looks back this far.
        val OVERLAP = 1.minutes
        const val MAX_PENDING = 5_000
    }
}
