package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The `handleDeepLink` cases of the Flutter `deep_link_handler_test`, through the holder with the fake effects as state. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellLinksTest {
    private fun TestScope.open(
        shell: ShellFixture,
        link: String,
    ): ShellDestination? {
        shell.send(ShellEvent.OpenLink(link))
        advanceUntilIdle()
        return shell.state.navRequest?.destination
    }

    @Test
    fun `tab links show their tab`() =
        runShellTest {
            val links =
                listOf(
                    "boundless://browse" to AppTab.Browse,
                    "boundless://search" to AppTab.Search,
                    "boundless://history" to AppTab.History,
                )
            for ((link, tab) in links) {
                val shell = started(ShellFixture())

                assertEquals(ShellDestination.ShowTab(tab), open(shell, link), link)
                assertEquals(tab, shell.state.selected)
            }
        }

    @Test
    fun `a search link shows the Search tab and leaves the title for it`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(ShellDestination.ShowTab(AppTab.Search), open(shell, "boundless://search?q=Tower%20of%20God"))
            assertEquals("Tower of God", shell.handoff.pending.value)
        }

    @Test
    fun `a search link with the Search tab hidden leaves nothing waiting`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.Search, true)))

            assertEquals(ShellDestination.ShowTab(AppTab.Library), open(shell, "boundless://search?q=Tower%20of%20God"))
            assertNull(shell.handoff.pending.value)
        }

    @Test
    fun `a link to a hidden tab lands on the Library`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.Browse, true)))

            assertEquals(ShellDestination.ShowTab(AppTab.Library), open(shell, "boundless://browse"))
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `a title link pushes the page of that title`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(ShellDestination.OpenSeries(SeriesRef("asura", "solo")), open(shell, "boundless://series?ext=asura&manga=solo"))
            assertEquals(ShellDestination.OpenSeries(SeriesRef("a", "b")), open(shell, "boundless://manga/a/b"))
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `an add repository link opens Sources with the address and the hyphenated spelling too`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(
                ShellDestination.OpenSources("https://r.example/x"),
                open(shell, "boundless://addrepo?url=https%3A%2F%2Fr.example%2Fx"),
            )
            assertEquals(
                ShellDestination.OpenSources("https://r.example/x"),
                open(shell, "boundless://add-repo?url=https%3A%2F%2Fr.example%2Fx"),
            )
        }

    @Test
    fun `screen links push their page`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(ShellDestination.OpenPage(LinkPage.RecentUpdates), open(shell, "boundless://updates"))
            assertEquals(ShellDestination.OpenPage(LinkPage.Downloads), open(shell, "boundless://downloads"))
            assertEquals(ShellDestination.OpenPage(LinkPage.Statistics), open(shell, "boundless://stats"))
        }

    @Test
    fun `profile falls back to the More tab until the account slice names a reader`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(ShellDestination.ShowTab(AppTab.More), open(shell, "boundless://profile"))
            assertEquals(AppTab.More, shell.state.selected)
        }

    @Test
    fun `signed in the own profile link and a public link to that name open the reader's own profile`() =
        runShellTest {
            val shell = started(ShellFixture(ownUsername = "Reader"))

            assertEquals(ShellDestination.OpenProfile("Reader", own = true), open(shell, "boundless://profile"))
            assertEquals(ShellDestination.OpenProfile("reader", own = true), open(shell, "https://boundless.moe/u/reader"))
            assertEquals(ShellDestination.OpenProfile("someone"), open(shell, "https://boundless.moe/u/someone"))
        }

    @Test
    fun `a public profile and a comment thread on the website push their pages`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(ShellDestination.OpenProfile("reader"), open(shell, "https://boundless.moe/u/reader"))
            assertEquals(ShellDestination.OpenThread("t1"), open(shell, "https://boundless.moe/series/t1"))
        }

    @Test
    fun `continue shows the Library while nothing can be resumed`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertEquals(ShellDestination.ShowTab(AppTab.Library), open(shell, "boundless://continue"))
        }

    @Test
    fun `links that are ignored only write a warning`() =
        runShellTest {
            val shell = started(ShellFixture())

            for (link in listOf("boundless://nothing", "boundless://series?ext=only", "https://example.com/library", "other://library")) {
                assertNull(open(shell, link), link)
            }

            assertEquals(4, shell.log.entries.size)
            assertTrue(shell.log.entries.all { it.level == LogLevel.Warning })
            assertEquals(
                "Ignored an unrecognized boundless:// link: boundless://nothing",
                shell.log.entries
                    .first()
                    .message,
            )
        }

    @Test
    fun `a tracker return is logged until tracking is built`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertNull(open(shell, "boundless://auth/anilist?code=abc"))

            assertEquals(1, shell.log.entries.size)
            assertTrue(
                "anilist" in
                    shell.log.entries
                        .single()
                        .message,
            )
        }

    @Test
    fun `a tracker return is handed to the inbox with its state and issuer`() =
        runShellTest {
            val inbox =
                moe.boundless.data.tracking
                    .TrackerCallbackInbox()
            val shell = started(ShellFixture(trackerCallbacks = inbox))

            assertNull(open(shell, "boundless://auth/mangabaka?code=abc&state=s1&iss=https%3A%2F%2Fmangabaka.org%2Fauth"))

            val callback = inbox.callbacks.first()
            assertEquals(moe.boundless.core.model.tracking.TrackerId.MangaBaka, callback.tracker)
            assertEquals("abc", callback.code)
            assertEquals("s1", callback.state)
            assertEquals("https://mangabaka.org/auth", callback.issuer)
            assertTrue(shell.log.entries.isEmpty())
        }

    @Test
    fun `a link that arrived before the shell existed is opened once it starts`() =
        runShellTest {
            val links = AppLinkRequests()
            links.offer("boundless://series?ext=a&manga=b")

            val shell = started(ShellFixture(links = links))

            assertEquals(ShellDestination.OpenSeries(SeriesRef("a", "b")), shell.state.navRequest?.destination)
            assertEquals(emptyList(), links.pending.value)
        }

    @Test
    fun `a link offered while the shell runs is opened`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.links.offer("boundless://history")
            advanceUntilIdle()

            assertEquals(ShellDestination.ShowTab(AppTab.History), shell.state.navRequest?.destination)
        }

    @Test
    fun `the mailbox keeps links in order and drops blank ones`() {
        val links = AppLinkRequests()
        links.offer("boundless://library")
        links.offer("  ")
        links.offer("boundless://browse")

        assertEquals(listOf("boundless://library", "boundless://browse"), links.drain())
        assertEquals(emptyList(), links.drain())
    }

    @Test
    fun `the same link offered again within a second is dropped and after a second kept`() {
        val clock = FakeClock()
        val links = AppLinkRequests(clock)
        links.offer("boundless://library")
        clock.advance(400.milliseconds)
        links.offer("boundless://library")
        links.offer("boundless://browse")
        clock.advance(1.seconds)
        links.offer("boundless://browse")

        assertEquals(listOf("boundless://library", "boundless://browse", "boundless://browse"), links.drain())
    }
}
