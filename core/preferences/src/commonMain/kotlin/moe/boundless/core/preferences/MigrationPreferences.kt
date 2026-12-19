package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.migration.MigrationOptions

/** What the Migrate options sheet remembers between runs (the Flutter `MigrationPreferencesStore`). */
public interface MigrationPreferences {
    public val options: Flow<MigrationOptions>

    /** Applies [change] to the stored options in one atomic write. */
    public suspend fun update(change: (MigrationOptions) -> MigrationOptions)

    /** The options as they are now, copied when a run starts. */
    public suspend fun current(): MigrationOptions
}
