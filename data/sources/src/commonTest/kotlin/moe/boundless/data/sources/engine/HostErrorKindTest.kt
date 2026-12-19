package moe.boundless.data.sources.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostErrorKindTest {
    @Test
    fun `every kind is found again by its wire name`() {
        for (kind in HostErrorKind.entries) {
            assertEquals(kind, HostErrorKind.fromWire(kind.wire))
        }
    }

    @Test
    fun `the wire names are the four the prelude sends`() {
        assertEquals(listOf("source", "blocked", "challenge", "notFound"), HostErrorKind.entries.map { it.wire })
    }

    @Test
    fun `an unknown or missing kind is no kind`() {
        assertNull(HostErrorKind.fromWire("Blocked"))
        assertNull(HostErrorKind.fromWire("other"))
        assertNull(HostErrorKind.fromWire(null))
    }
}
