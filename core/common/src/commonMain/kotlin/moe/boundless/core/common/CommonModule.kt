package moe.boundless.core.common

import org.koin.core.module.Module
import org.koin.dsl.module
import kotlin.time.Clock

public val commonModule: Module =
    module {
        single<DispatcherProvider> { DefaultDispatcherProvider }
        single<ErrorLog> { NoErrorLog }
        single<Clock> { Clock.System }
        single { AppForeground() }
        single { SearchHandoff() }
        single { CommunityHandoff() }
    }
