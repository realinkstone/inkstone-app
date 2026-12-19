package moe.boundless.data.local.folders

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.random.Random
import kotlin.time.Clock

/** The result of adding a folder: the folder, and whether it was new (false when the same folder was already listed). */
public data class AddedFolder(
    val folder: WatchedFolder,
    val added: Boolean,
)

/** The library folders the app keeps in step with the imported titles. */
public interface WatchedFolders {
    /** Every folder, in the order they were added, re-emitted on every change. */
    public val folders: Flow<List<WatchedFolder>>

    public suspend fun all(): List<WatchedFolder>

    public suspend fun byId(id: String): WatchedFolder?

    /** Registers [grant]. The same folder picked again is not added twice, and one that was removed gets its old id back. */
    public suspend fun add(grant: FolderGrant): AddedFolder

    /** Points [id] at a freshly picked grant (Reconnect), keeping its id. */
    public suspend fun relink(
        id: String,
        grant: FolderGrant,
    )

    /** Applies [change] to the folder and stores it. A folder that is gone is left alone. */
    public suspend fun update(
        id: String,
        change: (WatchedFolder) -> WatchedFolder,
    )

    /** Forgets the folder and remembers its id for the day it is added again. */
    public suspend fun remove(id: String): WatchedFolder?

    /** A title the reader deleted by hand: a rescan will not bring it back. */
    public suspend fun ignoreSeries(
        folderId: String,
        seriesId: String,
    )
}

internal class SqlWatchedFolders(
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val newId: () -> String = {
        Random.nextBytes(ID_BYTES).joinToString("") { (it.toInt() and BYTE_MASK).toString(HEX).padStart(2, '0') }
    },
) : WatchedFolders {
    private val rows = database.watchedFolderEntityQueries

    override val folders: Flow<List<WatchedFolder>> = rows.selectAll(::folder).asFlow().mapToList(dispatchers.io)

    override suspend fun all(): List<WatchedFolder> = io { rows.selectAll(::folder).executeAsList() }

    override suspend fun byId(id: String): WatchedFolder? = io { rows.selectOne(id, ::folder).executeAsOneOrNull() }

    override suspend fun add(grant: FolderGrant): AddedFolder =
        io {
            database.transactionWithResult {
                val existing = rows.selectByIdentity(grant.identityKey, ::folder).executeAsOneOrNull()
                if (existing != null) return@transactionWithResult AddedFolder(existing, added = false)
                val id = rows.selectRemovedId(grant.identityKey).executeAsOneOrNull() ?: newId()
                rows.deleteRemoved(grant.identityKey)
                val created =
                    WatchedFolder(
                        id = id,
                        name = grant.name,
                        kind = grant.kind,
                        uri = grant.uri,
                        bookmark = grant.bookmark,
                        identityKey = grant.identityKey,
                        displayPath = grant.displayPath,
                        addedAtEpochMillis = clock.now().toEpochMilliseconds(),
                    )
                write(created)
                AddedFolder(created, added = true)
            }
        }

    override suspend fun relink(
        id: String,
        grant: FolderGrant,
    ) = update(id) {
        it.copy(
            kind = grant.kind,
            uri = grant.uri,
            bookmark = grant.bookmark,
            identityKey = grant.identityKey,
            displayPath = grant.displayPath,
            state = FolderState.Ok,
            lastError = null,
        )
    }

    override suspend fun update(
        id: String,
        change: (WatchedFolder) -> WatchedFolder,
    ) {
        io {
            database.transaction {
                val current = rows.selectOne(id, ::folder).executeAsOneOrNull() ?: return@transaction
                write(change(current))
            }
        }
    }

    override suspend fun remove(id: String): WatchedFolder? =
        io {
            database.transactionWithResult {
                val current = rows.selectOne(id, ::folder).executeAsOneOrNull() ?: return@transactionWithResult null
                rows.deleteFolder(id)
                rows.insertRemoved(current.identityKey, current.id)
                current
            }
        }

    override suspend fun ignoreSeries(
        folderId: String,
        seriesId: String,
    ) = update(folderId) { if (seriesId in it.ignoredSeriesIds) it else it.copy(ignoredSeriesIds = it.ignoredSeriesIds + seriesId) }

    private fun write(folder: WatchedFolder) {
        rows.insertFolder(
            folder.id,
            folder.name,
            folder.kind.stored,
            folder.uri,
            folder.bookmark,
            folder.identityKey,
            folder.displayPath,
            folder.addedAtEpochMillis,
            folder.lastScanAtEpochMillis,
            folder.lastScanStatus?.stored,
            folder.state.stored,
            folder.lastError,
            if (folder.autoScan) 1L else 0L,
            JSON.encodeToString(ListSerializer(String.serializer()), folder.ignoredSeriesIds),
            JSON.encodeToString(
                MapSerializer(String.serializer(), SkippedDto.serializer()),
                folder.skipped.mapValues { SkippedDto(it.value) },
            ),
            folder.lastReport?.let { JSON.encodeToString(ReportDto.serializer(), ReportDto(it)) },
        )
    }

    private fun folder(
        id: String,
        name: String,
        kind: String,
        uri: String,
        bookmark: String?,
        identityKey: String,
        displayPath: String,
        addedAt: Long,
        lastScanAt: Long?,
        lastScanStatus: String?,
        state: String,
        lastError: String?,
        autoScan: Long,
        ignored: String,
        skipped: String,
        lastReport: String?,
    ) = WatchedFolder(
        id = id,
        name = name,
        kind = FolderKind.ofStored(kind),
        uri = uri,
        bookmark = bookmark,
        identityKey = identityKey,
        displayPath = displayPath,
        addedAtEpochMillis = addedAt,
        lastScanAtEpochMillis = lastScanAt,
        lastScanStatus = FolderScanStatus.ofStored(lastScanStatus),
        state = FolderState.ofStored(state),
        lastError = lastError,
        autoScan = autoScan != 0L,
        ignoredSeriesIds = decode { JSON.decodeFromString(ListSerializer(String.serializer()), ignored) } ?: emptyList(),
        skipped =
            decode { JSON.decodeFromString(MapSerializer(String.serializer(), SkippedDto.serializer()), skipped) }
                ?.mapValues { it.value.toEntry() } ?: emptyMap(),
        lastReport = lastReport?.let { text -> decode { JSON.decodeFromString(ReportDto.serializer(), text) }?.toReport() },
    )

    /** A document that cannot be read is treated as empty: it holds only what a scan can find out again. */
    @Suppress("TooGenericExceptionCaught")
    private fun <T> decode(block: () -> T): T? =
        try {
            block()
        } catch (_: Exception) {
            null
        }

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }

    @Serializable
    private class SkippedDto(
        val fp: String,
        val reason: String,
        val count: Int,
    ) {
        constructor(entry: SkippedEntry) : this(entry.fingerprint, entry.reason, entry.failCount)

        fun toEntry() = SkippedEntry(fp, reason, count)
    }

    @Serializable
    private class ReportDto(
        val added: Int,
        val updated: Int,
        val missing: Int,
        val restored: Int,
        val failed: Int,
        val messages: List<String>,
        val at: Long,
    ) {
        constructor(report: FolderScanReport) : this(
            report.added,
            report.updated,
            report.missing,
            report.restored,
            report.failed,
            report.messages,
            report.atEpochMillis,
        )

        fun toReport() = FolderScanReport(added, updated, missing, restored, failed, messages, at)
    }

    private companion object {
        const val ID_BYTES = 6
        const val HEX = 16
        const val BYTE_MASK = 0xFF
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
