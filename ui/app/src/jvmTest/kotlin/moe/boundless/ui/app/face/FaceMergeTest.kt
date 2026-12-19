package moe.boundless.ui.app.face

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FaceMergeTest {
    private val box = Hit(100f, 100f, 60f, 60f, 0.5f)

    @Test
    fun `YuNet alone is a face from 0 point 45`() {
        assertEquals(1, FaceMerge.merge(listOf(box), emptyList()).size)
        assertTrue(FaceMerge.merge(listOf(box.copy(confidence = 0.4f)), emptyList()).isEmpty())
    }

    @Test
    fun `the cascade alone is a face only when many windows agree`() {
        assertTrue(FaceMerge.merge(emptyList(), listOf(Face(100, 100, 60, 3))).isEmpty())
        assertEquals(1, FaceMerge.merge(emptyList(), listOf(Face(100, 100, 60, 6))).size)
    }

    @Test
    fun `a weak YuNet box is lifted by the cascade seeing the same face`() {
        val joined = FaceMerge.merge(listOf(box.copy(confidence = 0.35f)), listOf(Face(102, 101, 58, 3)))
        assertEquals(1, joined.size)
        assertEquals(0.65f, joined.single().confidence, 1e-4f)
    }

    @Test
    fun `two finders on the same face are one box`() {
        assertEquals(1, FaceMerge.merge(listOf(box), listOf(Face(100, 100, 60, 6))).size)
    }

    @Test
    fun `faces apart stay two boxes`() {
        assertEquals(2, FaceMerge.merge(listOf(box, box.copy(x = 400f)), emptyList()).size)
    }

    @Test
    fun `a small box inside a bigger sure one is the same face`() {
        val big = Hit(100f, 100f, 80f, 80f, 0.9f)
        val inner = Hit(120f, 110f, 30f, 30f, 0.6f)
        assertEquals(1, FaceMerge.merge(listOf(big, inner), emptyList()).size)
    }

    @Test
    fun `a small box inside a much weaker big one stays`() {
        val big = Hit(100f, 100f, 80f, 80f, 0.5f)
        val inner = Hit(120f, 110f, 30f, 30f, 0.9f)
        assertEquals(2, FaceMerge.merge(listOf(big, inner), emptyList()).size)
    }
}
