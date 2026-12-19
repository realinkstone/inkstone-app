package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PayloadReadsTest {
    private val payload =
        obj(
            "text" to JsonPrimitive("a"),
            "number" to JsonPrimitive(5),
            "digits" to JsonPrimitive("5"),
            "fraction" to JsonPrimitive(1.5),
            "yes" to JsonPrimitive(true),
            "quoted" to JsonPrimitive("true"),
            "nothing" to JsonNull,
        )

    @Test
    fun `text is read only from a string`() {
        assertEquals("a", payload.textOrNull("text"))
        assertNull(payload.textOrNull("number"))
        assertNull(payload.textOrNull("nothing"))
        assertNull(payload.textOrNull("missing"))
    }

    @Test
    fun `a whole number is read only from a JSON number`() {
        assertEquals(5L, payload.wholeNumberOrNull("number"))
        assertNull(payload.wholeNumberOrNull("digits"))
        assertNull(payload.wholeNumberOrNull("fraction"))
        assertNull(payload.wholeNumberOrNull("text"))
        assertNull(payload.wholeNumberOrNull("nothing"))
    }

    @Test
    fun `a flag is read only from a JSON boolean`() {
        assertEquals(true, payload.flagOrNull("yes"))
        assertNull(payload.flagOrNull("quoted"))
        assertNull(payload.flagOrNull("number"))
    }
}
