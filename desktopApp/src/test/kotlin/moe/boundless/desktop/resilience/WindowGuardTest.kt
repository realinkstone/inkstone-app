package moe.boundless.desktop.resilience

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Runs [WindowGuardProbe] in a process of its own: a real window whose click handler throws and whose composition throws must stay
 * open, with no close request, and both failures must be in the error journal. A machine with no desktop skips it.
 */
class WindowGuardTest {
    @Test
    fun `a click handler and a composition that throw leave the window open and are written to the journal`() {
        val directory = Files.createTempDirectory("window-guard")
        val journal = directory.resolve("error_log.jsonl")
        // The class path of a test run is too long for a command line, so it goes in a file the launcher reads.
        val arguments = directory.resolve("probe.args")
        Files.writeString(arguments, "-cp\n\"${System.getProperty("java.class.path").replace('\\', '/')}\"\n")
        val java = Path.of(System.getProperty("java.home"), "bin", "java")
        val process =
            ProcessBuilder(
                java.toString(),
                "@$arguments",
                "-Djava.awt.headless=false",
                WindowGuardProbe::class.java.name,
                journal.toString(),
            ).redirectErrorStream(true)
                .start()
        val output = StringBuilder()
        val reader = Thread { process.inputStream.bufferedReader().forEachLine { output.appendLine(it) } }.apply { isDaemon = true }
        reader.start()
        val finished = process.waitFor(PROBE_SECONDS, TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly().waitFor()
        reader.join(JOIN_MILLIS)
        val report = output.toString()
        if (finished && process.exitValue() == WindowGuardProbe.NO_DISPLAY) {
            println("The window guard probe was skipped: this machine has no desktop to open a window on.")
            return
        }

        assertTrue(finished, "the probe did not finish:\n$report")
        assertEquals(0, process.exitValue(), report)
        val seen = report.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        assertEquals("true", seen["REACHED"], "the window lived to the end of the drill:\n$report")
        assertEquals("true", seen["SHOWING_AFTER_CLICK"], "still showing after the click handler threw:\n$report")
        assertEquals("true", seen["WINDOW_AFTER_COMPOSITION"], "a window is showing after the composition threw:\n$report")
        assertEquals("true", seen["NEW_WINDOW_TOOK_CLICK"], "the new window handles clicks again:\n$report")
        assertEquals("0", seen["CLOSE_REQUESTS"], "nothing asked the window to close:\n$report")
        assertEquals("true", seen["NOTICED"], "the person got the quiet notice:\n$report")
        assertEquals("true", seen["JOURNAL_CLICK"], "the click handler failure is in the journal:\n$report")
        assertEquals("true", seen["JOURNAL_COMPOSITION"], "the composition failure is in the journal:\n$report")
    }

    private companion object {
        const val PROBE_SECONDS = 90L
        const val JOIN_MILLIS = 5_000L
    }
}
