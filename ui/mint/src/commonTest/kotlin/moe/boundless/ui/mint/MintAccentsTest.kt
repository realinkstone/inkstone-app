package moe.boundless.ui.mint

import kotlin.test.Test
import kotlin.test.assertEquals

class MintAccentsTest {
    @Test
    fun `an unknown or missing id is gold`() {
        assertEquals("boundless", MintAccents.byId(null).id)
        assertEquals("boundless", MintAccents.byId("materialYou").id)
    }

    @Test
    fun `older stored ids keep their choice`() {
        assertEquals("mono", MintAccents.byId("monochrome").id)
        assertEquals("nova", MintAccents.byId("cosmicOrange").id)
        assertEquals("bone", MintAccents.byId("void").id)
        assertEquals("mint", MintAccents.byId("mint").id)
    }

    @Test
    fun `there are ten accents with distinct ids`() =
        assertEquals(
            10,
            MintAccents.all
                .map { it.id }
                .toSet()
                .size,
        )
}
