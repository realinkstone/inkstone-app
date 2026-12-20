package moe.boundless.desktop.update

import app.inkstone.ui.app.update.AppUpdater
import app.inkstone.ui.app.update.AppUpdates
import app.inkstone.ui.app.update.UpdateTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.platform.MacAppSwap
import moe.boundless.desktop.platform.WindowCommands
import moe.boundless.feature.settings.updates.UpdateCenter
import org.koin.core.Koin
import java.nio.file.Path

/** The one updater of the desktop app, started with the window and read by the Inkstone screens. */
internal object DesktopAppUpdates {
    @Volatile
    var current: AppUpdates? = null
        private set

    @Volatile
    private var started = false

    /**
     * Starts the quiet checks once per process. Nothing starts for a run from the sources, or where there is no release file for
     * this computer to install.
     */
    @Synchronized
    fun start(
        koin: Koin,
        paths: DesktopPaths,
        commands: WindowCommands,
    ) {
        if (started) return
        started = true
        val handOff = handOff(HostOs.current, commands::quitApp) ?: return
        val target = target(HostOs.current, System.getProperty("os.arch").orEmpty()) ?: return
        val platform = DesktopUpdatePlatform(paths.cacheDirectory.resolve("app-update"), target, handOff, DesktopBuild.USER_AGENT)
        val center = koin.get<UpdateCenter>()
        val updater =
            AppUpdater(
                currentVersion = DesktopBuild.VERSION,
                platform = platform,
                releases = center::check,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )
        updater.start()
        current = updater
    }

    /** The release file this computer takes, by its system and processor. Null where Inkstone publishes none. */
    fun target(
        os: HostOs,
        arch: String,
    ): UpdateTarget? {
        val lower = arch.lowercase()
        val arm = lower == "aarch64" || lower == "arm64"
        val x64 = lower == "amd64" || lower == "x86_64"
        return when (os) {
            HostOs.Windows -> {
                UpdateTarget.Windows.takeIf { x64 || arm }
            }

            HostOs.MacOs -> {
                UpdateTarget.Mac(appleSilicon = arm)
            }

            HostOs.Linux -> {
                if (x64) {
                    UpdateTarget.Linux("amd64")
                } else if (arm) {
                    UpdateTarget.Linux("arm64")
                } else {
                    null
                }
            }
        }
    }

    // How this install takes an update: the installed Windows app, the Mac bundle, or the Debian package under /opt.
    private fun handOff(
        os: HostOs,
        quit: () -> Unit,
    ): UpdateHandOff? {
        val launcher = InstalledApp.launcher()
        return when (os) {
            HostOs.Windows -> launcher?.let { WindowsHandOff(it, quit) }
            HostOs.MacOs -> MacAppSwap.currentBundle()?.let { MacHandOff(it, quit) }
            HostOs.Linux -> launcher?.takeIf { isDebInstall(it) }?.let { LinuxHandOff() }
        }
    }

    /** Whether [launcher] is the one the Debian package installs under /opt. */
    fun isDebInstall(launcher: Path): Boolean = launcher.toAbsolutePath().normalize().startsWith("/opt")
}
