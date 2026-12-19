package moe.boundless.desktop.platform

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HumanCheckTest {
    @Test
    fun `edge comes before chrome and an override comes before both`() {
        val env =
            mapOf(
                "ProgramFiles(x86)" to "C:\\Program Files (x86)",
                "ProgramFiles" to "C:\\Program Files",
                "LOCALAPPDATA" to "C:\\Users\\reader\\AppData\\Local",
                "BOUNDLESS_BROWSER" to "D:\\Portable\\chrome.exe",
            )
        val candidates = BrowserLocator(env, exists = { false }, registered = { null }, host = HostOs.Windows).candidates()

        assertEquals("D:\\Portable\\chrome.exe", candidates.first())
        val edge = candidates.indexOfFirst { it.endsWith("msedge.exe") }
        val chrome = candidates.indexOfFirst { it.endsWith("chrome.exe") && !it.startsWith("D:") }
        assertTrue(edge in 1 until chrome, "edge $edge chrome $chrome")
    }

    @Test
    fun `the program Windows registers is tried before the usual folders`() {
        val locator =
            BrowserLocator(
                emptyMap(),
                exists = { it == "E:\\Edge\\msedge.exe" },
                registered = { if (it == "msedge.exe") "E:\\Edge\\msedge.exe" else null },
                host = HostOs.Windows,
            )

        assertEquals("E:\\Edge\\msedge.exe", locator.find())
    }

    @Test
    fun `no browser is no browser`() {
        val locator = BrowserLocator(emptyMap(), exists = { false }, registered = { null }, host = HostOs.Windows)

        assertNull(locator.find())
    }

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    @Test
    fun `without a browser the check fails at once and says so`() =
        runBlocking {
            val scratch: Path = Files.createTempDirectory("boundless-check-test")
            try {
                val locator = BrowserLocator(emptyMap(), exists = { false }, registered = { null }, host = HostOs.Windows)

                val result = ChromiumHumanCheck(scratch, locator).solve(HumanCheckRequest(dark = true))

                assertEquals(HumanCheckResult.Failed(HumanCheckFailure.NoBrowser), result)
            } finally {
                scratch.deleteRecursively()
            }
        }

    @Test
    fun `every installed browser is listed once, so the next can be tried`() {
        val locator =
            BrowserLocator(
                mapOf("ProgramFiles" to "C:\\Program Files"),
                exists = { it.startsWith("C:\\Program Files\\") },
                registered = { if (it == "msedge.exe") "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe" else null },
                host = HostOs.Windows,
            )

        assertEquals(listOf("msedge.exe", "chrome.exe"), locator.installed().map { it.substringAfterLast('\\') })
    }

    @Test
    fun `the browser opens a window of its own with a profile that is thrown away and a port on the loopback`() {
        val command = ChromiumHumanCheck.command("C:\\Edge\\msedge.exe", Path.of("C:\\Temp\\check-1"))

        assertEquals("C:\\Edge\\msedge.exe", command.first())
        assertContains(command, "--user-data-dir=C:\\Temp\\check-1")
        assertContains(command, "--remote-debugging-port=0")
        assertContains(command, "--remote-debugging-address=127.0.0.1")
        assertContains(command, "--app=https://boundless.moe/robots.txt")
    }

    @Test
    fun `the page asks for the checkbox of the registered site key in the theme of the app`() {
        val dark = HumanCheckPage.script(dark = true)
        val light = HumanCheckPage.script(dark = false)

        assertContains(dark, HumanCheckPage.SITE_KEY)
        assertContains(dark, "theme: 'dark'")
        assertContains(light, "theme: 'light'")
        assertContains(dark, "https://js.hcaptcha.com/1/api.js?render=explicit")
    }

    @Test
    fun `what the page reports is read into waiting, a token or an error`() {
        assertEquals(PageAnswer.Waiting, HumanCheckPage.read("""{"state":"waiting"}"""))
        assertEquals(PageAnswer.Token("P1_abc"), HumanCheckPage.read("""{"state":"token","token":"P1_abc"}"""))
        assertEquals(PageAnswer.Error, HumanCheckPage.read("""{"state":"token","token":""}"""))
        assertEquals(PageAnswer.Error, HumanCheckPage.read("""{"state":"error","message":"x"}"""))
        assertEquals(PageAnswer.Error, HumanCheckPage.read("not json"))
    }

    @Test
    fun `the pages of a browser are the page targets with a socket`() {
        val text =
            """[{"type":"page","url":"https://boundless.moe/robots.txt","webSocketDebuggerUrl":"ws://127.0.0.1:9/devtools/page/A"},
              {"type":"service_worker","url":"x","webSocketDebuggerUrl":"ws://127.0.0.1:9/devtools/page/B"},
              {"type":"page","url":"y"}]"""

        val pages = DevToolsDiscovery.pagesOf(text)

        assertEquals(1, pages.size)
        assertEquals("ws://127.0.0.1:9/devtools/page/A", pages.single().socketUrl)
        assertTrue(DevToolsDiscovery.pagesOf("garbage").isEmpty())
    }

    @Test
    fun `an answer is told from an event by its number`() {
        val answer = DevToolsSession.answerOf("""{"id":3,"result":{"result":{"value":"ok"}}}""")
        assertIs<Pair<Int, *>>(answer)
        assertEquals(3, answer.first)
        assertNull(DevToolsSession.answerOf("""{"method":"Page.loadEventFired","params":{}}"""))
    }
}
