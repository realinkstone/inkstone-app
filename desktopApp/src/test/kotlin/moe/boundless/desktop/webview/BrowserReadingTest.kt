package moe.boundless.desktop.webview

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the host reads: the bundle on disk, the browser's answers, and the small JSON of the page scripts. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class BrowserReadingTest {
    private fun bundle(
        tag: String? = "jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83",
        without: String? = null,
        block: (Path) -> Unit,
    ) {
        val folder = Files.createTempDirectory("boundless-bundle")
        try {
            listOf(
                "libcef.dll",
                "jcef.dll",
                "chrome_elf.dll",
                "jcef_helper.exe",
            ).filter { it != without }.forEach { folder.resolve(it).writeText("x") }
            if (tag != null) folder.resolve("build_meta.json").writeText("""{"release_tag":"$tag","platform":"windows-amd64"}""")
            block(folder)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a folder with the browser's files is a bundle, and names its Chromium and agent`() =
        bundle { folder ->
            val found = assertNotNull(BrowserBundle.open(folder))

            assertEquals(152, found.chromiumMajor)
            assertEquals(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/152.0.0.0 Safari/537.36",
                found.userAgent,
            )
        }

    @Test
    fun `a folder missing a file is no bundle`() = bundle(without = "libcef.dll") { folder -> assertNull(BrowserBundle.open(folder)) }

    @Test
    fun `a folder that does not say its Chromium is no bundle`() {
        bundle(tag = null) { folder -> assertNull(BrowserBundle.open(folder)) }
        bundle(tag = "no version here") { folder -> assertNull(BrowserBundle.open(folder)) }
    }

    @Test
    fun `the bundle is found by the property that names it, then by the component folder of the data folder`() =
        bundle { folder ->
            val isWindows = System.getProperty("os.name").startsWith("Windows")

            val named = BrowserBundle.locate({ if (it == BrowserBundle.DIRECTORY_PROPERTY) folder.toString() else null })
            val downloaded = BrowserBundle.locate({ null }, installedFolder = folder)
            val neither = BrowserBundle.locate({ null })

            // Only Windows has a component to download, so other hosts find none however the folder is named.
            assertEquals(isWindows, named != null)
            assertEquals(isWindows, downloaded != null)
            assertNull(neither)
        }

    @Test
    fun `a script's string result is its value`() {
        assertEquals("Home", DevToolsReplies.evaluation("""{"result":{"type":"string","value":"Home"}}""", null).value)
        assertEquals("", DevToolsReplies.evaluation("""{"result":{"type":"string","value":""}}""", null).value)
    }

    @Test
    fun `a result that is not a string, or no result, has no value`() {
        assertNull(DevToolsReplies.evaluation("""{"result":{"type":"number","value":4}}""", null).value)
        assertNull(DevToolsReplies.evaluation("""{"result":{"type":"undefined"}}""", null).value)
    }

    @Test
    fun `a script that threw says what it threw`() {
        val read =
            DevToolsReplies.evaluation(
                """{"result":{"type":"object"},"exceptionDetails":{"text":"Uncaught","exception":{"description":"SyntaxError: Unexpected token"}}}""",
                null,
            )

        assertNull(read.value)
        assertEquals("SyntaxError: Unexpected token", read.error)
    }

    @Test
    fun `an error or a missing answer is an error and no value`() {
        assertEquals("gone", DevToolsReplies.evaluation(null, IllegalStateException("gone")).error)
        assertNotNull(DevToolsReplies.evaluation(null, null).error)
        assertNotNull(DevToolsReplies.evaluation("not json", null).error)
    }

    @Test
    fun `cookies are read with their expiry, and a session cookie has none`() {
        val read =
            DevToolsReplies.cookies(
                """{"cookies":[{"name":"cf_clearance","value":"abc","expires":1900000000.5,"httpOnly":true},""" +
                    """{"name":"visit","value":"v","expires":-1,"session":true},{"value":"nameless"}]}""",
            )

        assertEquals(listOf("cf_clearance", "visit"), read?.map { it.name })
        assertEquals(1_900_000_000_500, read?.first()?.expiresAtEpochMillis)
        assertNull(read?.last()?.expiresAtEpochMillis)
        assertNull(DevToolsReplies.cookies("""{"error":1}"""))
        assertNull(DevToolsReplies.cookies(null))
    }

    @Test
    fun `an empty path is a slash and the scheme and host ignore their case, when two addresses are compared`() {
        assertTrue(DevToolsReplies.sameAddress("https://A.example", "https://a.example/"))
        assertTrue(DevToolsReplies.sameAddress("https://a.example/p?x=1#top", "https://a.example/p?x=1"))
        assertFalse(DevToolsReplies.sameAddress("https://a.example/p", "https://a.example/q"))
        assertFalse(DevToolsReplies.sameAddress("https://a.example/p", "http://a.example/p"))
    }

    @Test
    fun `a snapshot of a page reads its title, length and the names the check posted`() {
        val snapshot = assertNotNull(HostJson.snapshot("""{"t":"Just a moment...","l":120,"e":["interactiveBegin","complete"]}"""))

        assertEquals("Just a moment...", snapshot.title)
        assertEquals(120, snapshot.length)
        assertEquals(listOf("interactiveBegin", "complete"), snapshot.events)
        assertNull(HostJson.snapshot("nonsense"))
    }

    @Test
    fun `the reports a script queued are read in order, and nonsense is none`() {
        assertEquals(listOf("result" to "1", "error" to "x"), HostJson.reports("""[["result","1"],["error","x"],["short"]]"""))
        assertEquals(emptyList(), HostJson.reports("nonsense"))
    }

    @Test
    fun `an address gives its origin and host`() {
        assertEquals("https://a.example", HostJson.originOf("https://a.example/p?q=1"))
        assertEquals("http://localhost:8080", HostJson.originOf("http://localhost:8080/x"))
        assertNull(HostJson.originOf("about:blank"))
        assertEquals("a.example", HostJson.hostOf("https://a.example/p"))
    }

    @Test
    fun `the cookie header joins name and value, and no cookie is no header`() {
        assertEquals("a=1; b=2", HostJson.cookieHeader(listOf(BrowserCookie("a", "1", null), BrowserCookie("b", "2", 5))))
        assertNull(HostJson.cookieHeader(emptyList()))
        assertNull(HostJson.cookieHeader(null))
    }

    @Test
    fun `the origin log keeps each site once, across restarts, until it is cleared`() {
        val folder = Files.createTempDirectory("boundless-origins")
        try {
            val file = folder.resolve("browser").resolve("origins.txt")
            OriginLog(file).apply {
                record("https://a.example/one")
                record("https://a.example/two")
                record("http://b.example:8080/x")
                record("about:blank")
            }

            val again = OriginLog(file)
            assertEquals(listOf("http://b.example:8080", "https://a.example"), again.all().sorted())

            again.clear()
            assertEquals(emptyList(), OriginLog(file).all())
        } finally {
            folder.deleteRecursively()
        }
    }
}
