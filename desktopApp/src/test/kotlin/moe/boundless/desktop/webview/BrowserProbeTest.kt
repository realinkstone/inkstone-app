package moe.boundless.desktop.webview

import moe.boundless.desktop.platform.HostOs
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteIfExists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Runs [BrowserProbe] in a process of its own: the real browser against a local site, through the whole `WebViewHost` contract. It
 * opens real windows and takes the keyboard focus of the machine, so it runs only when asked, with the environment variable
 * `BOUNDLESS_BROWSER_PROBE=1`, and then needs a Windows machine with a desktop. The first test drives the Edge or Chrome of the PC;
 * the second drives the optional Chromium component and runs only when the build was given its files (the probe run unpacks them).
 * The deterministic tests of the runs (`CheckRunTest`, `ScriptRunTest`, `PageRunTest`) and the browser step of the smoke test run on
 * every build. The report of each run is kept in `build/browser-probe-<mode>.txt`.
 */
class BrowserProbeTest {
    @Test
    fun `the Edge or Chrome of the PC follows the web view contract against a local site`() {
        if (!enabled()) return
        run("system", emptyList())
    }

    @Test
    fun `the optional Chromium component follows the web view contract against a local site`() {
        if (!enabled()) return
        val folder = System.getProperty(BrowserBundle.DIRECTORY_PROPERTY)
        if (folder == null || BrowserBundle.open(Path.of(folder)) == null) {
            println("The component probe was skipped: this build has no component files for this machine.")
            return
        }
        run("component", listOf(folder))
    }

    private fun enabled(): Boolean {
        if (System.getenv(ENABLE) != "1") {
            println("The browser probe was skipped: it runs only with $ENABLE=1.")
            return false
        }
        if (HostOs.current != HostOs.Windows) {
            println("The browser probe was skipped: it needs a Windows machine.")
            return false
        }
        return true
    }

    private fun run(
        mode: String,
        extra: List<String>,
    ) {
        val java = Path.of(System.getProperty("java.home"), "bin", "java.exe")
        // The class path of a test run is too long for a command line, so it goes in a file the launcher reads.
        val arguments = Files.createTempFile("boundless-probe", ".args")
        try {
            val classPath = System.getProperty("java.class.path").replace('\\', '/')
            Files.writeString(arguments, "-cp\n\"$classPath\"\n")
            val command = listOf(java.toString(), "@$arguments", "-Djava.awt.headless=false", BrowserProbe::class.java.name, mode) + extra
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val output = StringBuilder()
            val reader = Thread { process.inputStream.bufferedReader().forEachLine { output.appendLine(it) } }.apply { isDaemon = true }
            reader.start()
            val finished = process.waitFor(PROBE_MINUTES, TimeUnit.MINUTES)
            if (!finished) process.destroyForcibly().waitFor()
            reader.join(JOIN_MILLIS)
            val report = output.toString()
            runCatching { Files.writeString(Path.of("build", "browser-probe-$mode.txt"), report) }
            println(report)
            val code = process.exitValue()
            if (code == BrowserProbe.NO_DISPLAY || code == BrowserProbe.NO_BROWSER) {
                println("The browser probe was skipped: this machine has no desktop or no browser to drive.")
                return
            }
            assertTrue(finished, "the browser probe did not finish:\n$report")
            assertEquals(0, code, "the browser probe failed:\n$report")
            assertTrue(report.contains("ALL PASSED"), report)
        } finally {
            arguments.deleteIfExists()
        }
    }

    private companion object {
        const val ENABLE = "BOUNDLESS_BROWSER_PROBE"
        const val PROBE_MINUTES = 5L
        const val JOIN_MILLIS = 5_000L
    }
}
