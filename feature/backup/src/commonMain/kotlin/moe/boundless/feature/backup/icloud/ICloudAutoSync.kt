package moe.boundless.feature.backup.icloud

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.preferences.ICloudPreferences
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.library.ReadingHistory
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps the snapshot in step while iCloud Sync and Automatic Sync are on (the Flutter `icloud_auto_sync.dart`): a change to the reading
 * history pushes a few seconds later, a change another device makes in iCloud is pulled, and the app coming to the front syncs once.
 * A sync waits when Sync Only on Wi-Fi is on and the link is mobile data. Failures go to the error log; the next change tries again.
 */
public class ICloudAutoSync internal constructor(
    private val service: ICloudSyncService,
    private val container: ICloudContainer,
    private val preferences: ICloudPreferences,
    private val network: NetworkPreferences,
    private val link: DownloadNetwork,
    private val history: ReadingHistory,
    private val errorLog: ErrorLog,
    dispatchers: DispatcherProvider,
    private val devices: ICloudDevices,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private var started = false

    // At most one upload in a minute, and one look at iCloud for each return to the app in a minute.
    private val uploads = SyncPacer()
    private val comings = SyncPacer()

    /** Starts following. A second call does nothing. */
    @OptIn(FlowPreview::class)
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            runDetached(onFailure = ::log) {
                // The history changes on every page turn, so a push waits until the reader has been quiet for a while. The head is
                // one row and a count: the whole history would be read again on every one of those turns.
                history.head
                    .map { it.newest?.updatedAtEpochMillis to it.rows }
                    .distinctUntilChanged()
                    .drop(1)
                    .debounce(PUSH_QUIET)
                    .collect { if (wanted()) push() }
            }
        }
        scope.launch {
            runDetached(onFailure = ::log) {
                // This device's small file goes out sooner than the snapshot, so the other devices' lists keep up with a chapter.
                history.head
                    .map { it.newest?.chapterId to it.newest?.series }
                    .distinctUntilChanged()
                    .debounce(RECENT_QUIET)
                    .collect { if (wanted()) pushRecent() }
            }
        }
        scope.launch {
            runDetached(onFailure = ::log) {
                // A rename reaches the others without waiting for a chapter.
                preferences.settings
                    .map { it.deviceName }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { if (wanted()) pushRecent() }
            }
        }
        scope.launch {
            runDetached(onFailure = ::log) {
                container.changes.collect { files ->
                    if (!wanted()) return@collect
                    devices.refresh(files)
                    pull()
                }
            }
        }
    }

    /** The app came to the front: sync once, merging what the other devices wrote. */
    public fun foregrounded() {
        scope.launch {
            runDetached(onFailure = ::log) {
                // Pulling a notification shade or a system sheet down brings the app to the front again; a minute is plenty.
                if (!comings.isOpen() || !wanted()) return@runDetached
                comings.ran()
                sync()
                pushRecent()
                devices.refresh()
            }
        }
    }

    // The reader's current choices, read afresh each time so a switch turned off stops the next sync.
    private suspend fun wanted(): Boolean {
        val icloud = preferences.current()
        val net = network.current()
        return icloud.enabled && icloud.autoSync && !(net.syncWifiOnly && link.refresh() == NetworkClass.Cellular)
    }

    // An upload waits for its minute, then looks again at what the reader chose, since a switch may have gone off meanwhile.
    private suspend fun push() {
        val wait = uploads.waitMillis()
        if (wait > 0L) delay(wait)
        if (!wanted()) return
        val outcome = service.push(onlyIfChanged = true)
        if (outcome is Outcome.Success && outcome.value == ICloudPush.Written) uploads.ran()
        report(outcome, "push")
    }

    // A pull only goes for a snapshot that is not the one this device wrote or merged: its own uploads come back as changes too.
    private suspend fun pull() = report(service.pull(onlyIfChanged = true), "pull")

    private suspend fun sync() {
        val outcome = service.sync(force = false)
        if (outcome is Outcome.Success && outcome.value == ICloudPush.Written) uploads.ran()
        report(outcome, "sync")
    }

    private suspend fun pushRecent() = report(devices.pushRecent(), "device file")

    private fun <T> report(
        outcome: Outcome<T>,
        what: String,
    ) {
        if (outcome is Outcome.Failure) errorLog.record("The iCloud $what failed. ${outcome.error.message}", LogLevel.Warning)
    }

    private fun log(failure: Exception) {
        errorLog.record("The iCloud sync stopped: ${failure.message ?: failure}", LogLevel.Warning)
    }

    private companion object {
        val PUSH_QUIET = 8.seconds
        val RECENT_QUIET = 4.seconds
    }
}
