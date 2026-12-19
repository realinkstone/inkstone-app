package moe.boundless.data.tracking

import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.security.SecureRandomBytes
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds the adapters and the inbox. It needs the `HttpTransport` and the user agent of `networkModule` and a platform's [SecureRandomBytes]. */
public val trackingDataModule: Module =
    module {
        single { TrackerRegistry.create(transport = get(), userAgent = get(UserAgentQualifier), random = get()) }
        single { TrackerCallbackInbox() }
    }
