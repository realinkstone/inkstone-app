package moe.boundless.desktop

import moe.boundless.desktop.app.DesktopBuild
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopBuildTest {
    @Test
    fun `the version and build come from the build file`() {
        assertTrue(Regex("""\d+\.\d+\.\d+""").matches(DesktopBuild.VERSION), "version is ${DesktopBuild.VERSION}")
        assertTrue(DesktopBuild.NUMBER > 0, "build is ${DesktopBuild.NUMBER}")
    }

    @Test
    fun `the user agent carries the version`() {
        assertEquals("BoundlessReader/${DesktopBuild.VERSION} (Windows)", DesktopBuild.USER_AGENT)
    }
}
