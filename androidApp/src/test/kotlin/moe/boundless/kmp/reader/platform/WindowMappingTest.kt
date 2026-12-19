package moe.boundless.kmp.reader.platform

import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.rules.WindowPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowMappingTest {
    private val quiet = WindowPlan(immersive = false, contentInCutout = false, keepAwake = false, orientation = RotationLock.Automatic)

    @Test
    fun `a plan that hides nothing shows the bars and leaves the cutout alone`() {
        val constants = WindowMapping.of(quiet, sdk = 36)

        assertFalse(constants.hideBars)
        assertNull(constants.cutoutMode)
        assertFalse(constants.keepScreenOn)
    }

    @Test
    fun `an immersive plan hides the bars and brings them back by a swipe`() {
        val constants = WindowMapping.of(quiet.copy(immersive = true), sdk = 36)

        assertTrue(constants.hideBars)
        // WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE, which is sticky immersive mode.
        assertEquals(2, constants.barsBehavior)
    }

    @Test
    fun `content in the cutout is short edges before API 30 and always from it`() {
        val plan = quiet.copy(immersive = true, contentInCutout = true)

        assertEquals(1, WindowMapping.of(plan, sdk = 29).cutoutMode)
        assertEquals(3, WindowMapping.of(plan, sdk = 30).cutoutMode)
        assertEquals(3, WindowMapping.of(plan, sdk = 36).cutoutMode)
    }

    @Test
    fun `keep awake maps to the screen on flag`() {
        assertTrue(WindowMapping.of(quiet.copy(keepAwake = true), sdk = 36).keepScreenOn)
    }

    @Test
    fun `each rotation lock maps to its requested orientation`() {
        // ActivityInfo: FULL_USER 13, USER_PORTRAIT 12, USER_LANDSCAPE 11, PORTRAIT 1.
        assertEquals(13, WindowMapping.orientationOf(RotationLock.Automatic))
        assertEquals(12, WindowMapping.orientationOf(RotationLock.Portrait))
        assertEquals(11, WindowMapping.orientationOf(RotationLock.Landscape))
        assertEquals(1, WindowMapping.orientationOf(RotationLock.PortraitUp))
        assertEquals(
            RotationLock.entries.size,
            RotationLock.entries
                .map(WindowMapping::orientationOf)
                .toSet()
                .size,
        )
    }
}
