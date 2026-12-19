package moe.boundless.data.sources.state

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome

/**
 * The values the reader typed for a source's settings form (a server URL, a password). A value is text. A key the
 * reader never touched is absent: a schema default only changes what the form shows, never what is stored.
 * Changing a value does not reload the source; use [moe.boundless.data.sources.install.SourceInstaller.setSetting].
 *
 * A value of a field the source's schema declares `secure` is kept in the `SecretStore` and only a marker row is in
 * SQLite; every other value is in SQLite. Reading is the same either way. A secret that cannot be read is logged and
 * left out, so a source with no password set and one whose keystore failed look alike to the script.
 */
public interface SourceSettingsRepository {
    /** Every stored value for [sourceId], re-emitted when one changes. */
    public fun observe(sourceId: String): Flow<Map<String, String>>

    public suspend fun all(sourceId: String): Map<String, String>

    public suspend fun get(
        sourceId: String,
        key: String,
    ): String?

    /** Fails with `Storage` when a secure value could not be kept; nothing is written then. */
    public suspend fun set(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit>

    /**
     * Drops every value for [sourceId], secrets included. The secrets are removed first and the rows after, so a
     * refusal fails with `Storage` and leaves the values as they were, and calling again finishes the job. Succeeds when
     * the source has no values.
     */
    public suspend fun clear(sourceId: String): Outcome<Unit>
}
