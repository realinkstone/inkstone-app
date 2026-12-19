package moe.boundless.integration

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.core.model.navigation.SidebarMode
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.shell.ContinueButton
import moe.boundless.feature.shell.NavigationSettingsEvent
import moe.boundless.feature.shell.ShellDestination
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.feature.shell.ShellNoticeKind
import moe.boundless.feature.shell.ShellUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

/**
 * The shell and the Navigation page over the real preferences: a layout edited on the page reaches the shell, a link or a
 * shortcut that arrives before the shell exists is opened when it starts, Continue Reading resumes through the real source,
 * and the Mac sidebar lists what was read and what has new chapters.
 */
class ShellFlowTest {
    private val phone = ShellEvent.WindowResized(width = 402.0, height = 874.0)

    private suspend fun Screen<ShellUiState, ShellEvent>.loaded(): ShellUiState = await("the shell to load") { it.isLoaded }

    private fun Screen<ShellUiState, ShellEvent>.destination(): ShellDestination? = state.navRequest?.destination

    @Test
    fun `a fresh install shows the five tabs with Library in front`() =
        flowTest { graph ->
            val shell = graph.shellScreen()

            val loaded = shell.loaded()
            assertEquals(AppTab.Default.filterNot { it in AppTab.OffByDefault }, loaded.tabs)
            assertEquals(AppTab.Library, loaded.selected)
            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.More), loaded.tabs)
            assertNull(loaded.navRequest)
            assertTrue(graph.spans.begun.contains("screen.shell.load"))
        }

    @Test
    fun `hiding Browse on the Navigation page takes it out of the shell and a Browse link lands on Library`() =
        flowTest { graph ->
            val shell = graph.shellScreen()
            val settings = graph.navigationSettingsScreen()
            shell.loaded()
            settings.await("the page to load") { it.isLoaded }

            settings.send(NavigationSettingsEvent.SetTabHidden(AppTab.Browse, hidden = true))
            val hidden = shell.await("the bar without Browse") { AppTab.Browse !in it.tabs }
            assertEquals(listOf(AppTab.Library, AppTab.Search, AppTab.History, AppTab.More), hidden.tabs)

            graph.linkRequests.offer("boundless://browse")
            val landed = shell.await("the request") { it.navRequest != null }
            assertEquals(ShellDestination.ShowTab(AppTab.Library), landed.navRequest?.destination)
            assertEquals(AppTab.Library, landed.selected)

            shell.send(ShellEvent.NavHandled(landed.navRequest!!.id))
            graph.linkRequests.offer("boundless://history")
            val history = shell.await("the History request") { it.navRequest != null }
            assertEquals(ShellDestination.ShowTab(AppTab.History), history.navRequest?.destination)
            assertEquals(AppTab.History, history.selected)
        }

    @Test
    fun `moving History first on the Navigation page reorders the tabs of the shell`() =
        flowTest { graph ->
            val shell = graph.shellScreen()
            val settings = graph.navigationSettingsScreen()
            shell.loaded()
            settings.await("the page to load") { it.isLoaded }
            assertEquals(AppTab.Default, settings.state.rows.map { it.tab })

            settings.send(NavigationSettingsEvent.MoveTab(oldIndex = 3, newIndex = 0))

            val moved = shell.await("History first") { it.tabs.firstOrNull() == AppTab.History }
            assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.More), moved.tabs)
            // Library is where the app lands wherever it sits.
            assertEquals(AppTab.Library, moved.selected)
            // The page lists every tab, the extras that are off included.
            val reordered = settings.await("the page follows") { it.rows.firstOrNull()?.tab == AppTab.History }
            assertEquals(
                listOf(
                    AppTab.History,
                    AppTab.Library,
                    AppTab.Browse,
                    AppTab.Search,
                    AppTab.Updates,
                    AppTab.Upcoming,
                    AppTab.Stats,
                    AppTab.Community,
                    AppTab.More,
                ),
                reordered.rows.map { it.tab },
            )
            assertTrue(reordered.isCustom)

            settings.send(NavigationSettingsEvent.RestoreDefaultTabs)
            assertEquals(
                AppTab.Default.filterNot { it in AppTab.OffByDefault },
                shell.await("the stock order") { it.tabs.first() == AppTab.Library }.tabs,
            )
        }

    @Test
    fun `the layout is stored so a shell opened later starts from it`() =
        flowTest { graph ->
            val settings = graph.navigationSettingsScreen()
            settings.await("the page to load") { it.isLoaded }
            settings.send(NavigationSettingsEvent.SetTabHidden(AppTab.Search, hidden = true))
            settings.send(NavigationSettingsEvent.SetConfirmExit(true))
            settings.await("both stored") { state -> state.confirmExit && state.rows.single { it.tab == AppTab.Search }.hidden }

            val later = graph.shellScreen()

            val loaded = later.await("the shell with the stored layout") { it.isLoaded && AppTab.Search !in it.tabs }
            assertTrue(loaded.layout.confirmExit)
            assertFalse(
                graph.navLayoutPreferences.layout
                    .first()
                    .isHidden(AppTab.Library),
            )
        }

    @Test
    fun `a link offered before the shell exists is opened when the shell starts`() =
        flowTest { graph ->
            graph.linkRequests.offer("boundless://history")

            val shell = graph.shellScreen()

            val opened = shell.await("the waiting link") { it.navRequest != null }
            assertEquals(ShellDestination.ShowTab(AppTab.History), opened.navRequest?.destination)
            assertEquals(AppTab.History, opened.selected)
            assertTrue(
                graph.linkRequests.pending.value
                    .isEmpty(),
            )
        }

    @Test
    fun `several links waiting for the shell are opened in order and a shortcut for a hidden tab shows Library`() =
        flowTest { graph ->
            graph.navLayoutPreferences.update { it.withHidden(AppTab.Browse, hide = true) }
            graph.tabRequests.request(AppTab.Browse)

            val shell = graph.shellScreen()

            val landed = shell.await("the shortcut") { it.navRequest != null }
            assertEquals(ShellDestination.ShowTab(AppTab.Library), landed.navRequest?.destination)
            assertNull(graph.tabRequests.pending.value)

            shell.send(ShellEvent.NavHandled(landed.navRequest!!.id))
            graph.tabRequests.request(AppTab.Search)
            assertEquals(
                ShellDestination.ShowTab(AppTab.Search),
                shell.await("the Search shortcut") { it.navRequest != null }.navRequest?.destination,
            )
        }

    @Test
    fun `the links of the app ask for the pages they name and an unknown link does nothing`() =
        flowTest { graph ->
            val shell = graph.shellScreen()
            shell.loaded()

            suspend fun open(link: String): ShellDestination? {
                graph.linkRequests.offer(link)
                val request = shell.await("the request for $link") { it.navRequest != null }.navRequest!!
                shell.send(ShellEvent.NavHandled(request.id))
                shell.await("the request to clear") { it.navRequest == null }
                return request.destination
            }

            assertEquals(ShellDestination.OpenSeries(SeriesRef("flow", "berserk")), open("boundless://series?ext=flow&manga=berserk"))
            assertEquals(ShellDestination.OpenSeries(SeriesRef("flow", "berserk")), open("boundless://manga/flow/berserk"))
            assertEquals(
                ShellDestination.OpenSources("https://repo.example/repo"),
                open("boundless://addrepo?url=https://repo.example/repo"),
            )
            assertEquals(ShellDestination.OpenPage(LinkPage.RecentUpdates), open("boundless://updates"))

            graph.linkRequests.offer("boundless://nothing-like-this")
            graph.linkRequests.offer("https://example.com/")
            delay(300.milliseconds)
            assertNull(shell.state.navRequest)
            assertEquals(2, graph.log.entries.count { it.level == LogLevel.Warning })
        }

    @Test
    fun `a window resize decides the chrome and the sidebar preference is stored`() =
        flowTest { graph ->
            val shell = graph.shellScreen()
            shell.loaded()
            shell.send(phone)
            assertEquals(SidebarMode.None, shell.await("a phone") { it.chrome.sidebar == SidebarMode.None }.chrome.sidebar)
            assertTrue(shell.state.chrome.showsTabBar)

            shell.send(ShellEvent.WindowResized(width = 1194.0, height = 834.0))
            val docked = shell.await("a wide tablet") { it.chrome.sidebar == SidebarMode.Docked }
            assertFalse(docked.chrome.showsTabBar)

            shell.send(ShellEvent.CollapseSidebar)
            val collapsed = shell.await("the sidebar collapsed") { it.sidebarPreference == SidebarPreference.Hidden }
            assertEquals(SidebarMode.Drawer, collapsed.chrome.sidebar)
            assertEquals(ShellNoticeKind.SidebarHidden, collapsed.notice?.kind)
            assertEquals(SidebarPreference.Hidden, graph.sidebarPreferences.preference.first())

            shell.send(ShellEvent.SidebarSummoned)
            eventually("the summon to be remembered") { graph.sidebarPreferences.summonLearned.first() }
        }

    @Test
    fun `back asks before it leaves only when Confirm Before Exiting is on`() =
        flowTest { graph ->
            val shell = graph.shellScreen()
            shell.loaded()

            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            assertEquals(ShellDestination.ExitApp, shell.await("the exit") { it.navRequest != null }.navRequest?.destination)
            shell.send(ShellEvent.NavHandled(shell.state.navRequest!!.id))
            shell.await("the request to clear") { it.navRequest == null }

            graph.navLayoutPreferences.update { it.copy(confirmExit = true) }
            shell.await("the switch") { it.layout.confirmExit }
            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            assertEquals(ShellNoticeKind.PressBackAgainToExit, shell.await("the question") { it.notice != null }.notice?.kind)
            assertNull(shell.state.navRequest)
            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            assertEquals(
                ShellDestination.ExitApp,
                shell.await("the exit on the second press") { it.navRequest != null }.navRequest?.destination,
            )
        }

    @Test
    fun `the Continue Reading button names the title read last and resumes it through the real source`() =
        flowTest { graph ->
            graph.installFlowSource()
            val shell = graph.shellScreen()
            shell.loaded()
            shell.send(phone)
            graph.navLayoutPreferences.update { it.copy(continueButton = true) }
            shell.await("the button allowed") { it.chrome.showsContinueButton }
            assertNull(shell.state.continueButton)

            graph.recorder.record(session(Saved.berserk, "c3", 3.0, progressFraction = 0.5)).ok()

            val shown = shell.await("the button") { it.continueButton != null }.continueButton
            assertEquals(ContinueButton(Saved.berserk, "Berserk", "Chapter 3"), shown)
            shell.send(ShellEvent.ContinueReading)
            val opened = shell.await("the chapter") { it.navRequest != null }
            assertEquals(ShellDestination.OpenChapter(ChapterRef(Saved.berserk, "c3")), opened.navRequest?.destination)

            // The link does the same.
            shell.send(ShellEvent.NavHandled(opened.navRequest!!.id))
            shell.await("the request to clear") { it.navRequest == null }
            graph.linkRequests.offer("boundless://continue")
            val viaLink = shell.await("the chapter by link") { it.navRequest != null }
            assertEquals(ShellDestination.OpenChapter(ChapterRef(Saved.berserk, "c3")), viaLink.navRequest?.destination)
        }

    @Test
    fun `the continue link with nothing to resume shows the Library`() =
        flowTest { graph ->
            graph.navLayoutPreferences.update { it.withHidden(AppTab.Browse, hide = true) }
            val shell = graph.shellScreen()
            shell.loaded()

            graph.linkRequests.offer("boundless://continue")

            assertEquals(
                ShellDestination.ShowTab(AppTab.Library),
                shell.await("the Library") { it.navRequest != null }.navRequest?.destination,
            )
        }

    @Test
    fun `the Continue Reading button shows nothing while incognito is on and the title once it is off`() =
        flowTest { graph ->
            graph.incognito.set(true)
            val shell = graph.shellScreen()
            shell.loaded()
            shell.send(phone)
            graph.navLayoutPreferences.update { it.copy(continueButton = true) }
            shell.await("the button allowed") { it.chrome.showsContinueButton }
            graph.recorder.record(session(Saved.berserk, "c3", 3.0)).ok()
            graph.incognito.set(false)
            graph.recorder.record(session(Saved.berserk, "c3", 3.0, progressFraction = 0.6)).ok()

            assertEquals("Berserk", shell.await("the button") { it.continueButton != null }.continueButton?.title)
            graph.incognito.set(true)
            assertNull(shell.await("the button to go") { it.continueButton == null }.continueButton)
        }

    @Test
    fun `the Mac sidebar lists the titles read and the library titles with new chapters`() =
        flowTest { graph ->
            graph.installFlowSource()
            graph.library.add(testNewEntry(mangaId = "vagabond", sourceId = FlowSource.ID, title = "Vagabond")).ok()
            val mac = graph.shellScreen(isMac = true)
            mac.loaded()
            graph.recorder.record(session(Saved.berserk, "c2", 2.0, progressFraction = 0.2)).ok()
            // The first total of Vagabond is a baseline. Two chapters later the next check finds news.
            graph.updateRunner.run(LibraryUpdateRequest(UpdateTrigger.Manual)).ok()
            val grown =
                FlowTitle(
                    id = "vagabond",
                    name = "Vagabond",
                    genres = listOf("Action", "Drama"),
                    chapters =
                        listOf(
                            FlowChapter("c4", "Chapter 4", 4, "Guts Scans", 1_700_000_700_000L),
                            FlowChapter("c3", "Chapter 3", 3, "Guts Scans", 1_700_000_600_000L),
                        ) + FlowTitles.vagabond.chapters,
                )
            FlowSite(listOf(FlowTitles.berserk, grown)).serve(graph.network)
            graph.clock.advance(1.hours)
            graph.updateRunner.run(LibraryUpdateRequest(UpdateTrigger.Manual)).ok()

            val sections =
                mac
                    .await(
                        "both sections",
                    ) { it.quickOpen.continueReading.isNotEmpty() && it.quickOpen.updates.isNotEmpty() }
                    .quickOpen
            assertEquals(listOf("Berserk"), sections.continueReading.map { it.title })
            assertEquals("Chapter 2", sections.continueReading.single().chapterLabel)
            assertEquals(listOf("Vagabond"), sections.updates.map { it.title })
            assertEquals(2, sections.updates.single().newChapterCount)

            mac.send(ShellEvent.OpenQuickRow(sections.continueReading.single().key))
            val resumed = mac.await("the title resumed") { it.navRequest != null }
            assertEquals(ShellDestination.OpenChapter(ChapterRef(Saved.berserk, "c2")), resumed.navRequest?.destination)

            mac.send(ShellEvent.NavHandled(resumed.navRequest!!.id))
            mac.await("the request to clear") { it.navRequest == null }
            mac.send(ShellEvent.OpenQuickRow(sections.updates.single().key))
            val page = mac.await("the page of the title with news") { it.navRequest != null }
            assertEquals(ShellDestination.OpenSeries(Saved.vagabond), page.navRequest?.destination)
        }

    @Test
    fun `a phone shell lists no Mac sections`() =
        flowTest { graph ->
            graph.installFlowSource()
            graph.recorder.record(session(Saved.berserk, "c2", 2.0)).ok()
            val shell = graph.shellScreen(isMac = false)
            shell.loaded()
            delay(300.milliseconds)

            assertTrue(
                shell.state.quickOpen.continueReading
                    .isEmpty(),
            )
            assertTrue(
                shell.state.quickOpen.updates
                    .isEmpty(),
            )
        }
}
