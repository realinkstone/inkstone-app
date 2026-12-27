package app.inkstone.ios

import app.inkstone.ios.background.IosBackgroundTime
import app.inkstone.ios.background.IosBackgroundWork
import app.inkstone.ios.platform.IosDeviceConditions
import app.inkstone.ios.platform.IosLinkMonitor
import app.inkstone.ios.platform.IosNotifications
import app.inkstone.ios.platform.IosSwitcherCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppForeground
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.diagnostics.CrashWatch
import moe.boundless.core.diagnostics.FileBreadcrumbs
import moe.boundless.core.diagnostics.JournalErrorLog
import moe.boundless.core.diagnostics.installCrashHook
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateSchedule
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.core.preferences.ReadingCachePreferences
import moe.boundless.core.preferences.backup.BackupSchedulePreferences
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.library.OpenReaderSafety
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.data.sources.catalog.CatalogCrawler
import moe.boundless.data.sources.install.LaunchUpdateSweep
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.webview.challenge.KeepSitesVerified
import moe.boundless.feature.backup.BackupTempFiles
import moe.boundless.feature.backup.auto.AutoBackupRunner
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.safety.LaunchIncognito
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.settings.notifications.ReminderPlans
import moe.boundless.feature.tracking.TrackingStarter
import okio.FileSystem
import okio.Path
import org.koin.core.Koin
import org.koin.mp.KoinPlatform
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNotificationName
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationDidReceiveMemoryWarningNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillResignActiveNotification
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * What the iPhone starts once the object graph is up, in the order the Android app starts it: the security checks kept fresh, the
 * catalogue and the watched folders, the crash records, the look, the library check and the automatic backup (at launch and in the
 * background), the reminders, the download queue, tracking, App Lock, incognito at launch and the source update check. It then follows
 * the app in and out of the front: the lock, the switcher cover, the queue's wake, the memory the source engines can give back.
 */
internal object IosStartup {
    /** How long after launch the source update check runs, as on Android. */
    private val SWEEP_DELAY: Duration = 5.seconds

    /** How long after launch the library check runs, as on Android. */
    private val LIBRARY_CHECK_DELAY: Duration = 10.seconds

    /** How long after launch the automatic backup is checked, as on Android. */
    private val BACKUP_DELAY: Duration = 15.seconds

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val observers = ArrayList<Any>()
    private var started = false

    // Whether the app has been in the background since it last came to the front, so the first activation is not taken for a return.
    private var wasAway = false

    // Whether the window is to be covered when the app leaves the front: Hide in App Switcher, or what Android would mark secure.
    private var coverWhenAway = false

    /** Starts everything. Call once, on the main thread, right after the graph starts; a second call does nothing. */
    fun start(koin: Koin = KoinPlatform.getKoin()) {
        if (started) return
        started = true
        val log = koin.get<ErrorLog>()
        val inFront = UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateBackground
        IosLinkMonitor.start()
        IosNotifications.installDelegate()
        koin.get<KeepSitesVerified>().start()
        // The merged catalogue is built in the background while the app is in front. A launch for background work has no screen.
        koin.get<AppForeground>().set(inFront)
        koin.get<CatalogCrawler>().start()
        // Watched folders are scanned a few seconds after launch, and again when the app comes back.
        koin.get<FolderScanner>().start()
        // An exception nothing catches is in the Error Log before the process ends, with the last steps the app took.
        installCrashHook(koin.get<JournalErrorLog>())
        Breadcrumbs.install(koin.get<FileBreadcrumbs>())
        val watch = koin.get<CrashWatch>()
        watch.report(watch.begin(inFront = inFront), null)
        koin.get<LookService>().start(LookPlatform.Ios)
        startLibraryChecks(koin, log)
        startBackups(koin, log)
        startReminders(koin)
        startDownloads(koin)
        koin.get<TrackingStarter>().start()
        // A backup written to be shared, or a picked copy of one, that the last run left in the cache goes now.
        scope.launch(Dispatchers.IO) { runDetached(onFailure = {}) { BackupTempFiles.sweep(koin.get()) } }
        // The lock reads its settings first, so a locked app is covered before its first frame.
        koin.get<AppLockGate>().start()
        koin.get<LaunchIncognito>().start()
        scope.launch {
            delay(SWEEP_DELAY)
            runDetached(onFailure = { log.record("The update check at launch failed: ${it.message}", LogLevel.Warning) }) {
                koin.get<LaunchUpdateSweep>().runIfEnabled()
            }
        }
        followCover(koin)
        keepCacheWithinLimit(koin)
        observe(koin, watch)
    }

