package moe.boundless.feature.settings.appearance

import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.UiFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One test per event of the Appearance page, and the flags the page reads. */
class AppearanceViewModelTest {
    @Test
    fun `the page is not loaded until the store has been read`() =
        runAppearanceTest(start = false) {
            assertFalse(state.isLoaded)

            start(LookPlatform.Android)
            assertTrue(state.isLoaded)
        }

    @Test
    fun `the page shows the stored choices and the look they make`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = "mint", mode = AppearanceMode.Light, uiFont = UiFont.System)) {
            assertEquals(preferences.current, state.settings)
            assertEquals(look, state.look)
            assertFalse(state.look.dark)
            assertEquals(AccentPalettes.mint.tint, state.look.accent.tint)
        }

    @Test
    fun `the page follows a change made elsewhere`() =
        runAppearanceTest {
            change { it.copy(mode = AppearanceMode.Amoled, reduceVisualEffects = true) }

            assertEquals(AppearanceMode.Amoled, state.settings.mode)
            assertTrue(state.settings.reduceVisualEffects)
            assertEquals(look, state.look)
        }

    @Test
    fun `choosing an accent stores it and the look takes it`() =
        runAppearanceTest {
            send(AppearanceEvent.SetAccent("royal"))

            assertEquals("royal", preferences.current.accentId)
            assertEquals(AccentPalettes.royal.tint, state.look.accent.tint)
        }

    @Test
    fun `the old Nova name is stored as Nova`() =
        runAppearanceTest {
            send(AppearanceEvent.SetAccent("cosmicOrange"))

            assertEquals("nova", preferences.current.accentId)
        }

    @Test
    fun `a catalogue row switches off and on from the page`() =
        runAppearanceTest {
            send(AppearanceEvent.SetCatalogueRow(CatalogueRow.Popular, false))
            assertFalse(preferences.current.catalogue.showPopular)
            assertTrue(preferences.current.catalogue.showLatest)

            send(AppearanceEvent.SetCatalogueRow(CatalogueRow.Popular, true))
            assertTrue(preferences.current.catalogue.showPopular)
        }

    @Test
    fun `the last catalogue row cannot be switched off from the page`() =
        runAppearanceTest {
            for (row in CatalogueRow.entries) send(AppearanceEvent.SetCatalogueRow(row, false))

            assertTrue(preferences.current.catalogue.anyRow)
            assertEquals(1, CatalogueRow.entries.count { preferences.current.catalogue.shows(it) })
        }

    @Test
    fun `the catalogue numbers are stored on a choice the page offers`() =
        runAppearanceTest {
            send(AppearanceEvent.SetCatalogueGenreRows(12))
            send(AppearanceEvent.SetCatalogueRowSize(24))
            assertEquals(12, preferences.current.catalogue.genreRows)
            assertEquals(24, preferences.current.catalogue.rowSize)

            send(AppearanceEvent.SetCatalogueGenreRows(7))
            send(AppearanceEvent.SetCatalogueRowSize(1))
            assertEquals(6, preferences.current.catalogue.genreRows)
            assertEquals(10, preferences.current.catalogue.rowSize)
        }

    @Test
    fun `the cover size and the source badge and the edge blur are stored`() =
        runAppearanceTest {
            send(AppearanceEvent.SetCatalogueCoverSize(CatalogueCoverSize.Small))
            send(AppearanceEvent.SetCatalogueSourceBadge(false))
            send(AppearanceEvent.SetCatalogueEdgeBlur(CatalogueEdgeBlur.Off))

            val layout = preferences.current.catalogue
            assertEquals(CatalogueCoverSize.Small, layout.coverSize)
            assertFalse(layout.sourceBadge)
            assertEquals(CatalogueEdgeBlur.Off, layout.edgeBlur)
            assertEquals(layout, state.settings.catalogue)
        }

    @Test
    fun `matching alternate titles is switched from the page`() =
        runAppearanceTest {
            assertTrue(preferences.current.catalogue.matchAltTitles)

            send(AppearanceEvent.SetCatalogueAltTitles(false))
            assertFalse(preferences.current.catalogue.matchAltTitles)

            send(AppearanceEvent.SetCatalogueAltTitles(true))
            assertTrue(preferences.current.catalogue.matchAltTitles)
        }

    @Test
    fun `a catalogue choice leaves every other choice alone`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = "mint", showAllSources = false)) {
            send(AppearanceEvent.SetCatalogueCoverSize(CatalogueCoverSize.Large))

            assertEquals("mint", preferences.current.accentId)
            assertFalse(preferences.current.showAllSources)
        }

    @Test
    fun `an accent this build does not know writes nothing`() =
        runAppearanceTest {
            send(AppearanceEvent.SetAccent("chartreuse"))

            assertEquals(0, preferences.updates)
            assertEquals(AccentPalettes.DEFAULT_ID, preferences.current.accentId)
        }

    @Test
    fun `Wallpaper is stored where the OS has a color`() =
        runAppearanceTest(environment = LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = SEED)) {
            send(AppearanceEvent.SetAccent(AccentPalettes.WALLPAPER_ID))

            assertEquals(AccentPalettes.WALLPAPER_ID, preferences.current.accentId)
            assertEquals(AccentPalettes.systemAccent(SEED).tint, state.look.accent.tint)
        }

    @Test
    fun `Wallpaper is not stored without a color or on an iPhone`() =
        runAppearanceTest {
            send(AppearanceEvent.SetAccent(AccentPalettes.WALLPAPER_ID))
            assertEquals(0, preferences.updates)

            feed(LookEnvironment(platform = LookPlatform.Ios, systemAccentSeed = SEED))
            send(AppearanceEvent.SetAccent(AccentPalettes.WALLPAPER_ID))
            assertEquals(0, preferences.updates)
            assertEquals(AccentPalettes.DEFAULT_ID, preferences.current.accentId)
        }

    @Test
    fun `choosing the accent already stored writes nothing`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = "ember")) {
            send(AppearanceEvent.SetAccent("ember"))

            assertEquals(0, preferences.updates)
        }

    @Test
    fun `choosing Nova while the old name is stored writes nothing`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = "cosmicOrange")) {
            send(AppearanceEvent.SetAccent("nova"))

            assertEquals(0, preferences.updates)
        }

    @Test
    fun `choosing Default while Wallpaper is stored without a color replaces it`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)) {
            assertEquals(AccentPalettes.boundless.id, state.look.accent.id)

            send(AppearanceEvent.SetAccent(AccentPalettes.DEFAULT_ID))

            assertEquals(AccentPalettes.DEFAULT_ID, preferences.current.accentId)
        }

    @Test
    fun `each display mode is stored`() =
        runAppearanceTest {
            for (mode in listOf(AppearanceMode.System, AppearanceMode.Light, AppearanceMode.Amoled, AppearanceMode.Dark)) {
                send(AppearanceEvent.SetDisplayMode(mode))

                assertEquals(mode, preferences.current.mode)
                assertEquals(mode, state.settings.mode)
            }
        }

    @Test
    fun `the display mode changes the look at once`() =
        runAppearanceTest {
            send(AppearanceEvent.SetDisplayMode(AppearanceMode.Light))

            assertFalse(state.look.dark)
        }

    @Test
    fun `Liquid Glass on Android is stored and painted`() =
        runAppearanceTest {
            assertTrue(state.liquidGlassSupported)

            send(AppearanceEvent.SetLook(ChromeFinish.Glass))

            assertEquals(ChromeFinish.Glass, preferences.current.finish)
            assertEquals(GlassTier.Painted, state.look.tier)
            assertFalse(state.glassHeldOff)
        }

    @Test
    fun `Liquid Glass on an Apple OS without glass is stored and the look is painted`() =
        runAppearanceTest(platform = LookPlatform.Ios) {
            assertFalse(state.liquidGlassSupported)

            send(AppearanceEvent.SetLook(ChromeFinish.Glass))

            assertEquals(ChromeFinish.Glass, preferences.current.finish)
            assertEquals(ChromeFinish.Glass, state.settings.finish)
            assertEquals(GlassTier.Painted, state.look.tier)
            assertFalse(state.glassHeldOff)
        }

    @Test
    fun `Liquid Glass on an Apple OS with glass is real`() =
        runAppearanceTest(
            platform = LookPlatform.Mac,
            environment = LookEnvironment(platform = LookPlatform.Mac, supportsLiquidGlass = true),
        ) {
            assertTrue(state.liquidGlassSupported)

            send(AppearanceEvent.SetLook(ChromeFinish.Glass))

            assertEquals(GlassTier.Real, state.look.tier)
            assertFalse(state.glassHeldOff)
        }

    @Test
    fun `a stored Liquid Glass comes back when the OS gains glass`() =
        runAppearanceTest(platform = LookPlatform.Ios) {
            send(AppearanceEvent.SetLook(ChromeFinish.Glass))
            assertEquals(GlassTier.Painted, state.look.tier)

            feed(LookEnvironment(platform = LookPlatform.Ios, supportsLiquidGlass = true))

            assertTrue(state.liquidGlassSupported)
            assertEquals(GlassTier.Real, state.look.tier)
        }

    @Test
    fun `reduced effects trim the effects and leave a chosen glass real on an OS that has it`() =
        runAppearanceTest(
            platform = LookPlatform.Ios,
            environment = LookEnvironment(platform = LookPlatform.Ios, supportsLiquidGlass = true),
        ) {
            send(AppearanceEvent.SetLook(ChromeFinish.Glass))
            assertFalse(state.glassHeldOff)

            send(AppearanceEvent.SetReduceEffects(true))

            assertEquals(GlassTier.Real, state.look.tier)
            assertTrue(state.look.effectsReduced)
            assertFalse(state.glassHeldOff)
            assertTrue(state.liquidGlassSupported)
        }

    @Test
    fun `Reduce Visual Effects is stored and the look holds effects down`() =
        runAppearanceTest {
            send(AppearanceEvent.SetReduceEffects(true))
            assertTrue(preferences.current.reduceVisualEffects)
            assertTrue(state.look.effectsReduced)

            send(AppearanceEvent.SetReduceEffects(false))
            assertFalse(preferences.current.reduceVisualEffects)
            assertFalse(state.look.effectsReduced)
        }

    @Test
    fun `the interface font is stored and the look takes it`() =
        runAppearanceTest {
            send(AppearanceEvent.SetFont(UiFont.System))
            assertEquals(UiFont.System, preferences.current.uiFont)
            assertEquals(UiFont.System, state.look.uiFont)

            send(AppearanceEvent.SetFont(UiFont.Bricolage))
            assertEquals(UiFont.Bricolage, preferences.current.uiFont)
            assertEquals(UiFont.Bricolage, state.look.uiFont)
        }

    @Test
    fun `the dynamic cover accent is stored`() =
        runAppearanceTest {
            assertTrue(state.settings.dynamicCoverAccentEnabled)

            send(AppearanceEvent.SetDynamicCoverAccent(false))
            assertFalse(preferences.current.dynamicCoverAccentEnabled)
            assertFalse(state.settings.dynamicCoverAccentEnabled)

            send(AppearanceEvent.SetDynamicCoverAccent(true))
            assertTrue(preferences.current.dynamicCoverAccentEnabled)
        }

    @Test
    fun `an event writes only the setting it names`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = "mint", uiTextScale = 1.2, systemAccentSeed = SEED)) {
            val before = preferences.current

            send(AppearanceEvent.SetFont(UiFont.System))

            assertEquals(before.copy(uiFont = UiFont.System), preferences.current)
        }

    @Test
    fun `events that change nothing write nothing`() =
        runAppearanceTest {
            val settings = preferences.current

            send(AppearanceEvent.SetAccent(settings.accentId))
            send(AppearanceEvent.SetDisplayMode(settings.mode))
            send(AppearanceEvent.SetLook(settings.finish))
            send(AppearanceEvent.SetReduceEffects(settings.reduceVisualEffects))
            send(AppearanceEvent.SetFont(settings.uiFont))
            send(AppearanceEvent.SetDynamicCoverAccent(settings.dynamicCoverAccentEnabled))

            assertEquals(0, preferences.updates)
            assertEquals(settings, preferences.current)
        }

    @Test
    fun `a choice sent before the first read compares with the stored value`() =
        runAppearanceTest(initial = AppearanceSettings(mode = AppearanceMode.Light), start = false) {
            // The page's own default is Dark, so only the stored value says this is a change.
            viewModel.onEvent(AppearanceEvent.SetDisplayMode(AppearanceMode.Dark))
            settle()

            assertEquals(AppearanceMode.Dark, preferences.current.mode)
            assertEquals(1, preferences.updates)
        }

    @Test
    fun `a write that fails shows an error and the message goes when it was shown`() =
        runAppearanceTest {
            preferences.failing = true
            send(AppearanceEvent.SetReduceEffects(true))

            val message = assertNotNull(state.message)
            assertTrue(message.isError)
            assertFalse(preferences.current.reduceVisualEffects)

            send(AppearanceEvent.MessageShown(message.id + 1))
            assertEquals(message, state.message)

            send(AppearanceEvent.MessageShown(message.id))
            assertNull(state.message)
        }

    @Test
    fun `a message survives the changes that follow it`() =
        runAppearanceTest {
            preferences.failing = true
            send(AppearanceEvent.SetFont(UiFont.System))
            val message = assertNotNull(state.message)
            preferences.failing = false

            change { it.copy(mode = AppearanceMode.Light) }

            assertEquals(message, state.message)
        }

    @Test
    fun `the first state of the page is the default one`() {
        val state = AppearanceUiState()

        assertEquals(AppearanceSettings(), state.settings)
        assertEquals(ResolvedLook.Default, state.look)
        assertFalse(state.wallpaperOffered)
        assertTrue(state.liquidGlassSupported)
        assertFalse(state.glassHeldOff)
        assertFalse(state.isLoaded)
        assertNull(state.message)
    }
}
