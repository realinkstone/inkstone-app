package moe.boundless.core.model.catalog

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class CatalogAliasesTest {
    private fun key(title: String) = catalogGroupKey(title, SeriesRef("s", title))

    private val orv =
        CatalogNames(
            record = "AniList:119257",
            names =
                listOf(
                    "Omniscient Reader's Viewpoint",
                    "Omniscient Reader",
                    "ORV",
                    "Jeonjijeok Dokja Sijeom",
                    "전지적 독자 시점",
                ),
        )

    @Test
    fun `a title the database knows under another name is renamed to the database's name`() {
        val alias = CatalogAliases.plan("Omniscient Reader", orv)!!

        assertEquals("omniscientreader", alias.compact)
        assertEquals("omniscientreadersviewpoint", alias.canonical)
        assertEquals("AniList:119257", alias.record)
    }

    @Test
    fun `renamed keys of both names are one key`() {
        val alias = CatalogAliases.plan("Omniscient Reader", orv)!!

        assertNotEquals(key("Omniscient Reader"), key("Omniscient Reader's Viewpoint"))
        assertEquals(key("Omniscient Reader's Viewpoint"), CatalogAliases.rename(key("Omniscient Reader"), alias.canonical))
    }

    @Test
    fun `the sequel and numbers and editions and novel tag stay when a key is renamed`() {
        val alias = CatalogAliases.plan("Omniscient Reader", orv)!!
        val colored = key("Omniscient Reader (Official Colored)")

        val renamed = CatalogAliases.rename(colored, alias.canonical)

        assertEquals(key("Omniscient Reader's Viewpoint (Official Colored)"), renamed)
        assertNotEquals(key("Omniscient Reader's Viewpoint"), renamed)
    }

    @Test
    fun `a title that is already the database's name has no alias`() {
        assertNull(CatalogAliases.plan("Omniscient Reader's Viewpoint", orv))
        assertNull(CatalogAliases.plan("omniscient reader's viewpoint!", orv))
    }

    @Test
    fun `an answer that does not name what was asked gives no alias`() {
        assertNull(CatalogAliases.plan("Omniscient Reader Fan Fiction", orv))
        assertNull(CatalogAliases.plan("Solo Leveling", orv))
    }

    @Test
    fun `no answer and no names and names too short give no alias`() {
        assertNull(CatalogAliases.plan("Omniscient Reader", null))
        assertNull(CatalogAliases.plan("Omniscient Reader", CatalogNames("x:1", emptyList())))
        assertNull(CatalogAliases.plan("Ab", CatalogNames("x:2", listOf("Abcdef", "Ab"))))
        assertNull(CatalogAliases.plan("Abcdef", CatalogNames("x:3", listOf("Ab", "Abcdef"))))
    }

    @Test
    fun `a name written another way is the same name`() {
        val alias = CatalogAliases.plan("OMNISCIENT  READER!", orv)

        assertEquals("omniscientreader", alias?.compact)
    }

    @Test
    fun `a title of its own is never renamed`() {
        assertNull(CatalogAliases.compactOfKey("solo:src:12"))
        assertEquals("solo:src:12", CatalogAliases.rename("solo:src:12", "anything"))
        assertEquals("omniscientreader", CatalogAliases.compactOfKey(key("Omniscient Reader")))
    }

    @Test
    fun `a key without a bar is left as it is`() {
        assertEquals("plain", CatalogAliases.rename("plain", "x"))
    }
}
