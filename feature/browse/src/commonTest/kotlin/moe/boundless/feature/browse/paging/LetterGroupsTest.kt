package moe.boundless.feature.browse.paging

import moe.boundless.feature.browse.LetterGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LetterGroupsTest {
    @Test
    fun `a title files under its first letter and anything else under a hash`() {
        assertEquals("A", LetterGroups.letterOf("  apple"))
        assertEquals("Z", LetterGroups.letterOf("Zeta"))
        assertEquals("#", LetterGroups.letterOf("7 Days"))
        assertEquals("#", LetterGroups.letterOf(""))
        assertEquals("#", LetterGroups.letterOf("あい"))
        assertEquals("#", LetterGroups.letterOf("ßtar"))
    }

    @Test
    fun `titles in order are confirmed shuffled ones are not`() {
        assertTrue(LetterGroups.alphaOrderConfirmed(listOf("Apple", "Bear", "Bee", "Cat")))
        assertFalse(LetterGroups.alphaOrderConfirmed(listOf("Zed", "Apple", "Mango", "Bear", "Yak")))
        assertTrue(LetterGroups.alphaOrderConfirmed(listOf("Cat", "Bee", "Bear", "Apple"), reverse = true))
        assertFalse(LetterGroups.alphaOrderConfirmed(listOf("Apple", "Apple"), minLetters = 2))
    }

    @Test
    fun `bands keep the order of the titles and hold their indices`() {
        val groups = LetterGroups.of(listOf("#1 Hero", "Apple", "Axe", "Bear", "Cat", "Cow"))

        assertEquals(
            listOf(
                LetterGroup("#", listOf(0)),
                LetterGroup("A", listOf(1, 2)),
                LetterGroup("B", listOf(3)),
                LetterGroup("C", listOf(4, 5)),
            ),
            groups,
        )
    }

    @Test
    fun `a Z to A feed bands from Z down`() {
        val groups = LetterGroups.of(listOf("Zed", "Yak", "Yew", "Bee"), reverse = true)

        assertEquals(listOf("Z", "Y", "B"), groups?.map { it.letter })
    }

    @Test
    fun `a feed that is not in order has no bands and one letter is one band`() {
        assertNull(LetterGroups.of(listOf("Zed", "Apple", "Mango", "Bear", "Yak")))
        assertEquals(listOf(LetterGroup("A", listOf(0, 1, 2))), LetterGroups.of(listOf("Ant", "Ape", "Axe")))
    }
}
