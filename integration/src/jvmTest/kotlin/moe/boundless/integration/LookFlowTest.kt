package moe.boundless.integration

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceDefaults
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.SurfaceTokens
import moe.boundless.core.model.design.UiFont
import moe.boundless.feature.settings.appearance.AppearanceEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds

/**
 * The look over the real graph: the preference store, the backup blob adapters, the environment hub, the look service and the
 * Appearance state holder, all production code. A choice written to the store, a Flutter backup restored through the blob
 * path and an OS change fed to the hub each reach the look the service publishes, which is what both UIs draw with.
 */
class LookFlowTest {
    @Test
    fun `each stored appearance choice reaches the look the service publishes`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Android)

            val light = graph.choose("Light") { it.copy(mode = AppearanceMode.Light) }
            assertFalse(light.dark)
            assertEquals(SurfaceTokens.Light, light.surface)

            val amoled = graph.choose("AMOLED") { it.copy(mode = AppearanceMode.Amoled) }
            assertTrue(amoled.dark)
            assertEquals(SurfaceTokens.Amoled, amoled.surface)

            val lightOs = graph.choose("System") { it.copy(mode = AppearanceMode.System) }
            assertEquals(SurfaceTokens.Light, lightOs.surface)
            val darkOs = graph.feed("a dark OS") { it.copy(systemDark = true) }
            assertEquals(SurfaceTokens.Dark, darkOs.surface, "System on a dark OS is Dark, never AMOLED")

            assertEquals("mint", graph.choose("Mint") { it.copy(accentId = "mint") }.accent.id)
            assertEquals("nova", graph.choose("the old Nova name") { it.copy(accentId = "cosmicOrange") }.accent.id)

            val monoDark = graph.choose("Mono on dark") { it.copy(accentId = AccentPalettes.MONOCHROME_ID, mode = AppearanceMode.Dark) }
            assertEquals(AccentPalettes.monochrome.forSurface(dark = true), monoDark.accent)
            val monoLight = graph.choose("Mono on light") { it.copy(mode = AppearanceMode.Light) }
            assertEquals(AccentPalettes.monochrome.forSurface(dark = false), monoLight.accent)

            val glass = graph.choose("Liquid Glass") { it.copy(finish = ChromeFinish.Glass) }
            assertEquals(GlassTier.Painted, glass.tier)
            assertTrue(glass.ambient)

            val reduced = graph.choose("Reduce Visual Effects") { it.copy(reduceVisualEffects = true) }
            assertEquals(GlassTier.Painted, reduced.tier)
            assertFalse(reduced.ambient)
            assertTrue(reduced.effectsReduced)

            assertEquals(UiFont.System, graph.choose("the system font") { it.copy(uiFont = UiFont.System) }.uiFont)

            // Two choices the look does not carry: stored, and the look stays what the resolver gives.
            graph.choose("Dynamic cover accent off") { it.copy(dynamicCoverAccentEnabled = false) }
            graph.choose("a larger text size") { it.copy(uiTextScale = 1.2) }
            val kept = graph.appearancePreferences.settings.first()
            assertFalse(kept.dynamicCoverAccentEnabled)
            assertEquals(1.2, kept.uiTextScale)
        }

    @Test
    fun `the Wallpaper accent follows the system color and keeps the last one`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Android)

            val without = graph.choose("Wallpaper with no color") { it.copy(accentId = AccentPalettes.WALLPAPER_ID) }
            assertEquals(AccentPalettes.DEFAULT_ID, without.accent.id)
            assertEquals(
                AccentPalettes.WALLPAPER_ID,
                graph.appearancePreferences.settings
                    .first()
                    .accentId,
            )

            graph.lookHub.update(
                graph.lookHub.environment.value
                    .copy(systemAccentSeed = SEED),
            )
            val tinted = graph.awaitLook("the system accent") { it.accent.id == AccentPalettes.WALLPAPER_ID }
            assertEquals(AccentPalettes.systemAccent(SEED).forSurface(dark = true), tinted.accent)

            // The service wrote the color down, so a start that finds the OS silent still shows it.
            graph.awaitSettings("the cached color") { it.systemAccentSeed == SEED }
            graph.lookHub.update(
                graph.lookHub.environment.value
                    .copy(systemAccentSeed = null),
            )
            graph.choose("a change that leaves the accent") { it.copy(uiFont = UiFont.System) }
            assertEquals(tinted.accent, graph.lookService.look.value.accent)
        }

    @Test
    fun `an iPhone shows Default for Wallpaper and never caches a color`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Ios)
            graph.choose("Wallpaper") { it.copy(accentId = AccentPalettes.WALLPAPER_ID) }

            val fed = graph.feed("a system color") { it.copy(systemAccentSeed = SEED) }
            // A write after the feed goes through the same store, so a cache write would be in by the time it is read back.
            graph.choose("a font") { it.copy(uiFont = UiFont.System) }

            assertEquals(AccentPalettes.DEFAULT_ID, fed.accent.id)
            assertNull(
                graph.appearancePreferences.settings
                    .first()
                    .systemAccentSeed,
            )
        }

    @Test
    fun `feeding the hub moves an Apple look between painted and real glass`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Ios)

            val noGlassOs = graph.choose("Liquid Glass") { it.copy(finish = ChromeFinish.Glass) }
            assertEquals(GlassTier.Painted, noGlassOs.tier, "an OS without glass paints it")
            assertTrue(noGlassOs.ambient)
            assertEquals(
                ChromeFinish.Glass,
                graph.appearancePreferences.settings
                    .first()
                    .finish,
                "the choice is kept",
            )

            val real = graph.feed("an OS with glass") { it.copy(supportsLiquidGlass = true) }
            assertEquals(GlassTier.Real, real.tier)
            assertTrue(real.ambient)

            val savingPower = graph.feed("Low Power Mode") { it.copy(lowPower = true) }
            assertEquals(GlassTier.Real, savingPower.tier, "power saving trims the effects, never the glass")
            assertTrue(savingPower.effectsReduced)
            assertFalse(savingPower.ambient)
            assertEquals(GlassTier.Real, graph.feed("a full battery") { it.copy(lowPower = false) }.tier)

            val transparent = graph.feed("Reduce Transparency") { it.copy(reduceTransparency = true) }
            assertEquals(GlassTier.Painted, transparent.tier)
            assertFalse(transparent.effectsReduced, "Reduce Transparency paints the glass without reducing effects")
            assertEquals(GlassTier.Real, graph.feed("Reduce Transparency off") { it.copy(reduceTransparency = false) }.tier)

            val hot = graph.feed("a hot device") { it.copy(thermalCritical = true) }
            assertEquals(GlassTier.Real, hot.tier)
            assertTrue(hot.effectsReduced)
            assertEquals(GlassTier.Real, graph.feed("a cool device") { it.copy(thermalCritical = false) }.tier)

            val contrast = graph.feed("Increase Contrast") { it.copy(highContrast = true) }
            assertTrue(contrast.highContrast)
            assertEquals(GlassTier.Real, contrast.tier)

            assertEquals(GlassTier.Real, graph.choose("Reduce Visual Effects") { it.copy(reduceVisualEffects = true) }.tier)
        }

    @Test
    fun `Android glass is painted whatever the OS says and power saving only drops the backdrop`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Android)

            val painted = graph.choose("Liquid Glass") { it.copy(finish = ChromeFinish.Glass) }
            assertEquals(GlassTier.Painted, painted.tier)
            assertTrue(painted.ambient)

            val saving = graph.feed("battery saver") { it.copy(lowPower = true) }
            assertEquals(GlassTier.Painted, saving.tier)
            assertFalse(saving.ambient)
            assertTrue(saving.effectsReduced)
        }

    @Test
    fun `a restored Flutter theme document changes the look and its unknown fields survive the next export`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Android)
            val blob = graph.themeBlob()

            assertIs<Outcome.Success<Unit>>(blob.write(parse(FLUTTER_DOCUMENT)))

            val restored = graph.awaitLook("the restored look") { it.accent.id == "mint" }
            assertFalse(restored.dark)
            assertEquals(GlassTier.Painted, restored.tier)
            assertEquals(UiFont.System, restored.uiFont)
            assertEquals(
                AppearanceSettings(
                    accentId = "mint",
                    mode = AppearanceMode.Light,
                    finish = ChromeFinish.Glass,
                    uiFont = UiFont.System,
                    browseLayout = BrowseLayout.TopBar,
                    dynamicCoverAccentEnabled = false,
                    uiTextScale = 1.15,
                    systemAccentSeed = SEED,
                    launchFlip = false,
                    coverFlyEnabled = false,
                    progressWeight = ProgressWeight.Thick,
                    progressStyle = ProgressStyle.Wavy,
                ),
                graph.appearancePreferences.settings.first(),
            )
            assertEquals(parse(FLUTTER_DOCUMENT), blob.read(), "the first export gives the document back")

            graph.choose("a new accent") { it.copy(accentId = "royal") }

            val next = checkNotNull(blob.read())
            assertEquals("royal", next.getValue("accentId").jsonPrimitive.content)
            val before = parse(FLUTTER_DOCUMENT)
            assertEquals(UNMAPPED.associateWith { before.getValue(it) }, UNMAPPED.associateWith { next.getValue(it) })
            assertEquals(UNMAPPED, graph.retainedBlobs.get(THEME_KEY)?.keys)
        }

    @Test
    fun `a restore of damaged values lands on the defaults and keeps a Wallpaper id until a color arrives`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Android)
            val blob = graph.themeBlob()

            assertIs<Outcome.Success<Unit>>(
                blob.write(parse("""{"accentId":"materialYou","appearanceMode":"sepia","chromeFinish":"frosted","uiFont":"comic"}""")),
            )

            graph.awaitSettings("the restore") { it.accentId == AccentPalettes.WALLPAPER_ID }
            val shown = graph.awaitResolved("the default look")
            assertEquals(GlassTier.Painted, shown.tier, "bad enum names fall to Dark and the bundled font, drawn as glass")
            assertEquals(ResolvedLook.Default.copy(tier = GlassTier.Painted, ambient = true), shown)
            assertEquals(AccentPalettes.WALLPAPER_ID, checkNotNull(blob.read()).getValue("accentId").jsonPrimitive.content)

            graph.lookHub.update(
                graph.lookHub.environment.value
                    .copy(systemAccentSeed = SEED),
            )
            val tinted = graph.awaitLook("the system accent") { it.accent.id == AccentPalettes.WALLPAPER_ID }
            assertEquals(AccentPalettes.systemAccent(SEED).forSurface(dark = true), tinted.accent)
        }

    @Test
    fun `a restored old Nova name shows Nova`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Android)

            assertIs<Outcome.Success<Unit>>(graph.themeBlob().write(parse("""{"accentId":"cosmicOrange"}""")))

            assertEquals("nova", graph.awaitLook("Nova") { it.accent.id == "nova" }.accent.id)
        }

    @Test
    fun `the Mac first run starts in AMOLED and Liquid Glass and a later choice sticks`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Mac)

            val stored = graph.awaitSettings("the first run") { it.mode == AppearanceMode.Amoled }
            assertEquals(AppearanceDefaults.firstRun(LookPlatform.Mac), stored)
            assertEquals(ChromeFinish.Glass, stored.finish)
            val noGlassOs = graph.awaitLook("the AMOLED look") { it.surface == SurfaceTokens.Amoled }
            assertTrue(noGlassOs.dark)
            assertEquals(GlassTier.Painted, noGlassOs.tier, "a Mac before 26 paints the glass")

            val real = graph.feed("macOS 26") { it.copy(supportsLiquidGlass = true) }
            assertEquals(GlassTier.Real, real.tier)
            assertFalse(real.ambient, "AMOLED stays pure black under glass")

            graph.choose("Light") { it.copy(mode = AppearanceMode.Light) }
            graph.appearancePreferences.ensureFirstRun(LookPlatform.Mac)
            assertEquals(
                AppearanceMode.Light,
                graph.appearancePreferences.settings
                    .first()
                    .mode,
            )
        }

    @Test
    fun `a Mac that restored a backup before its first run keeps the restored look`() =
        flowTest { graph ->
            assertIs<Outcome.Success<Unit>>(graph.themeBlob().write(parse("""{"accentId":"ember","appearanceMode":"dark"}""")))

            graph.startLook(LookPlatform.Mac)

            val look = graph.awaitLook("the restored accent") { it.accent.id == "ember" }
            assertEquals(SurfaceTokens.Dark, look.surface)
            assertEquals(GlassTier.Painted, look.tier)
            assertEquals(
                ChromeFinish.Flat,
                graph.appearancePreferences.settings
                    .first()
                    .finish,
            )
        }

    @Test
    fun `the Mac caches its system color for the next cold start`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Mac)
            graph.awaitSettings("the first run") { it.mode == AppearanceMode.Amoled }

            graph.lookHub.update(
                graph.lookHub.environment.value
                    .copy(systemAccentSeed = SEED),
            )

            graph.awaitSettings("the cached color") { it.systemAccentSeed == SEED }
            assertEquals(
                AppearanceMode.Amoled,
                graph.appearancePreferences.settings
                    .first()
                    .mode,
                "the cache write keeps the first run",
            )
        }

    @Test
    fun `the Appearance page and the look follow a choice a restore and the hub together`() =
        flowTest { graph ->
            graph.startLook(LookPlatform.Ios)
            val page = graph.appearanceScreen()
            val loaded = page.await("the settings") { it.isLoaded }
            assertFalse(loaded.liquidGlassSupported, "an iPhone before iOS 26 says so")

            page.send(AppearanceEvent.SetDisplayMode(AppearanceMode.Light))
            val light = page.await("Light") { it.settings.mode == AppearanceMode.Light && !it.look.dark }
            assertEquals(SurfaceTokens.Light, light.look.surface)
            assertFalse(graph.awaitLook("Light") { !it.dark }.dark, "the service and the page agree")

            page.send(AppearanceEvent.SetLook(ChromeFinish.Glass))
            val kept = page.await("Liquid Glass stored") { it.settings.finish == ChromeFinish.Glass }
            assertEquals(GlassTier.Painted, kept.look.tier)

            graph.lookHub.update(
                graph.lookHub.environment.value
                    .copy(supportsLiquidGlass = true),
            )
            val real = page.await("real glass") { it.look.tier == GlassTier.Real }
            assertTrue(real.liquidGlassSupported)
            assertFalse(real.glassHeldOff)

            graph.lookHub.update(
                graph.lookHub.environment.value
                    .copy(lowPower = true),
            )
            val saving = page.await("effects reduced") { it.look.effectsReduced }
            assertEquals(GlassTier.Real, saving.look.tier, "power saving trims the effects, never the glass")
            assertFalse(saving.glassHeldOff)

            assertIs<Outcome.Success<Unit>>(graph.themeBlob().write(parse("""{"accentId":"blossom","appearanceMode":"amoled"}""")))
            val restored = page.await("the restored page") { it.settings.accentId == "blossom" && it.look.accent.id == "blossom" }
            assertEquals(AppearanceMode.Amoled, restored.settings.mode)
            assertEquals(SurfaceTokens.Amoled, restored.look.surface)
            assertEquals(ChromeFinish.Flat, restored.settings.finish, "a restore replaces every mapped field")
        }

    // Writes one choice and waits for the look the resolver gives the stored settings and the hub as they are now.
    private suspend fun RealGraph.choose(
        what: String,
        change: (AppearanceSettings) -> AppearanceSettings,
    ): ResolvedLook {
        appearancePreferences.update(change)
        return awaitResolved(what)
    }

    // Feeds the hub as an OS feeder does and waits for the look that environment gives.
    private suspend fun RealGraph.feed(
        what: String,
        change: (LookEnvironment) -> LookEnvironment,
    ): ResolvedLook {
        lookHub.update(change(lookHub.environment.value))
        return awaitResolved(what)
    }

    private suspend fun RealGraph.awaitResolved(what: String): ResolvedLook {
        val settings = appearancePreferences.settings.first()
        val os = lookHub.environment.value
        // The service falls back to the color it cached while the OS says nothing.
        val seen = if (os.systemAccentSeed == null) os.copy(systemAccentSeed = settings.systemAccentSeed) else os
        // Liquid Glass is the only look: the service resolves every stored finish as Glass.
        val expected = LookResolver.resolve(settings.copy(finish = ChromeFinish.Glass), seen)
        return awaitLook(what) { it == expected }
    }

    private suspend fun RealGraph.awaitLook(
        what: String,
        until: (ResolvedLook) -> Boolean,
    ): ResolvedLook =
        withTimeoutOrNull(WAIT) { lookService.look.first(until) }
            ?: fail("Waited $WAIT for $what. The look was ${lookService.look.value.summary()}. The log: ${log.entries}")

    // Reads the store fresh each time. A collector that starts while a write is in flight can miss that write's emission.
    private suspend fun RealGraph.awaitSettings(
        what: String,
        until: (AppearanceSettings) -> Boolean,
    ): AppearanceSettings {
        var seen = appearancePreferences.settings.first()
        eventually(what, WAIT) {
            seen = appearancePreferences.settings.first()
            until(seen)
        }
        return seen
    }

    // Starts the service as the app root does, then proves it follows the hub, so no write of a test races its first read.
    private suspend fun RealGraph.startLook(platform: LookPlatform) {
        lookService.start(platform)
        lookHub.update(lookHub.environment.value.copy(highContrast = true))
        awaitLook("the service to follow the hub") { it.highContrast }
        lookHub.update(lookHub.environment.value.copy(highContrast = false))
        awaitLook("the service to follow the hub again") { !it.highContrast }
    }

    private fun RealGraph.themeBlob() = preferenceBlobs.blobFor(THEME_KEY) ?: fail("No blob adapter for $THEME_KEY")

    private fun ResolvedLook.summary() = "accent ${accent.id}, dark $dark, tier $tier, ambient $ambient, reduced $effectsReduced"

    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private companion object {
        const val THEME_KEY = "app_theme_store_v1"
        const val SEED = 0xFF2E7D32.toInt()
        val WAIT = 20.seconds

        // A document with every key of the Flutter AppTheme.toPersistedJson, the unmapped ones with values of their own.
        val FLUTTER_DOCUMENT =
            """{"accentId":"mint","systemAccentSeed":4281236786,"sourcesLayout":"grid","appearanceMode":"light",
            |"ambientEffectId":"aurora","iconVariantId":"nova","browseLayout":"topBar","dynamicCoverAccentEnabled":false,
            |"chromeFinish":"glass","tiltSensitivity":"strong","sidebarPreference":"hidden","macSidebarHidden":true,
            |"macSidebarStyle":"rail","macContentStyle":"poster","macLandingTab":"browse","macPlainGround":true,"macLookVersion":2,
            |"onboardingComplete":true,"reduceVisualEffects":false,"coverFlyEnabled":false,"launchFlip":false,
            |"progressWeight":"thick","progressStyle":"wavy","uiTextScale":1.15,"uiFont":"system","futureThing":{"a":[1,2,{"b":null}]}}
            """.trimMargin()

        val UNMAPPED =
            setOf(
                "sourcesLayout",
                "ambientEffectId",
                "iconVariantId",
                "tiltSensitivity",
                "sidebarPreference",
                "macSidebarHidden",
                "macSidebarStyle",
                "macContentStyle",
                "macLandingTab",
                "macPlainGround",
                "macLookVersion",
                "onboardingComplete",
                "futureThing",
            )
    }
}
