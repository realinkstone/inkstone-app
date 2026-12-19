package moe.boundless.data.servers

import kotlinx.serialization.Serializable
import moe.boundless.core.model.ServerSourceIds

/** What a saved server speaks. Suwayomi may come later; the saved shape does not change when it does. */
@Serializable
public enum class ServerKind {
    Komga,
    Kavita,

    /** Any OPDS catalog (1.2 Atom or 2.0 JSON): Calibre-Web, Stump, Komga's and Kavita's own, and others. Read only. */
    Opds,
    ;

    /** True when the server keeps reading progress the reader can send and bring back. */
    public val syncsProgress: Boolean get() = this != Opds
}

/**
 * How the reader signs in. [ApiKey] is sent as `X-API-Key` (Komga) or exchanged for a session (Kavita); [Basic] is a username and
 * password (HTTP Basic for Komga and OPDS, the sign in form of Kavita); [None] is an open catalog with no login at all.
 */
@Serializable
public enum class ServerAuthKind {
    ApiKey,
    Basic,
    None,
}

/** A library of a server, as the last connection listed it: what the Browse feeds are named after. Not a secret. */
@Serializable
public data class ServerLibrary(
    val id: String,
    val name: String,
)

/**
 * One server the reader saved. It holds no secret: the API key or the password is in the secret store under [secretKey]. A backup may
 * keep [baseUrl] and [label]; the reader signs in again after a restore.
 */
@Serializable
public data class ServerConfig(
    val id: String,
    val kind: ServerKind,
    /** The address without a trailing slash, with the scheme and any path a reverse proxy adds. */
    val baseUrl: String,
    val label: String,
    val authKind: ServerAuthKind,
    /** The name for [ServerAuthKind.Basic]; null for an API key. */
    val username: String? = null,
    /** Two way reading progress with this server. */
    val syncProgress: Boolean = true,
    /** The SHA-256 of the one certificate the reader trusted for this server (lower case hex), or null for normal validation. */
    val pinnedCertSha256: String? = null,
    val libraries: List<ServerLibrary> = emptyList(),
) {
    /** The id of this server's source in the installed list and in every title of it. */
    val sourceId: String get() = ServerSourceIds.of(id)

    /** Where this server's login sits in the secret store. */
    val secretKey: String get() = ServerSecrets.keyFor(id)
}
