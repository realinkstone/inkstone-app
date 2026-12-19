package moe.boundless.feature.backup.icloud

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSets
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.core.preferences.ICloudPreferences
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.feature.backup.engine.BackupService
import okio.FileSystem
import okio.GzipSource
import okio.Path
import okio.buffer
import okio.use
import kotlin.time.Clock

/** What a snapshot in iCloud holds, read without applying it. */
public data class ICloudSnapshotInfo(
    val titles: Int,
    val categories: Int,
    val historyRows: Int,
    val sizeBytes: Long,
    /** When the snapshot was written, in epoch milliseconds, or null when the file does not say. */
    val writtenAtEpochMillis: Long?,
)

/** What a push did. */
public enum class ICloudPush {
    /** The snapshot was written. */
    Written,

    /** Nothing changed since the last push of this launch, so nothing was written. */
    Unchanged,
}

/**
 * The library, categories and history in the owner's own iCloud Drive, with no account in front of it (the Flutter `icloud_sync.dart`):
 * a snapshot file that every device pushes and pulls. A pull merges and never deletes, through the same restore as a backup, so two
 * devices only ever add to each other. The snapshot is the backup payload of [BackupSets.IcloudSnapshot], written as
 * [SNAPSHOT_NAME]; a snapshot the Flutter app or Boundless 2 left as `library-snapshot.json` is read when this app has not written
 * one, because the backup opener reads those formats too.
 *
 * One lock keeps a push and a pull from running together, and every temporary file is removed whatever happens.
 */
