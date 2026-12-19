package moe.boundless.desktop.platform

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** The values of the per user Run key, which Windows reads at sign in. A fake stands in for it in tests. */
internal interface RunRegistry {
    fun read(name: String): String?

    fun write(
        name: String,
        value: String,
    )

    fun delete(name: String)
}

/** `HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Run`: no administrator needed, and only this user is affected. */
internal class WindowsRunRegistry : RunRegistry {
    override fun read(name: String): String? =
        runCatching {
            if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, name)) {
                Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, name)
            } else {
                null
            }
        }.getOrNull()

    override fun write(
        name: String,
        value: String,
    ) {
        Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, name, value)
    }

    override fun delete(name: String) {
        runCatching {
            if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, name)) {
                Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, name)
            }
        }
    }

    private companion object {
        const val RUN_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    }
}

/**
 * Start Boundless when the user signs in to Windows. It writes one value in the per user Run key that names the installed
 * launcher, with `--minimized` so the window waits in the taskbar. A copy that runs from the sources has no launcher, so there
 * the option is not [available] and the page says why.
 */
internal class StartWithWindows(
    private val registry: RunRegistry,
    private val launcher: Path?,
) {
    /** Whether this copy is the installed app, which is the only one that can name itself to Windows. */
    val available: Boolean get() = launcher != null

    /** Whether Windows starts the app at sign in. */
    fun isOn(): Boolean {
        val file = launcher ?: return false
        return registry.read(VALUE_NAME)?.contains(file.toString(), ignoreCase = true) == true
    }

    /** Turns the start at sign in on or off. False when this copy cannot do it or the registry refused. */
    fun set(on: Boolean): Boolean {
        val file = launcher ?: return false
        return runCatching {
            if (on) registry.write(VALUE_NAME, "\"$file\" $MINIMIZED_FLAG") else registry.delete(VALUE_NAME)
        }.isSuccess
    }

    /**
     * The install was renamed from Boundless.exe to Reader.exe, so a sign in entry written by the old one names a launcher that is gone.
     * Points it at this launcher. Only an entry whose file no longer exists is changed; one for another live install is left alone.
     */
    fun repointStale() {
        val file = launcher ?: return
        val current = registry.read(VALUE_NAME) ?: return
        if (current.contains(file.toString(), ignoreCase = true)) return
        val old = current.trim().removePrefix("\"").substringBefore('"')
        if (old.isBlank() || runCatching { Files.exists(Paths.get(old)) }.getOrDefault(true)) return
        runCatching { registry.write(VALUE_NAME, "\"$file\" $MINIMIZED_FLAG") }
    }

    companion object {
        const val VALUE_NAME = "Inkstone"

        /** The argument that starts the app minimized. */
        const val MINIMIZED_FLAG = "--minimized"

        /** The launcher of the installed app, which `jpackage` names in `jpackage.app-path`. Null when running from the sources. */
        fun installedLauncher(): Path? =
            System
                .getProperty("jpackage.app-path")
                ?.takeIf { it.isNotBlank() }
                ?.let(Paths::get)
                ?.takeIf { Files.isRegularFile(it) }

        /** The real registry on Windows and the launcher of this install. */
        fun current(): StartWithWindows =
            StartWithWindows(WindowsRunRegistry(), installedLauncher().takeIf { HostOs.current == HostOs.Windows })
    }
}
