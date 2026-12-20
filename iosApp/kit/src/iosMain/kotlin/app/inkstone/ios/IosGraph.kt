package app.inkstone.ios

import app.inkstone.ios.web.iosWebModule
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.core.diagnostics.diagnosticsModule
import moe.boundless.core.images.imagesModule
import moe.boundless.core.js.jsModule
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.network.networkModule
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.preferences.reader.readerPreferencesModule
import moe.boundless.core.security.securityModule
import moe.boundless.core.tracing.tracingModule
import moe.boundless.core.webview.webViewHostModule
import moe.boundless.data.backup.backupDataModule
import moe.boundless.data.backup.container.AppleBackupCipher
import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.content.contentModule
import moe.boundless.data.downloads.DownloadsRoot
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.downloads.downloadsDataModule
import moe.boundless.data.library.libraryModule
import moe.boundless.data.local.LocalFilesRoot
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.reader.readerDataModule
import moe.boundless.data.sources.sourcesDataModule
import moe.boundless.data.tracking.trackingDataModule
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.backupFeatureModule
import moe.boundless.feature.browse.browseFeatureModule
import moe.boundless.feature.downloads.downloadsFeatureModule
import moe.boundless.feature.history.historyFeatureModule
import moe.boundless.feature.library.libraryFeatureModule
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.feature.search.searchFeatureModule
import moe.boundless.feature.security.DeviceAuth
import moe.boundless.feature.security.securityFeatureModule
import moe.boundless.feature.series.seriesFeatureModule
import moe.boundless.feature.settings.notifications.NoNotificationsPlatform
import moe.boundless.feature.settings.notifications.NotificationsPlatform
import moe.boundless.feature.settings.settingsFeatureModule
import moe.boundless.feature.settings.storage.StorageProbe
import moe.boundless.feature.shell.shellFeatureModule
import moe.boundless.feature.social.socialFeatureModule
import moe.boundless.feature.sources.sourcesFeatureModule
import moe.boundless.feature.tracking.trackingFeatureModule
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSBundle

/** What the app says about itself: its version from the bundle, and the user agent every request carries. */
internal object IosBuild {
    val version: String
        get() = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0.0.0"

    val userAgent: String get() = "Inkstone/$version (iPhone)"
}

/**
 * The modules of the app in the order the Android and desktop apps list them: the core, the data layer, then the screens. The
 * engine's Apple modules already give the real database, Keychain, preferences folder and JavaScriptCore, so only the pieces with
 * no shared default come last.
 */
internal fun iosModules(): List<Module> =
    listOf(
        commonModule,
        diagnosticsModule,
        module { single(UserAgentQualifier) { IosBuild.userAgent } },
        jsModule,
        securityModule,
        webViewHostModule,
        iosWebModule,
        networkModule,
        databaseModule,
        preferencesModule,
        tracingModule,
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
        searchFeatureModule,
        shellFeatureModule,
        settingsFeatureModule,
        backupDataModule,
        backupFeatureModule,
        downloadsDataModule,
        downloadsFeatureModule,
        trackingDataModule,
        trackingFeatureModule,
        securityFeatureModule,
        socialFeatureModule,
        module {
            single { DownloadsRoot(IosPaths.downloads) }
            single { LocalFilesRoot(IosPaths.imports) }
            single { BackupDirectories(cache = IosPaths.scratch / "backup", snapshots = IosPaths.backups) }
            single<BackupCipher> { AppleBackupCipher() }
            single<PageFetcher> { IosPageFetcher(get()) }
            single<StorageProbe> { IosStorageProbe() }
            single<FolderBackend> { IosFolderBackend() }
            single<DeviceAuth> { IosDeviceAuth() }
            single<NotificationsPlatform> { NoNotificationsPlatform }
            single { IosImageLoader(resolver = get(), gateway = get(), client = get()) }
        },
        iosPlatformModule,
    )

/** Starts the object graph once, before the first screen. */
internal object IosGraph {
    private var started = false

    fun start() {
        if (started) return
        started = true
        startKoin { modules(iosModules()) }
        IosStartup.start()
    }
}
