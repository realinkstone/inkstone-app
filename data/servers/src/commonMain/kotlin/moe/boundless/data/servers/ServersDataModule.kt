package moe.boundless.data.servers

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.security.SecretStore
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.servers.kavita.KavitaProgressPusher
import moe.boundless.data.servers.kavita.KavitaSessions
import moe.boundless.data.servers.komga.BooksSeen
import moe.boundless.data.servers.komga.KomgaApi
import moe.boundless.data.servers.sync.DataStorePendingProgress
import moe.boundless.data.servers.sync.FinishedSeen
import moe.boundless.data.servers.sync.ProgressPusher
import moe.boundless.data.servers.sync.PushResult
import moe.boundless.data.servers.sync.ServerSyncCoordinator
import moe.boundless.data.sources.runtime.BuiltInSourcePart
import moe.boundless.data.sources.runtime.ServerAuth
import moe.boundless.data.sources.runtime.SourceProgressSink
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.random.Random
import kotlin.time.Clock

/**
 * Binds the reader's servers: the saved list, the logins, the transports, the built in source, the auth seam the image loaders, the
 * download fetcher and the book resolver read, and the progress sync. Needs the app's `DataStore<Preferences>`, a `SecretStore`,
 * `ReadMarks`, `DispatcherProvider` and `Clock`. List it after `sourcesDataModule`. [ServerSyncCoordinator.start] is called by the app.
 */
public val serversDataModule: Module =
    module {
        single { ServerSecrets(get<SecretStore>()) }
        single { ServerTransports() }
        single { KavitaSessions() }
        single<ServerConfigStore> { DataStoreServerConfigStore(get<DataStore<Preferences>>()) }
        single<ServerRepository> {
            DefaultServerRepository(
                store = get(),
                secrets = get(),
                transports = get(),
                newId = { newServerId() },
                scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default),
                onRemoved = { get<KavitaSessions>().forget(it) },
            )
        }
        single { ServerConnectionTester() }
        single<ServerAuth> { DefaultServerAuth(get(), get(), get(), get()) }
        single {
            ServerSyncCoordinator(
                servers = get(),
                readMarks = get<ReadMarks>(),
                pending = DataStorePendingProgress(get<DataStore<Preferences>>()),
                pusher = pusherOf(get(), get(), get()),
                errorLog = getOrNull<ErrorLog>() ?: NoErrorLog,
                clock = get<Clock>(),
                scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default),
            )
        }
        single<SourceProgressSink> { get<ServerSyncCoordinator>() }
        single { ServersRuntime(get()) }
        single<BuiltInSourcePart>(named("servers")) {
            val sync = get<ServerSyncCoordinator>()
            val repository = get<ServerRepository>()
            ServerBuiltInSource(
                repository,
                get(),
                get(),
                get(),
                finished = { config -> FinishedSeen { id, books -> sync.pullFinished(config, id, books) } },
                seen = { config -> BooksSeen { id, books -> sync.pull(config, id, books) } },
            )
        }
    }

private fun newServerId(): String =
    Random.nextBytes(ID_BYTES).joinToString("") {
        (it.toInt() and 0xFF).toString(HEX_RADIX).padStart(2, '0')
    }

private const val ID_BYTES = 6
private const val HEX_RADIX = 16

// Each kind keeps its progress its own way; a catalog keeps none, so what it was handed is dropped.
internal fun pusherOf(
    secrets: ServerSecrets,
    transports: ServerTransports,
    sessions: KavitaSessions,
): ProgressPusher {
    val komga = komgaPusher(secrets, transports)
    val kavita = KavitaProgressPusher(secrets, transports, sessions)
    return ProgressPusher { config, entry ->
        when (config.kind) {
            ServerKind.Komga -> komga.push(config, entry)
            ServerKind.Kavita -> kavita.push(config, entry)
            ServerKind.Opds -> PushResult.Gone
        }
    }
}

private fun komgaPusher(
    secrets: ServerSecrets,
    transports: ServerTransports,
): ProgressPusher =
    ProgressPusher { config, entry ->
        val transport: HttpTransport = transports.get(config.id, config.pinnedCertSha256)
        val api = KomgaApi(config.baseUrl, transport) { loginOf(config, secrets) }
        val answer =
            when (entry.kind) {
                moe.boundless.data.servers.sync.PendingProgress.Kind.Complete -> {
                    api.setProgress(
                        entry.bookId,
                        page = null,
                        completed = true,
                    )
                }

                moe.boundless.data.servers.sync.PendingProgress.Kind.Unread -> {
                    api.clearProgress(entry.bookId)
                }

                moe.boundless.data.servers.sync.PendingProgress.Kind.Page -> {
                    api.setProgress(
                        entry.bookId,
                        page = entry.page,
                        completed = false,
                    )
                }
            }
        pushResultOf(answer)
    }

internal fun pushResultOf(answer: moe.boundless.core.common.Outcome<Unit>): PushResult =
    when (answer) {
        is moe.boundless.core.common.Outcome.Success -> {
            PushResult.Done
        }

        is moe.boundless.core.common.Outcome.Failure -> {
            when (val error = answer.error) {
                is moe.boundless.core.common.AppError.NotFound -> {
                    PushResult.Gone
                }

                is moe.boundless.core.common.AppError.Http -> {
                    if (error.status == 401 ||
                        error.status == 403
                    ) {
                        PushResult.Refused
                    } else {
                        PushResult.Retry
                    }
                }

                else -> {
                    PushResult.Retry
                }
            }
        }
    }

/** What an app starts once at launch so reading progress reaches the reader's servers. A second start does nothing. */
public class ServersRuntime internal constructor(
    private val sync: ServerSyncCoordinator,
) {
    public fun start() {
        sync.start()
    }
}
