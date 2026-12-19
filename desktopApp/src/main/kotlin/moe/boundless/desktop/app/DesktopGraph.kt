package moe.boundless.desktop.app

import app.cash.sqldelight.db.SqlDriver
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.createFileDriver
import moe.boundless.core.database.databaseModule
import moe.boundless.core.diagnostics.ReportHeader
import moe.boundless.core.diagnostics.diagnosticsModule
import moe.boundless.core.diagnostics.fileDiagnosticsModule
import moe.boundless.core.images.imagesModule
import moe.boundless.core.js.jsModule
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.network.networkModule
import moe.boundless.core.preferences.filePreferencesModule
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.preferences.reader.readerPreferencesModule
import moe.boundless.core.security.SecretStore
import moe.boundless.core.security.desktopSecretStore
import moe.boundless.core.security.securityModule
import moe.boundless.core.tracing.tracingModule
import moe.boundless.core.webview.webViewHostModule
import moe.boundless.data.backup.backupDataModule
import moe.boundless.data.content.contentModule
import moe.boundless.data.downloads.DownloadsRoot
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.downloads.downloadsDataModule
import moe.boundless.data.library.libraryModule
import moe.boundless.data.reader.readerDataModule
import moe.boundless.data.sources.sourcesDataModule
import moe.boundless.data.tracking.trackingDataModule
import moe.boundless.desktop.downloads.JavaPageFetcher
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.platform.MacDeviceAuth
import moe.boundless.desktop.platform.WindowsDeviceAuth
import moe.boundless.desktop.platform.WindowsNotifications
import moe.boundless.desktop.platform.discord.discordPlatformModule
import moe.boundless.desktop.reader.readerPlatformModule
import moe.boundless.desktop.webview.DesktopBrowser
import moe.boundless.feature.backup.backupFeatureModule
import moe.boundless.feature.browse.browseFeatureModule
import moe.boundless.feature.downloads.downloadsFeatureModule
import moe.boundless.feature.history.historyFeatureModule
import moe.boundless.feature.library.libraryFeatureModule
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.feature.search.searchFeatureModule
import moe.boundless.feature.security.DeviceAuth
import moe.boundless.feature.security.securityFeatureModule
import moe.boundless.feature.series.seriesFeatureModule
import moe.boundless.feature.settings.notifications.NotificationsPlatform
import moe.boundless.feature.settings.settingsFeatureModule
import moe.boundless.feature.shell.shellFeatureModule
import moe.boundless.feature.social.socialFeatureModule
import moe.boundless.feature.sources.sourcesFeatureModule
import moe.boundless.feature.tracking.trackingFeatureModule
import okio.Path.Companion.toPath
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.util.Properties

/** What the build says about itself, read from `build-info.properties`, which the build writes from `appVersion` and `appBuild`. */
internal object DesktopBuild {
    private val info: Properties =
        Properties().apply {
            DesktopBuild::class.java.getResourceAsStream("/build-info.properties")?.use { load(it) }
        }

    val VERSION: String = info.getProperty("version", "0.0.0")
    val NUMBER: Int = info.getProperty("build")?.toIntOrNull() ?: 0

    /** The `CFBundleVersion` of the Mac app, which Sparkle's appcast and the Mac update check compare. */
    val MAC_BUILD: String = info.getProperty("macBuild", NUMBER.toString())

    /** The Chromium of the optional browser component (`WebViewPackage`), written by the build from the one it packs. */
    val WEBVIEW: String = info.getProperty("webview", "152.0.7977.83")

    /** The user agent every request and every source carries. */
    val USER_AGENT: String = "Inkstone/$VERSION (Windows)"
}

/**
 * The modules of the desktop app in the order of the design: the core, the data layer, then the screens, as the Android app lists
 * them. The JVM platform modules inside them are made for tests (a database in memory, the temporary folder, a secret in memory),
 * so the last modules replace exactly those bindings with the ones of a real install: the database file, the preferences and logs
 * folders and the secret store. The web view host is not a module, because it needs the graph itself: [startDesktopGraph] installs
 * it in the registry once the graph is up.
 */
internal fun desktopModules(
    paths: DesktopPaths,
    secrets: SecretStore,
    reportHeader: ReportHeader,
): List<Module> =
    listOf(
        commonModule,
        // Right after the common module: it replaces the silent error log that module binds.
        diagnosticsModule,
        module { single(UserAgentQualifier) { DesktopBuild.USER_AGENT } },
        jsModule,
        securityModule,
        webViewHostModule,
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
        readerPlatformModule(paths),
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
        // After the shell, reader and security modules, so the wire, the cover check, the reader's presence and the Source Safety offer
        // replace their quiet defaults, as the Mac lists appleDiscordModule.
        discordPlatformModule(),
        // Last, so each replaces the JVM test binding of the module that came before it.
        filePreferencesModule(paths.preferencesDirectory.toString()),
        fileDiagnosticsModule(paths.logsDirectory.toString(), reportHeader),
        module {
            single<SqlDriver> { createFileDriver(paths.databaseFile.toString()) }
            single<SecretStore> { secrets }
            single { DownloadsRoot(paths.downloadsDirectory.toString().toPath()) }
            single<PageFetcher> { JavaPageFetcher() }
            single<DeviceAuth> {
                if (HostOs.current ==
                    HostOs.MacOs
                ) {
                    MacDeviceAuth()
                } else {
                    WindowsDeviceAuth(remembered = paths.dataDirectory.resolve("windows-hello.txt"))
                }
            }
            single<NotificationsPlatform> { WindowsNotifications() }
        },
        dataPlatformModule(paths),
    ) + communityFixtureModules()

/** Starts the object graph over the folders of [paths]. The folders are made first, so no module has to. */
internal fun startDesktopGraph(
    paths: DesktopPaths,
    reportHeader: ReportHeader,
): Koin {
    listOf(paths.dataDirectory, paths.preferencesDirectory, paths.logsDirectory, paths.cacheDirectory, paths.downloadsDirectory)
        .forEach { Files.createDirectories(it) }
    val secrets = desktopSecretStore(paths.dataDirectory)
    val koin = koinApplication { modules(desktopModules(paths, secrets, reportHeader)) }.koin
    DesktopBrowser.install(koin, paths)
    return koin
}

/** The lines at the top of an error report: the app and its build, the OS, the runtime and the processor. */
internal fun desktopReportHeader(): ReportHeader =
    ReportHeader {
        listOf(
            "App: Inkstone ${DesktopBuild.VERSION} (${DesktopBuild.NUMBER}) for Windows",
            "OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} ${System.getProperty("os.arch")}",
            "Java: ${System.getProperty("java.vendor")} ${System.getProperty("java.version")}",
        )
    }

/**
 * The Community repositories in memory, for a run that has no server. Loaded by name from the test classpath, and only when the
 * system property `boundless.community.fixtures` is set, so a shipped build has no way to turn it on.
 */
private fun communityFixtureModules(): List<Module> {
    if (System.getProperty("boundless.community.fixtures") == null) return emptyList()
    return runCatching {
        listOf(Class.forName("moe.boundless.desktop.debug.CommunityFixtures").getMethod("module").invoke(null) as Module)
    }.getOrDefault(emptyList())
}
