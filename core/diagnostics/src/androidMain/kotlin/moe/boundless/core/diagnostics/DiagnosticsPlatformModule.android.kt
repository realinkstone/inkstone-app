package moe.boundless.core.diagnostics

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

public actual val diagnosticsPlatformModule: Module =
    module {
        single(LogsDirectory) { androidContext().filesDir.absolutePath + "/logs" }
        single<ReportHeader> { AndroidReportHeader(androidContext()) }
    }
