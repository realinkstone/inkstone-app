package moe.boundless.kmp

import android.app.Application
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.SingletonImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppForeground
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.commonModule
import moe.boundless.core.common.runDetached
import moe.boundless.core.database.databaseModule
import moe.boundless.core.diagnostics.CrashWatch
import moe.boundless.core.diagnostics.FileBreadcrumbs
import moe.boundless.core.diagnostics.diagnosticsModule
import moe.boundless.core.diagnostics.installCrashHook
import moe.boundless.core.images.imagesModule
import moe.boundless.core.js.jsModule
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.network.networkModule
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.preferences.reader.readerPreferencesModule
import moe.boundless.core.security.securityModule
import moe.boundless.core.tracing.tracingModule
import moe.boundless.core.webview.EmbedSnifferRegistry
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.core.webview.webViewHostModule
import moe.boundless.data.backup.backupDataModule
import moe.boundless.data.content.contentModule
import moe.boundless.data.downloads.downloadsDataModule
import moe.boundless.data.library.libraryModule
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.data.reader.readerDataModule
import moe.boundless.data.sources.catalog.CatalogCrawler
import moe.boundless.data.sources.install.LaunchUpdateSweep
import moe.boundless.data.sources.sourcesDataModule
import moe.boundless.data.sources.webview.challenge.KeepSitesVerified
import moe.boundless.data.tracking.trackingDataModule
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.data.upscale.upscaleDataModule
import moe.boundless.feature.backup.BackupTempFiles
import moe.boundless.feature.backup.backupFeatureModule
import moe.boundless.feature.backup.flutter.FlutterDataImport
import moe.boundless.feature.browse.browseFeatureModule
import moe.boundless.feature.downloads.downloadsFeatureModule
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.history.historyFeatureModule
import moe.boundless.feature.library.libraryFeatureModule
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.feature.search.searchFeatureModule
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.safety.LaunchIncognito
import moe.boundless.feature.security.securityFeatureModule
import moe.boundless.feature.series.seriesFeatureModule
import moe.boundless.feature.settings.appearance.LookEnvironmentHub
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.settings.settingsFeatureModule
import moe.boundless.feature.shell.shellFeatureModule
import moe.boundless.feature.social.socialFeatureModule
import moe.boundless.feature.sources.sourcesFeatureModule
import moe.boundless.feature.tracking.TrackingStarter
import moe.boundless.feature.tracking.trackingFeatureModule
import moe.boundless.kmp.backup.BackupScheduling
import moe.boundless.kmp.backup.androidBackupModule
import moe.boundless.kmp.community.androidCommunityModule
import moe.boundless.kmp.downloads.DownloadServiceController
import moe.boundless.kmp.downloads.androidDownloadsModule
import moe.boundless.kmp.drive.androidDriveModule
import moe.boundless.kmp.local.androidLocalModule
import moe.boundless.kmp.perf.PerfSetup
import moe.boundless.kmp.permissions.androidPermissionsModule
import moe.boundless.kmp.player.androidPlayerModule
import moe.boundless.kmp.push.androidPushModule
import moe.boundless.kmp.reader.platform.androidReaderModule
import moe.boundless.kmp.reminders.ReminderScheduling
import moe.boundless.kmp.reminders.androidRemindersModule
import moe.boundless.kmp.security.AndroidDeviceAuth
import moe.boundless.kmp.security.ScreenshotGuard
import moe.boundless.kmp.security.androidSecurityModule
import moe.boundless.kmp.storage.androidStorageModule
import moe.boundless.kmp.translation.androidTranslationModule
import moe.boundless.kmp.tts.androidTtsModule
import moe.boundless.kmp.ui.images.createImageLoader
import moe.boundless.kmp.updates.LibraryUpdateScheduling
import moe.boundless.kmp.upscale.androidUpscaleModule
import moe.boundless.kmp.webview.AndroidWebViewHost
import moe.boundless.kmp.webview.BrowserSurface
import moe.boundless.kmp.webview.sniff.AndroidEmbedSniffer
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The composition root: starts the object graph and the things that wait for it, the image loader, the look service, the update
 * check of the sources and the library's background work.
 */
class BoundlessApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The look service, started in [onCreate]. The activity draws with its look. */
    internal lateinit var lookService: LookService
        private set

    /** The App Lock gate, started in [onCreate]. The activity draws its overlay. */
    internal lateinit var appLockGate: AppLockGate
        private set

    /** Says whether the window is to be secure (the Screenshots setting of App Lock). The activity applies it. */
    internal lateinit var screenshotGuard: ScreenshotGuard
        private set

    /** The device authentication the lock asks. The activity hands it the window the prompt is shown on. */
    internal lateinit var deviceAuth: AndroidDeviceAuth
        private set

    /** The browsers the web view host shows the reader (a security check, a login). The activity draws them. */
    internal lateinit var browserSurface: BrowserSurface
        private set

    /** The hub the activity's environment source feeds with what the OS says. */
    internal lateinit var lookEnvironment: LookEnvironmentHub
        private set

    // Whether the process was started for the reader to see (a launch) and not for background work, which nobody could have seen crash.
    private fun startedWithScreen(): Boolean =
        runCatching {
            val info = android.app.ActivityManager.RunningAppProcessInfo()
            android.app.ActivityManager.getMyMemoryState(info)
            info.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        }.getOrDefault(true)

    // Behind other apps the system may end the app without it being a crash; in front it may not.
    private fun watchScreens(watch: CrashWatch) {
        registerActivityLifecycleCallbacks(
            object : android.app.Application.ActivityLifecycleCallbacks {
                private var started = 0
                private val inFront =
                    org.koin.mp.KoinPlatform
                        .getKoin()
                        .get<moe.boundless.core.common.AppForeground>()

                override fun onActivityStarted(activity: android.app.Activity) {
                    if (started++ == 0) {
                        watch.foreground()
                        inFront.set(true)
                    }
                }

                override fun onActivityStopped(activity: android.app.Activity) {
                    if (--started <= 0) {
                        started = 0
                        watch.background()
                        inFront.set(false)
                    }
                }

                override fun onActivityCreated(
                    activity: android.app.Activity,
                    savedInstanceState: android.os.Bundle?,
                ) = Unit

                override fun onActivityResumed(activity: android.app.Activity) = Unit

                override fun onActivityPaused(activity: android.app.Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: android.app.Activity,
                    outState: android.os.Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: android.app.Activity) = Unit
            },
        )
    }

    // With the screen hidden the system may want memory back: the source engines nobody is using are let go and load again on use.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            applicationScope.launch {
                runDetached(
                    onFailure = {},
                ) {
                    org.koin.mp.KoinPlatform
                        .getKoin()
                        .get<moe.boundless.data.sources.runtime.SourceRuntime>()
                        .trimMemory()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        moe.boundless.core.model.library.NotificationTexts.current =
            moe.boundless.kmp.updates
                .AndroidNotificationText(this)
        PerfSetup.install(this)
        val start = PerfSetup.beginAppStart()
        val koin =
            try {
                startKoin {
                    androidContext(this@BoundlessApplication)
                    modules(appModules())
                }.koin
            } finally {
                start.end()
            }
        // The browser for security checks, scripts and logins is installed before any source can ask for one.
        browserSurface = BrowserSurface(this)
        koin.get<WebViewHostRegistry>().host = AndroidWebViewHost(this, browserSurface)
        // The hidden web view that opens player pages no resolver knows, when the viewer chooses one.
        koin.get<EmbedSnifferRegistry>().sniffer = AndroidEmbedSniffer(this)
        koin.get<KeepSitesVerified>().start()
        // The merged catalogue is built in the background while the app is in front. A process started for a download, a push or a job
        // has no screen, so the flag starts false and the first activity to start sets it.
        koin.get<AppForeground>().set(false)
        koin.get<CatalogCrawler>().start()
        // Watched folders are scanned a few seconds after launch, and again when the app comes back.
        koin.get<FolderScanner>().start()
        // An exception nothing catches is in the Error Log before the process ends.
        installCrashHook(koin.get())
        // The trail of what the app is doing is kept on disk, and the end of the last run is found out: a native crash, a kill for memory
        // or a hang leaves no line of its own, so the log gets what Android says and the last steps the app took.
        Breadcrumbs.install(koin.get<FileBreadcrumbs>())
        val watch = koin.get<CrashWatch>()
        watch.report(watch.begin(inFront = startedWithScreen()), ProcessExitReport.latest(this))
        watchScreens(watch)
        installImageLoader(koin)
        // Stores the first run look when nothing is stored, then follows the settings and the OS for the life of the process.
        lookService = koin.get()
        lookEnvironment = koin.get()
        lookService.start(LookPlatform.Android)
        // What the Flutter version left in this install is brought over once, by the same restore a backup file goes through.
        applicationScope.launch {
            runDetached(onFailure = { failure -> Log.w(TAG, "The Flutter data could not be brought over.", failure) }) {
                koin.get<FlutterDataImport>().runIfNeeded()
            }
        }
        LibraryUpdateScheduling.install(this, applicationScope, koin.get(), koin.get(), koin.get(), koin.get())
        BackupScheduling.install(this, applicationScope, koin.get(), koin.get())
        ReminderScheduling.install(this, applicationScope, koin.get())
        startDownloads(koin)
        // The upscaler works only while the app is in front: a phone in a pocket should not run a model.
        val upscaler = koin.get<UpscaleService>()
        // Inkstone keeps everything on the device: no account, sync, cloud backup or push is started.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    upscaler.setPaused(false)
                    // Failed chapters whose automatic retry came due while the app was away go back in the queue.
                    koin.get<DownloadEngine>().wake()
                }

                override fun onStop(owner: LifecycleOwner) = upscaler.setPaused(true)
            },
        )
        koin.get<TrackingStarter>().start()
        // A backup written to be shared, or a picked copy of one, that the last run left in the cache goes now.
        applicationScope.launch { BackupTempFiles.sweep(koin.get()) }
        // The lock reads its settings first of all, so a locked app is covered before its first frame.
        appLockGate = koin.get()
        deviceAuth = koin.get()
        screenshotGuard = koin.get()
        appLockGate.start()
        // Incognito at launch, if the reader asked to keep it on.
        koin.get<LaunchIncognito>().start()
        applicationScope.launchUpdateSweepAfterDelay(
            onFailure = { failure -> Log.w(TAG, "The update check at launch failed.", failure) },
        ) {
            koin.get<LaunchUpdateSweep>().runIfEnabled()
        }
    }

    // The download engine starts its loop, picks up what a killed process left queued, and the service keeps the process alive while it works.
    private fun startDownloads(koin: Koin) {
        val engine = koin.get<DownloadEngine>()
        engine.start()
        DownloadServiceController.install(this, applicationScope, engine)
        applicationScope.launch { engine.resumeAfterLaunch() }
    }

    // Coil asks for the loader on first use. Its resolver and gateway are fetched from Koin only when a picture is loaded.
    private fun installImageLoader(koin: Koin) {
        SingletonImageLoader.setSafe { context ->
            createImageLoader(context, resolver = { koin.get() }, gateway = { koin.get() })
        }
    }

    private companion object {
        const val TAG = "BoundlessApplication"
    }
}

