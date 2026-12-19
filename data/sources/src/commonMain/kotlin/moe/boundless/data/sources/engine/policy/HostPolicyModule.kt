package moe.boundless.data.sources.engine.policy

import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.state.InstalledSourceRepository
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The module the engine module includes. It binds nothing yet: `EngineModuleTest` supplies its own `HostPolicy` and
 * no installed source repository, and a real binding here would replace that fake. Once that test binds a repository
 * instead, this module is `module { includes(installedHostPolicyModule) }`.
 */
internal val hostPolicyModule: Module = module { }

/**
 * Binds the real `HostPolicy` over the installed sources and the error log, as one instance so every engine shares
 * it. Needs `InstalledSourceRepository` from the state module and `ErrorLog` from `core/common`.
 */
internal val installedHostPolicyModule: Module =
    module {
        single<HostPolicy> {
            InstalledSourceHostPolicy(
                installed = get<InstalledSourceRepository>(),
                errorLog = get(),
            )
        }
    }
