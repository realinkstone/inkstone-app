package moe.boundless.feature.backup.auto

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSchedule
import moe.boundless.core.model.backup.BackupSets
import moe.boundless.core.preferences.backup.BackupSchedulePreferences
import moe.boundless.feature.backup.engine.BackupService
import kotlin.time.Clock

/**
 * Writes the automatic backups and the safety snapshots (backup design 9): a full backup, never encrypted, named by its UTC time,
 * written to a temporary name and renamed, then the folder pruned to the number the reader keeps. The launch check, the periodic
 * work of Android and the processing task of iOS all share one runner, which takes a lock so two never write at once. A failure goes
 * to the error log and the next due check tries again.
 */
public class AutoBackupRunner(
    private val service: BackupService,
    private val store: SnapshotStore,
    private val schedule: BackupSchedulePreferences,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
) {
    private val lock = Mutex()

    /** Writes a backup when one is due, and answers null when none was. */
    public suspend fun runIfDue(): Outcome<Snapshot>? =
        lock.withLock {
            // Read inside the lock: a run that finished while this one waited has moved the time, so this one is no longer due.
            val settings = schedule.settings.first()
            if (!BackupSchedule.isDue(settings, clock.now().toEpochMilliseconds())) return@withLock null
            writeLocked(automatic = true)
        }

    public suspend fun runNow(): Outcome<Snapshot> = write(automatic = true)

    /** Writes the safety snapshot before a restore. It counts toward the keep limit but is not an automatic run. */
    public suspend fun safetySnapshot(): Outcome<Snapshot> = write(automatic = false)

    private suspend fun write(automatic: Boolean): Outcome<Snapshot> = lock.withLock { writeLocked(automatic) }

    private suspend fun writeLocked(automatic: Boolean): Outcome<Snapshot> =
        run {
            val now = clock.now().toEpochMilliseconds()
            val target = store.pathFor(now)
            val exported = service.export(BackupSets.Full, password = null, target = target)
            when (exported) {
                is Outcome.Failure -> {
                    errorLog.record(
                        "The ${if (automatic) "automatic" else "safety"} backup failed. ${exported.error.message}",
                        LogLevel.Error,
                    )
                    exported
                }

                is Outcome.Success -> {
                    val keep = schedule.settings.first().keepCount
                    withContext(dispatchers.io) { store.prune(keep) }
                    if (automatic) schedule.update { it.copy(lastAtEpochMillis = now) }
                    Outcome.Success(Snapshot(target.name, target, exported.value.sizeBytes, now))
                }
            }
        }
}
