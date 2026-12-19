package moe.boundless.desktop.webview

import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A page for the reader and a login, driven with a page the test scripts. */
class PageRunTest {
    private class Rig {
        val scheduler = ManualScheduler()
        val pages = FakePages { _, script -> if (script == PageScripts.USER_AGENT) Evaluation(BROWSER_AGENT) else Evaluation(null) }
        val host = DesktopWebViewHost(pages, scheduler, AGENT, { true }, RecordingErrorLog())
        var closed = 0
        var login: LoginResult? = null

        val page: FakePage get() = pages.pages.single()

        fun show() = host.showPage(URL) { closed++ }

        fun logIn() = host.captureLogin(LoginRequest(URL, ORIGIN, AGENT)) { login = it }
    }

    @Test
    fun `a page opens in a window for the reader and closes on Done`() {
        val rig = Rig()
        rig.show()
        rig.scheduler.settle()

        assertEquals(
            WindowKind.Page,
            rig.page.spec.window
                ?.kind,
        )
        assertEquals(
            "a.example",
            rig.page.spec.window
                ?.host,
        )
        assertEquals(listOf("load $URL"), rig.page.log)
        assertNull(rig.page.hintShown)

        rig.page.listener.onDone()
        rig.scheduler.settle()

        assertEquals(1, rig.closed)
        assertTrue(rig.page.closed)
    }

    @Test
    fun `closing the window of a page tells the caller once`() {
        val rig = Rig()
        rig.show()
        rig.scheduler.settle()

        rig.page.listener.onWindowClosed()
        rig.page.listener.onWindowClosed()
        rig.scheduler.settle()

        assertEquals(1, rig.closed)
    }

    @Test
    fun `a login explains itself, and with no cookie yet keeps the page open and says so`() {
        val rig = Rig()
        rig.logIn()
        rig.scheduler.settle()
        assertEquals(
            WindowKind.Login,
            rig.page.spec.window
                ?.kind,
        )
        assertEquals(WebViewText.LOGIN_INSTRUCTION, rig.page.hintShown)

        rig.page.cookies = emptyList()
        rig.page.listener.onDone()
        rig.scheduler.settle()

        assertNull(rig.login)
        assertFalse(rig.page.closed)
        assertEquals(WebViewText.LOGIN_MISSING, rig.page.hintShown)
    }

    @Test
    fun `Done on a login with cookies captures them with the agent and the longest expiry`() {
        val rig = Rig()
        rig.logIn()
        rig.scheduler.settle()
        rig.page.cookies =
            listOf(
                BrowserCookie("session", "s1", 1_800_000_000_000),
                BrowserCookie("remember", "r1", 1_900_000_000_000),
                BrowserCookie("visit", "v1", null),
            )

        rig.page.listener.onDone()
        rig.scheduler.settle()

        val result = assertNotNull(rig.login)
        assertTrue(result.captured)
        assertEquals("session=s1; remember=r1; visit=v1", result.cookieHeader)
        assertEquals(BROWSER_AGENT, result.userAgent)
        assertEquals(1_900_000_000_000, result.longestCookieExpiresAtEpochMillis)
        assertTrue(rig.page.closed)
    }

    @Test
    fun `a login of session cookies only has no expiry`() {
        val rig = Rig()
        rig.logIn()
        rig.scheduler.settle()
        rig.page.cookies = listOf(BrowserCookie("session", "s1", null))

        rig.page.listener.onDone()
        rig.scheduler.settle()

        assertNull(assertNotNull(rig.login).longestCookieExpiresAtEpochMillis)
    }

    @Test
    fun `Done pressed again after the missing cookie message looks again`() {
        val rig = Rig()
        rig.logIn()
        rig.scheduler.settle()
        rig.page.cookies = null
        rig.page.listener.onDone()
        rig.scheduler.settle()
        assertNull(rig.login)

        rig.page.cookies = listOf(BrowserCookie("session", "s1", null))
        rig.page.listener.onDone()
        rig.scheduler.settle()

        assertTrue(assertNotNull(rig.login).captured)
    }

    @Test
    fun `closing the window of a login gives up`() {
        val rig = Rig()
        rig.logIn()
        rig.scheduler.settle()

        rig.page.listener.onWindowClosed()
        rig.scheduler.settle()

        assertFalse(assertNotNull(rig.login).captured)
        assertTrue(rig.page.closed)
    }

    @Test
    fun `a handle cancelled closes the window and reports nothing`() {
        val rig = Rig()
        val handle = rig.logIn()
        rig.scheduler.settle()

        handle.cancel()
        rig.scheduler.settle()
        rig.page.listener.onWindowClosed()
        rig.scheduler.settle()

        assertNull(rig.login)
        assertTrue(rig.page.closed)
    }

    @Test
    fun `a browser that fails ends the page and a login for the caller`() {
        val rig = Rig()
        rig.logIn()
        rig.scheduler.settle()

        rig.page.listener.onFailed("The browser could not start.")
        rig.scheduler.settle()

        assertFalse(assertNotNull(rig.login).captured)
    }

    @Test
    fun `the page browses as the agent the caller asked for`() {
        val rig = Rig()
        rig.host.captureLogin(LoginRequest(URL, ORIGIN, "Saved/1.0")) { rig.login = it }
        rig.scheduler.settle()

        assertEquals("Saved/1.0", rig.page.spec.userAgent)
    }

    @Test
    fun `clearing the browser data reports what the browser says`() {
        val rig = Rig()
        var cleared: Boolean? = null

        rig.host.clearBrowserData { cleared = it }
        assertEquals(true, cleared)

        rig.pages.clearResult = false
        rig.host.clearBrowserData { cleared = it }
        assertEquals(false, cleared)
    }

    @Test
    fun `the host reports the agent it was given`() {
        assertEquals(AGENT, Rig().host.userAgent)
    }

    private companion object {
        const val AGENT = "Mozilla/5.0 Test Chrome/152.0.0.0"
        const val BROWSER_AGENT = "Mozilla/5.0 Browser Chrome/152.0.0.0"
        const val ORIGIN = "https://a.example"
        const val URL = "https://a.example/login"
    }
}
