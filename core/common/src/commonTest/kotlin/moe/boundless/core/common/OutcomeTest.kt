package moe.boundless.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OutcomeTest {
    private val failure: Outcome<Int> = Outcome.Failure(AppError.Network("offline"))

    @Test
    fun `map transforms a success and leaves a failure alone`() {
        assertEquals(Outcome.Success(4), Outcome.Success(2).map { it * 2 })
        assertEquals(failure, failure.map { it * 2 })
    }

    @Test
    fun `flatMap chains successes and stops at the first failure`() {
        assertEquals(Outcome.Success("2"), Outcome.Success(2).flatMap { Outcome.Success(it.toString()) })
        assertEquals(failure, Outcome.Success(2).flatMap { failure })
    }

    @Test
    fun `fold picks the branch that matches`() {
        assertEquals("ok 2", Outcome.Success(2).fold({ "ok $it" }, { "bad" }))
        assertEquals("bad offline", failure.fold({ "ok" }, { "bad ${it.message}" }))
    }

    @Test
    fun `getOrNull is null for a failure`() {
        assertEquals(2, Outcome.Success(2).getOrNull())
        assertNull(failure.getOrNull())
    }
}
