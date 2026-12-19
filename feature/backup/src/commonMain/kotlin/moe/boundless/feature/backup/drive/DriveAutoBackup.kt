package moe.boundless.feature.backup.drive

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.preferences.DriveAutoBackupPreferences
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** What one look at the automatic Drive backup did. */
public enum class DriveAutoResult { NotDue, NotSignedIn, BackedUp, Failed }

/**
 * Sends the backup to Google Drive by itself while the reader has it on: each time the app comes to the front, and every few minutes
 * while it is open, it looks whether the chosen time has passed (or, for every app open, whether this is an opening) and backs up when
 * it has. Only with a signed in account. One look at a time; a failure goes to the error log and the next look tries again.
 */
public class DriveAutoBackup internal constructor(
    private val service: DriveBackupService,
    private val preferences: DriveAutoBackupPreferences,
    private val clock: Clock,
    private val errorLog: ErrorLog,
    dispatchers: DispatcherProvider,
    private val every: Duration = LOOK_EVERY,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val lock = Mutex()
    private var started = false

    /** Starts the looks while the app is open. A second call does nothing. */
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            look(opening = true)
            while (isActive) {
                delay(every)
                look(opening = false)
            }
        }
    }

    /** The app came to the front. */
    public fun foregrounded() {
        scope.launch { look(opening = true) }
    }

    /** One look: backs up when due. */
    public suspend fun look(opening: Boolean): DriveAutoResult =
        lock.withLock {
            val settings = preferences.current()
            val now = clock.now().toEpochMilliseconds()
            if (!settings.isDue(now, opening)) return@withLock DriveAutoResult.NotDue
            if (!service.supported || service.account() == null) return@withLock DriveAutoResult.NotSignedIn
            when (val result = service.backUp()) {
                is Outcome.Success -> {
                    preferences.update { it.copy(lastAtEpochMillis = now) }
                    DriveAutoResult.BackedUp
                }

                is Outcome.Failure -> {
                    errorLog.record("The automatic Google Drive backup failed. ${result.error.message}", LogLevel.Error)
                    DriveAutoResult.Failed
                }
            }
        }

    public companion object {
        /** How often an open app looks whether a timed backup is due: a half hour choice is never more than this late. */
        public val LOOK_EVERY: Duration = 5.minutes
    }
}