/**
 * The modules of the app in the order of the design (section 3): the core, then the data layer, then the screens. The
 * platform tracer is listed right after the silent one so it replaces it. Only a composition root calls `get()`.
 */
internal fun appModules(): List<Module> =
    listOf(
        commonModule,
        // Right after the common module: it replaces the silent error log that module binds.
        diagnosticsModule,
        userAgentModule,
        jsModule,
        securityModule,
        webViewHostModule,
        androidPlayerModule,
        networkModule,
        databaseModule,
        preferencesModule,
        tracingModule,
        PerfSetup.tracerModule(),
        imagesModule,
        libraryModule,
        sourcesDataModule,
        contentModule,
        sourcesFeatureModule,
        browseFeatureModule,
        seriesFeatureModule,
        libraryFeatureModule,
        historyFeatureModule,
        readerPreferencesModule,
        readerDataModule,
        readerFeatureModule,
        // After the feature module: it replaces the page warmer, the network class and the device that module binds quietly.
        androidReaderModule,
        searchFeatureModule,
        shellFeatureModule,
        settingsFeatureModule,
        // After the settings module, whose account it needs for the token; the Android module then makes the season mark durable.
        socialFeatureModule,
        androidCommunityModule,
        // After the settings module, which brings the local data module and a default folder this replaces.
        androidLocalModule,
        androidStorageModule,
        androidRemindersModule,
        androidPermissionsModule,
        androidPushModule,
        // After the settings module, which brings the translation data module whose quiet defaults these replace.
        androidTranslationModule,
        androidTtsModule,
        // The data module first, for its quiet defaults; then the Android engine, pictures and service that replace them.
        upscaleDataModule,
        androidUpscaleModule,
        backupDataModule,
        androidBackupModule,
        backupFeatureModule,
        // After the backup feature, whose Drive store with no Drive this replaces.
        androidDriveModule,
        downloadsDataModule,
        androidDownloadsModule,
        downloadsFeatureModule,
        trackingDataModule,
        trackingFeatureModule,
        securityFeatureModule,
        androidSecurityModule,
    )

private val userAgentModule: Module =
    module { single(UserAgentQualifier) { "Inkstone/${BuildConfigVersion.NAME} (Android)" } }

/** How long after the app starts the update check runs, so it never sits on the path to the first screen. */
internal val LAUNCH_SWEEP_DELAY: Duration = 5.seconds

/**
 * Runs [sweep] once, [startDelay] from now, on this scope. The sweep resolves things from Koin (the keystore, the database)
 * and any of that can fail; an exception nobody catches in this coroutine would end the app seconds after every launch,
 * so a failure goes to [onFailure] and only cancellation propagates ([runDetached]). The result is ignored on purpose: what
 * the sweep changed is kept as a launch report that the Sources screen shows.
 */
internal fun CoroutineScope.launchUpdateSweepAfterDelay(
    startDelay: Duration = LAUNCH_SWEEP_DELAY,
    onFailure: (Exception) -> Unit,
    sweep: suspend () -> Unit,
): Job =
    launch {
        delay(startDelay)
        runDetached(onFailure, sweep)
    }

private object BuildConfigVersion {
    const val NAME = "3.6.0"
}
