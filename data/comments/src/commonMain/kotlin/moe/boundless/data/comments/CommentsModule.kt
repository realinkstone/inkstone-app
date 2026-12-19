package moe.boundless.data.comments

import moe.boundless.core.network.UserAgentQualifier
import org.koin.dsl.module

/** Wiring for the comment room. It needs the `HttpTransport` and the user agent of `networkModule`. */
public val commentsDataModule: org.koin.core.module.Module =
    module {
        single<CommentsRepository> { HttpCommentsRepository(transport = get(), userAgent = get(UserAgentQualifier)) }
    }
