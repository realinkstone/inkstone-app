package app.inkstone.ios.background

import app.inkstone.ios.IosGraph
import app.inkstone.ios.platform.IosDeviceConditions
import app.inkstone.ios.platform.IosNotifications
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.backup.BackupSchedule
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateSchedule
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.core.preferences.backup.BackupSchedulePreferences
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.feature.backup.auto.AutoBackupRunner
import moe.boundless.feature.settings.notifications.ReminderPlans
import org.koin.core.Koin
import org.koin.mp.KoinPlatform
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Registers the background work before the app finishes launching, as iOS requires: the library check, the automatic backup and the
 * notification delegate. Call it from the app's `init`. It asks nothing of the object graph, which starts when a task runs.
 */
@Suppress("unused")
public fun prepareLaunch() {
    IosNotifications.installDelegate()
    IosBackgroundWork.register()
}

/**
 * The work iOS runs while the app is closed: a BGAppRefreshTask for the library check (it posts the new chapter notifications, as the
 * Android job does) and a BGProcessingTask for the automatic backup. Each is asked for again whenever its settings change, when the app
 * goes to the background and after each run; the system decides when it actually runs, the interval being the earliest.
 */
@OptIn(ExperimentalAtomicApi::class, ExperimentalForeignApi::class)
internal object IosBackgroundWork {
    // Named after the app's own id, as Info.plist lists them, so a test build and a release build each find theirs.
    private val appId: String = NSBundle.mainBundle.bundleIdentifier ?: "app.web.inkstone"
    val REFRESH_ID: String = "$appId.refresh"
    val BACKUP_ID: String = "$appId.backup"

    /** How long a background check may keep picking up titles. iOS gives an app refresh about thirty seconds. */
    private val REFRESH_BUDGET: Duration = 25.seconds

    /** The least wait before the next run, however stale the last one was. */
    private val MIN_WAIT: Duration = 15.minutes

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var refreshRegistered = false
    private var backupRegistered = false

    /** Registers the launch handlers of the identifiers Info.plist permits. A second call does nothing. */
    fun register() {
        if (refreshRegistered || backupRegistered) return
        val permitted =
            (NSBundle.mainBundle.objectForInfoDictionaryKey("BGTaskSchedulerPermittedIdentifiers") as? List<*>)
                .orEmpty()
                .filterIsInstance<String>()
        val scheduler = BGTaskScheduler.sharedScheduler
        // An identifier Info.plist does not list would stop the app, so only the permitted ones are registered.
        if (REFRESH_ID in permitted) {
            refreshRegistered =
                scheduler.registerForTaskWithIdentifier(REFRESH_ID, usingQueue = dispatch_get_main_queue()) { task ->
                    task?.let(::runRefresh)
                }
        }
        if (BACKUP_ID in permitted) {
            backupRegistered =
                scheduler.registerForTaskWithIdentifier(BACKUP_ID, usingQueue = dispatch_get_main_queue()) { task ->
                    task?.let(::runBackup)
                }
        }
    }

    /** Asks for the next library check to match the Library Updates settings, or takes it back when automatic checks are off. */
    suspend fun scheduleRefresh(koin: Koin) {
        if (!refreshRegistered) return
        val plan = UpdateSchedule.plan(koin.get<LibraryUpdatePreferences>().settings.first())
        if (!plan.enabled) {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(REFRESH_ID)
            return
        }
        val last =
            koin
                .get<LibraryUpdateStatusStore>()
                .status
                .firstOrNull()
                ?.atEpochMillis
        submit(BGAppRefreshTaskRequest(identifier = REFRESH_ID), untilNext(last, plan.repeatMinutes.minutes))
    }

    /** Asks for the next automatic backup to match its settings, or takes it back when backups are off. */
    suspend fun scheduleBackup(koin: Koin) {
        if (!backupRegistered) return
        val settings = koin.get<BackupSchedulePreferences>().settings.first()
        val plan = BackupSchedule.plan(settings)
        if (!plan.enabled) {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(BACKUP_ID)
            return
        }
        // A snapshot is local file work: no network, and no need to wait for the charger.
        val request =
            BGProcessingTaskRequest(identifier = BACKUP_ID).apply {
                requiresNetworkConnectivity = false
                requiresExternalPower = false
            }
        submit(request, untilNext(settings.lastAtEpochMillis, plan.repeatMinutes.minutes))
    }

