package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.backup.BackupScheduleSettings
import moe.boundless.core.preferences.backup.BackupSchedulePreferences

/**
 * In-memory [BackupSchedulePreferences]. It keeps the same bounds as the stored one: an interval below one hour reads as the
 * default and a negative keep count as unlimited.
 */
public class FakeBackupSchedulePreferences(
    initial: BackupScheduleSettings = BackupScheduleSettings(),
) : BackupSchedulePreferences {
    private val state = MutableStateFlow(initial.bounded())
    override val settings: Flow<BackupScheduleSettings> = state

    /** The settings now. */
    public val current: BackupScheduleSettings get() = state.value

    override suspend fun update(change: (BackupScheduleSettings) -> BackupScheduleSettings) {
        state.value = change(state.value).bounded()
    }

    private fun BackupScheduleSettings.bounded(): BackupScheduleSettings =
        copy(
            intervalHours = if (intervalHours < 1) BackupScheduleSettings.DEFAULT_INTERVAL_HOURS else intervalHours,
            keepCount = keepCount.coerceAtLeast(BackupScheduleSettings.UNLIMITED),
        )
}
