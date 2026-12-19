package moe.boundless.kmp.perf

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The pure parts behind the Android tracer: the section name limit, the cookie counter and the on and off switch. */
class TraceSectionsTest {
    @Test
    fun `a name of 127 characters stays whole`() {
        val name = "a".repeat(127)

        assertEquals(name, sectionName(name))
    }

    @Test
    fun `a name of 128 characters is cut to 127`() {
        val name = "b".repeat(128)

        val cut = sectionName(name)

        assertEquals(127, cut.length)
        assertEquals(name.take(127), cut)
    }

    @Test
    fun `a short name is left alone`() {
        assertEquals("source.search", sectionName("source.search"))
    }

    @Test
    fun `the limit is the one the trace API documents`() {
        assertEquals(127, MAX_SECTION_NAME_LENGTH)
    }

    @Test
    fun `successive cookies differ`() {
        val cookies = CookieSource()

        val first = cookies.next()
        val second = cookies.next()
        val third = cookies.next()

        assertEquals(3, setOf(first, second, third).size)
    }

    @Test
    fun `a thousand cookies from several threads never repeat`() {
        val cookies = CookieSource()
        val seen = ConcurrentHashMap.newKeySet<Int>()
        val threads = 8
        val perThread = 125
        val start = CountDownLatch(1)
        val workers =
            List(threads) {
                Thread {
                    start.await()
                    repeat(perThread) { seen += cookies.next() }
                }.also { it.start() }
            }

        start.countDown()
        workers.forEach { it.join() }

        assertEquals(threads * perThread, seen.size)
    }

    @Test
    fun `the cookie counter wraps to zero after the largest int`() {
        val cookies = CookieSource(start = Int.MAX_VALUE)

        assertEquals(Int.MAX_VALUE, cookies.next())
        assertEquals(0, cookies.next())
        assertEquals(1, cookies.next())
    }

    @Test
    fun `a cookie is never negative`() {
        val cookies = CookieSource(start = Int.MAX_VALUE - 2)

        repeat(6) { assertTrue(cookies.next() >= 0) }
    }

    @Test
    fun `the switch reads its source every time`() {
        var on = false
        val switch = TracingSwitch { on }

        assertFalse(switch.isOn)
        on = true
        assertTrue(switch.isOn)
        on = false
        assertFalse(switch.isOn)
    }

    @Test
    fun `cookies of two sources are independent`() {
        val a = CookieSource(start = 10)
        val b = CookieSource(start = 20)

        assertEquals(10, a.next())
        assertEquals(20, b.next())
        assertNotEquals(a.next(), b.next())
    }
}
