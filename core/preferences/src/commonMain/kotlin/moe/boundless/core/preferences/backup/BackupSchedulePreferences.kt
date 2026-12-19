package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.backup.BackupScheduleSettings

/**
 * The Automatic Backup settings (the Flutter `BackupScheduleStore`): whether it is on, how often, how many snapshots to keep,
 * whether a restore writes a safety snapshot first, and when the last automatic backup finished. It is device local: a backup
 * file never carries it (`backup_schedule_store_v1` is not registered), so restoring cannot turn a schedule on.
 */
public interface BackupSchedulePreferences {
    /** The settings now and after every change. A fresh install is `BackupScheduleSettings()`: off, 24 hours, keep 5, snapshot on. */
    public val settings: Flow<BackupScheduleSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (BackupScheduleSettings) -> BackupScheduleSettings)
}
