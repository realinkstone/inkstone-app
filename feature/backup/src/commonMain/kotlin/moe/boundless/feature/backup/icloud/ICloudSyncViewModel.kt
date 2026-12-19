package moe.boundless.feature.backup.icloud

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.network.SYNC_WIFI_ONLY_MESSAGE
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.preferences.ICloudPreferences
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.library.ReadingHistory

/** What the page shows of the snapshot in iCloud. */
public sealed interface ICloudSnapshotState {
    /** Not read yet, or being read. */
    public data object Loading : ICloudSnapshotState

    /** No device has pushed one. */
    public data object None : ICloudSnapshotState

    /** The snapshot holds [info]. */
    public data class Present(
        val info: ICloudSnapshotInfo,
    ) : ICloudSnapshotState

    /** The snapshot could not be read, for [message]. The page offers to try again. */
    public data class Failed(
        val message: String,
    ) : ICloudSnapshotState
}

/** Everything the iCloud Sync page shows. */
public data class ICloudSyncUiState(
    val isLoaded: Boolean = false,
    /** Whether this device can reach the app's iCloud container; null while it is being checked. */
    val available: Boolean? = null,
    val enabled: Boolean = false,
    val autoSync: Boolean = true,
    val handoff: Boolean = true,
    val syncWifiOnly: Boolean = false,
    val deviceName: String? = null,
    /** What this device is called for the others: its name, else what the device is. */
    val ownName: String = "",
    /** `ios` or `macos`, for the icon. */
    val ownPlatform: String = "ios",
    /** What this device read last. */
    val ownReading: DeviceReading? = null,
    /** The other devices that share the container, newest first. */
    val devices: List<ICloudDevice> = emptyList(),
    val lastSyncedAtEpochMillis: Long? = null,
    val snapshot: ICloudSnapshotState = ICloudSnapshotState.Loading,
    val syncing: Boolean = false,
    val deleting: Boolean = false,
    val message: UserMessage? = null,
) {
    /** The switches and Sync Now can be used: iCloud is there, and nothing is running. */
    val canSync: Boolean get() = available == true && !syncing && !deleting
}

/** What the reader can do on the iCloud Sync page. */
public sealed interface ICloudSyncEvent {
    /** Checks iCloud again and reads the snapshot. */
    public data object Refresh : ICloudSyncEvent

    /** Turns iCloud Sync on or off. Turning it on syncs once at once. */
    public data class SetEnabled(
        val on: Boolean,
    ) : ICloudSyncEvent

    public data class SetAutoSync(
        val on: Boolean,
    ) : ICloudSyncEvent

    public data class SetHandoff(
        val on: Boolean,
    ) : ICloudSyncEvent

    /** Sync Only on Wi-Fi, the same switch as on the Network page. */
    public data class SetWifiOnly(
        val on: Boolean,
    ) : ICloudSyncEvent

    /** Sync Now. */
    public data object SyncNow : ICloudSyncEvent

    /** Names this device for the others; blank clears the name. */
    public data class SetDeviceName(
        val name: String,
    ) : ICloudSyncEvent

    /** Removes the snapshot from iCloud. The library on this device stays. */
    public data object DeleteSnapshot : ICloudSyncEvent

    public data class MessageShown(
        val id: Long,
    ) : ICloudSyncEvent
}

