package moe.boundless.data.library.backup.library

import moe.boundless.core.model.backup.BackupCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The rule that decides what a file's shelves become, without a database. */
class ShelfPlanTest {
    private fun plan(
        file: List<BackupCategory>,
        existing: List<ExistingShelf> = emptyList(),
        ids: Iterator<String> = generateSequence(0) { it + 1 }.map { uuid(500 + it) }.iterator(),
    ) = ShelfPlan.build(file, existing) { ids.next() }

    @Test
    fun `a uuid is written in five groups of hex digits`() {
        assertTrue(isUuidShaped("123e4567-e89b-12d3-a456-426614174000"))
        assertTrue(isUuidShaped("123E4567-E89B-12D3-A456-426614174000"))
        assertFalse(isUuidShaped("123e4567e89b12d3a456426614174000"))
        assertFalse(isUuidShaped("123e4567-e89b-12d3-a456-42661417400"))
        assertFalse(isUuidShaped("123e4567-e89b-12d3-a456-42661417400g"))
        assertFalse(isUuidShaped("123e4567-e89b-12d3-a456_426614174000"))
        assertFalse(isUuidShaped(""))
        assertFalse(isUuidShaped("7"))
    }

    @Test
    fun `a shelf is matched by name ignoring case and spaces`() {
        val plan = plan(listOf(shelf("f", "  ACTION ")), listOf(ExistingShelf("here", "action")))

        assertEquals(emptyList(), plan.created)
        assertEquals(mapOf("f" to "here"), plan.remap)
    }

    @Test
    fun `an id from the generator that is taken is drawn again`() {
        val ids = listOf(uuid(1), uuid(1), uuid(2)).iterator()

        val plan = plan(listOf(shelf("not-a-uuid", "New")), listOf(ExistingShelf(uuid(1), "other")), ids)

        assertEquals(listOf(uuid(2)), plan.created.map { it.id })
    }

    @Test
    fun `two shelves of the file never get one id`() {
        val plan = plan(listOf(shelf(uuid(1), "One", 0), shelf(uuid(1), "Two", 1)))

        assertEquals(listOf(uuid(1), uuid(500)), plan.created.map { it.id })
        assertEquals(mapOf(uuid(1) to uuid(500)), plan.remap)
    }

    @Test
    fun `the shelves are created in the stable order of their sort order`() {
        val plan = plan(listOf(shelf("c", "C", 2), shelf("b1", "B1", 1), shelf("b2", "B2", 1), shelf("a", "A", 0)))

        assertEquals(listOf("A", "B1", "B2", "C"), plan.created.map { it.name })
    }

    @Test
    fun `the name is stored cleaned and the options stay with the record`() {
        val plan = plan(listOf(shelf("f", "  Fantasy  ", manualOrder = listOf("ext:1"))))

        val made = plan.created.single()
        assertEquals("Fantasy", made.name)
        assertEquals("fantasy", made.nameKey)
        assertEquals(listOf("ext:1"), made.record.manualOrder)
    }

    @Test
    fun `deleted shelves and shelves without a name are not created`() {
        val plan = plan(listOf(shelf("d", "Gone", deleted = true), shelf("b", "\t "), shelf("k", "Kept")))

        assertEquals(listOf("Kept"), plan.created.map { it.name })
        assertEquals(1, plan.unreadable)
        assertEquals(setOf("k"), plan.remap.keys)
    }
}
