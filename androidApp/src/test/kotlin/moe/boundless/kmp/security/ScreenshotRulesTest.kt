package moe.boundless.kmp.security

import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.core.model.security.TitleSafety
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenshotRulesTest {
    @Test
    fun `allow never secures the window`() {
        assertFalse(ScreenshotRules.shouldSecure(ScreenshotPolicy.Allow, incognito = true, safety = TitleSafety.Restricted))
    }

    @Test
    fun `block always secures it every time`() {
        assertTrue(ScreenshotRules.shouldSecure(ScreenshotPolicy.BlockAlways, incognito = false, safety = null))
    }

    @Test
    fun `mature and incognito secures during incognito or an open mature title`() {
        val policy = ScreenshotPolicy.BlockBySafety
        assertFalse(ScreenshotRules.shouldSecure(policy, incognito = false, safety = null))
        assertFalse(ScreenshotRules.shouldSecure(policy, incognito = false, safety = TitleSafety.Safe))
        assertTrue(ScreenshotRules.shouldSecure(policy, incognito = true, safety = null))
        assertTrue(ScreenshotRules.shouldSecure(policy, incognito = false, safety = TitleSafety.Mature))
        assertTrue(ScreenshotRules.shouldSecure(policy, incognito = false, safety = TitleSafety.Restricted))
    }

    @Test
    fun `hide in the app switcher secures the window only below the recents switch`() {
        assertTrue(ScreenshotRules.flagSecure(secure = false, hideInSwitcher = true, api = 32))
        assertFalse(ScreenshotRules.flagSecure(secure = false, hideInSwitcher = true, api = 33))
        assertFalse(ScreenshotRules.flagSecure(secure = false, hideInSwitcher = false, api = 30))
    }

    @Test
    fun `a secure policy stays secure whatever the switcher setting`() {
        assertTrue(ScreenshotRules.flagSecure(secure = true, hideInSwitcher = false, api = 34))
    }
}
