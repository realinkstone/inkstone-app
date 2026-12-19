package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals

class ReleaseDaysTest {
    @Test
    fun `an old single weekday code reads as that one day`() {
        assertEquals(ReleaseDays.bit(4), ReleaseDays.maskOf(4))
        assertEquals(0, ReleaseDays.maskOf(0))
    }

    @Test
    fun `one day keeps its plain number and several days keep a mask`() {
        assertEquals(6, ReleaseDays.encode(ReleaseDays.bit(6)))
        val weekend = ReleaseDays.bit(6) or ReleaseDays.bit(7)
        assertEquals(weekend, ReleaseDays.maskOf(ReleaseDays.encode(weekend)))
        assertEquals(listOf(6, 7), ReleaseDays.days(weekend))
    }

    @Test
    fun `names are joined the way a reader says them`() {
        assertEquals("Saturday", ReleaseDays.join(listOf("Saturday")))
        assertEquals("Saturday and Sunday", ReleaseDays.join(listOf("Saturday", "Sunday")))
        assertEquals("Monday, Wednesday and Friday", ReleaseDays.join(listOf("Monday", "Wednesday", "Friday")))
    }
}
