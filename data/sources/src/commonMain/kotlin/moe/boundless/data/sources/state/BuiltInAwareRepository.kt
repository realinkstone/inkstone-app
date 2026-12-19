package moe.boundless.data.sources.state

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.InstalledSource
import moe.boundless.data.sources.runtime.BuiltInSources

/**
 * The installed list with the built in sources added after the installed ones. Every switch and the code of a source are the
 * installed store's alone: a built in source has none, so those calls reach the store and find nothing to change.
 */
internal class BuiltInAwareRepository(
    private val store: InstalledSourceRepository,
    private val builtIn: BuiltInSources,
) : InstalledSourceRepository by store {
    override val installed: Flow<List<InstalledSource>> = combine(store.installed, builtIn.records) { stored, built -> stored + built }

    override suspend fun get(id: String): InstalledSource? = store.get(id) ?: builtIn.records.first().firstOrNull { it.id == id }
}
