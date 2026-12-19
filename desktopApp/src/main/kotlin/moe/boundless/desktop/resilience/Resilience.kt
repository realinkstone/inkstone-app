package moe.boundless.desktop.resilience

import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.BrowserLocator
import moe.boundless.desktop.platform.DesktopPaths
import java.io.File
import java.nio.file.Path

/** What the app learned about its own start: how it will draw, how the last run ended, and where the diagnostics are written. */
internal class ResilienceSession(
    val decision: RenderDecision,
    val previous: PreviousRun,
    val settings: RenderSettingStore,
    val diagnostics: StartupDiagnostics,
    val journalFile: Path,
)

/**
 * The start up of the safety net, in the order it must happen: the marker of the last run is read, the rendering is decided and
 * handed to Skiko before any window exists, the crash files are tidied, and the diagnostics are written. It is called once, by the
 * first instance of the app, before the object graph is built.
 */
internal object Resilience {
    /** Notices raised before the window exists, or by a thread that has none. The window attaches its notice host. */
    val notices = NoticeRelay()

    /** The session of this run, for the pages that show or change it. Null until [begin] ran, as in a test. */
    @Volatile
    var current: ResilienceSession? = null
        private set

    const val COMPATIBILITY_NOTICE =
        "Inkstone closed unexpectedly last time, so it now draws in compatibility mode."

    private val RUNTIME_FILES = listOf("vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll")

    fun begin(
        args: List<String>,
        paths: DesktopPaths,
        env: Map<String, String> = System.getenv(),
        properties: java.util.Properties = System.getProperties(),
        queryMachine: Boolean = true,
    ): ResilienceSession {
        val settings = RenderSettingStore(paths.dataDirectory.resolve(SETTING_FILE))
        val setting = settings.read()
        val marker = CrashMarker(paths.dataDirectory.resolve(MARKER_FILE), bootedAt = BootTime::lastBoot, startedAt = CrashMarker::startOf)
        val previous = marker.also { it.endOnShutdown() }.begin(DesktopBuild.VERSION)
        val decision = RenderMode.decide(args, env, setting, previous.diedUnexpectedly)
        RenderMode.apply(decision, properties)
        val kept = RenderMode.afterStart(decision, setting, previous.diedUnexpectedly)
        if (kept != setting) settings.write(kept)
        if (decision.reason == RenderReason.AfterCrash && previous.diedUnexpectedly) notices.post(COMPATIBILITY_NOTICE)

        CrashFiles.launcherFolder(properties)?.let { CrashFiles.gather(it, paths.logsDirectory) }
        CrashFiles.prune(paths.logsDirectory)
        val journalFile = paths.logsDirectory.resolve(JOURNAL_FILE)
        val facts =
            RunFacts(
                version = DesktopBuild.VERSION,
                build = DesktopBuild.NUMBER,
                osName = properties.getProperty("os.name").orEmpty(),
                osVersion = properties.getProperty("os.version").orEmpty(),
                arch = properties.getProperty("os.arch").orEmpty(),
                java = "${properties.getProperty(
                    "java.version",
                )} (${properties.getProperty("java.vendor")}), ${properties.getProperty("java.vm.name")}",
                renderRequested = requestedApi(),
                decision = decision,
                previous = previous,
                dataFolder = paths.dataDirectory.toString(),
                vcRuntime = runtimeFiles(env),
                browser = runCatching { BrowserLocator().find() }.getOrNull(),
                crashFiles = CrashFiles.list(paths.logsDirectory).map { it.fileName.toString() },
            )
        val diagnostics = StartupDiagnostics(paths.logsDirectory.resolve(STARTUP_FILE), facts)
        diagnostics.write()
        if (queryMachine) diagnostics.queryInBackground()
        return ResilienceSession(decision, previous, settings, diagnostics, journalFile).also { current = it }
    }

    /** What Skiko will use, as it reads its own environment and properties. It names the request, not the final choice after a fallback. */
    fun requestedApi(): String = runCatching { org.jetbrains.skiko.SkikoProperties.renderApi.name }.getOrDefault("unknown")

    private fun runtimeFiles(env: Map<String, String>): Map<String, Boolean> {
        val system32 = File(env["SystemRoot"] ?: env["windir"] ?: "C:\\Windows", "System32")
        return RUNTIME_FILES.associateWith { File(system32, it).isFile }
    }

    /** Keeps the person's choice from the Advanced page. Automatic also clears the fallback a crash turned on. */
    fun choose(
        session: ResilienceSession,
        preference: RenderPreference,
    ): Boolean = session.settings.write(RenderSetting(preference, afterCrash = false))

    /** Whether the Advanced page shows Automatic as chosen. */
    fun chosen(settings: RenderSettingStore): RenderPreference = settings.read().preference

    /** The text the Copy diagnostics row copies. */
    fun clipboardText(session: ResilienceSession): String =
        StartupReport.forClipboard(session.diagnostics.text(), StartupReport.journalTail(session.journalFile))

    const val SETTING_FILE = "render.properties"
    const val MARKER_FILE = "running.marker"
    const val STARTUP_FILE = "startup.txt"
    const val JOURNAL_FILE = "error_log.jsonl"
}
