package moe.boundless.kmp.ui.components

import moe.boundless.core.common.NavRequest
import kotlin.test.Test
import kotlin.test.assertEquals

class NavRequestEffectTest {
    @Test
    fun `the destination is performed and then the request is acknowledged`() {
        val events = mutableListOf<String>()
        handleNavRequest(NavRequest(id = 4, destination = "series"), perform = { events += "go $it" }, onHandled = { events += "done $it" })
        assertEquals(listOf("go series", "done 4"), events)
    }

    @Test
    fun `a second request for the same place has its own id and is acknowledged on its own`() {
        val handled = mutableListOf<Long>()
        val first = NavRequest(id = 1, destination = "series")
        val second = NavRequest(id = 2, destination = "series")
        handleNavRequest(first, perform = {}, onHandled = { handled += it })
        handleNavRequest(second, perform = {}, onHandled = { handled += it })
        assertEquals(listOf(1L, 2L), handled)
    }
}