public class ICloudSyncService internal constructor(
    private val backup: BackupService,
    private val container: ICloudContainer,
    private val preferences: ICloudPreferences,
    private val workDir: Path,
    private val clock: Clock,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    private val lock = Mutex()
    private var sequence = 0

    // What is known to be in iCloud: the snapshot's size and time, and the digest of its records. It lets an automatic pull skip a file
    // this device wrote itself or already merged, and a push skip a library the file already holds.
    private var known: Known? = null

    /** True when this device can reach the app's iCloud container. */
    public suspend fun isAvailable(): Boolean = container.isAvailable()

    /**
     * Writes the snapshot to iCloud, replacing the one there. With [onlyIfChanged] a library that has not changed since the last push
     * of this launch writes nothing.
     */
    public suspend fun push(onlyIfChanged: Boolean = false): Outcome<ICloudPush> = lock.withLock { pushLocked(onlyIfChanged) }

    /**
     * Merges the snapshot in iCloud into this device. Success with null when no device has pushed one yet. With [onlyIfChanged] a
     * snapshot that is the one this device wrote or already merged is not downloaded again: the answer is an empty result.
     */
    public suspend fun pull(onlyIfChanged: Boolean = false): Outcome<ICloudPullResult?> = lock.withLock { pullLocked(onlyIfChanged) }

    /**
     * Merge what iCloud has, then push what this device has. Pulling first is what makes two devices add up. A [force]d sync (Sync Now)
     * downloads and uploads whatever the state; without it only a difference moves, so coming back to the app costs a look at the
     * file's size and time when nothing happened.
     */
    public suspend fun sync(force: Boolean = true): Outcome<ICloudPush> =
        lock.withLock {
            val pulled = pullLocked(onlyIfChanged = !force)
            if (pulled is Outcome.Failure) return@withLock pulled
            pushLocked(onlyIfChanged = !force)
        }

    /** What the snapshot in iCloud holds, or null when there is none. */
    public suspend fun inspect(): Outcome<ICloudSnapshotInfo?> =
        lock.withLock {
            val name = snapshotName() ?: return@withLock Outcome.Success(null)
            withDownloaded(name) { path, size ->
                when (val opened = backup.open(path, password = null)) {
                    is Outcome.Failure -> {
                        opened
                    }

                    is Outcome.Success -> {
                        when (val result = opened.value) {
                            OpenResult.PasswordRequired -> {
                                Outcome.Failure(AppError.InvalidInput(NOT_A_SNAPSHOT))
                            }

                            is OpenResult.Opened -> {
                                val sizes = result.backup.inventory.contents.payloadSizes
                                val info =
                                    ICloudSnapshotInfo(
                                        titles = sizes["library"] ?: 0,
                                        categories = sizes["categories"] ?: 0,
                                        historyRows = sizes["history"] ?: 0,
                                        sizeBytes = size,
                                        writtenAtEpochMillis = result.backup.header.exportedAtEpochMillis,
                                    )
                                result.backup.close()
                                Outcome.Success(info)
                            }
                        }
                    }
                }
            }
        }

    /** Removes this app's snapshot, and the one an older app left, from iCloud. Anything else in the account stays. */
    public suspend fun deleteSnapshot(): Outcome<Unit> =
        lock.withLock {
            for (name in listOf(SNAPSHOT_NAME, LEGACY_NAME)) {
                val deleted = container.delete(name)
                if (deleted is Outcome.Failure) return@withLock deleted
            }
            known = null
            preferences.update { it.copy(lastSyncedAtEpochMillis = null) }
            Outcome.Success(Unit)
        }

    // ---- push and pull

    private suspend fun pushLocked(onlyIfChanged: Boolean): Outcome<ICloudPush> {
        val target = tempFile()
        try {
            val exported = backup.export(BackupSets.IcloudSnapshot, password = null, target = target)
            if (exported is Outcome.Failure) return exported
            val digest = withContext(dispatchers.io) { PayloadDigest.of(fileSystem, target) }
            if (onlyIfChanged && digest != null && holdsAlready(digest)) return Outcome.Success(ICloudPush.Unchanged)
            val uploaded = container.upload(target, SNAPSHOT_NAME)
            if (uploaded is Outcome.Failure) {
                return Outcome.Failure(
                    AppError.Storage("Could not upload to iCloud: ${uploaded.error.message}"),
                )
            }
            // The listing after the upload can show another device's newer upload instead of this one, and a stamp taken from
            // it would make the next pull skip that device's changes. Only a file of the size this write produced is trusted.
            val wrote = fileSystem.metadataOrNull(target)?.size
            val listed = stampOf(snapshotFile(SNAPSHOT_NAME))
            known = digest?.let { Known(listed?.takeIf { stamp -> stamp.sizeBytes == wrote }, it) }
            preferences.update { it.copy(lastSyncedAtEpochMillis = clock.now().toEpochMilliseconds()) }
            return Outcome.Success(ICloudPush.Written)
        } finally {
            discard(target)
        }
    }

    private suspend fun pullLocked(onlyIfChanged: Boolean): Outcome<ICloudPullResult?> {
        val file = snapshotFile() ?: return Outcome.Success(null)
        // The file this device wrote, or merged already, is the same file: nothing to download and nothing new to merge.
        if (onlyIfChanged && file.modifiedAtEpochMillis != null &&
            known?.stamp == stampOf(file)
        ) {
            return Outcome.Success(ICloudPullResult(null))
        }
        return withDownloaded(file.name) { path, _ ->
            val digest = withContext(dispatchers.io) { PayloadDigest.of(fileSystem, path) }
            when (val opened = backup.open(path, password = null)) {
                is Outcome.Failure -> {
                    opened
                }

                is Outcome.Success -> {
                    when (val result = opened.value) {
                        OpenResult.PasswordRequired -> {
                            Outcome.Failure(AppError.InvalidInput(NOT_A_SNAPSHOT))
                        }

                        is OpenResult.Opened -> {
                            val opened = result.backup
                            try {
                                val finished =
                                    backup
                                        .restore(
                                            opened,
                                            BackupSets.IcloudSnapshot,
                                        ).toList()
                                        .filterIsInstance<RestoreProgress.Finished>()
                                        .lastOrNull()
                                known = digest?.let { Known(stampOf(file), it) }
                                preferences.update { it.copy(lastSyncedAtEpochMillis = clock.now().toEpochMilliseconds()) }
                                Outcome.Success(ICloudPullResult(finished?.summary))
                            } finally {
                                opened.close()
                            }
                        }
                    }
                }
            }
        }
    }

    // The name of the snapshot to read.
    private suspend fun snapshotName(): String? = snapshotFile()?.name

    // The snapshot to read: this app's own, else the one the Flutter app or Boundless 2 wrote, else none.
    private suspend fun snapshotFile(): ICloudFile? {
        val files = (container.list() as? Outcome.Success)?.value ?: return null
        return listOf(SNAPSHOT_NAME, LEGACY_NAME).firstNotNullOfOrNull { name -> files.firstOrNull { it.name == name } }
    }

    // The named snapshot as it lists now, or null.
    private suspend fun snapshotFile(name: String): ICloudFile? =
        ((container.list() as? Outcome.Success)?.value)?.firstOrNull {
            it.name ==
                name
        }

    private fun stampOf(file: ICloudFile?): Stamp? = file?.let { Stamp(it.modifiedAtEpochMillis, it.sizeBytes) }

    // Whether the file in iCloud is the one these records were last known to match, so an upload would change nothing.
    private suspend fun holdsAlready(digest: Long): Boolean {
        val held = known ?: return false
        return held.digest == digest && held.stamp == stampOf(snapshotFile(SNAPSHOT_NAME))
    }

    private data class Stamp(
        val modifiedAtEpochMillis: Long?,
        val sizeBytes: Long,
    )

    private class Known(
        val stamp: Stamp?,
        val digest: Long,
    )

    private suspend fun <T> withDownloaded(
        name: String,
        block: suspend (Path, Long) -> Outcome<T>,
    ): Outcome<T> {
        val target = tempFile()
        try {
            val downloaded = container.download(name, target)
            if (downloaded is Outcome.Failure) {
                return Outcome.Failure(
                    AppError.Storage("Could not download from iCloud: ${downloaded.error.message}"),
                )
            }
            val size = fileSystem.metadataOrNull(target)?.size ?: 0L
            return block(target, size)
        } finally {
            discard(target)
        }
    }

    private fun tempFile(): Path {
        fileSystem.createDirectories(workDir)
        sequence += 1
        return workDir / "icloud-${clock.now().toEpochMilliseconds()}-$sequence.tmp"
    }

    private fun discard(path: Path) {
        try {
            fileSystem.delete(path, mustExist = false)
        } catch (e: okio.IOException) {
            errorLog.record("A temporary iCloud file could not be removed: ${e.message ?: e}", LogLevel.Warning)
        }
    }

    /** Names and messages. */
    public companion object {
        /** The snapshot this app writes. */
        public const val SNAPSHOT_NAME: String = "library-snapshot.boundlessbk"

        /** The snapshot the Flutter app and Boundless 2 wrote, which a pull still reads. */
        public const val LEGACY_NAME: String = "library-snapshot.json"

        /** What a pull says about a snapshot that is not a Boundless snapshot. */
        public const val NOT_A_SNAPSHOT: String = "The iCloud snapshot is not a Boundless snapshot."
    }
}

