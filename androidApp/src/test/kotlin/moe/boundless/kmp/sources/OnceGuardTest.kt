package moe.boundless.kmp.sources

import kotlin.test.Test
import kotlin.test.assertEquals

class OnceGuardTest {
    @Test
    fun `the first call runs and the later ones do not`() {
        val guard = OnceGuard()
        var runs = 0
        guard.runOnce { runs++ }
        guard.runOnce { runs++ }
        guard.runOnce { runs++ }
        assertEquals(1, runs)
    }

    @Test
    fun `two guards are independent`() {
        var runs = 0
        OnceGuard().runOnce { runs++ }
        OnceGuard().runOnce { runs++ }
        assertEquals(2, runs)
    }

    @Test
    fun `a leaving screen that is asked twice leaves once`() {
        val guard = OnceGuard()
        val left = mutableListOf<String>()
        // The phase and the navigation request both ask to close after a remove.
        guard.runOnce { left += "phase" }
        guard.runOnce { left += "request" }
        assertEquals(listOf("phase"), left)
    }
}
