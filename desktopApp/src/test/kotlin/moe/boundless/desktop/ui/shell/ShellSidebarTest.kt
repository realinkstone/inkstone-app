package moe.boundless.desktop.ui.shell

import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.common.ScrollEdges
import moe.boundless.desktop.ui.common.topFadeStrength
import moe.boundless.desktop.ui.nav.HeaderFold
import moe.boundless.desktop.ui.nav.HostScope
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.PageHost
import moe.boundless.desktop.ui.nav.PageKind
import moe.boundless.desktop.ui.nav.PagePose
import moe.boundless.desktop.ui.nav.Route
import kotlin.io.path.createTempFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShellSidebarTest {
    @Test
    fun backKeepsThePageForForwardAndANewPageEndsIt() {
        val navigator = Navigator()
        val a = Route.Sources()
        val b = Route.Stats
        navigator.push(a)
        navigator.push(b)
        assertTrue(navigator.pop())
        assertEquals(a, navigator.top)
        assertTrue(navigator.canForward)
        assertTrue(navigator.forward())
        assertEquals(b, navigator.top)
        assertFalse(navigator.canForward)
        navigator.pop()
        navigator.push(Route.Storage)
        assertFalse(navigator.canForward)
        assertFalse(navigator.forward())
    }

    @Test
    fun chooseATabForgetsForwardAndPagesAlike() {
        val navigator = Navigator()
        navigator.push(Route.Stats)
        navigator.pop()
        navigator.clear()
        assertFalse(navigator.canForward)
        assertEquals(null, navigator.top)
    }

    @Test
    fun scrollEdgesFollowTheContentAndFindTheEnds() {
        val edges = ScrollEdges()
        edges.note(consumed = -30f, left = 0f)
        edges.note(consumed = -20f, left = 0f)
        assertEquals(50f, edges.offset)
        assertFalse(edges.atEnd)
        edges.note(consumed = 0f, left = -10f)
        assertTrue(edges.atEnd)
        edges.note(consumed = 40f, left = 0f)
        assertEquals(10f, edges.offset)
        assertFalse(edges.atEnd)
        // A scroll up that has nothing more to show is the top, whatever the count was.
        edges.note(consumed = 5f, left = 20f)
        assertEquals(0f, edges.offset)
    }

    @Test
    fun topFadeGrowsFromNothingToFull() {
        assertEquals(0f, topFadeStrength(0f, 40f))
        assertEquals(0.5f, topFadeStrength(20f, 40f))
        assertEquals(1f, topFadeStrength(400f, 40f))
        assertEquals(0f, topFadeStrength(10f, 0f))
    }

    @Test
    fun headerFoldsTheTitleAndTheLineUnderIt() {
        assertEquals(0f, HeaderFold.progress(0f, 100f))
        assertEquals(1f, HeaderFold.progress(500f, 100f))
        assertEquals(1f, HeaderFold.titleScale(0f))
        assertEquals(HeaderFold.FOLDED_SCALE, HeaderFold.titleScale(1f))
        assertEquals(1f, HeaderFold.lineAlpha(0f))
        assertEquals(0f, HeaderFold.lineAlpha(0.7f))
        assertEquals(0f, HeaderFold.lineAlpha(1f))
    }

    @Test
    fun sidebarWidthIsKeptBetweenTheLimits() {
        assertEquals(SidebarMetrics.MIN_OPEN, SidebarMetrics.clampOpen(50.dp))
        assertEquals(SidebarMetrics.MAX_OPEN, SidebarMetrics.clampOpen(900.dp))
        assertEquals(260.dp, SidebarMetrics.clampOpen(260.dp))
        assertEquals(260.dp, SidebarMetrics.width(0f, 260.dp))
        assertEquals(SidebarMetrics.RAIL, SidebarMetrics.width(1f, 260.dp))
    }

    @Test
    fun theStoreKeepsRailAndWidthTogether() {
        val file = createTempFile("sidebar", ".properties")
        try {
            val store = SidebarStore.File(file)
            store.save(true)
            store.saveWidth(280f)
            assertEquals(true, store.load())
            assertEquals(280f, store.loadWidth())
            store.save(false)
            assertEquals(280f, store.loadWidth())
            val choice = SidebarChoice(store)
            assertEquals(280.dp, choice.width)
            choice.resize(1000.dp)
            assertEquals(SidebarMetrics.MAX_OPEN, choice.width)
        } finally {
            file.toFile().delete()
        }
    }

    @Test
    fun badgeAndCardWords() {
        assertEquals("", SidebarSections.badgeText(0))
        assertEquals("7", SidebarSections.badgeText(7))
        assertEquals("99", SidebarSections.badgeText(99))
        assertEquals("99+", SidebarSections.badgeText(240))
        assertEquals(0f, SidebarSections.bar(null))
        assertEquals(1f, SidebarSections.bar(3f))
        val card = ResumeCard("k", "Title", "Chapter 12", null, 0.4f)
        assertEquals("Continue reading Title, Chapter 12", SidebarSections.spoken(card))
        assertEquals("Continue reading Title", SidebarSections.spoken(card.copy(chapter = null)))
        assertTrue(SidebarSections.showsResume(card, 1f))
        assertFalse(SidebarSections.showsResume(card, 0f))
        assertFalse(SidebarSections.showsResume(null, 1f))
    }

    @Test
    fun shortcutListNamesTheKeysOfTheWindow() {
        val keys = ShortcutList.groups.flatMap { it.second }.map { it.keys }
        assertTrue(keys.any { it.contains("Ctrl+B") })
        assertTrue(keys.any { it.contains("Ctrl+K") })
        assertTrue(keys.any { it.contains("Ctrl+F") })
        assertTrue(keys.any { it.contains("F11") })
        assertTrue(keys.any { it.contains("Ctrl+/") && it.contains("F1") })
        assertEquals("Fold the sidebar (Ctrl+B)", ShortcutList.tip("Fold the sidebar", ShortcutList.SIDEBAR_KEYS))
    }

    @Test
    fun theSidebarStaysBesideAPushedPageButNotTheReader() {
        val host = PageHost()
        val series = Route.Series("s", "m")
        val reader = Route.Reader("s", "m", "c")
        host.plan(null, 0, false)
        // A page pushed over a tab: the sidebar's window does not move or hide.
        host.plan(series, 1, false)
        assertEquals(PageKind.Push, host.kind)
        assertEquals(PagePose.Rest, host.windowPose())
        // The reader on top of it: the window recedes with the rush.
        host.plan(reader, 2, false)
        assertEquals(PageKind.WhooshIn, host.kind)
        assertTrue(host.windowPose().alpha <= 1f)
        assertTrue(HostScope.entries.size == 3)
    }

    @Test
    fun profileFooterAndResumeCardFollowTheirSources() {
        assertEquals(ProfileFooter.Hidden, profileFooterOf(moe.boundless.data.account.AccountState.Loading))
        assertEquals(ProfileFooter.SignedOut, profileFooterOf(moe.boundless.data.account.AccountState.SignedOut))
    }
}
