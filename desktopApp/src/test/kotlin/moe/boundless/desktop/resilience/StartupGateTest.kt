package moe.boundless.desktop.resilience

import moe.boundless.core.database.DatabaseState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartupGateTest {
    @Test
    fun `a native library that will not load is a failure to show, not a crash`() {
        val failure = StartupGate.probe { throw UnsatisfiedLinkError("skiko-windows-x64.dll: Can't find dependent libraries") }

        assertEquals(StartupProblem.MissingRuntime, failure?.problem)
    }

    @Test
    fun `an error inside a static setup is caught too`() {
        val failure =
            StartupGate.probe {
                throw ExceptionInInitializerError(UnsatisfiedLinkError("VCRUNTIME140_1.dll was not found"))
            }

        assertEquals(StartupProblem.MissingRuntime, failure?.problem)
    }

    @Test
    fun `a start with everything in place passes`() {
        assertNull(StartupGate.probe { })
    }

    @Test
    fun `the real native libraries load on this machine`() {
        assertNull(StartupGate.probe(), "skiko and jna load with the runtime that is installed here")
    }

    @Test
    fun `a graphics failure and anything else are told apart`() {
        assertEquals(StartupProblem.Graphics, StartupGate.classify(RuntimeException("Direct3D device could not be created")))
        assertEquals(StartupProblem.Graphics, StartupGate.classify(skikoRenderException()))
        assertEquals(StartupProblem.Other, StartupGate.classify(IllegalStateException("something else")))
    }

    @Test
    fun `the dialog for a missing runtime names the exact fix`() {
        val text =
            StartupGate.message(
                StartupFailure(StartupProblem.MissingRuntime, UnsatisfiedLinkError("skiko-windows-x64.dll: Can't find")),
            )

        assertTrue("winget install Microsoft.VCRedist.2015+.x64" in text)
        assertTrue("https://aka.ms/vs/17/release/vc_redist.x64.exe" in text)
        // The libraries of the app do not name the runtime themselves, so the dialog says what failed and does not claim the cause.
        assertTrue("Detail: UnsatisfiedLinkError: skiko-windows-x64.dll: Can't find" in text)
        assertTrue("usually means" in text)
    }

    @Test
    fun `the dialog for a graphics failure points to the safe render flag`() {
        val text = StartupGate.message(StartupFailure(StartupProblem.Graphics, RuntimeException("Direct3D")))

        assertTrue("--safe-render" in text)
    }

    @Test
    fun `a library a newer version wrote stops the start with what to do and one this version reads does not`() {
        assertNull(StartupGate.newerLibrary(DatabaseState.Usable))

        val failure = StartupGate.newerLibrary(DatabaseState.Newer(found = 19, known = 18))

        assertEquals(StartupProblem.NewerLibrary, failure?.problem)
        val text = StartupGate.message(failure!!)
        assertTrue("newer version of Boundless" in text)
        assertTrue("Nothing in it was changed" in text)
        assertTrue("Database version 19 newer than config version 18" in text)
    }
}
