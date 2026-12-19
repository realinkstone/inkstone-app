package moe.boundless.data.testing

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FakeAppearancePreferencesTest {
    @Test
    fun `the fake starts at the defaults and applies an update`() =
        runTest {
            val appearance = FakeAppearancePreferences()
            assertEquals(AppearanceSettings(), appearance.settings.first())

            appearance.update { it.copy(accentId = "mint", mode = AppearanceMode.Light) }

            assertEquals(AppearanceSettings(accentId = "mint", mode = AppearanceMode.Light), appearance.settings.first())
            assertEquals("mint", appearance.current.accentId)
        }

    @Test
    fun `the fake repairs a raw text scale`() =
        runTest {
            val appearance = FakeAppearancePreferences()

            appearance.update { it.copy(uiTextScale = 1.12) }

            assertEquals(1.1, appearance.current.uiTextScale)
        }

    @Test
    fun `the fake applies the first run once`() =
        runTest {
            val appearance = FakeAppearancePreferences()
            assertFalse(appearance.stored)

            appearance.ensureFirstRun(LookPlatform.Mac)
            assertEquals(ChromeFinish.Glass, appearance.current.finish)
            assertTrue(appearance.stored)

            appearance.update { it.copy(finish = ChromeFinish.Flat) }
            appearance.ensureFirstRun(LookPlatform.Mac)
            assertEquals(ChromeFinish.Flat, appearance.current.finish)
        }

    @Test
    fun `a stored fake gets no first run`() =
        runTest {
            val appearance = FakeAppearancePreferences(stored = true)

            appearance.ensureFirstRun(LookPlatform.Mac)

            assertEquals(AppearanceSettings(), appearance.current)
        }
}
