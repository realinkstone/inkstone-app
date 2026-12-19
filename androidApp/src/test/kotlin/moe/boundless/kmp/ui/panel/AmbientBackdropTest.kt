package moe.boundless.kmp.ui.panel

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AmbientField
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The static ambient field of design 3.9 and when a page gets one. */
class AmbientBackdropTest {
    private val brand = AccentPalettes.boundless.brand

    @Test
    fun `there is one blob per brand stop`() {
        val blobs = AmbientBackdropRecipe.blobs(360f, 800f, brand)
        assertEquals(4, blobs.size)
        assertEquals(brand, blobs.map { it.color })
    }

    @Test
    fun `every blob has the radius of the field`() {
        val blobs = AmbientBackdropRecipe.blobs(360f, 800f, brand)
        val expected = (0.32 * 360 + 330).toFloat()
        for (blob in blobs) assertEquals(expected, blob.radius, 0.001f)
    }

    @Test
    fun `the blobs sit where the shared field puts them at the static time`() {
        val blobs = AmbientBackdropRecipe.blobs(360f, 800f, brand)
        val centers = AmbientField.centers(360.0, 800.0, AmbientField.STATIC_TIME)
        for (i in blobs.indices) {
            assertEquals(centers[i].x.toFloat(), blobs[i].x, 0.001f)
            assertEquals(centers[i].y.toFloat(), blobs[i].y, 0.001f)
        }
        // blob 0 at t = 0.2: x = 180 + cos(0.4 pi) 108, y = 440 + sin(0.4 pi 0.7) 256
        assertEquals(213.37f, blobs[0].x, 0.01f)
        assertEquals(637.25f, blobs[0].y, 0.05f)
    }

    @Test
    fun `an empty backdrop has no blobs`() {
        assertTrue(AmbientBackdropRecipe.blobs(0f, 800f, brand).isEmpty())
        assertTrue(AmbientBackdropRecipe.blobs(360f, 0f, brand).isEmpty())
    }

    @Test
    fun `a blob peaks at 5_8 percent and fades to nothing`() {
        val colors = AmbientField.blobColors(brand[1])
        assertEquals((0.058 * 255).roundToInt(), Argb.alpha(colors.first()))
        assertEquals(0, Argb.alpha(colors.last()))
    }

    @Test
    fun `normal and reduced effects draw no backdrop`() {
        val normal = PanelTheme(PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark))
        assertSame(Modifier, Modifier.ambientBackdrop(normal))
        val reduced =
            PanelTheme(
                LookResolver.resolve(
                    AppearanceSettings(finish = ChromeFinish.Glass, reduceVisualEffects = true),
                    LookEnvironment(platform = LookPlatform.Android),
                ),
            )
        assertTrue(reduced.isGlass, "painted glass stays")
        assertFalse(reduced.ambient)
        assertSame(Modifier, Modifier.ambientBackdrop(reduced))
    }

    @Test
    fun `liquid glass draws the backdrop`() {
        val glass = PanelTheme(PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark))
        assertTrue(glass.ambient)
        assertNotSame(Modifier, Modifier.ambientBackdrop(glass))
    }

    @Test
    fun `a page gets its own field only with an ambient look and no backdrop behind`() {
        val glass = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark)
        val flat = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
        assertTrue(PageBackdrops.shows(glass, behind = false))
        assertFalse(PageBackdrops.shows(glass, behind = true))
        assertFalse(PageBackdrops.shows(flat, behind = false))
        assertFalse(PageBackdrops.shows(flat, behind = true))
    }

    @Test
    fun `a page over the app backdrop is clear and a page of its own paints the page color`() {
        val glass = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Light)
        assertEquals(Color.Transparent, PageBackdrops.pageColor(glass, behind = true))
        assertEquals(glass.surface.background, PageBackdrops.pageColor(glass, behind = false).toArgb())
    }
}
