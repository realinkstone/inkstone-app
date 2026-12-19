package moe.boundless.desktop.platform

import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowMemoryTest {
    private val laptop = Rectangle(0, 0, 1536, 816)
    private val side = Rectangle(1536, 0, 2560, 1400)

    @Test
    fun `a size saved on a large monitor is cut to the laptop screen it lands on`() {
        assertEquals(1536f to 816f, WindowMemory.fitToScreen(3000f, 2000f, 100f, 100f, listOf(laptop, side)))
    }

    @Test
    fun `the screen is the one under the top left corner, else the one that shows the title strip`() {
        assertEquals(2400f to 1400f, WindowMemory.fitToScreen(2400f, 1800f, 1600f, 50f, listOf(laptop, side)))
        assertEquals(1536f to 816f, WindowMemory.fitToScreen(3000f, 2000f, -100f, 10f, listOf(laptop, side)))
    }

    @Test
    fun `a size that fits stays and an unknown place uses the first screen`() {
        assertEquals(1000f to 700f, WindowMemory.fitToScreen(1000f, 700f, 10f, 10f, listOf(laptop)))
        assertEquals(1536f to 816f, WindowMemory.fitToScreen(4000f, 3000f, null, null, listOf(laptop, side)))
    }

    @Test
    fun `no screen leaves the size alone and a tiny screen never goes under the minimum`() {
        assertEquals(3000f to 2000f, WindowMemory.fitToScreen(3000f, 2000f, 0f, 0f, emptyList()))
        assertEquals(480f to 360f, WindowMemory.fitToScreen(900f, 700f, 0f, 0f, listOf(Rectangle(0, 0, 300, 200))))
    }
}
