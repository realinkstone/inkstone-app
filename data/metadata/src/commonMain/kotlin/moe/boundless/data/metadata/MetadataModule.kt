package moe.boundless.data.metadata

import moe.boundless.core.network.UserAgentQualifier
import org.koin.core.module.Module
import org.koin.dsl.module

/** Wiring for series metadata. It needs the `HttpTransport` and the user agent of `networkModule` and the `Clock` of `commonModule`. */
public val metadataDataModule: Module =
    module {
        single<MetadataRepository> {
            DefaultMetadataRepository(MangaBakaApi(get(), get(UserAgentQualifier)), AniListApi(get(), get(UserAgentQualifier)), get())
        }
    }
