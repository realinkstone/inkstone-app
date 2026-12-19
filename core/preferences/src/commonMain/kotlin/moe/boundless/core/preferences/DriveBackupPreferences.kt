package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.backup.DriveAutoBackupSettings
import moe.boundless.core.model.backup.DriveBackupEvery

/** The Google Drive backup choices. Device local: they are not in a backup. */
public interface DriveBackupPreferences {
    /** Whether the imported files of Local Files go to Google Drive with the backup, and come back with a restore. Off until chosen. */
    public val includeLocalFiles: Flow<Boolean>

    public suspend fun setIncludeLocalFiles(value: Boolean)

    public suspend fun currentIncludeLocalFiles(): Boolean
}

internal class DataStoreDriveBackupPreferences(
    private val store: DataStore<Preferences>,
) : DriveBackupPreferences {
    override val includeLocalFiles: Flow<Boolean> = store.data.map { it[INCLUDE_LOCAL] ?: false }.distinctUntilChanged()

    override suspend fun setIncludeLocalFiles(value: Boolean) {
        store.edit { it[INCLUDE_LOCAL] = value }
    }

    override suspend fun currentIncludeLocalFiles(): Boolean = includeLocalFiles.first()

    private companion object {
        val INCLUDE_LOCAL = booleanPreferencesKey("drive_include_local_files")
    }
}

/** Automatic backup to Google Drive. Device local: not in a backup. */
public interface DriveAutoBackupPreferences {
    public val settings: Flow<DriveAutoBackupSettings>

    public suspend fun update(change: (DriveAutoBackupSettings) -> DriveAutoBackupSettings)

    public suspend fun current(): DriveAutoBackupSettings
}

internal class DataStoreDriveAutoBackupPreferences(
    private val store: DataStore<Preferences>,
) : DriveAutoBackupPreferences {
    override val settings: Flow<DriveAutoBackupSettings> =
        store.data
            .map {
                DriveAutoBackupSettings(
                    enabled = it[ENABLED] ?: false,
                    every = DriveBackupEvery.ofStoredName(it[EVERY]),
                    lastAtEpochMillis = it[LAST],
                )
            }.distinctUntilChanged()

    override suspend fun update(change: (DriveAutoBackupSettings) -> DriveAutoBackupSettings) {
        store.edit { prefs ->
            val now =
                DriveAutoBackupSettings(prefs[ENABLED] ?: false, DriveBackupEvery.ofStoredName(prefs[EVERY]), prefs[LAST])
            val next = change(now)
            prefs[ENABLED] = next.enabled
            prefs[EVERY] = next.every.storedName
            val last = next.lastAtEpochMillis
            if (last == null) prefs.remove(LAST) else prefs[LAST] = last
        }
    }

    override suspend fun current(): DriveAutoBackupSettings = settings.first()

    private companion object {
        val ENABLED = booleanPreferencesKey("drive_auto_enabled")
        val EVERY = stringPreferencesKey("drive_auto_every")
        val LAST = longPreferencesKey("drive_auto_last")
    }
}
