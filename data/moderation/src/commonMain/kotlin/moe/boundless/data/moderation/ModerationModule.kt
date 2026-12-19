package moe.boundless.data.moderation

import moe.boundless.core.network.UserAgentQualifier
import org.koin.dsl.module

/** Wiring for the creator's moderation panel. It needs the `HttpTransport` and the user agent of `networkModule`. */
public val moderationDataModule: org.koin.core.module.Module =
    module {
        single<ModerationRepository> { HttpModerationRepository(transport = get(), userAgent = get(UserAgentQualifier)) }
    }
