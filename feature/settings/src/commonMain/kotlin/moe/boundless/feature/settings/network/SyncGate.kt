package moe.boundless.feature.settings.network

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.network.SYNC_WIFI_ONLY_MESSAGE
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NetworkPolicy
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.downloads.DownloadNetwork

/**
 * Whether a sync may start now: only a known mobile data link with Sync Only on Wi-Fi on turns it away, so an unknown link, a VPN or
 * no link at all never locks the reader out (the Flutter `syncNetworkAllowed`). Returns the words to show when it does, else null.
 */
internal suspend fun syncRefusal(
    preferences: NetworkPreferences?,
    network: DownloadNetwork?,
): String? {
    if (preferences == null || network == null) return null
    if (!preferences.settings.first().syncWifiOnly) return null
    return if (NetworkPolicy.allows(NetworkGate.WifiOnly, network.refresh())) null else SYNC_WIFI_ONLY_MESSAGE
}
