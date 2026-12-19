package moe.boundless.data.account.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class SameShapeTest {
    private fun row(vararg keys: String) = JsonObject(keys.associateWith { JsonPrimitive(1) })

    @Test
    fun `rows with and without a cover go in separate bodies`() {
        val bodies = listOf(row("a", "cover"), row("a"), row("a", "cover")).sameShape()

        assertEquals(2, bodies.size)
        assertEquals(listOf(2, 1), bodies.map { it.size })
    }

    @Test
    fun `rows that all match stay in one body`() {
        assertEquals(1, listOf(row("a", "b"), row("b", "a")).sameShape().size)
    }

    @Test
    fun `no rows send nothing`() {
        assertEquals(0, emptyList<JsonObject>().sameShape().size)
    }
}
