package moe.boundless.desktop

import moe.boundless.desktop.app.Smoke
import kotlin.test.Test
import kotlin.test.assertTrue

/** The checks the installed app runs with `--smoke`, run here against the development runtime. */
class SmokeTest {
    @Test
    fun `every check of the smoke run passes`() {
        val report = StringBuilder()

        val passed = Smoke.run(report)

        assertTrue(passed, report.toString())
        assertTrue("All 9 checks passed." in report, report.toString())
    }
}
