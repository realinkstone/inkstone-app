package moe.boundless.feature.settings.network

/** Where the connection test stands. */
public sealed interface ConnectionTestState {
    public data object Idle : ConnectionTestState

    public data object Testing : ConnectionTestState

    /** The server answered in [millis] milliseconds. */
    public data class Connected(
        val millis: Long,
    ) : ConnectionTestState

    public data class Failed(
        val message: String,
    ) : ConnectionTestState
}

/** Everything the Network page shows. */
public data class NetworkUiState(
    val isLoaded: Boolean = false,
    val syncWifiOnly: Boolean = false,
    val assumeOnline: Boolean = false,
    val autoOpenSecurityChecks: Boolean = false,
    val keepSitesVerified: Boolean = true,
    /** How many sites are verified, need the reader, or could not be verified, for the summary under Review Security Checks. */
    val securityVerified: Int = 0,
    val securityNeedsYou: Int = 0,
    val securityFailed: Int = 0,
    /** Set after Reset Security Check Memory ran, until the page has said so. */
    val securityMemoryReset: Boolean = false,
    val test: ConnectionTestState = ConnectionTestState.Idle,
) {
    /** The test can start: not while one is running. */
    public val canTest: Boolean get() = test != ConnectionTestState.Testing
}

/** What the reader can do on the Network page. */
public sealed interface NetworkEvent {
    public data class SetSyncWifiOnly(
        val on: Boolean,
    ) : NetworkEvent

    /** Treat This Device as Online: reads no connection as an unknown one, for a device that wrongly thinks it is offline. */
    public data class SetAssumeOnline(
        val on: Boolean,
    ) : NetworkEvent

    /** Open the Browser for Me: a check that needs a person opens a browser by itself instead of waiting to be asked. */
    public data class SetAutoOpenSecurityChecks(
        val on: Boolean,
    ) : NetworkEvent

    /** Keep Sites Verified: quietly renews the checks of sites used recently while the app is open. */
    public data class SetKeepSitesVerified(
        val on: Boolean,
    ) : NetworkEvent

    /** Forgets which sites need the reader or failed, so each is tried again. */
    public data object ResetSecurityMemory : NetworkEvent

    /** The page has said that the memory was reset. */
    public data object SecurityMemoryResetShown : NetworkEvent

    /** Makes one request to boundless.moe and reports whether it came back. */
    public data object RunTest : NetworkEvent
}
