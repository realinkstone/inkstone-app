package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.icloud.ICloudSettings

/** The iCloud Sync choices: whether to sync, in the background or not, Handoff, and the name of this device. Device local. */
public interface ICloudPreferences {
    public val settings: Flow<ICloudSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (ICloudSettings) -> ICloudSettings)

    /** The settings as they are now. */
    public suspend fun current(): ICloudSettings
}

internal class DataStoreICloudPreferences(
    private val store: DataStore<Preferences>,
) : ICloudPreferences {
    override val settings: Flow<ICloudSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (ICloudSettings) -> ICloudSettings) {
        store.edit { preferences -> write(preferences, change(read(preferences))) }
    }

    override suspend fun current(): ICloudSettings = settings.first()

    private fun read(preferences: Preferences): ICloudSettings =
        ICloudSettings(
            enabled = preferences[ENABLED] ?: false,
            lastSyncedAtEpochMillis = preferences[LAST_SYNCED],
            autoSync = preferences[AUTO_SYNC] ?: true,
            handoff = preferences[HANDOFF] ?: true,
            deviceId = preferences[DEVICE_ID]?.takeIf { it.isNotBlank() },
            deviceName = preferences[DEVICE_NAME]?.trim()?.takeIf { it.isNotEmpty() },
        )

    private fun write(
        preferences: MutablePreferences,
        settings: ICloudSettings,
    ) {
        preferences[ENABLED] = settings.enabled
        preferences[AUTO_SYNC] = settings.autoSync
        preferences[HANDOFF] = settings.handoff
        settings.lastSyncedAtEpochMillis?.let { preferences[LAST_SYNCED] = it } ?: preferences.remove(LAST_SYNCED)
        settings.deviceId?.let { preferences[DEVICE_ID] = it } ?: preferences.remove(DEVICE_ID)
        settings.deviceName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { preferences[DEVICE_NAME] = it } ?: preferences.remove(DEVICE_NAME)
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("icloud_enabled")
        val AUTO_SYNC = booleanPreferencesKey("icloud_auto_sync")
        val HANDOFF = booleanPreferencesKey("icloud_handoff")
        val LAST_SYNCED = longPreferencesKey("icloud_last_synced_at")
        val DEVICE_ID = stringPreferencesKey("icloud_device_id")
        val DEVICE_NAME = stringPreferencesKey("icloud_device_name")
    }
}
