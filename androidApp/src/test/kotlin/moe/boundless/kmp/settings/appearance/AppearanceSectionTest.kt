package moe.boundless.kmp.settings.appearance

import kotlin.test.Test
import kotlin.test.assertEquals

/** The sections of the Appearance page, their order and the keys and content types the lazy list gives them. */
class AppearanceSectionTest {
    @Test
    fun `the page reads accent to more with the nav bar after theme`() {
        assertEquals(
            listOf(
                AppearanceSection.Accent,
                AppearanceSection.AppIcon,
                AppearanceSection.Display,
                AppearanceSection.Theme,
                AppearanceSection.NavBar,
                AppearanceSection.Interface,
                AppearanceSection.Catalogue,
                AppearanceSection.FrameRate,
                AppearanceSection.More,
            ),
            AppearanceSection.entries,
        )
    }

    @Test
    fun `every section has a key of its own`() {
        val keys = AppearanceSection.entries.map { it.name }

        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `the cards share one content type`() {
        assertEquals(
            1,
            AppearanceSection.entries
                .map { it.contentType }
                .toSet()
                .size,
        )
    }
}
