package moe.boundless.desktop.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExternalLinksTest {
    @Test
    fun `a web address is one a browser may be given`() {
        assertTrue(ExternalLinks.isWebAddress("https://github.com/BoundlessReader/Boundless/releases/tag/v3.4.0"))
        assertTrue(ExternalLinks.isWebAddress("HTTP://example.com"))
    }

    @Test
    fun `an address that is not on the web is refused`() {
        assertFalse(ExternalLinks.isWebAddress("file:///C:/Windows/System32/calc.exe"))
        assertFalse(ExternalLinks.isWebAddress("javascript:alert(1)"))
        assertFalse(ExternalLinks.isWebAddress("ms-settings:privacy"))
        assertFalse(ExternalLinks.isWebAddress("\\\\server\\share\\a.exe"))
        assertFalse(ExternalLinks.isWebAddress("not a url at all"))
        assertFalse(ExternalLinks.isWebAddress(""))
    }
}
