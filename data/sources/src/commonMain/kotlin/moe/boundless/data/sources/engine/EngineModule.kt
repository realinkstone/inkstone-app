package moe.boundless.data.sources.engine

import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.EmbedSnifferRegistry
import moe.boundless.core.webview.NoEmbedSniffer
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.embed.EmbedOpener
import moe.boundless.data.sources.embed.EmbedResolvers
import moe.boundless.data.sources.embed.EmbedStreams
import moe.boundless.data.sources.embed.ResolvingEmbedStreams
import moe.boundless.data.sources.embed.SniffAgents
import moe.boundless.data.sources.embed.SniffingEmbedOpener
import moe.boundless.data.sources.engine.declarative.DeclarativeEngineLoader
import moe.boundless.data.sources.engine.declarative.DispatchingEngineLoader
import moe.boundless.data.sources.engine.host.defaultHostHandlers
import moe.boundless.data.sources.engine.policy.hostPolicyModule
import moe.boundless.data.sources.webview.ChallengeSessionStore
import moe.boundless.data.sources.webview.challenge.ChallengedPages
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for the engine loader and the shared host services. The collaborators come from the other modules of
 * `data/sources`, `core/js` and `core/common`.
 */
internal val engineModule: Module =
    module {
        includes(hostPolicyModule)
        single {
            HostServices(
                http = get(),
                rateLanes = get(),
                stateStore = get(),
                descrambler = get(),
                scripts = get(),
                verifier = get(),
                hostPolicy = get(),
                errorLog = get(),
            )
        }
        // The embed players the app opens itself (getVideos entries of type embed); the runtime reads this binding when it has it.
        single { EmbedResolvers.standard() }
        single<EmbedStreams> {
            // A page only the viewer can open is offered when the platform's web view can show it to them.
            val sniffers = getOrNull<EmbedSnifferRegistry>()
            ResolvingEmbedStreams(
                resolvers = get(),
                http = get(),
                hostPolicy = get(),
                errorLog = get(),
                viewerPages = { sniffers?.assists == true },
                challengedPages = getOrNull<ChallengedPages>(),
            )
        }
        // Opens a player page the viewer chose (a pending stream): the resolvers, then the platform's hidden web view.
        single<EmbedOpener> {
            val agents = SniffAgents(getOrNull<ChallengeSessionStore>(), getOrNull<WebViewHostRegistry>())
            SniffingEmbedOpener(
                resolve = get(),
                sniffer = getOrNull<EmbedSniffer>() ?: NoEmbedSniffer,
                hostPolicy = get(),
                agentFor = agents::forOrigin,
                errorLog = get(),
                clock = get(),
                challengedPages = getOrNull<ChallengedPages>(),
            )
        }
        single<SourceEngineLoader> {
            DispatchingEngineLoader(
                scripts =
                    JsSourceEngineLoader(
                        runtimes = get(),
                        services = get(),
                        handlers = defaultHostHandlers(),
                        dispatchers = get(),
                        clock = get(),
                        console = PrintlnConsoleSink,
                    ),
                declarative = DeclarativeEngineLoader(get()),
            )
        }
    }