    private fun submit(
        request: BGTaskRequest,
        wait: Duration,
    ) {
        request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(wait.inWholeSeconds.toDouble())
        // Refused on the simulator and when Background App Refresh is off: the next launch check covers it.
        BGTaskScheduler.sharedScheduler.submitTaskRequest(request, null)
    }

    private fun untilNext(
        lastAtEpochMillis: Long?,
        interval: Duration,
    ): Duration {
        if (lastAtEpochMillis == null) return maxOf(interval, MIN_WAIT)
        val now = Clock.System.now().toEpochMilliseconds()
        val left = (lastAtEpochMillis + interval.inWholeMilliseconds - now).coerceIn(0L, interval.inWholeMilliseconds)
        return maxOf(left.milliseconds, MIN_WAIT)
    }

    // The library check in the background, then the reminders planned again and the next check asked for.
    private fun runRefresh(task: BGTask) {
        IosGraph.start()
        val koin = KoinPlatform.getKoin()
        val log = koin.get<ErrorLog>()
        val done = AtomicBoolean(false)
        val job =
            scope.launch {
                runDetached(onFailure = { log.record("Background library update check crashed: ${it.message}") }) {
                    val request = LibraryUpdateRequest(UpdateTrigger.Background, IosDeviceConditions.read(), REFRESH_BUDGET)
                    when (val outcome = koin.get<LibraryUpdateRunner>().run(request)) {
                        is Outcome.Success -> {
                            val report = outcome.value
                            report.notification?.let { IosNotifications.post(it) }
                            if (report.failed > 0) {
                                log.record(
                                    "Background library update check failed for ${report.failed} of ${report.checked} checked titles.",
                                    LogLevel.Warning,
                                )
                            }
                        }

                        is Outcome.Failure -> {
                            log.record("Background library update check failed: ${outcome.error.message}")
                        }
                    }
                }
                runDetached(onFailure = {}) { IosNotifications.schedule(koin.get<ReminderPlans>().current()) }
                runDetached(onFailure = {}) { scheduleRefresh(koin) }
                if (done.compareAndSet(false, true)) task.setTaskCompletedWithSuccess(true)
            }
        task.expirationHandler = {
            job.cancel()
            scope.launch { runDetached(onFailure = {}) { scheduleRefresh(koin) } }
            if (done.compareAndSet(false, true)) task.setTaskCompletedWithSuccess(false)
        }
    }

    // The automatic backup in the background, when one is due, then the next one asked for.
    private fun runBackup(task: BGTask) {
        IosGraph.start()
        val koin = KoinPlatform.getKoin()
        val log = koin.get<ErrorLog>()
        val done = AtomicBoolean(false)
        val job =
            scope.launch {
                runDetached(onFailure = { log.record("The automatic backup could not start: ${it.message}", LogLevel.Warning) }) {
                    koin.get<AutoBackupRunner>().runIfDue()
                }
                runDetached(onFailure = {}) { scheduleBackup(koin) }
                if (done.compareAndSet(false, true)) task.setTaskCompletedWithSuccess(true)
            }
        task.expirationHandler = {
            job.cancel()
            scope.launch { runDetached(onFailure = {}) { scheduleBackup(koin) } }
            if (done.compareAndSet(false, true)) task.setTaskCompletedWithSuccess(false)
        }
    }
}

/**
 * The extra time iOS gives work the app started before it went to the background: a download or a backup keeps running for a while
 * instead of stopping the moment the reader leaves. Main thread only.
 */
internal object IosBackgroundTime {
    private val held = HashMap<String, UIBackgroundTaskIdentifier>()
    private var counter = 0

    /** Holds background time under [name] until [end]. A name already held is left as it is. */
    fun begin(name: String) {
        if (name in held) return
        val app = UIApplication.sharedApplication
        val id = app.beginBackgroundTaskWithName(name) { end(name) }
        if (id != UIBackgroundTaskInvalid) held[name] = id
    }

    fun end(name: String) {
        held.remove(name)?.let { UIApplication.sharedApplication.endBackgroundTask(it) }
    }

    /** Runs [block] with background time held for it. */
    suspend fun <T> during(
        label: String,
        block: suspend () -> T,
    ): T {
        val name = withContext(Dispatchers.Main) { "$label ${counter++}".also { begin(it) } }
        try {
            return block()
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { end(name) }
        }
    }
}
