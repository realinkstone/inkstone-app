package moe.boundless.data.servers

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.data.servers.kavita.KavitaApi
import moe.boundless.data.servers.kavita.KavitaSessions
import moe.boundless.data.servers.kavita.KavitaUrls
import moe.boundless.data.sources.runtime.ServerAuth

/** The login of a saved server as a request needs it, or null when the server or its secret is gone. */
internal suspend fun loginOf(
    config: ServerConfig,
    secrets: ServerSecrets,
): ServerLogin? =
    if (config.authKind == ServerAuthKind.None) {
        ServerLogin(ServerAuthKind.None, null, "")
    } else {
        secrets.get(config.id)?.let { ServerLogin(config.authKind, config.username, it) }
    }

/** [ServerAuth] over the saved servers: a login only for the server's own origin, and the transport that reaches it. */
internal class DefaultServerAuth(
    private val repository: ServerRepository,
    private val secrets: ServerSecrets,
    private val transports: ServerTransports,
    private val sessions: KavitaSessions = KavitaSessions(),
) : ServerAuth {
    override suspend fun headersFor(
        sourceId: String,
        url: String,
    ): Map<String, String>? {
        val config = ownConfig(sourceId, url) ?: return null
        if (config.kind == ServerKind.Kavita) {
            val session = (kavita(config).session() as? Outcome.Success)?.value ?: return null
            return mapOf("Authorization" to "Bearer ${session.token}")
        }
        return loginOf(config, secrets)?.headers()
    }

    // Kavita takes the key in the query of a picture address (and of `Reader/image` in every version); only for its own origin.
    override suspend fun urlFor(
        sourceId: String,
        url: String,
    ): String {
        val config = ownConfig(sourceId, url) ?: return url
        if (config.kind != ServerKind.Kavita || !KavitaUrls.takesKey(config.baseUrl, url)) return url
        val key = (kavita(config).session() as? Outcome.Success)?.value?.apiKey ?: return url
        return KavitaUrls.withKey(url, key)
    }

    private suspend fun ownConfig(
        sourceId: String,
        url: String,
    ): ServerConfig? {
        val id = ServerSourceIds.configIdOf(sourceId) ?: return null
        val config = repository.get(id) ?: return null
        return config.takeIf { ServerAddress.sameOrigin(it.baseUrl, url) }
    }

    private fun kavita(config: ServerConfig) =
        KavitaApi(config.id, config.baseUrl, transports.get(config.id, config.pinnedCertSha256), sessions) { loginOf(config, secrets) }

    override fun transportFor(sourceId: String): HttpTransport? {
        val id = ServerSourceIds.configIdOf(sourceId) ?: return null
        return LazyServerTransport(id, repository, transports)
    }
}

/** A transport that finds its server's client when a request arrives, so it follows a changed certificate or a removed server. */
internal class LazyServerTransport(
    private val id: String,
    private val repository: ServerRepository,
    private val transports: ServerTransports,
) : HttpTransport {
    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
        val config = repository.get(id) ?: return Outcome.Failure(AppError.NotFound("This server was removed."))
        // Nothing leaves for an address that is not the server's own.
        if (!ServerAddress.sameOrigin(
                config.baseUrl,
                request.url,
            )
        ) {
            return Outcome.Failure(AppError.Blocked("That address is not on your server."))
        }
        return transports.get(config.id, config.pinnedCertSha256).execute(request)
    }

    override fun recycleConnections() = Unit
}
