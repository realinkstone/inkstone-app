package moe.boundless.data.servers

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.servers.kavita.KavitaApi
import moe.boundless.data.servers.kavita.KavitaSessions
import moe.boundless.data.servers.kavita.KavitaSourceClient
import moe.boundless.data.servers.komga.BooksSeen
import moe.boundless.data.servers.komga.KomgaApi
import moe.boundless.data.servers.komga.KomgaSourceClient
import moe.boundless.data.servers.opds.OpdsApi
import moe.boundless.data.servers.opds.OpdsSourceClient
import moe.boundless.data.servers.sync.FinishedSeen
import moe.boundless.data.sources.runtime.BuiltInSourcePart
import moe.boundless.data.sources.runtime.SourceClient

/** The saved servers as built in sources: one record and one client each, handed out without an engine. */
internal class ServerBuiltInSource(
    private val repository: ServerRepository,
    private val secrets: ServerSecrets,
    private val transports: ServerTransports,
    private val sessions: KavitaSessions = KavitaSessions(),
    private val finished: (ServerConfig) -> FinishedSeen? = { null },
    private val seen: (ServerConfig) -> BooksSeen? = { null },
) : BuiltInSourcePart {
    private val clients = HashMap<ServerConfig, SourceClient>()

    override val records: Flow<List<InstalledSource>> = repository.servers.map { list -> list.map(::recordOf) }

    override fun clientFor(sourceId: String): SourceClient? {
        val id = ServerSourceIds.configIdOf(sourceId) ?: return null
        val config = repository.snapshot().firstOrNull { it.id == id } ?: return null
        clients.keys.removeAll { it.id == id && it != config }
        return clients.getOrPut(config) { build(config) }
    }

    private fun build(config: ServerConfig): SourceClient {
        val transport = LazyServerTransport(config.id, repository, transports)
        return when (config.kind) {
            ServerKind.Komga -> {
                val api = KomgaApi(config.baseUrl, transport) { loginOf(config, secrets) }
                KomgaSourceClient(config.sourceId, api, config.libraries, seen(config))
            }

            ServerKind.Kavita -> {
                val api = KavitaApi(config.id, config.baseUrl, transport, sessions) { loginOf(config, secrets) }
                KavitaSourceClient(config.sourceId, api, config.libraries, finished(config))
            }

            ServerKind.Opds -> {
                OpdsSourceClient(
                    config.sourceId,
                    config.baseUrl,
                    OpdsApi(config.baseUrl, transport) { loginOf(config, secrets) },
                    config.libraries,
                )
            }
        }
    }

    private fun recordOf(config: ServerConfig) =
        InstalledSource(
            id = config.sourceId,
            name = config.label,
            version = "1",
            repoUrl = "",
            medium = SourceMedium.Both,
            description = config.baseUrl,
            website = null,
            iconUrl = null,
            rating = SourceContentRating.Safe,
            language = null,
            sha256 = null,
            hosts = emptyList(),
            settingsSchema = emptyList(),
            builtIn = true,
        )
}