/** What a pull changed: the restore summary, or null when the restore reported none. */
public data class ICloudPullResult(
    val summary: moe.boundless.core.model.backup.RestoreSummary?,
)

/** A digest of a snapshot's records that ignores when it was written, so a library that did not change pushes nothing. */
internal object PayloadDigest {
    private const val FNV_OFFSET: Long = -3750763034362895579L
    private const val FNV_PRIME: Long = 1099511628211L
    private val exportedAt = Regex("\"exportedAt\":\"[^\"]*\"")

    /** The first bytes read as text, where the header with `exportedAt` is. */
    private const val HEAD_BYTES = 64L * 1024
    private const val CHUNK_BYTES = 64L * 1024

    /** The most a snapshot may inflate to (the backup opener's own cap), so a bomb costs a stream and no memory. */
    internal const val MAX_INFLATED_BYTES: Long = 256L * 1024 * 1024

    fun of(
        fileSystem: FileSystem,
        file: Path,
        maxBytes: Long = MAX_INFLATED_BYTES,
    ): Long? =
        try {
            GzipSource(fileSystem.source(file)).buffer().use { source ->
                var hash = FNV_OFFSET

                fun feed(text: String) {
                    for (char in text) hash = (hash xor char.code.toLong()) * FNV_PRIME
                }
                // The time written is in the header: blanked in the first chunk, then the rest goes through as it is read. A chunk
                // is always the same number of bytes, so the same snapshot gives the same digest however it was inflated.
                source.request(HEAD_BYTES)
                val headBytes = minOf(HEAD_BYTES, source.buffer.size)
                val head = source.readUtf8(headBytes)
                feed(exportedAt.replaceFirst(head, "\"exportedAt\":\"\""))
                var total = headBytes
                while (true) {
                    source.request(CHUNK_BYTES)
                    val take = minOf(CHUNK_BYTES, source.buffer.size)
                    if (take == 0L) break
                    total += take
                    if (total > maxBytes) return null
                    feed(source.readUtf8(take))
                }
                hash
            }
        } catch (e: okio.IOException) {
            null
        }
}
