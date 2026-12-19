package moe.boundless.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class IdSequenceTest {
    @Test
    fun `ids count up from one`() {
        val ids = IdSequence()

        assertEquals(listOf(1L, 2L, 3L), listOf(ids.next(), ids.next(), ids.next()))
    }

    @Test
    fun `two requests for the same place are different requests`() {
        val ids = IdSequence()

        val first = NavRequest(ids.next(), "series")
        val second = NavRequest(ids.next(), "series")

        assertNotEquals(first, second)
    }

    @Test
    fun `sequences are independent`() {
        assertEquals(IdSequence().next(), IdSequence().next())
    }
}
