package moe.boundless.data.sources.runtime

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import moe.boundless.core.model.InstalledSource
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * One module's share of the built in sources: Local Files is one, the reader's servers another. A module binds its part as
 * [BuiltInSourcePart] and [builtInSourcesModule] joins them into the one [BuiltInSources] the runtime and the installed list read.
 */
public interface BuiltInSourcePart : BuiltInSources

/** Every part's records after one another, and the client of whichever part owns an id. */
internal class CompositeBuiltInSources(
    private val parts: List<BuiltInSources>,
) : BuiltInSources {
    /** No part is bound, so there is nothing to add to the installed list. */
    val isEmpty: Boolean get() = parts.isEmpty()

    override val records: Flow<List<InstalledSource>> =
        if (parts.isEmpty()) flowOf(emptyList()) else combine(parts.map { it.records }) { lists -> lists.flatMap { it } }

    override fun clientFor(sourceId: String): SourceClient? = parts.firstNotNullOfOrNull { it.clientFor(sourceId) }
}

/** Binds the one [BuiltInSources] over every [BuiltInSourcePart] the graph has. `sourcesDataModule` includes it. */
internal val builtInSourcesModule: Module =
    module {
        single<BuiltInSources> { CompositeBuiltInSources(getAll<BuiltInSourcePart>()) }
    }
