package moe.boundless.kmp.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The connection maps what the list under it did to the tracker, in Compose's sign: negative y is toward the end of the content. */
class BarScrollConnectionTest {
    private val moves = mutableListOf<BarMove>()
    private var active = true
    private val connection = BarScrollConnection(BarScrollTracker(), { active }, { moves += it })

    private fun scroll(
        consumedY: Float,
        availableY: Float = 0f,
    ): Offset = connection.onPostScroll(Offset(0f, consumedY), Offset(0f, availableY), NestedScrollSource.UserInput)

    @Test
    fun `a scroll the list took toward the end hides the bar`() {
        scroll(consumedY = -300f)

        assertEquals(listOf(BarMove.Hide), moves)
    }

    @Test
    fun `a scroll the list took toward the start brings it back`() {
        scroll(consumedY = -300f)
        scroll(consumedY = 80f)

        assertEquals(listOf(BarMove.Hide, BarMove.Show), moves)
    }

    @Test
    fun `a pull the list could not take at the top brings it back`() {
        scroll(consumedY = -300f)
        scroll(consumedY = 0f, availableY = 40f)

        assertEquals(listOf(BarMove.Hide, BarMove.Show), moves)
    }

    @Test
    fun `a scroll with no vertical part moves nothing`() {
        connection.onPostScroll(Offset(25f, 0f), Offset.Zero, NestedScrollSource.UserInput)

        assertTrue(moves.isEmpty())
    }

    @Test
    fun `nothing hides while hiding is off`() {
        active = false

        scroll(consumedY = -300f)

        assertTrue(moves.isEmpty())
    }

    @Test
    fun `turning hiding off brings a hidden bar back on the next scroll`() {
        scroll(consumedY = -300f)
        active = false
        scroll(consumedY = -300f)

        assertEquals(listOf(BarMove.Hide, BarMove.Show), moves)
    }

    @Test
    fun `the connection only watches and consumes none of the scroll`() {
        assertEquals(Offset.Zero, scroll(consumedY = -300f))
        assertEquals(Offset.Zero, scroll(consumedY = 80f, availableY = 20f))
    }
}
