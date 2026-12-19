package moe.boundless.feature.settings.network.security

/** Where one site stands in the Security Checks sheet. */
public enum class SecurityCheckState {
    /** A check is being cleared now or waits for its turn. */
    Checking,

    /** Only the reader can finish it: the browser opens when they choose. */
    NeedsYou,

    /** It ran and could not finish. The app tries again later. */
    Failed,

    /** The site's clearance or login is saved and good. */
    Verified,
}

/** One site. [untilEpochMillis] is when a verified site's clearance runs out, or when a site that needs the reader or failed is tried again. */
public data class SecurityRow(
    val origin: String,
    val host: String,
    val state: SecurityCheckState,
    val untilEpochMillis: Long?,
)

/** How the last thing the reader did in the sheet ended. */
public enum class SecurityOutcome {
    Verified,
    NotCleared,
    Forgotten,
    ForgetFailed,
}

/** Everything the Security Checks sheet shows. */
public data class SecurityChecksUiState(
    val isLoaded: Boolean = false,
    val rows: List<SecurityRow> = emptyList(),
    /** The site whose browser is open for the reader, so its button waits and no second browser starts. */
    val verifying: String? = null,
    val outcome: SecurityOutcome? = null,
) {
    public val needsYou: List<SecurityRow> get() = rows.filter { it.state == SecurityCheckState.NeedsYou }
    public val checking: List<SecurityRow> get() = rows.filter { it.state == SecurityCheckState.Checking }
    public val failed: List<SecurityRow> get() = rows.filter { it.state == SecurityCheckState.Failed }
    public val verified: List<SecurityRow> get() = rows.filter { it.state == SecurityCheckState.Verified }
}

/** What the reader can do in the Security Checks sheet. */
public sealed interface SecurityChecksEvent {
    /** Opens the site's browser for the reader to finish the check. */
    public data class Verify(
        val origin: String,
    ) : SecurityChecksEvent

    /** Forgets a site's saved check cookies. The site may ask again. */
    public data class Forget(
        val origin: String,
    ) : SecurityChecksEvent

    public data object OutcomeShown : SecurityChecksEvent
}
