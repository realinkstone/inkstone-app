package moe.boundless.kmp.library.home

import kotlin.test.Test
import kotlin.test.assertEquals

class CardInfoTextTest {
    @Test
    fun `the parts that exist are joined with a middle dot`() {
        assertEquals("Completed \u00b7 40 ch \u00b7 8.5", CardInfoText.join("Completed", "40 ch", "8.5"))
        assertEquals("40 ch", CardInfoText.join(null, "40 ch", null))
        assertEquals("Ongoing \u00b7 8.5", CardInfoText.join("Ongoing", null, "8.5"))
    }

    @Test
    fun `nothing known is an empty line`() {
        assertEquals("", CardInfoText.join(null, null, null))
    }
}
