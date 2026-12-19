package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class DataStoreAppPreferences(
    private val store: DataStore<Preferences>,
) : AppPreferences {
    override val lastRepoUrl: Flow<String?> = store.data.map { it[LAST_REPO_URL] }

    override suspend fun setLastRepoUrl(url: String) {
        store.edit { it[LAST_REPO_URL] = url }
    }

    override val autoUpdateSourcesOnLaunch: Flow<Boolean> = store.data.map { it[AUTO_UPDATE_SOURCES_ON_LAUNCH] ?: AUTO_UPDATE_DEFAULT }

    override suspend fun setAutoUpdateSourcesOnLaunch(enabled: Boolean) {
        store.edit { it[AUTO_UPDATE_SOURCES_ON_LAUNCH] = enabled }
    }

    override val pendingLaunchReport: Flow<String?> = store.data.map { it[PENDING_LAUNCH_REPORT] }

    override suspend fun setPendingLaunchReport(report: String?) {
        store.edit {
            if (report == null) it.remove(PENDING_LAUNCH_REPORT) else it[PENDING_LAUNCH_REPORT] = report
        }
    }

    private companion object {
        val LAST_REPO_URL = stringPreferencesKey("last_repo_url")
        val PENDING_LAUNCH_REPORT = stringPreferencesKey("pending_launch_report")
        val AUTO_UPDATE_SOURCES_ON_LAUNCH = booleanPreferencesKey("auto_update_sources_on_launch")
        const val AUTO_UPDATE_DEFAULT = true
    }
}
