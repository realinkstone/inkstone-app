package moe.boundless.desktop.platform

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

/**
 * Finds a Chromium browser to show the human check in: Microsoft Edge, which every Windows 10 and 11 install has, then Google
 * Chrome. Both take the same command line and speak the same DevTools protocol, so the check does not care which one it gets.
 */
internal class BrowserLocator(
    private val env: Map<String, String> = System.getenv(),
    private val exists: (String) -> Boolean = { File(it).isFile },
    private val registered: (String) -> String? = ::appPathOf,
    private val host: HostOs = HostOs.current,
) {
    /** The first browser that is installed, or null. `BOUNDLESS_BROWSER` names one by path and wins, for a machine with neither. */
    fun find(): String? = installed().firstOrNull()

    /** Every browser that is installed, the most wanted first, for when one of them will not start. */
    fun installed(): List<String> = candidates().filter(exists).distinct()

    /** Every place a browser may be, the most wanted first. */
    fun candidates(): List<String> =
        buildList {
            env["BOUNDLESS_BROWSER"]?.takeIf { it.isNotBlank() }?.let(::add)
            when (host) {
                HostOs.Windows -> {
                    windows()
                }

                HostOs.MacOs -> {
                    add("/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge")
                    add("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome")
                }

                HostOs.Linux -> {
                    listOf(
                        "/usr/bin/microsoft-edge",
                        "/usr/bin/google-chrome",
                        "/usr/bin/chromium",
                        "/usr/bin/chromium-browser",
                    ).forEach(::add)
                }
            }
        }

    private fun MutableList<String>.windows() {
        registered("msedge.exe")?.let(::add)
        for (variable in listOf("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA")) {
            env[variable]?.takeIf { it.isNotBlank() }?.let { add("$it\\Microsoft\\Edge\\Application\\msedge.exe") }
        }
        registered("chrome.exe")?.let(::add)
        for (variable in listOf("ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA")) {
            env[variable]?.takeIf { it.isNotBlank() }?.let { add("$it\\Google\\Chrome\\Application\\chrome.exe") }
        }
    }

    private companion object {
        /** The path Windows registers a program under, which an installer writes whatever folder it chose. */
        fun appPathOf(program: String): String? {
            val key = "SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\$program"
            for (root in listOf(WinReg.HKEY_LOCAL_MACHINE, WinReg.HKEY_CURRENT_USER)) {
                try {
                    if (Advapi32Util.registryKeyExists(root, key)) {
                        Advapi32Util
                            .registryGetStringValue(root, key, "")
                            ?.trim('"')
                            ?.takeIf { it.isNotBlank() }
                            ?.let { return it }
                    }
                } catch (e: RuntimeException) {
                    continue
                }
            }
            return null
        }
    }
}
