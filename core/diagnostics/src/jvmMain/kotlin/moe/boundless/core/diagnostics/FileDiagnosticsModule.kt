package moe.boundless.core.diagnostics

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The error journal of a JVM app that keeps it in [logsDirectory], with [header] lines on top of a shared report, instead of the
 * temporary folder the JVM platform module uses for tests. Bound after [diagnosticsPlatformModule] so it replaces that binding.
 */
public fun fileDiagnosticsModule(
    logsDirectory: String,
    header: ReportHeader,
): Module =
    module {
        single(LogsDirectory) { logsDirectory }
        single<ReportHeader> { header }
    }
