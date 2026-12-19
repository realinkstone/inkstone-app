package moe.boundless.data.servers

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/** A server as the reader describes it before it is saved. The login is passed beside it and is never part of it. */
public data class ServerDraft(
    val kind: ServerKind,
    val baseUrl: String,
    val label: String,
    val authKind: ServerAuthKind,
    val username: String? = null,
    val pinnedCertSha256: String? = null,
)

/** The saved servers. A server is added only after a successful test, and its login lives in the secret store. */
public interface ServerRepository {
    /** The saved servers in the order they were added, re-emitted when one changes. */
    public val servers: Flow<List<ServerConfig>>

    /** The servers as last loaded, without waiting. Empty until the first load. */
    public fun snapshot(): List<ServerConfig>

    public suspend fun get(id: String): ServerConfig?

    /**
     * Saves [draft] with its [secret]. [verified] is the answer of a test of this very draft, so nothing untested is saved.
     * Fails when the secret cannot be stored.
     */
    public suspend fun add(
        draft: ServerDraft,
        secret: String,
        verified: ServerTestResult.Connected,
    ): Outcome<ServerConfig>

    /** Changes server [id]. The login and the address are not changed here: remove the server and add it again. */
    public suspend fun update(
        id: String,
        change: (ServerConfig) -> ServerConfig,
    )

    /** Removes server [id] and its login. Its titles stay in the Library as titles of a source that is gone. */
    public suspend fun remove(id: String)
}

internal class DefaultServerRepository(
    private val store: ServerConfigStore,
    private val secrets: ServerSecrets,
    private val transports: ServerTransports,
    private val newId: () -> String,
    scope: CoroutineScope,
    private val onRemoved: suspend (String) -> Unit = {},
) : ServerRepository {
    private val loaded = MutableStateFlow<List<ServerConfig>?>(null)
    override val servers: Flow<List<ServerConfig>> = store.configs

    init {
        scope.launch { store.configs.collect { loaded.value = it } }
    }

    override fun snapshot(): List<ServerConfig> = loaded.value.orEmpty()

    override suspend fun get(id: String): ServerConfig? = (loaded.value ?: store.configs.first()).firstOrNull { it.id == id }

    override suspend fun add(
        draft: ServerDraft,
        secret: String,
        verified: ServerTestResult.Connected,
    ): Outcome<ServerConfig> {
        val config =
            ServerConfig(
                id = newId(),
                kind = draft.kind,
                baseUrl = draft.baseUrl,
                label = draft.label.trim().ifEmpty { ServerAddress.originOf(draft.baseUrl) ?: draft.baseUrl },
                authKind = draft.authKind,
                username = draft.username?.takeIf { draft.authKind == ServerAuthKind.Basic },
                syncProgress = draft.kind.syncsProgress,
                pinnedCertSha256 = draft.pinnedCertSha256,
                libraries = verified.libraries,
            )
        if (draft.authKind != ServerAuthKind.None) {
            val saved = secrets.put(config.id, secret)
            if (saved is Outcome.Failure) return Outcome.Failure(AppError.Storage("The login could not be saved on this device."))
        }
        store.update { it + config }
        loaded.value = loaded.value.orEmpty() + config
        return Outcome.Success(config)
    }

    override suspend fun update(
        id: String,
        change: (ServerConfig) -> ServerConfig,
    ) {
        store.update { list -> list.map { if (it.id == id) change(it).copy(id = it.id) else it } }
    }

    override suspend fun remove(id: String) {
        store.update { list -> list.filterNot { it.id == id } }
        secrets.remove(id)
        transports.forget(id)
        onRemoved(id)
    }
}
