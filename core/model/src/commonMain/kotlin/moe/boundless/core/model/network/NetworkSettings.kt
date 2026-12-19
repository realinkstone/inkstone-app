package moe.boundless.core.model.network

/** How the app uses the connection. Device local: a restored switch could lock a new device out of its own sync. */
public data class NetworkSettings(
    /** Holds account sync, and turns away a sync tap, while the device is on mobile data. */
    val syncWifiOnly: Boolean = false,
    /** Reads "no connection" as an unknown one, for a device that wrongly thinks it is offline (Treat This Device as Online). */
    val assumeOnline: Boolean = false,
    /** Open the Browser for Me: a check that needs a person opens a browser by itself instead of waiting to be asked. */
    val autoOpenSecurityChecks: Boolean = false,
    /** Keep Sites Verified: quietly renews the checks of sites used recently while the app is open. */
    val keepSitesVerified: Boolean = true,
)

/** What a sync says when Sync Only on Wi-Fi turns it away. */
public const val SYNC_WIFI_ONLY_MESSAGE: String =
    "Sync only on Wi-Fi is on. Connect to Wi-Fi to sync, or turn it off in Settings > Network."