    private fun observe(
        koin: Koin,
        watch: CrashWatch,
    ) {
        val gate = koin.get<AppLockGate>()
        val front = koin.get<AppForeground>()
        on(UIApplicationWillResignActiveNotification) {
            gate.onEvent(LockEvent.LeftFront(background = false))
            if (coverWhenAway) IosSwitcherCover.show()
        }
        on(UIApplicationDidEnterBackgroundNotification) {
            wasAway = true
            front.set(false)
            watch.background()
            gate.onEvent(LockEvent.LeftFront(background = true))
            if (coverWhenAway) IosSwitcherCover.show()
            trimMemory(koin)
            // iOS asks for background work to be scheduled as the app leaves.
            scope.launch {
                runDetached(onFailure = {}) { IosBackgroundWork.scheduleRefresh(koin) }
                runDetached(onFailure = {}) { IosBackgroundWork.scheduleBackup(koin) }
            }
        }
        on(UIApplicationDidBecomeActiveNotification) {
            IosSwitcherCover.hide()
            front.set(true)
            watch.foreground()
            gate.onEvent(LockEvent.ReturnedToFront)
            // Failed chapters whose automatic retry came due while the app was away go back in the queue.
            koin.get<DownloadEngine>().wake()
            replanReminders(koin)
            if (wasAway) {
                wasAway = false
                koin.get<FolderScanner>().resumed()
                scope.launch { backupIfDue(koin, koin.get()) }
            }
        }
        on(UIApplicationDidReceiveMemoryWarningNotification) {
            IosMemory.note("Memory warning")
            trimMemory(koin)
        }
        IosMemory.watch(scope) { trimMemory(koin) }
        // A reader or a player opens: the source engines the browsing before it left behind make room.
        scope.launch {
            front.isSpare.collectLatest { spare ->
                if (!spare) runDetached(onFailure = {}) { koin.get<SourceRuntime>().trimMemory() }
            }
        }
    }

    private fun on(
        name: NSNotificationName,
        action: () -> Unit,
    ) {
        val center = NSNotificationCenter.defaultCenter
        observers += center.addObserverForName(name, `object` = null, queue = NSOperationQueue.mainQueue) { _: NSNotification? -> action() }
    }

    // The source engines nobody is using are let go and load again on use, as Android does when its screen is hidden.
    // The covers kept in memory go as well: they are read again from the disk cache when next shown.
    private fun trimMemory(koin: Koin) {
        scope.launch { runDetached(onFailure = {}) { koin.get<SourceRuntime>().trimMemory() } }
        scope.launch { runDetached(onFailure = {}) { koin.get<IosImageLoader>().trim() } }
    }

    // The library check a few seconds after launch when it is due, and the background check kept in step with the settings.
    private fun startLibraryChecks(
        koin: Koin,
        log: ErrorLog,
    ) {
        val preferences = koin.get<LibraryUpdatePreferences>()
        val status = koin.get<LibraryUpdateStatusStore>()
        scope.launch {
            runDetached(onFailure = { log.record("Library update scheduling stopped: ${it.message}", LogLevel.Warning) }) {
                val plans = preferences.settings.map { UpdateSchedule.plan(it) }.distinctUntilChanged()
                combine(plans, status.status) { plan, last -> plan to last?.atEpochMillis }
                    .distinctUntilChanged()
                    .collect { runDetached(onFailure = {}) { IosBackgroundWork.scheduleRefresh(koin) } }
            }
        }
        // New chapter notifications are asked for the first time automatic checks and their notifications are on, as Android asks.
        scope.launch {
            runDetached(onFailure = {}) {
                preferences.settings
                    .map { it.autoCheckEnabled && it.notifyOnNewChapters }
                    .distinctUntilChanged()
                    .collect { wanted ->
                        val active = UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
                        if (wanted && active) IosNotifications.request { koin.get<AppLockGate>().expectAbsence() }
                    }
            }
        }
        scope.launch {
            delay(LIBRARY_CHECK_DELAY)
            runDetached(onFailure = { log.record("The library check at launch failed: ${it.message}", LogLevel.Warning) }) {
                launchCheck(preferences, status, koin.get(), log)
            }
        }
    }

    // Asks the schedule whether a launch check may start (automatic checks on, no Low Power Mode, a link the settings allow, the last
    // check older than the interval) and only then wakes the runner, so a launch with nothing to do never touches the library.
    private suspend fun launchCheck(
        preferences: LibraryUpdatePreferences,
        status: LibraryUpdateStatusStore,
        runner: LibraryUpdateRunner,
        log: ErrorLog,
    ) {
        val settings = preferences.settings.firstOrNull() ?: return
        val last = status.status.firstOrNull()?.atEpochMillis
        val conditions = IosDeviceConditions.read()
        val now = Clock.System.now().toEpochMilliseconds()
        if (UpdateSchedule.reasonNotToRun(UpdateTrigger.Launch, settings, conditions, last, now) != null) return
        val outcome = runner.run(LibraryUpdateRequest(UpdateTrigger.Launch, conditions))
        if (outcome is Outcome.Failure) log.record("Library update check at launch failed: ${outcome.error.message}", LogLevel.Warning)
    }

