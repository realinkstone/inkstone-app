package moe.boundless.data.sources.state

import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import kotlin.concurrent.Volatile
import kotlin.time.Clock

/**
 * [InstalledSourceStore] over SQLite (migration 2). The list order is the `installedSourceListOrder` index, so listing
 * never sorts. The code is in its own table, read only by [sourceCode], so a listing never loads it.
 */
internal class SqlInstalledSourceStore(
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    /** Where the one shared query of [installed] runs. */
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.io),
) : InstalledSourceStore {
    private val sources = database.installedSourceEntityQueries
    private val codes = database.installedSourceCodeEntityQueries

    /** Moves on every committed write to the table, before the write returns: SQLDelight tells a query's listeners in the writer. */
    @Volatile private var writes = 0L

    // Kept so the listener lives as long as the store.
    private val writeWatch =
        sources.selectAll().also { query -> query.addListener(Query.Listener { writes++ }) }

    override val writeCount: Long? get() = writes

    /**
     * One query and one decode of the rows for every collector, kept for [SHARE_LINGER_MS] after the last one leaves and then
     * dropped, so a collector that arrives later never sees a list from before. A query that fails is tried again, and a
     * source of failures that goes on ends the flow quietly instead of reaching the scope's handler.
     */
    override val installed: Flow<List<InstalledSource>> =
        sources
            .selectAll()
            .asFlow()
            .mapToList(dispatchers.io)
            .map { rows -> rows.map { it.toModel() } }
            .distinctUntilChanged()
            .retryWhen { cause, attempt ->
                (cause !is CancellationException && attempt < RETRIES).also { if (it) delay(RETRY_DELAY_MS) }
            }.catch { }
            .shareIn(scope, SharingStarted.WhileSubscribed(SHARE_LINGER_MS, replayExpirationMillis = 0), replay = 1)

    override suspend fun get(id: String): InstalledSource? =
        withContext(dispatchers.io) {
            sources.selectById(id).executeAsOneOrNull()?.toModel()
        }

    override suspend fun sourceCode(id: String): String? = withContext(dispatchers.io) { codes.selectCode(id).executeAsOneOrNull() }

    override suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = write { sources.setEnabled(enabled.toColumn(), id) }

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) = write { sources.setPinned(pinned.toColumn(), id) }

    override suspend fun setAlwaysIncognito(
        id: String,
        value: Boolean,
    ) = write { sources.setAlwaysIncognito(value.toColumn(), id) }

    override suspend fun setAllowAllHosts(
        id: String,
        value: Boolean,
    ) = write { sources.setAllowAllHosts(value.toColumn(), id) }

    override suspend fun setRatingOverride(
        id: String,
        value: SourceContentRating?,
    ) = write { sources.setRatingOverride(value?.toColumn(), id) }

    override suspend fun toggleFeedPinned(
        id: String,
        feedId: String,
    ) = write {
        // Read and write in one transaction so two toggles cannot both start from the same list.
        database.transaction {
            val row = sources.selectById(id).executeAsOneOrNull() ?: return@transaction
            val pinned = decodeStringList(row.pinnedFeedIdsJson)
            val next = if (feedId in pinned) pinned - feedId else listOf(feedId) + pinned
            sources.setPinnedFeedIds(encodeStringList(next), id)
        }
    }

    override suspend fun setOrder(orderedIds: List<String>) =
        write {
            database.transaction {
                // The current list order (pinned first) is what an id the caller left out keeps, after the listed ones.
                val current = sources.selectAll().executeAsList().map { it.id }
                val listed = orderedIds.filter { it in current }.distinct()
                val rest = current.filter { it !in listed }
                (listed + rest).forEachIndexed { index, id -> sources.setSortOrder(index.toLong(), id) }
            }
        }

    override suspend fun upsert(
        source: InstalledSource,
        sourceCode: String,
    ) = write {
        database.transaction {
            val existed = sources.selectById(source.id).executeAsOneOrNull() != null
            val now = clock.now().toEpochMilliseconds()
            val hosts = encodeStringList(source.hosts)
            val schema = SettingsSchemaJson.encode(source.settingsSchema)
            // SQLite 3.18 on Android 8 has no UPSERT: a first install inserts, a reinstall updates only the listing.
            sources.insertListing(
                id = source.id,
                name = source.name,
                version = source.version,
                repoUrl = source.repoUrl,
                medium = source.medium.toColumn(),
                description = source.description,
                website = source.website,
                iconUrl = source.iconUrl,
                rating = source.rating.toColumn(),
                language = source.language,
                sha256 = source.sha256,
                hostsJson = hosts,
                settingsSchemaJson = schema,
                sortOrder = sources.nextSortOrder().executeAsOne(),
                installedAtEpochMillis = now,
                updatedAtEpochMillis = now,
            )
            sources.updateListing(
                name = source.name,
                version = source.version,
                repoUrl = source.repoUrl,
                medium = source.medium.toColumn(),
                description = source.description,
                website = source.website,
                iconUrl = source.iconUrl,
                rating = source.rating.toColumn(),
                language = source.language,
                sha256 = source.sha256,
                hostsJson = hosts,
                settingsSchemaJson = schema,
                updatedAtEpochMillis = now,
                id = source.id,
            )
            codes.upsertCode(source.id, sourceCode)
            if (!existed) applySwitches(source)
        }
    }

    override suspend fun delete(id: String) =
        write {
            database.transaction {
                sources.deleteById(id)
                codes.deleteCode(id)
            }
        }

    /** A first install keeps the switches it arrives with. A reinstall never reaches this: its switches are the reader's. */
    private fun applySwitches(source: InstalledSource) {
        if (!source.enabled) sources.setEnabled(0L, source.id)
        if (source.pinned) sources.setPinned(1L, source.id)
        if (source.alwaysIncognito) sources.setAlwaysIncognito(1L, source.id)
        if (source.allowAllHosts) sources.setAllowAllHosts(1L, source.id)
        source.ratingOverride?.let { sources.setRatingOverride(it.toColumn(), source.id) }
        if (source.pinnedFeedIds.isNotEmpty()) sources.setPinnedFeedIds(encodeStringList(source.pinnedFeedIds), source.id)
    }

    private suspend fun write(block: () -> Unit) {
        withContext(dispatchers.io) { block() }
    }

    private companion object {
        const val SHARE_LINGER_MS = 5_000L
        const val RETRIES = 3L
        const val RETRY_DELAY_MS = 1_000L
    }
}
