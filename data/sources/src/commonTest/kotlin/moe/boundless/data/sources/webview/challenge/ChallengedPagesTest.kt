package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

private const val SITE = "https://site.example"

/** The page a check was met at, kept for the Verify button. */
class ChallengedPagesTest {
    private val clock = FakeClock()
    private val pages = ChallengedPages(clock)

    private fun address(url: String) = challengedPageAddress(url, checkNotNull(parseWebUrl(url)))

    @Test
    fun `a noted page is given back for the same extension and site`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")

            assertEquals("$SITE/watch/1", pages.pageFor("ext", SITE))
        }

    @Test
    fun `another extension or another site gets nothing`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")

            assertNull(pages.pageFor("other", SITE))
            assertNull(pages.pageFor("ext", "https://other.example"))
        }

    @Test
    fun `a newer page replaces the older one`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")
            pages.note("ext", SITE, "$SITE/watch/2")

            assertEquals("$SITE/watch/2", pages.pageFor("ext", SITE))
        }

    @Test
    fun `a cleared check forgets the notes of that site from every extension and no other site`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")
            pages.note("other", SITE, "$SITE/watch/2")
            pages.note("ext", "https://other.example", "https://other.example/watch/3")

            pages.forgetSite(SITE)

            assertNull(pages.pageFor("ext", SITE))
            assertNull(pages.pageFor("other", SITE))
            assertEquals("https://other.example/watch/3", pages.pageFor("ext", "https://other.example"))
        }

    // A Verify that names no extension: the Browse, Search and Series cards.

    @Test
    fun `a page noted a moment ago is fresh for its site and one noted over half an hour ago is not`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")
            clock.advance(29.minutes)

            assertEquals("$SITE/watch/1", pages.freshPageOn(SITE))

            clock.advance(2.minutes)

            assertNull(pages.freshPageOn(SITE))
        }

    @Test
    fun `the newest fresh page of a site wins across extensions`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")
            clock.advance(1.minutes)
            pages.note("other", SITE, "$SITE/watch/2")

            assertEquals("$SITE/watch/2", pages.freshPageOn(SITE))
        }

    @Test
    fun `a page of another host than the site is never offered for it`() =
        runTest {
            // The check was met after a redirect: the note is under the site of the check, the page is on another host.
            pages.note("ext", SITE, "https://elsewhere.example/watch/1")

            assertNull(pages.freshPageOn(SITE))
            assertEquals("https://elsewhere.example/watch/1", pages.pageFor("ext", SITE))
        }

    @Test
    fun `nothing is offered for a site with no note`() =
        runTest {
            pages.note("ext", SITE, "$SITE/watch/1")

            assertNull(pages.freshPageOn("https://other.example"))
        }

    @Test
    fun `the address is the origin and the path only`() {
        assertEquals("https://site.example:8443/a/b", address("https://user:pw@Site.Example:8443/a/b?token=SECRET#frag"))
        assertEquals(
            "https://site.example/anime/ReooPAxPMsHM4KPMY/p-1-sub",
            address("HTTPS://site.example/anime/ReooPAxPMsHM4KPMY/p-1-sub"),
        )
    }

    @Test
    fun `an address with no path is the site root`() {
        assertEquals("https://site.example/", address("https://site.example"))
        assertEquals("https://site.example/", address("https://site.example?x=1"))
        assertEquals("https://site.example/", address("https://site.example#top"))
    }
}