    // The automatic backup: checked shortly after launch and on each return to the front, and asked of iOS in the background.
    private fun startBackups(
        koin: Koin,
        log: ErrorLog,
    ) {
        val runner = koin.get<AutoBackupRunner>()
        scope.launch {
            runDetached(onFailure = { log.record("Backup scheduling stopped: ${it.message}", LogLevel.Warning) }) {
                koin.get<BackupSchedulePreferences>().settings.distinctUntilChanged().collect {
                    runDetached(onFailure = {}) { IosBackgroundWork.scheduleBackup(koin) }
                }
            }
        }
        scope.launch {
            delay(BACKUP_DELAY)
            backupIfDue(koin, runner)
        }
    }

    private suspend fun backupIfDue(
        koin: Koin,
        runner: AutoBackupRunner,
    ) {
        val log = koin.get<ErrorLog>()
        runDetached(onFailure = { log.record("The automatic backup check failed: ${it.message}", LogLevel.Warning) }) {
            IosBackgroundTime.during("backup") { runner.runIfDue() }
        }
    }

    // The reminders are planned ahead, since iOS cannot check a condition when the evening comes: again on every change to a setting
    // or the history, and on each return to the front.
    private fun startReminders(koin: Koin) {
        val plans = koin.get<ReminderPlans>()
        scope.launch {
            runDetached(onFailure = {}) {
                plans.changes.collectLatest { plan -> runDetached(onFailure = {}) { IosNotifications.schedule(plan) } }
            }
        }
    }

    private fun replanReminders(koin: Koin) {
        scope.launch { runDetached(onFailure = {}) { IosNotifications.schedule(koin.get<ReminderPlans>().current()) } }
    }

    // The engine starts its loop and picks up what a killed process left queued. While a chapter transfers, the app holds background
    // time, so leaving the app does not stop the download at once.
    private fun startDownloads(koin: Koin) {
        val engine = koin.get<DownloadEngine>()
        engine.start()
        scope.launch { runDetached(onFailure = {}) { engine.resumeAfterLaunch() } }
        scope.launch {
            engine.state.map { it.busy }.distinctUntilChanged().collect { busy ->
                if (busy) IosBackgroundTime.begin(DOWNLOADS) else IosBackgroundTime.end(DOWNLOADS)
            }
        }
    }

    // Follows Hide in App Switcher, and the Screenshots setting with incognito and the open titles: on Android either blanks the
    // switcher's picture of the app, so here either covers the window when the app leaves the front.
    private fun followCover(koin: Koin) {
        val settings = koin.get<AppLockPreferences>().settings
        scope.launch {
            runDetached(onFailure = {}) {
                val incognito = koin.get<IncognitoSession>().active
                val safety = koin.get<OpenReaderSafety>().strictest
                combine(settings, incognito, safety) { lock, hidden, strictest ->
                    lock.hideInAppSwitcher || secures(lock.screenshotPolicy, hidden, strictest)
                }.distinctUntilChanged().collect { coverWhenAway = it }
            }
        }
        // The cover is drawn in the app's own light or dark, so it keeps the saved appearance at hand.
        scope.launch {
            runDetached(onFailure = {}) {
                koin
                    .get<AppearancePreferences>()
                    .settings
                    .map { it.mode }
                    .distinctUntilChanged()
                    .collect { IosSwitcherCover.mode = it }
            }
        }
    }

    private fun secures(
        policy: ScreenshotPolicy,
        incognito: Boolean,
        safety: TitleSafety?,
    ): Boolean =
        when (policy) {
            ScreenshotPolicy.Allow -> false
            ScreenshotPolicy.BlockAlways -> true
            ScreenshotPolicy.BlockBySafety -> incognito || (safety != null && safety != TitleSafety.Safe)
        }

    // The Reading Cache limit holds the picture and page caches: at launch and whenever the limit changes, the oldest files go until
    // the caches are within it.
    private fun keepCacheWithinLimit(koin: Koin) {
        scope.launch {
            runDetached(onFailure = {}) {
                koin.get<ReadingCachePreferences>().limit.collectLatest { limit ->
                    val bytes = limit.bytes ?: return@collectLatest
                    withContext(Dispatchers.IO) { trimTo(listOf(IosPaths.images, IosPaths.readerPages), bytes) }
                }
            }
        }
    }

    private fun trimTo(
        folders: List<Path>,
        limit: Long,
        fileSystem: FileSystem = FileSystem.SYSTEM,
    ) {
        val files =
            folders.flatMap { folder ->
                fileSystem.listRecursively(folder).mapNotNull { path ->
                    fileSystem.metadataOrNull(path)?.takeIf { it.isRegularFile }?.let { meta ->
                        Triple(path, meta.size ?: 0L, meta.lastModifiedAtMillis ?: 0L)
                    }
                }
            }
        var total = files.sumOf { it.second }
        for ((path, size, _) in files.sortedBy { it.third }) {
            if (total <= limit) break
            runCatching { fileSystem.delete(path, mustExist = false) }.onSuccess { total -= size }
        }
    }

    private const val DOWNLOADS = "downloads"
}
