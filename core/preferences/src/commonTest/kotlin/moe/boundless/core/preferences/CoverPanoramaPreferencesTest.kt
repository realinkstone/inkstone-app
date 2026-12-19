package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import kotlin.test.Test
import kotlin.test.assertEquals

class CoverPanoramaPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: CoverPanoramaPreferences = DataStoreCoverPanoramaPreferences(store)

    @Test
    fun `a fresh install is off smooth moving and normal`() =
        runTest {
            assertEquals(CoverPanoramaSettings(), preferences.current())
        }

    @Test
    fun `every choice is remembered`() =
        runTest {
            val chosen = CoverPanoramaSettings(enabled = true, look = PanoramaLook.Hazy, motion = false, speed = PanoramaSpeed.Fast)

            preferences.update { chosen }

            assertEquals(chosen, preferences.settings.first())
        }

    @Test
    fun `one change keeps the rest`() =
        runTest {
            preferences.update { it.copy(enabled = true, look = PanoramaLook.Crisp) }
            preferences.update { it.copy(speed = PanoramaSpeed.Slow) }

            assertEquals(
                CoverPanoramaSettings(enabled = true, look = PanoramaLook.Crisp, speed = PanoramaSpeed.Slow),
                preferences.current(),
            )
        }
}
