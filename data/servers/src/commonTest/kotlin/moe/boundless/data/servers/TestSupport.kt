package moe.boundless.data.servers

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.common.Outcome

internal val komga =
    ServerConfig(
        id = "abc123",
        kind = ServerKind.Komga,
        baseUrl = "http://192.168.1.20:25600",
        label = "Home",
        authKind = ServerAuthKind.ApiKey,
        libraries = listOf(ServerLibrary("L1", "Manga")),
    )

internal val kavitaServer =
    ServerConfig(
        id = "kav001",
        kind = ServerKind.Kavita,
        baseUrl = "http://192.168.1.20:5000",
        label = "Kavita",
        authKind = ServerAuthKind.ApiKey,
        libraries = listOf(ServerLibrary("3", "Manga")),
    )

internal val opdsServer =
    ServerConfig(
        id = "opd001",
        kind = ServerKind.Opds,
        baseUrl = "http://192.168.1.20:8083/opds",
        label = "Calibre",
        authKind = ServerAuthKind.Basic,
        username = "ann",
        syncProgress = false,
    )

internal class FakeServerRepository(
    initial: List<ServerConfig> = listOf(komga, kavitaServer, opdsServer),
) : ServerRepository {
    val state = MutableStateFlow(initial)
    override val servers: Flow<List<ServerConfig>> = state

    override fun snapshot(): List<ServerConfig> = state.value

    override suspend fun get(id: String): ServerConfig? = state.value.firstOrNull { it.id == id }

    override suspend fun add(
        draft: ServerDraft,
        secret: String,
        verified: ServerTestResult.Connected,
    ): Outcome<ServerConfig> = error("not used")

    override suspend fun update(
        id: String,
        change: (ServerConfig) -> ServerConfig,
    ) {
        state.value = state.value.map { if (it.id == id) change(it) else it }
    }

    override suspend fun remove(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }
}
