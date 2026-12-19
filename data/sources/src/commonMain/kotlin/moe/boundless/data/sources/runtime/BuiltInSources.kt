package moe.boundless.data.sources.runtime

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.InstalledSource

/**
 * Sources that are part of the app and not installed from a repository: Local Files is the one. They appear in the installed list
 * as records marked [InstalledSource.builtIn], so a title of theirs is gated, shown and opened like any other, and the runtime
 * hands their client out without loading an engine.
 */
public interface BuiltInSources {
    /** The records the installed list adds, re-emitted when they change. */
    public val records: Flow<List<InstalledSource>>

    /** The client for the built in source [sourceId], or null when it is not one. */
    public fun clientFor(sourceId: String): SourceClient?
}
