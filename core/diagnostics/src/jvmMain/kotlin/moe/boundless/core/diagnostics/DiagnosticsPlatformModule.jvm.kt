package moe.boundless.core.diagnostics

import org.koin.core.module.Module
import org.koin.dsl.module

/** The JVM target exists for tests and tools, so its journal sits in the temp directory. */
public actual val diagnosticsPlatformModule: Module =
    module {
        single(LogsDirectory) { System.getProperty("java.io.tmpdir") + "/boundless-logs" }
        single<ReportHeader> { ReportHeader { listOf("OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")}") } }
    }
