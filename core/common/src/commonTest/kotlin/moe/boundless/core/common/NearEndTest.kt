package moe.boundless.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NearEndTest {
    @Test
    fun `the last item is near the end`() {
        assertTrue(NearEnd.isNearEnd(lastVisibleIndex = 99, itemCount = 100))
    }

    @Test
    fun `twelve items from the end is still near`() {
        assertTrue(NearEnd.isNearEnd(lastVisibleIndex = 88, itemCount = 100))
    }

    @Test
    fun `thirteen items from the end is not near`() {
        assertFalse(NearEnd.isNearEnd(lastVisibleIndex = 87, itemCount = 100))
    }

    @Test
    fun `a list with no items is not near its end`() {
        assertFalse(NearEnd.isNearEnd(lastVisibleIndex = 0, itemCount = 0))
    }

    @Test
    fun `nothing visible yet is not near the end`() {
        assertFalse(NearEnd.isNearEnd(lastVisibleIndex = -1, itemCount = 20))
    }

    @Test
    fun `a short first page that fits the window is near the end`() {
        assertTrue(NearEnd.isNearEnd(lastVisibleIndex = 19, itemCount = 20))
    }

    @Test
    fun `a page that adds few titles leaves the grid near the end so it asks again`() {
        val pairs = listOf(19 to 20, 19 to 22, 19 to 24)

        val asks = pairs.map { (last, count) -> NearEnd.isNearEnd(last, count) }

        assertEquals(listOf(true, true, true), asks)
    }

    @Test
    fun `a full page that fills the window is no longer near the end`() {
        assertFalse(NearEnd.isNearEnd(lastVisibleIndex = 19, itemCount = 40))
    }

    @Test
    fun `the threshold is twelve`() {
        assertEquals(12, NearEnd.THRESHOLD)
    }
}
