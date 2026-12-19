package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AccentPalettesTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    private class Row(
        val id: String,
        val name: String,
        val tint: Int,
        val brand: List<Int>,
        val accent: List<Int>,
        val onAccent: Int,
        val palette: AccentPalette,
    )

    // Copied from the Dart AccentTheme literals, hex for hex.
    private val rows =
        listOf(
            Row(
                "boundless",
                "Default",
                solid(0x4B3AED),
                listOf(solid(0x241D57), solid(0x4B3AED), solid(0x3D6FE0), solid(0x17AACB)),
                listOf(solid(0x4B3AED), solid(0x17AACB)),
                solid(0xFFFFFF),
                AccentPalettes.boundless,
            ),
            Row(
                "nova",
                "Nova",
                solid(0xE8732A),
                listOf(solid(0x3A1808), solid(0xE8732A), solid(0xF2954A), solid(0xFFC66D)),
                listOf(solid(0xE8732A), solid(0xFFC66D)),
                solid(0xFFFFFF),
                AccentPalettes.nova,
            ),
            Row(
                "monochrome",
                "Mono",
                solid(0xE6E6EB),
                listOf(solid(0xFFFFFF), solid(0xE8E8ED), solid(0xC7C7CF), solid(0xA3A3AD)),
                listOf(solid(0xF4F4F7), solid(0xCFCFD7)),
                solid(0x0B0B0F),
                AccentPalettes.monochrome,
            ),
            Row(
                "monochrome",
                "Mono",
                solid(0x2A2A31),
                listOf(solid(0x000000), solid(0x18181C), solid(0x383840), solid(0x5C5C66)),
                listOf(solid(0x0F0F13), solid(0x383840)),
                solid(0xFFFFFF),
                AccentPalettes.monochromeInk,
            ),
            Row(
                "reverse",
                "Reverse",
                solid(0x5B4FE0),
                listOf(solid(0x241D57), solid(0x5B4FE0), solid(0x9FB8E8), solid(0xF5F8FC)),
                listOf(solid(0x5B4FE0), solid(0x9FB8E8)),
                solid(0xFFFFFF),
                AccentPalettes.reverse,
            ),
            Row(
                "blossom",
                "Blossom",
                solid(0xE0447B),
                listOf(solid(0x4A0E2E), solid(0xE0447B), solid(0xF2789F), solid(0xFFD6E8)),
                listOf(solid(0xE0447B), solid(0xFFD6E8)),
                solid(0xFFFFFF),
                AccentPalettes.blossom,
            ),
            Row(
                "ember",
                "Ember",
                solid(0xD62828),
                listOf(solid(0x1A0800), solid(0xD62828), solid(0xFF6B1A), solid(0xFFC93F)),
                listOf(solid(0xD62828), solid(0xFFC93F)),
                solid(0xFFFFFF),
                AccentPalettes.ember,
            ),
            Row(
                "mint",
                "Mint",
                solid(0x12A37E),
                listOf(solid(0x052E26), solid(0x12A37E), solid(0x4DDBAB), solid(0xCFF7E7)),
                listOf(solid(0x12A37E), solid(0xCFF7E7)),
                solid(0xFFFFFF),
                AccentPalettes.mint,
            ),
            Row(
                "royal",
                "Royal",
                solid(0x8A3FE8),
                listOf(solid(0x1F0A33), solid(0x8A3FE8), solid(0xC08AF2), solid(0xF0C674)),
                listOf(solid(0x8A3FE8), solid(0xF0C674)),
                solid(0xFFFFFF),
                AccentPalettes.royal,
            ),
            Row(
                "bone",
                "Bone",
                solid(0x5C5C66),
                listOf(solid(0x000000), solid(0x18181C), solid(0x383840), solid(0x5C5C66)),
                listOf(solid(0x18181C), solid(0x383840)),
                solid(0xFFFFFF),
                AccentPalettes.bonePalette,
            ),
            Row(
                "materialYou",
                "Wallpaper",
                solid(0x8E8E93),
                listOf(solid(0x1C1C1E), solid(0x3A3A3C), solid(0x636366), solid(0x8E8E93)),
                listOf(solid(0x48484A), solid(0x8E8E93)),
                solid(0xFFFFFF),
                AccentPalettes.materialYou,
            ),
        )

    @Test
    fun `every palette equals its Dart literal`() {
        for (row in rows) {
            val p = row.palette
            assertEquals(row.id, p.id, row.name)
            assertEquals(row.name, p.displayName, row.name)
            assertEquals(row.tint, p.tint, "tint of ${row.name}")
            assertEquals(row.brand, p.brand, "brand of ${row.name}")
            assertEquals(row.accent, p.accent, "accent of ${row.name}")
            assertEquals(row.onAccent, p.onAccent, "onAccent of ${row.name}")
        }
    }

    @Test
    fun `every palette has four brand stops and two accent stops and is opaque`() {
        for (row in rows) {
            val p = row.palette
            assertEquals(4, p.brand.size, p.displayName)
            assertEquals(2, p.accent.size, p.displayName)
            for (color in p.brand + p.accent + listOf(p.tint, p.onAccent)) {
                assertEquals(0xFF, Argb.alpha(color), p.displayName)
            }
        }
    }

    @Test
    fun `the grid holds the nine palettes in Flutter order`() {
        val ids = AccentPalettes.all.map { it.id }
        assertEquals(
            listOf("boundless", "nova", "monochrome", "reverse", "blossom", "ember", "mint", "royal", "bone"),
            ids,
        )
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `Wallpaper and Mono ink are not in the grid`() {
        assertFalse(AccentPalettes.all.contains(AccentPalettes.materialYou))
        assertFalse(AccentPalettes.all.contains(AccentPalettes.monochromeInk))
        assertTrue(AccentPalettes.all.contains(AccentPalettes.monochrome))
    }

    @Test
    fun `only Mono on a dark surface has dark ink`() {
        val darkInk = solid(0x0B0B0F)
        for (row in rows) {
            val expected = if (row.palette === AccentPalettes.monochrome) darkInk else Argb.WHITE
            assertEquals(expected, row.palette.onAccent, row.name)
        }
    }

    @Test
    fun `Mono flips by surface brightness and others never change`() {
        assertSame(AccentPalettes.monochrome, AccentPalettes.forSurface(AccentPalettes.monochrome, dark = true))
        assertSame(AccentPalettes.monochromeInk, AccentPalettes.forSurface(AccentPalettes.monochrome, dark = false))
        assertSame(AccentPalettes.monochrome, AccentPalettes.forSurface(AccentPalettes.monochromeInk, dark = true))
        assertSame(AccentPalettes.monochromeInk, AccentPalettes.forSurface(AccentPalettes.monochromeInk, dark = false))
        assertSame(AccentPalettes.nova, AccentPalettes.nova.forSurface(dark = false))
        assertSame(AccentPalettes.nova, AccentPalettes.nova.forSurface(dark = true))
        assertSame(AccentPalettes.materialYou, AccentPalettes.materialYou.forSurface(dark = false))
    }

    @Test
    fun `a flipped Mono keeps its id and the light Mono has white ink`() {
        val light = AccentPalettes.monochrome.forSurface(dark = false)
        assertEquals(AccentPalettes.MONOCHROME_ID, light.id)
        assertEquals(Argb.WHITE, light.onAccent)
        assertNotEquals(AccentPalettes.monochrome.onAccent, light.onAccent)
    }

    @Test
    fun `byId finds each grid palette`() {
        for (palette in AccentPalettes.all) {
            assertSame(palette, AccentPalettes.byId(palette.id), palette.id)
        }
    }

    @Test
    fun `byId reads the old cosmicOrange id as nova`() {
        assertSame(AccentPalettes.nova, AccentPalettes.byId("cosmicOrange"))
        assertEquals("nova", AccentPalettes.canonicalId("cosmicOrange"))
        assertEquals("mint", AccentPalettes.canonicalId("mint"))
        assertNull(AccentPalettes.canonicalId(null))
    }

    @Test
    fun `byId reads the old void id as bone`() {
        assertSame(AccentPalettes.bonePalette, AccentPalettes.byId("void"))
        assertEquals("bone", AccentPalettes.canonicalId("void"))
        assertEquals(0xECE7DB, AccentPalettes.mintTint("void"))
    }

    @Test
    fun `byId is null for an unknown id and for Wallpaper`() {
        assertNull(AccentPalettes.byId(null))
        assertNull(AccentPalettes.byId(""))
        assertNull(AccentPalettes.byId("nope"))
        assertNull(AccentPalettes.byId(AccentPalettes.WALLPAPER_ID))
    }
}
