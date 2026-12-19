package moe.boundless.data.sources.runtime

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.tracing.NoTracer
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.sources.embed.EmbedOpener
import moe.boundless.data.sources.embed.EmbedStreams
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.failure.VideoFailures
import moe.boundless.data.sources.images.ImageAgentMemory
import moe.boundless.data.sources.state.InstalledSourceRepository
import org.koin.core.module.Module
import org.koin.dsl.module
import kotlin.time.Duration.Companion.minutes

/**
 * Wiring for the source runtime. It needs the `InstalledSourceRepository` and `SourceSettingsRepository` of the state
 * module, the `SourceEngineLoader` of the engine module, and the `ErrorLog` and `DispatcherProvider` of `core/common`.
 * Chapters a reader opened are kept in the database (`SqlChapterContentCache`), so a reopened chapter is instant and works offline.
 *
 * The runtime is wrapped so every source call is a span. The tracer is whichever the app bound, and the silent one when
 * none is bound, so a test that lists only this module still builds a runtime.
 */
internal val runtimeModule: Module =
    module {
        // Turns a call's AppError into the failure card's kind, and keeps the origins of a check only where the source may go.
        single { VideoFailures(getOrNull<HostPolicy>()) }
        // A graph with no database keeps nothing, as before: the runtime still builds and every chapter is asked of its source.
        single<ChapterContentCache> {
            val database = getOrNull<BoundlessDatabase>()
            if (database == null) NoChapterContentCache else SqlChapterContentCache(database, get(), get(), get())
        }
        single<ChapterContentStore> { get<ChapterContentCache>() as? ChapterContentStore ?: NoChapterContentStore }
        single<SourceRuntime> {
            TracedSourceRuntime(
                DefaultSourceRuntime(
                    installed = get<InstalledSourceRepository>(),
                    settings = get(),
                    loader = get(),
                    cache = get(),
                    errorLog = get(),
                    dispatchers = get(),
                    builtIn = getOrNull<BuiltInSources>(),
                    imageAgents = getOrNull<ImageAgentMemory>() ?: ImageAgentMemory.None,
                    books = getOrNull<BookResolver>() ?: BookResolver.None,
                    streamClearance = getOrNull<StreamClearance>() ?: StreamClearance.None,
                    embeds = getOrNull<EmbedStreams>() ?: EmbedStreams.None,
                    embedOpener = getOrNull<EmbedOpener>() ?: EmbedOpener.None,
                    sweepEvery = 2.minutes,
                ),
                getOrNull<Tracer>() ?: NoTracer,
            )
        }
    }
