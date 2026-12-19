package moe.boundless.data.sources.images

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.tracing.NoTracer
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.sources.runtime.ServerAuth
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the two image contracts of `core/images` over the source layer. `sourcesDataModule` includes it. It needs the
 * `HostPolicy` and `ChallengeSessionStore` the source modules bind, the `WebViewHostRegistry` of `core/webview` and the
 * `DispatcherProvider` of `core/common`. The tracer is optional, so a graph that lists no `tracingModule` still resolves, and so is
 * the database: a graph without one learns no image agents ([ImageAgentMemory.None]).
 */
internal val imagesDataModule: Module =
    module {
        single<ImageAgentMemory> {
            val database = getOrNull<BoundlessDatabase>()
            if (database == null) ImageAgentMemory.None else SqlImageAgentMemory(database, get(), get())
        }
        single<ImageRequestResolver> {
            SourceImageRequestResolver(
                hostPolicy = get(),
                sessions = get(),
                webView = get(),
                agents = get(),
                servers = getOrNull<ServerAuth>() ?: ServerAuth.None,
            )
        }
        single<ImageDescrambleGateway> {
            DefaultImageDescrambleGateway(descrambler = get(), dispatchers = get(), tracer = getOrNull<Tracer>() ?: NoTracer)
        }
    }
