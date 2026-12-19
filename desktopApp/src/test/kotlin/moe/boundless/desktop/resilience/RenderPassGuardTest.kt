package moe.boundless.desktop.resilience

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenderPassGuardTest {
    private val journal = mutableListOf<String>()
    private val notices = mutableListOf<String>()
    private var rebuilt = 0
    private var now = 5_000_000L

    private fun guard() =
        ErrorGuard(
            record = { journal += it },
            notice = { notices += it },
            rebuildWindow = { rebuilt++ },
            clock = { now },
        )

    private fun duringRender(message: String = "composition failed while drawing"): Throwable =
        IllegalStateException(message).apply {
            stackTrace = arrayOf(StackTraceElement("org.jetbrains.skiko.redrawer.Direct3DRedrawer", "update", "Direct3DRedrawer.kt", 49))
        }

    @Test
    fun `a failure in the render pass makes the window again with one notice and no other`() {
        val guard = guard()

        guard.report("the window", duringRender())

        assertEquals(1, rebuilt)
        assertEquals(listOf(ErrorGuard.REBUILT_NOTICE), notices)
        assertEquals(1, journal.size)
    }

    @Test
    fun `a failure outside the render pass keeps the window as it is`() {
        val guard = guard()

        guard.report("the window", IllegalStateException("a key handler failed"))

        assertEquals(0, rebuilt)
        assertEquals(listOf(ErrorGuard.NOTICE), notices)
        assertFalse(ErrorGuard.isRenderPassFailure(IllegalStateException("x")))
        assertTrue(ErrorGuard.isRenderPassFailure(RuntimeException("wrapped", duringRender())))
    }

    @Test
    fun `a window that fails as it opens is made again twice a minute and then left with a plain notice`() {
        val guard = guard()

        repeat(5) { guard.report("the window", duringRender("again $it")) }

        assertEquals(ErrorGuard.MAX_REBUILDS, rebuilt)
        assertEquals(ErrorGuard.FROZEN_NOTICE, notices.last())

        now += ErrorGuard.REBUILD_WINDOW_MILLIS + 1
        guard.report("the window", duringRender("later"))
        assertEquals(ErrorGuard.MAX_REBUILDS + 1, rebuilt)
    }

    @Test
    fun `the Windows build file gives the jvm a crash file beside the launcher with forward slashes and no dump`() {
        val build = File("build.gradle.kts").takeIf { it.exists() } ?: File("desktopApp/build.gradle.kts")
        val option = build.readLines().filter { it.contains("jvmArgs") && it.contains("ErrorFile") }.joinToString()

        // jpackage drops a backslash of a Java option, so the generated config once read $ROOTDIRlogshs_err_%p.log.
        assertTrue("-XX:ErrorFile=\\\$ROOTDIR/hs_err_%p.log" in option, "the jpackage options name the crash file: $option")
        assertTrue("-XX:-HeapDumpOnOutOfMemoryError" in option)
        assertFalse("%LOCALAPPDATA%" in option, "the launcher does not expand it")
        assertFalse("\\\\" in option, "no backslash survives jpackage")
    }
}
