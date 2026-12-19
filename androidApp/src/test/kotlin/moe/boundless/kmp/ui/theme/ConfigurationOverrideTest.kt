package moe.boundless.kmp.ui.theme

import android.content.res.Configuration
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.ChromeFinish
import kotlin.test.Test
import kotlin.test.assertEquals

/** The night bit the theme writes into the Compose configuration, which `isSystemInDarkTheme()` reads. */
class ConfigurationOverrideTest {
    private val night = Configuration.UI_MODE_NIGHT_MASK

    @Test
    fun `dark sets the night bit`() {
        val set = nightUiMode(Configuration.UI_MODE_NIGHT_NO or Configuration.UI_MODE_TYPE_NORMAL, dark = true)
        assertEquals(Configuration.UI_MODE_NIGHT_YES, set and night)
    }

    @Test
    fun `light clears the night bit to no`() {
        val cleared = nightUiMode(Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL, dark = false)
        assertEquals(Configuration.UI_MODE_NIGHT_NO, cleared and night)
    }

    @Test
    fun `an undefined night state is decided too`() {
        assertEquals(Configuration.UI_MODE_NIGHT_YES, nightUiMode(0, dark = true) and night)
        assertEquals(Configuration.UI_MODE_NIGHT_NO, nightUiMode(0, dark = false) and night)
    }

    @Test
    fun `the ui type bits survive`() {
        val television = Configuration.UI_MODE_TYPE_TELEVISION
        assertEquals(television, nightUiMode(television or Configuration.UI_MODE_NIGHT_NO, dark = true) and Configuration.UI_MODE_TYPE_MASK)
        assertEquals(
            television,
            nightUiMode(television or Configuration.UI_MODE_NIGHT_YES, dark = false) and Configuration.UI_MODE_TYPE_MASK,
        )
    }

    @Test
    fun `a mode that already matches comes back unchanged`() {
        val dark = Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL
        val light = Configuration.UI_MODE_NIGHT_NO or Configuration.UI_MODE_TYPE_NORMAL
        assertEquals(dark, nightUiMode(dark, dark = true))
        assertEquals(light, nightUiMode(light, dark = false))
    }

    @Test
    fun `the look decides the bit whatever the phone says`() {
        val darkLook = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
        val lightLook = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Light)
        val phoneDark = Configuration.UI_MODE_NIGHT_YES
        val phoneLight = Configuration.UI_MODE_NIGHT_NO
        assertEquals(Configuration.UI_MODE_NIGHT_NO, nightUiMode(phoneDark, dark = lightLook.dark) and night)
        assertEquals(Configuration.UI_MODE_NIGHT_YES, nightUiMode(phoneLight, dark = darkLook.dark) and night)
    }
}
