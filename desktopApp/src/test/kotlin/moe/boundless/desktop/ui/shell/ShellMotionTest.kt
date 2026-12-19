package moe.boundless.desktop.ui.shell

import moe.boundless.desktop.ui.nav.PageHost
import moe.boundless.desktop.ui.nav.PageKind
import moe.boundless.desktop.ui.nav.PagePoses
import moe.boundless.desktop.ui.nav.PageRole
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.nav.pageLayers
import java.awt.Component
import java.awt.event.MouseWheelEvent
import javax.swing.JPanel
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShellMotionTest {
    @Test
    fun `the glide spends a wheel notch as a fast start with a short tail and ends exactly on the distance`() {
        val glide = WheelGlide()
        glide.add(108f, 4_000f)
        var moved = 0f
        val steps = mutableListOf<Float>()
        var frames = 0
        while (glide.active && frames < 200) {
            val step = glide.step(16f)
            steps += step
            moved += step
            frames++
        }
        assertEquals(108f, moved, 0.01f)
        // Each frame moves less than the one before it: an ease out, never a jump at the end.
        assertTrue(steps.dropLast(1).zipWithNext().all { (a, b) -> b <= a + 0.001f })
        // The first frame already moves, and the whole glide is over in about a third of a second.
        assertTrue(steps.first() > 10f)
        assertTrue(frames in 10..40, "frames=$frames")
    }

    @Test
    fun `a turn the other way drops what was left and a spinning wheel is capped`() {
        val glide = WheelGlide()
        glide.add(100f, 500f)
        glide.step(16f)
        glide.add(-40f, 500f)
        assertEquals(-40f, glide.remaining, 0.001f)
        repeat(100) { glide.add(100f, 500f) }
        assertEquals(500f, glide.remaining, 0.001f)
    }

    @Test
    fun `a long frame never leaps the page`() {
        val slow = WheelGlide().also { it.add(1_000f, 4_000f) }
        val capped = WheelGlide().also { it.add(1_000f, 4_000f) }
        assertEquals(capped.step(WheelFeel.MAX_FRAME_MILLIS), slow.step(5_000f), 0.001f)
    }

    @Test
    fun `a notch follows the Windows lines setting`() {
        assertEquals(108f, WheelFeel.notchPx(3, 1f), 0.001f)
        assertEquals(216f, WheelFeel.notchPx(3, 2f), 0.001f)
        assertEquals(36f, WheelFeel.notchPx(1, 1f), 0.001f)
    }

    @Test
    fun `a touchpad turn goes through and a notch is taken`() {
        val component: Component = JPanel()

        fun event(precise: Double) =
            MouseWheelEvent(component, 507, 0L, 0, 1, 1, 1, 1, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 0, precise)
        assertTrue(isFineRotation(event(0.25)))
        assertTrue(isFineRotation(event(-0.5)))
        assertFalse(isFineRotation(event(1.0)))
        assertFalse(isFineRotation(event(-2.0)))
    }

    @Test
    fun `the glide event carries its own distance and direction`() {
        val up = GlideWheelEvent(JPanel(), 0L, 0, 5, 5, -12f, horizontal = false)
        assertEquals(-12f, up.pixels)
        assertTrue(up.wheelRotation < 0)
        assertTrue(abs(up.preciseWheelRotation) > 0.0)
        assertTrue(GlideWheelEvent(JPanel(), 0L, 0, 5, 5, 7f, horizontal = true).horizontal)
    }

    @Test
    fun `a push slides the new page in over a page that drifts a quarter of the way`() {
        val start = PagePoses.pose(PageKind.Push, PageRole.Arriving, 0f)
        val end = PagePoses.pose(PageKind.Push, PageRole.Arriving, 1f)
        assertEquals(1f, start.dx)
        assertEquals(0f, start.alpha)
        assertEquals(0f, end.dx)
        assertEquals(1f, end.alpha)
        assertEquals(-PagePoses.PARALLAX, PagePoses.pose(PageKind.Push, PageRole.Covered, 1f).dx)
    }

    @Test
    fun `a pop is the push played backwards`() {
        for (p in listOf(0f, 0.3f, 0.7f, 1f)) {
            assertEquals(
                PagePoses.pose(PageKind.Push, PageRole.Arriving, 1f - p).dx,
                PagePoses.pose(PageKind.Pop, PageRole.Leaving, p).dx,
                0.001f,
            )
            assertEquals(
                PagePoses.pose(PageKind.Push, PageRole.Covered, 1f - p).dx,
                PagePoses.pose(PageKind.Pop, PageRole.Uncovered, p).dx,
                0.001f,
            )
        }
    }

    @Test
    fun `the reader rushes and every other page slides`() {
        assertEquals(PageKind.WhooshIn, PagePoses.kindOf(0, 1, reader = true, reduceMotion = false))
        assertEquals(PageKind.WhooshOut, PagePoses.kindOf(1, 0, reader = true, reduceMotion = false))
        assertEquals(PageKind.Push, PagePoses.kindOf(0, 1, reader = false, reduceMotion = false))
        assertEquals(PageKind.Pop, PagePoses.kindOf(2, 1, reader = false, reduceMotion = false))
        assertEquals(PageKind.Fade, PagePoses.kindOf(1, 1, reader = false, reduceMotion = false))
    }

    @Test
    fun `reduce motion fades and never moves a page`() {
        for (reader in listOf(true, false)) {
            assertEquals(PageKind.Fade, PagePoses.kindOf(0, 1, reader, reduceMotion = true))
            assertEquals(PageKind.Fade, PagePoses.kindOf(1, 0, reader, reduceMotion = true))
        }
        for (role in PageRole.entries) {
            for (p in listOf(0f, 0.5f, 1f)) {
                val pose = PagePoses.pose(PageKind.Fade, role, p)
                assertEquals(0f, pose.dx)
                assertEquals(1f, pose.scale)
            }
        }
    }

    @Test
    fun `every change takes between 120 and 320 milliseconds`() {
        for (kind in PageKind.entries.filter { it != PageKind.Rest }) {
            assertTrue(PagePoses.millis(kind) in 120..320, "$kind")
        }
    }

    @Test
    fun `the host keeps the page that leaves under the one that arrives, then lets it go`() {
        val host = PageHost()
        host.plan(null, 0, reduceMotion = false)
        assertEquals(PageKind.Rest, host.kind)
        host.plan(Route.Stats, 1, reduceMotion = false)
        assertEquals(PageKind.Push, host.kind)
        assertEquals(0f, host.progressNow)
        // The tabs are under the first page: still in front at the start of the push, drifting away as it goes.
        assertEquals(PagePoses.pose(PageKind.Push, PageRole.Covered, 0f), host.tabsPose())
        host.plan(null, 0, reduceMotion = false)
        assertEquals(PageKind.Pop, host.kind)
        assertEquals(Route.Stats, host.leaving)
    }

    @Test
    fun `the layers of a change are the page underneath first`() {
        val a = Route.Stats
        val b = Route.Downloads
        assertEquals(listOf(a), pageLayers(a, null, PageKind.Rest).map { it.route })
        assertEquals(listOf(a, b), pageLayers(b, a, PageKind.Push).map { it.route })
        assertEquals(listOf(a, b), pageLayers(a, b, PageKind.Pop).map { it.route })
        assertEquals(listOf(PageRole.Uncovered, PageRole.Leaving), pageLayers(a, b, PageKind.Pop).map { it.role })
        assertEquals(listOf(b), pageLayers(b, null, PageKind.Push).map { it.route })
    }

    @Test
    fun `the sidebar folds to a rail by the width of the window until the reader chooses`() {
        assertTrue(SidebarMetrics.rail(null, 720f))
        assertFalse(SidebarMetrics.rail(null, 1280f))
        assertFalse(SidebarMetrics.rail(false, 720f))
        assertTrue(SidebarMetrics.rail(true, 1920f))
        assertEquals(SidebarMetrics.OPEN, SidebarMetrics.width(0f))
        assertEquals(SidebarMetrics.RAIL, SidebarMetrics.width(1f))
        assertEquals(1f, SidebarMetrics.labelAlpha(0f))
        assertEquals(0f, SidebarMetrics.labelAlpha(0.5f))
    }

    @Test
    fun `the title bar color is a Windows color reference`() {
        // ARGB 0xFF102030 is red 0x10, green 0x20, blue 0x30; a COLORREF is 0x00BBGGRR.
        assertEquals(0x00302010, TitleBar.colorRef(0xFF102030.toInt()))
    }

    @Test
    fun `a cancelled glide stops, and a pointer that left the list ends the tail`() {
        val glide = WheelGlide().also { it.add(300f, 4_000f) }
        glide.step(16f)
        glide.cancel()
        assertFalse(glide.active)
        assertEquals(0f, glide.step(16f), 0.0001f)
        val at =
            androidx.compose.ui.geometry
                .Offset(100f, 100f)
        assertFalse(
            leftWheelTarget(
                at,
                androidx.compose.ui.geometry
                    .Offset(110f, 105f),
                32f,
            ),
        )
        assertTrue(
            leftWheelTarget(
                at,
                androidx.compose.ui.geometry
                    .Offset(400f, 100f),
                32f,
            ),
        )
    }
}
