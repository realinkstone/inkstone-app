package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AccentPaletteSeedTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    private fun seeded(
        rgb: Int,
        id: String = "x",
    ): AccentPalette = AccentPalettes.fromSeed(solid(rgb), id)

    @Test
    fun `fromSeed carries the given id and display name through`() {
        val palette = AccentPalettes.fromSeed(solid(0x336699), id = "cover:1", displayName = "Ch. 1 cover")
        assertEquals("cover:1", palette.id)
        assertEquals("Ch. 1 cover", palette.displayName)
    }

    @Test
    fun `fromSeed names the palette Cover when not given a name`() {
        assertEquals("Cover", seeded(0x336699).displayName)
    }

    @Test
    fun `brand has four stops and accent two like every other palette`() {
        val palette = seeded(0x336699)
        assertEquals(4, palette.brand.size)
        assertEquals(2, palette.accent.size)
        assertEquals(Argb.WHITE, palette.onAccent)
    }

    @Test
    fun `a mid seed keeps its tint and derives the stops by the recipe`() {
        val palette = seeded(0x336699)
        assertEquals(solid(0x336699), palette.tint)
        assertEquals(listOf(solid(0x1C3854), solid(0x336699), solid(0x7094B8), solid(0xADC2D6)), palette.brand)
        assertEquals(listOf(solid(0x336699), solid(0x8FABC7)), palette.accent)
    }

    @Test
    fun `the brand stops get lighter from the near black first stop`() {
        val lightness = seeded(0xCC3333).brand.map { Argb.toHsl(it).lightness }
        assertEquals(lightness.sorted(), lightness)
    }

    @Test
    fun `a near black seed still yields a visible tint`() {
        val tint = seeded(0x010102).tint
        assertTrue(Argb.toHsl(tint).lightness > 0.25)
        assertEquals(solid(0x313172), tint)
    }

    @Test
    fun `a near white seed still yields a visible tint`() {
        assertTrue(Argb.toHsl(seeded(0xFEFEFE).tint).lightness < 0.75)
    }

    @Test
    fun `a gray seed gets a real hue and not another gray`() {
        assertTrue(Argb.toHsl(seeded(0x808080).tint).saturation > 0.35)
    }

    @Test
    fun `lightness is clamped on both sides`() {
        assertEquals(0.32, Argb.toHsl(seeded(0x010102).tint).lightness, 0.005)
        assertEquals(0.68, Argb.toHsl(seeded(0xFEFEFE).tint).lightness, 0.005)
    }

    @Test
    fun `two different seeds produce two different tints`() {
        assertNotEquals(seeded(0xCC3333, "r").tint, seeded(0x3355CC, "b").tint)
    }

    @Test
    fun `a seeded palette is not in the grid`() {
        val palette = seeded(0x336699)
        assertFalse(AccentPalettes.all.map { it.id }.contains(palette.id))
    }

    @Test
    fun `a lower saturation floor keeps a gray seed gray`() {
        val palette = AccentPalettes.fromSeed(solid(0x8C8C8C), "x", minSaturation = 0.0)
        assertEquals(solid(0x8C8C8C), palette.tint)
    }

    @Test
    fun `a pure black seed follows Flutter into a red tint`() {
        val tint = seeded(0x000000).tint
        assertEquals(0.0, Argb.toHsl(tint).hue, 1e-9)
        assertTrue(Argb.red(tint) > Argb.green(tint))
    }

    @Test
    fun `systemAccent builds the Wallpaper palette from the seed`() {
        val palette = AccentPalettes.systemAccent(solid(0x3F6FE0))
        val expected = AccentPalettes.fromSeed(solid(0x3F6FE0), AccentPalettes.WALLPAPER_ID, "Wallpaper")
        assertEquals("materialYou", palette.id)
        assertEquals("Wallpaper", palette.displayName)
        assertEquals(expected, palette)
        assertEquals(4, palette.brand.size)
    }

    @Test
    fun `a gray seed such as macOS Graphite stays gray`() {
        val palette = AccentPalettes.systemAccent(solid(0x8C8C8C))
        for (color in listOf(palette.tint) + palette.brand) {
            assertTrue(Argb.toHsl(color).saturation < 0.05, "0x${color.toUInt().toString(16)}")
        }
    }

    @Test
    fun `a nearly gray seed under the neutral line stays gray`() {
        val palette = AccentPalettes.systemAccent(solid(0x8C8C94))
        assertTrue(Argb.toHsl(palette.tint).saturation < 0.05)
    }

    @Test
    fun `a pale colorful seed is pushed to a usable saturation`() {
        val palette = AccentPalettes.systemAccent(solid(0xC9A0A0))
        assertTrue(Argb.toHsl(palette.tint).saturation > 0.39)
    }

    @Test
    fun `the neutral line sits at a saturation of 0 point 12`() {
        assertEquals(0.12, AccentPalettes.NEUTRAL_SATURATION)
        assertEquals(0.4, AccentPalettes.MIN_SATURATION)
    }
}
