package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.network.NetworkSettings

internal class DataStoreNetworkPreferences(
    private val store: DataStore<Preferences>,
) : NetworkPreferences {
    override val settings: Flow<NetworkSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (NetworkSettings) -> NetworkSettings) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[SYNC_WIFI_ONLY] = next.syncWifiOnly
            prefs[ASSUME_ONLINE] = next.assumeOnline
            prefs[AUTO_OPEN_SECURITY_CHECKS] = next.autoOpenSecurityChecks
            prefs[KEEP_SITES_VERIFIED] = next.keepSitesVerified
        }
    }

    override suspend fun current(): NetworkSettings = settings.first()

    private fun read(prefs: Preferences): NetworkSettings =
        NetworkSettings(
            syncWifiOnly = prefs[SYNC_WIFI_ONLY] ?: false,
            assumeOnline = prefs[ASSUME_ONLINE] ?: false,
            autoOpenSecurityChecks = prefs[AUTO_OPEN_SECURITY_CHECKS] ?: false,
            keepSitesVerified = prefs[KEEP_SITES_VERIFIED] ?: true,
        )

    private companion object {
        val SYNC_WIFI_ONLY = booleanPreferencesKey("network_sync_wifi_only")
        val ASSUME_ONLINE = booleanPreferencesKey("network_assume_online")
        val AUTO_OPEN_SECURITY_CHECKS = booleanPreferencesKey("network_auto_open_security_checks")
        val KEEP_SITES_VERIFIED = booleanPreferencesKey("network_keep_sites_verified")
    }
}