/** State holder of the iCloud Sync page. */
public class ICloudSyncViewModel internal constructor(
    private val service: ICloudSyncService,
    private val preferences: ICloudPreferences,
    private val network: NetworkPreferences,
    private val link: DownloadNetwork,
    private val devices: ICloudDevices,
    private val history: ReadingHistory,
) : ScreenViewModel<ICloudSyncUiState, ICloudSyncEvent>() {
    private val mutableState = MutableStateFlow(ICloudSyncUiState())
    override val state: StateFlow<ICloudSyncUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        viewModelScope.launch {
            combine(preferences.settings, network.settings) { icloud, net -> icloud to net }.collect { (icloud, net) ->
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        enabled = icloud.enabled,
                        autoSync = icloud.autoSync,
                        handoff = icloud.handoff,
                        deviceName = icloud.deviceName,
                        lastSyncedAtEpochMillis = icloud.lastSyncedAtEpochMillis,
                        syncWifiOnly = net.syncWifiOnly,
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(devices.devices, preferences.settings, history.records) { others, icloud, rows ->
                Triple(others, icloud.deviceName ?: devices.defaultName(), rows.firstOrNull { it.chapterId.isNotEmpty() })
            }.collect { (others, name, latest) ->
                mutableState.update {
                    it.copy(
                        devices = others,
                        ownName = name,
                        ownPlatform = devices.ownPlatform,
                        ownReading =
                            latest?.let { row ->
                                DeviceReading(
                                    row.series.sourceId,
                                    row.series.mangaId,
                                    row.chapterId,
                                    row.title,
                                    row.chapterLabel,
                                    row.progressFraction,
                                    row.isNovel,
                                )
                            },
                    )
                }
            }
        }
        refresh()
    }

    override fun onEvent(event: ICloudSyncEvent) {
        when (event) {
            ICloudSyncEvent.Refresh -> {
                refresh()
            }

            is ICloudSyncEvent.SetEnabled -> {
                setEnabled(event.on)
            }

            is ICloudSyncEvent.SetAutoSync -> {
                viewModelScope.launch { preferences.update { it.copy(autoSync = event.on) } }
            }

            is ICloudSyncEvent.SetHandoff -> {
                viewModelScope.launch { preferences.update { it.copy(handoff = event.on) } }
            }

            is ICloudSyncEvent.SetWifiOnly -> {
                viewModelScope.launch { network.update { it.copy(syncWifiOnly = event.on) } }
            }

            ICloudSyncEvent.SyncNow -> {
                syncNow()
            }

            is ICloudSyncEvent.SetDeviceName -> {
                viewModelScope.launch {
                    preferences.update { it.copy(deviceName = event.name.trim().ifEmpty { null }) }
                }
            }

            ICloudSyncEvent.DeleteSnapshot -> {
                delete()
            }

            is ICloudSyncEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun refresh() {
        mutableState.update { it.copy(available = null, snapshot = ICloudSnapshotState.Loading) }
        viewModelScope.launch {
            val available = service.isAvailable()
            mutableState.update { it.copy(available = available) }
            if (available) devices.refresh()
            if (!available) {
                mutableState.update { it.copy(snapshot = ICloudSnapshotState.None) }
                return@launch
            }
            readSnapshot()
        }
    }

    private suspend fun readSnapshot() {
        val snapshot =
            when (val read = service.inspect()) {
                is Outcome.Failure -> ICloudSnapshotState.Failed(read.error.message)
                is Outcome.Success -> read.value?.let(ICloudSnapshotState::Present) ?: ICloudSnapshotState.None
            }
        mutableState.update { it.copy(snapshot = snapshot) }
    }

    private fun setEnabled(on: Boolean) {
        viewModelScope.launch {
            preferences.update { it.copy(enabled = on) }
            if (on) runSync()
        }
    }

    private fun syncNow() {
        viewModelScope.launch { runSync() }
    }

    // A sync on mobile data waits for Wi-Fi when the reader said so; an unknown link, a VPN or being offline all pass.
    private suspend fun runSync() {
        if (!mutableState.value.canSync) return
        if (mutableState.value.syncWifiOnly && link.refresh() == NetworkClass.Cellular) {
            post(SYNC_WIFI_ONLY_MESSAGE, error = true)
            return
        }
        mutableState.update { it.copy(syncing = true) }
        val outcome = service.sync()
        mutableState.update { it.copy(syncing = false) }
        when (outcome) {
            is Outcome.Failure -> post(outcome.error.message, error = true)
            is Outcome.Success -> readSnapshot()
        }
    }

    private fun delete() {
        if (!mutableState.value.canSync) return
        viewModelScope.launch {
            mutableState.update { it.copy(deleting = true) }
            val outcome = service.deleteSnapshot()
            mutableState.update { it.copy(deleting = false) }
            when (outcome) {
                is Outcome.Failure -> post(outcome.error.message, error = true)
                is Outcome.Success -> mutableState.update { it.copy(snapshot = ICloudSnapshotState.None) }
            }
        }
    }

    private fun post(
        text: String,
        error: Boolean,
    ) {
        val message = UserMessage(id = ids.next(), text = text, isError = error)
        mutableState.update { it.copy(message = message) }
    }
}
