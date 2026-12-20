package moe.boundless.desktop.webview

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.desktop.platform.BrowserLocator
import moe.boundless.desktop.platform.HostOs
import java.nio.file.Paths
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The parts of the Edge and Chrome driver that need no browser: what is read from the socket, the cookies, the agent, the command line. */
class ChromiumHostTest {
    @Test
    fun `an answer to a command carries its number and its result, or the reason it was refused`() {
        val ok = assertIs<CdpMessage.Reply>(CdpMessage.parse("""{"id":7,"result":{"targetId":"T1"}}"""))
        assertEquals(7, ok.id)
        assertEquals("T1", ok.result["targetId"]!!.jsonPrimitive.content)
        assertNull(ok.error)

        val refused =
            assertIs<CdpMessage.Reply>(CdpMessage.parse("""{"id":8,"error":{"code":-32000,"message":"No target with given id"}}"""))
        assertEquals("No target with given id", refused.error)

        val bare = assertIs<CdpMessage.Reply>(CdpMessage.parse("""{"id":9,"result":{}}"""))
        assertTrue(bare.result.isEmpty())
    }

    @Test
    fun `an event names its method, its parameters and the session of the page it came from`() {
        val page =
            assertIs<CdpMessage.Event>(
                CdpMessage.parse("""{"method":"Page.loadEventFired","params":{"timestamp":1.5},"sessionId":"S9"}"""),
            )
        assertEquals("Page.loadEventFired", page.method)
        assertEquals("S9", page.session)

        val browser = assertIs<CdpMessage.Event>(CdpMessage.parse("""{"method":"Target.targetDestroyed","params":{"targetId":"T1"}}"""))
        assertEquals("", browser.session)
        assertEquals("T1", browser.params["targetId"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a line that is neither an answer nor an event is nothing`() {
        assertNull(CdpMessage.parse("not json"))
        assertNull(CdpMessage.parse("[1,2]"))
        assertNull(CdpMessage.parse("""{"hello":"world"}"""))
    }

    @Test
    fun `the agent is Chrome's reduced one, and the client hints say the same thing`() {
        assertEquals(
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36",
            ChromiumAgent.of(156),
        )
        val hints = ChromiumAgent.metadata(156)
        assertEquals("Windows", hints["platform"]!!.jsonPrimitive.content)
        assertFalse(hints["mobile"]!!.jsonPrimitive.boolean)
        val brands = hints["brands"]!!.jsonArray.map { it.jsonObject["brand"]!!.jsonPrimitive.content }
        assertContains(brands, "Chromium")
        assertContains(brands, "Google Chrome")
        assertFalse(brands.any { "Edge" in it || "Headless" in it }, "the hints must not give the browser away: $brands")
        assertEquals("156.0.0.0", hints["fullVersion"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the major version is the newest version folder beside the program`() {
        assertEquals(156, SystemBrowser.majorOf(listOf("156.0.4314.50", "Installer", "PlatformExperiencesHelper")))
        assertEquals(157, SystemBrowser.majorOf(listOf("156.0.4314.50", "157.0.1.2")))
        assertNull(SystemBrowser.majorOf(listOf("Installer", "SetupMetrics", "1.2.3")))
        assertNull(SystemBrowser.majorOf(emptyList()))
    }

    @Test
    fun `the system browser is the first the locator finds, named and numbered from its folder`() {
        val edge = Paths.get("Edge", "Application", "msedge.exe").toString()
        val locator =
            BrowserLocator(env = emptyMap(), exists = { it == edge }, registered = {
                if (it ==
                    "msedge.exe"
                ) {
                    edge
                } else {
                    null
                }
            }, host = HostOs.Windows)

        val found = assertNotNull(SystemBrowser.locate(locator, folders = { listOf("156.0.4314.50") }))

        assertEquals("Microsoft Edge", found.name)
        assertEquals(156, found.major)
        assertEquals(Paths.get(edge), found.executable)
        assertEquals(ChromiumAgent.of(156), found.userAgent)
    }

    @Test
    fun `a browser whose folder says no version takes the major of the component`() {
        val chrome = Paths.get("Chrome", "chrome.exe").toString()
        val locator =
            BrowserLocator(
                env = mapOf("BOUNDLESS_BROWSER" to chrome),
                exists = { it == chrome },
                registered = { null },
                host = HostOs.Windows,
            )

        val found = assertNotNull(SystemBrowser.locate(locator, folders = { emptyList() }))

        assertEquals("Google Chrome", found.name)
        assertEquals(SystemBrowser.FALLBACK_MAJOR, found.major)
    }

    @Test
    fun `a PC with neither browser has no system browser`() {
        val locator = BrowserLocator(env = emptyMap(), exists = { false }, registered = { null }, host = HostOs.Windows)

        assertNull(SystemBrowser.locate(locator, folders = { emptyList() }))
    }

    @Test
    fun `the background browser has no window, a DevTools port on the loopback only, and its own profile`() {
        val command = BrowserProcess.backgroundCommand(Paths.get("C:\\Edge\\msedge.exe"), Paths.get("C:\\data\\browser\\profile"))

        assertEquals("C:\\Edge\\msedge.exe", command.first())
        assertContains(command, "--headless=new")
        assertContains(command, "--remote-debugging-port=0")
        assertContains(command, "--remote-debugging-address=127.0.0.1")
        assertContains(command, "--user-data-dir=C:\\data\\browser\\profile")
        assertContains(command, "--disable-blink-features=AutomationControlled")
        assertContains(command, "--disable-background-timer-throttling")
        assertFalse(command.any { it.startsWith("--app=") })
        assertFalse(command.any { it.startsWith("--remote-debugging-pipe") })
    }

    @Test
    fun `the window of the reader is the browser's app mode at the place asked, with no headless flag`() {
        val command =
            BrowserProcess.windowCommand(
                Paths.get("C:\\Edge\\msedge.exe"),
                Paths.get("C:\\data\\browser\\window-1"),
                WindowBounds(x = 120, y = 150, width = 1000, height = 700),
            )

        // App mode on a tiny page of its own: Chrome ignores app mode for about:blank and opens a full window with tabs.
        assertTrue(command.any { it.startsWith("--app=data:text/html,") }, "the window opens in app mode on its own page")
        assertContains(command, "--window-position=120,150")
        assertContains(command, "--window-size=1000,700")
        assertContains(command, "--remote-debugging-address=127.0.0.1")
        assertFalse(command.any { it.startsWith("--headless") })
    }

    @Test
    fun `a window opens under its bar on the app's window, and inside the limits`() {
        val bounds = WindowPlacement.over(null)

        assertTrue(bounds.y >= PageBar.HEIGHT, "the bar needs the room above the window")
        assertTrue(bounds.width in 720..1400)
        assertTrue(bounds.height in 520..1000)
    }

    private fun cookie(
        name: String,
        domain: String,
        secure: Boolean = false,
        session: Boolean = false,
        expires: Double = 1_900_000_000.0,
        extra: Map<String, Boolean> = emptyMap(),
    ): JsonObject =
        JsonObject(
            buildMap {
                put("name", JsonPrimitive(name))
                put("value", JsonPrimitive("v-$name"))
                put("domain", JsonPrimitive(domain))
                put("path", JsonPrimitive("/"))
                put("secure", JsonPrimitive(secure))
                put("httpOnly", JsonPrimitive(true))
                put("session", JsonPrimitive(session))
                put("expires", JsonPrimitive(if (session) -1.0 else expires))
                put("sameSite", JsonPrimitive("Lax"))
                extra.forEach { (key, value) -> put(key, JsonPrimitive(value)) }
            },
        )

    @Test
    fun `a host cookie is set from an address and a domain cookie keeps its domain, so neither widens`() {
        val settable =
            CookieTransfer.settable(
                JsonArray(listOf(cookie("host", "example.com"), cookie("wide", ".example.com", secure = true))),
            )

        val host = settable[0].jsonObject
        assertEquals("http://example.com/", host["url"]!!.jsonPrimitive.content)
        assertNull(host["domain"], "a host cookie must not become a domain cookie")
        val wide = settable[1].jsonObject
        assertEquals("https://example.com/", wide["url"]!!.jsonPrimitive.content)
        assertEquals(".example.com", wide["domain"]!!.jsonPrimitive.content)
        assertTrue(wide["secure"]!!.jsonPrimitive.boolean)
        assertTrue(wide["httpOnly"]!!.jsonPrimitive.boolean)
        assertEquals("Lax", wide["sameSite"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a session cookie is set without an expiry, a persistent one keeps it`() {
        val settable = CookieTransfer.settable(JsonArray(listOf(cookie("s", "a.example", session = true), cookie("p", "a.example"))))

        assertNull(settable[0].jsonObject["expires"])
        assertEquals(
            1_900_000_000.0,
            settable[1]
                .jsonObject["expires"]!!
                .jsonPrimitive.content
                .toDouble(),
        )
    }

    @Test
    fun `a cookie in a partition, or without a name or domain, is left out`() {
        val partitioned = JsonObject(cookie("p", "a.example") + ("partitionKey" to JsonPrimitive("https://top.example")))
        val nameless = JsonObject(cookie("n", "a.example") - "name")
        val homeless = JsonObject(cookie("h", "a.example") - "domain")

        val settable = CookieTransfer.settable(JsonArray(listOf(partitioned, nameless, homeless, cookie("ok", "a.example"))))

        assertEquals(listOf("ok"), settable.map { it.jsonObject["name"]!!.jsonPrimitive.content })
    }

    @Test
    fun `a late page replays what it was asked, in the order it was asked, once its browser is there`() {
        val source = CompletableFuture<BrowserPages>()
        val fake = FakePages { _, _ -> Evaluation("ok") }
        val listener = RecordingListener()
        val page = LatePage(source, PageSpec(userAgent = null), listener)

        page.runAtDocumentStart("early") { }
        page.load("https://a.example/")
        page.setHint("wait")
        val answers = mutableListOf<String?>()
        page.evaluate("1") { answers += it.value }
        assertTrue(fake.pages.isEmpty(), "nothing is made before the browser is there")

        source.complete(fake)
        page.load("https://a.example/after")

        val made = fake.pages.single()
        assertEquals(listOf("documentStart", "load https://a.example/", "load https://a.example/after"), made.log)
        assertEquals("wait", made.hintShown)
        assertEquals(listOf<String?>("ok"), answers)
    }

    @Test
    fun `a late page whose browser could not be had fails once, and answers what it is asked with the reason`() {
        val source = CompletableFuture<BrowserPages>()
        val listener = RecordingListener()
        val page = LatePage(source, PageSpec(userAgent = null), listener)
        page.load("https://a.example/")

        source.completeExceptionally(BrowserStartException("no download"))

        assertEquals(listOf("failed: no download"), listener.events)
        var evaluated: Evaluation? = null
        page.evaluate("1") { evaluated = it }
        assertNotNull(evaluated?.error)
        var cookies: List<BrowserCookie>? = emptyList()
        page.cookies("https://a.example") { cookies = it }
        assertNull(cookies)
        var ran = true
        page.runAtDocumentStart("x") { ran = it }
        assertFalse(ran)
    }

    @Test
    fun `a late page closed before its browser arrives never opens one that stays`() {
        val source = CompletableFuture<BrowserPages>()
        val fake = FakePages { _, _ -> Evaluation("ok") }
        val page = LatePage(source, PageSpec(userAgent = null), RecordingListener())
        page.load("https://a.example/")

        page.close()
        source.complete(fake)

        assertTrue(fake.pages.single().closed)
        assertEquals(emptyList(), fake.pages.single().log - "close")
    }

    @Test
    fun `clearing the data of a component that was never downloaded does not start the download`() {
        var asked = false
        val pages =
            LatePages(downloaded = { false }, ready = {
                asked = true
                CompletableFuture()
            })
        var cleared: Boolean? = null

        pages.clearData { cleared = it }

        assertEquals(true, cleared)
        assertFalse(asked)
    }

    private class RecordingListener : PageListener {
        val events = mutableListOf<String>()

        override fun onLoaded(url: String) {
            events += "loaded: $url"
        }

        override fun onLoadFailed(
            url: String,
            message: String,
        ) {
            events += "load failed: $url"
        }

        override fun onFailed(message: String) {
            events += "failed: $message"
        }

        override fun onDone() {
            events += "done"
        }

        override fun onWindowClosed() {
            events += "closed"
        }
    }
}
