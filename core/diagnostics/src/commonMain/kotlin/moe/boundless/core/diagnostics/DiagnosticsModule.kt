package moe.boundless.core.diagnostics

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.time.Clock

/** Supplies the directory the journal lives in, one per platform. */
public expect val diagnosticsPlatformModule: Module

internal val LogsDirectory = named("logsDirectory")

private const val JOURNAL_FILE = "error_log.jsonl"
private const val TRAIL_FILE = "breadcrumbs.log"
private const val SESSION_FILE = "session.txt"

/**
 * Binds the real error log over the silent one the common module binds, so list it after `commonModule`. The [JournalErrorLog] is the
 * app's [ErrorLog] and its [ErrorJournal], which the Error Log page reads.
 */
public val diagnosticsModule: Module =
    module {
        includes(diagnosticsPlatformModule)
        single {
            val dispatchers: DispatcherProvider = get()
            JournalErrorLog(
                fileSystem = FileSystem.SYSTEM,
                file = "${get<String>(LogsDirectory)}/$JOURNAL_FILE".toPath(),
                clock = get<Clock>(),
                dispatchers = dispatchers,
                scope = CoroutineScope(SupervisorJob() + dispatchers.io),
            )
        }
        single {
            FileBreadcrumbs(FileSystem.SYSTEM, "${get<String>(LogsDirectory)}/$TRAIL_FILE".toPath(), get<Clock>())
        }
        single {
            CrashWatch(
                FileSystem.SYSTEM,
                "${get<String>(LogsDirectory)}/$SESSION_FILE".toPath(),
                get<Clock>(),
                get<JournalErrorLog>(),
                get(),
            )
        }
        single<ErrorLog> { get<JournalErrorLog>() }
        single<ErrorJournal> { get<JournalErrorLog>() }
    }
