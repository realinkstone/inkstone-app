package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.design.AppearanceDefaults
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.core.model.design.UiFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The stored look: the Flutter `AppTheme` rules for the fields this slice reads, over the real DataStore keys. */
class AppearancePreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: AppearancePreferences = DataStoreAppearancePreferences(store)

    private suspend fun settings(): AppearanceSettings = preferences.settings.first()

    @Test
    fun `a fresh install reads the plain defaults`() =
        runTest {
            val fresh = settings()

            assertEquals(AppearanceSettings(), fresh)
            assertEquals("boundless", fresh.accentId)
            assertEquals(AppearanceMode.Dark, fresh.mode)
            assertEquals(ChromeFinish.Flat, fresh.finish)
            assertEquals(UiFont.Bricolage, fresh.uiFont)
            assertEquals(1.0, fresh.uiTextScale)
            assertNull(fresh.systemAccentSeed)
        }

    @Test
    fun `every field is remembered`() =
        runTest {
            val changed =
                AppearanceSettings(
                    accentId = "mint",
                    mode = AppearanceMode.Amoled,
                    finish = ChromeFinish.Glass,
                    reduceVisualEffects = true,
                    uiFont = UiFont.System,
                    dynamicCoverAccentEnabled = false,
                    uiTextScale = 1.25,
                    systemAccentSeed = 0xFF336699.toInt(),
                )

            preferences.update { changed }

            assertEquals(changed, settings())
        }

    @Test
    fun `the catalogue choices are remembered`() =
        runTest {
            val layout =
                CatalogueLayout(
                    showLatest = false,
                    showYourCatalogue = false,
                    genreRows = 12,
                    rowSize = 24,
                    coverSize = CatalogueCoverSize.Large,
                    sourceBadge = false,
                    edgeBlur = CatalogueEdgeBlur.Strong,
                    matchAltTitles = false,
                )

            preferences.update { it.copy(catalogue = layout) }

            assertEquals(layout, settings().catalogue)
        }

    @Test
    fun `a damaged catalogue value costs only its own choice`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("appearance_catalogue_cover_size")] = "gigantic"
                it[intPreferencesKey("appearance_catalogue_genre_rows")] = 7
                it[booleanPreferencesKey("appearance_catalogue_popular")] = false
            }

            val read = settings().catalogue

            assertEquals(CatalogueCoverSize.Medium, read.coverSize)
            assertEquals(6, read.genreRows)
            assertEquals(false, read.showPopular)
            assertEquals(true, read.showLatest)
        }

    @Test
    fun `a catalogue with every row off is stored with Latest on`() =
        runTest {
            preferences.update {
                it.copy(catalogue = CatalogueLayout(showLatest = false, showPopular = false, showYourCatalogue = false, showGenres = false))
            }

            assertEquals(true, settings().catalogue.showLatest)
        }

    @Test
    fun `the background choices are remembered and the levels stored in steps of five`() =
        runTest {
            preferences.update {
                it.copy(
                    backgroundStyle = BackgroundStyle.Gallery,
                    artworkSource = ArtworkSource.LastUpdated,
                    artworkOpacity = 62,
                    artworkOverlay = 15,
                    artworkBlur = 97,
                )
            }

            val saved = settings()

            assertEquals(BackgroundStyle.Gallery, saved.backgroundStyle)
            assertEquals(ArtworkSource.LastUpdated, saved.artworkSource)
            assertEquals(60, saved.artworkOpacity)
            assertEquals(15, saved.artworkOverlay)
            assertEquals(95, saved.artworkBlur)
        }

    @Test
    fun `a change to one field leaves the others alone`() =
        runTest {
            preferences.update { it.copy(accentId = "ember", uiTextScale = 1.1) }
            preferences.update { it.copy(mode = AppearanceMode.Light) }
            preferences.update { it.copy(finish = ChromeFinish.Glass) }

            val saved = settings()

            assertEquals("ember", saved.accentId)
            assertEquals(1.1, saved.uiTextScale)
            assertEquals(AppearanceMode.Light, saved.mode)
            assertEquals(ChromeFinish.Glass, saved.finish)
        }

    @Test
    fun `a raw text scale is stored repaired`() =
        runTest {
            preferences.update { it.copy(uiTextScale = 1.12) }
            assertEquals(1.1, settings().uiTextScale)

            preferences.update { it.copy(uiTextScale = 9.0) }
            assertEquals(1.3, settings().uiTextScale)

            preferences.update { it.copy(uiTextScale = 0.1) }
            assertEquals(0.85, settings().uiTextScale)

            preferences.update { it.copy(uiTextScale = Double.NaN) }
            assertEquals(1.0, settings().uiTextScale)
        }

    @Test
    fun `a cleared seed is forgotten`() =
        runTest {
            preferences.update { it.copy(systemAccentSeed = 0xFF336699.toInt()) }
            preferences.update { it.copy(systemAccentSeed = null) }

            assertNull(settings().systemAccentSeed)
            assertNull(store.data.first()[intPreferencesKey("appearance_system_accent_seed")])
        }

    @Test
    fun `a Wallpaper accent with no seed stays chosen`() =
        runTest {
            preferences.update { it.copy(accentId = "materialYou") }
            preferences.update { it.copy(uiTextScale = 1.2) }

            val saved = settings()

            assertEquals("materialYou", saved.accentId)
            assertNull(saved.systemAccentSeed)
        }

    @Test
    fun `damaged stored values read as the defaults`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("appearance_accent_id")] = " "
                it[stringPreferencesKey("appearance_mode")] = "sepia"
                it[stringPreferencesKey("appearance_chrome_finish")] = "frosted"
                it[stringPreferencesKey("appearance_ui_font")] = "comic"
                it[doublePreferencesKey("appearance_ui_text_scale")] = 7.0
                it[booleanPreferencesKey("appearance_reduce_visual_effects")] = true
            }

            val read = settings()

            assertEquals(AppearanceSettings(reduceVisualEffects = true, uiTextScale = 1.3), read)
        }

    @Test
    fun `an update that changes nothing writes the same settings`() =
        runTest {
            preferences.update { it.copy(accentId = "royal") }
            preferences.update { it }

            assertEquals(AppearanceSettings(accentId = "royal"), settings())
        }

    @Test
    fun `the settings flow stays quiet for an unrelated write and for a change that changes nothing`() =
        runTest {
            preferences.settings.test {
                assertEquals(AppearanceSettings(), awaitItem())

                store.edit { it[stringPreferencesKey("something_else")] = "x" }
                expectNoEvents()

                preferences.update { it.copy(mode = AppearanceMode.Dark) }
                expectNoEvents()

                preferences.ensureFirstRun(LookPlatform.Android)
                expectNoEvents()

                preferences.update { it.copy(mode = AppearanceMode.Amoled) }
                assertEquals(AppearanceMode.Amoled, awaitItem().mode)

                preferences.update { it.copy(reduceVisualEffects = true) }
                assertEquals(true, awaitItem().reduceVisualEffects)
            }
        }

    @Test
    fun `the first run of a Mac starts at Liquid Glass and AMOLED`() =
        runTest {
            preferences.ensureFirstRun(LookPlatform.Mac)

            val saved = settings()

            assertEquals(AppearanceDefaults.firstRun(LookPlatform.Mac), saved)
            assertEquals(AppearanceMode.Amoled, saved.mode)
            assertEquals(ChromeFinish.Glass, saved.finish)
        }

    @Test
    fun `the first run of a phone keeps the plain defaults`() =
        runTest {
            preferences.ensureFirstRun(LookPlatform.Android)
            assertEquals(AppearanceSettings(), settings())

            val ios = DataStoreAppearancePreferences(MemoryPreferencesStore())
            ios.ensureFirstRun(LookPlatform.Ios)
            assertEquals(AppearanceSettings(), ios.settings.first())
        }

    @Test
    fun `the first run applies once and never again`() =
        runTest {
            preferences.ensureFirstRun(LookPlatform.Mac)
            preferences.update { it.copy(mode = AppearanceMode.Light, finish = ChromeFinish.Flat) }

            preferences.ensureFirstRun(LookPlatform.Mac)

            assertEquals(AppearanceMode.Light, settings().mode)
            assertEquals(ChromeFinish.Flat, settings().finish)
        }

    @Test
    fun `a choice made before the first run counts as a stored document`() =
        runTest {
            preferences.update { it.copy(accentId = "blossom") }

            preferences.ensureFirstRun(LookPlatform.Mac)

            assertEquals(AppearanceSettings(accentId = "blossom"), settings())
        }

    @Test
    fun `a restore of the defaults is not followed by a first run`() =
        runTest {
            preferences.update { AppearanceSettings() }

            preferences.ensureFirstRun(LookPlatform.Mac)

            assertEquals(AppearanceSettings(), settings())
        }

    @Test
    fun `the introduction is unknown before the first run is stored and pending after it`() =
        runTest {
            assertEquals(OnboardingStatus.Unknown, preferences.onboarding.first())

            preferences.ensureFirstRun(LookPlatform.Ios)
            assertEquals(OnboardingStatus.Pending, preferences.onboarding.first())

            preferences.completeOnboarding()
            assertEquals(OnboardingStatus.Complete, preferences.onboarding.first())
        }

    @Test
    fun `settings stored before the introduction existed read as complete and a first run never brings it back`() =
        runTest {
            preferences.update { it.copy(accentId = "mint") }
            assertEquals(OnboardingStatus.Complete, preferences.onboarding.first())

            preferences.ensureFirstRun(LookPlatform.Android)
            assertEquals(OnboardingStatus.Complete, preferences.onboarding.first())
        }

    @Test
    fun `a finished introduction stays finished after a later first run`() =
        runTest {
            preferences.ensureFirstRun(LookPlatform.Ios)
            preferences.completeOnboarding()
            preferences.ensureFirstRun(LookPlatform.Ios)
            assertEquals(OnboardingStatus.Complete, preferences.onboarding.first())
        }
}
