package moe.boundless.feature.settings.servers

/** What a server speaks, as the Add Server form offers it. */
public enum class ServerKindChoice {
    Komga,
    Kavita,

    /** Any OPDS catalog: Calibre-Web, Stump, Komga's or Kavita's own, and others. Read only, no reading progress. */
    Opds,
}

/** One saved server as the list shows it. The login is never part of it. */
public data class ServerRow(
    val id: String,
    val label: String,
    val address: String,
    val syncProgress: Boolean,
    val usesApiKey: Boolean,
    val kind: ServerKindChoice = ServerKindChoice.Komga,
    /** False for a catalog, which keeps no reading progress, so the switch is not shown. */
    val canSync: Boolean = true,
    /** False for an open catalog. */
    val hasLogin: Boolean = true,
)

/** What the last test of the form found. */
public sealed interface ServerTestOutcome {
    /** The login works. [plainRemoteWarning] is true for plain http to a host outside the reader's own network. */
    public data class Connected(
        /** The libraries of Komga or Kavita, or the sections of an OPDS catalog. */
        val libraryCount: Int,
        val plainRemoteWarning: Boolean,
        /** The name an OPDS catalog gave itself, or null for the other kinds. */
        val catalogTitle: String? = null,
    ) : ServerTestOutcome

    /** The certificate is not trusted by the system. Ask whether to trust this one: [fingerprint] is shown in pairs with colons. */
    public data class UntrustedCertificate(
        val fingerprint: String,
        val subject: String,
    ) : ServerTestOutcome

    public data class Failed(
        val message: String,
        /** True for a refused login, so the screen points at the login fields. */
        val authRefused: Boolean,
    ) : ServerTestOutcome
}

/** The Add Server form. Any edit after a test clears the result, so only what was tested can be saved. */
public data class ServerForm(
    val kind: ServerKindChoice = ServerKindChoice.Komga,
    val address: String = "",
    val label: String = "",
    val useApiKey: Boolean = true,
    val username: String = "",
    val secret: String = "",
    val testing: Boolean = false,
    val saving: Boolean = false,
    val outcome: ServerTestOutcome? = null,
    /** True when the reader chose to trust the certificate the last test showed. */
    val certificateTrusted: Boolean = false,
) {
    /** A catalog may be open: a name and a password go together or not at all. */
    private val hasLogin: Boolean
        get() =
            if (kind == ServerKindChoice.Opds) {
                (username.isBlank() && secret.isBlank()) || (username.isNotBlank() && secret.isNotBlank())
            } else {
                secret.isNotBlank() && (useApiKey || username.isNotBlank())
            }

    val canTest: Boolean get() = address.isNotBlank() && hasLogin && !testing && !saving
    val canSave: Boolean get() = outcome is ServerTestOutcome.Connected && !testing && !saving
}

public data class ServersUiState(
    val isLoaded: Boolean = false,
    val servers: List<ServerRow> = emptyList(),
    /** The Add Server form, or null while it is closed. */
    val form: ServerForm? = null,
    /** The server the reader is asked to confirm removing. */
    val removing: ServerRow? = null,
    /** A sentence about the last save or change that failed. */
    val error: String? = null,
)

public sealed interface ServersEvent {
    public data object AddServer : ServersEvent

    /** Picks what the new server speaks. The test and the certificate trusted are dropped. */
    public data class ChooseKind(
        val kind: ServerKindChoice,
    ) : ServersEvent

    public data object CancelForm : ServersEvent

    public data class EditAddress(
        val text: String,
    ) : ServersEvent

    public data class EditLabel(
        val text: String,
    ) : ServersEvent

    public data class ChooseApiKey(
        val useApiKey: Boolean,
    ) : ServersEvent

    public data class EditUsername(
        val text: String,
    ) : ServersEvent

    public data class EditSecret(
        val text: String,
    ) : ServersEvent

    public data object TestConnection : ServersEvent

    /** The reader trusts the certificate the last test showed. Tests again with it pinned. */
    public data object TrustCertificate : ServersEvent

    public data object Save : ServersEvent

    public data class SetSyncProgress(
        val id: String,
        val on: Boolean,
    ) : ServersEvent

    public data class AskRemove(
        val id: String,
    ) : ServersEvent

    public data object ConfirmRemove : ServersEvent

    public data object DismissRemove : ServersEvent

    public data object DismissError : ServersEvent
}
