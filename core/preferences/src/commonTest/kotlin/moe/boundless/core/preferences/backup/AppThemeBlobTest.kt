package moe.boundless.core.preferences.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.UiFont
import moe.boundless.core.preferences.DataStoreAppearancePreferences
import moe.boundless.core.preferences.MemoryPreferencesStore
import moe.boundless.core.preferences.preferencesModule
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/** `app_theme_store_v1` against the cases of the Dart `app_theme_test` and `app_theme_wallpaper_accent_test`. */
class AppThemeBlobTest {
    private val store = MemoryPreferencesStore()
    private val preferences = DataStoreAppearancePreferences(store)
    private val retained: RetainedBlobs = StoredRetainedBlobs(DataStoreRetainedStorage(store), DevicePin.None)
    private val blob: PreferenceBlob = AppThemeBlob(preferences, retained)

    private suspend fun write(text: String) = assertIs<Outcome.Success<Unit>>(blob.write(parse(text)))

    private suspend fun read(): JsonObject = checkNotNull(blob.read())

    private suspend fun settings(): AppearanceSettings = preferences.settings.first()

    // Every key of AppTheme.toPersistedJson, with a non default value for each.
    private val flutterDocument =
        """{"accentId":"mint","systemAccentSeed":4283215696,"sourcesLayout":"grid","appearanceMode":"amoled",
        |"ambientEffectId":"aurora","iconVariantId":"nova","browseLayout":"topBar","dynamicCoverAccentEnabled":false,
        |"chromeFinish":"glass","tiltSensitivity":"strong","sidebarPreference":"hidden","macSidebarHidden":true,
        |"macSidebarStyle":"rail","macContentStyle":"poster","macLandingTab":"browse","macPlainGround":true,"macLookVersion":2,
        |"onboardingComplete":true,"reduceVisualEffects":true,"coverFlyEnabled":false,"launchFlip":false,
        |"progressWeight":"thick","progressStyle":"wavy","uiTextScale":1.15,"uiFont":"system"}
        """.trimMargin()

    private val unmapped =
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
        )

    @Test
    fun `the blob is filed under Appearance`() {
        assertEquals("app_theme_store_v1", blob.key)
        assertEquals(BackupSectionId.Appearance, blob.section)
    }

    @Test
    fun `a full Flutter document round trips with the unmapped fields unchanged`() =
        runTest {
            write(flutterDocument)

            assertEquals(
                AppearanceSettings(
                    accentId = "mint",
                    mode = AppearanceMode.Amoled,
                    finish = ChromeFinish.Glass,
                    reduceVisualEffects = true,
                    uiFont = UiFont.System,
                    browseLayout = BrowseLayout.TopBar,
                    dynamicCoverAccentEnabled = false,
                    launchFlip = false,
                    uiTextScale = 1.15,
                    systemAccentSeed = 4283215696L.toInt(),
                    coverFlyEnabled = false,
                    progressWeight = ProgressWeight.Thick,
                    progressStyle = ProgressStyle.Wavy,
                ),
                settings(),
            )
            assertEquals(parse(flutterDocument), read())
            assertEquals(unmapped, retained.get("app_theme_store_v1")?.keys)
        }

    @Test
    fun `a fresh install exports the defaults and no seed`() =
        runTest {
            val fresh = read()

            assertEquals("boundless", fresh.str("accentId"))
            assertEquals("dark", fresh.str("appearanceMode"))
            assertEquals("flat", fresh.str("chromeFinish"))
            assertEquals("bricolage", fresh.str("uiFont"))
            assertEquals("sectioned", fresh.str("browseLayout"))
            assertEquals("1.0", fresh.str("uiTextScale"))
            assertEquals("true", fresh.str("dynamicCoverAccentEnabled"))
            assertEquals("true", fresh.str("launchFlip"))
            assertEquals("false", fresh.str("reduceVisualEffects"))
            assertFalse("systemAccentSeed" in fresh)
        }

    @Test
    fun `a choice made in the app exports under the Flutter names`() =
        runTest {
            preferences.update { it.copy(accentId = "royal", mode = AppearanceMode.Light, finish = ChromeFinish.Glass) }

            val exported = read()

            assertEquals("royal", exported.str("accentId"))
            assertEquals("light", exported.str("appearanceMode"))
            assertEquals("glass", exported.str("chromeFinish"))
        }

    @Test
    fun `an unknown field survives a write and a read`() =
        runTest {
            write("""{"accentId":"ember","futureThing":{"a":[1,2,{"b":null}]},"anotherNewKey":"x"}""")

            val exported = read()

            assertEquals("ember", exported.str("accentId"))
            assertEquals(parse("""{"a":[1,2,{"b":null}]}"""), exported["futureThing"])
            assertEquals("x", exported.str("anotherNewKey"))
        }

    @Test
    fun `a restore replaces the retained rest and the mapped fields`() =
        runTest {
            write(flutterDocument)

            write("""{"accentId":"blossom"}""")

            assertNull(retained.get("app_theme_store_v1"))
            assertEquals(AppearanceSettings(accentId = "blossom"), settings())
        }

    @Test
    fun `Build Whole Catalogue is written to a backup only when it is off`() =
        runTest {
            write("""{"accentId":"mint"}""")
            assertFalse("buildWholeCatalogue" in read())

            write("""{"accentId":"mint","buildWholeCatalogue":false}""")

            assertFalse(settings().buildWholeCatalogue)
            assertEquals("false", read()["buildWholeCatalogue"].toString())
        }

    @Test
    fun `bad enum names fall to the defaults`() =
        runTest {
            write("""{"accentId":"mint","appearanceMode":"sepia","chromeFinish":"frosted","uiFont":"comic"}""")

            assertEquals(AppearanceSettings(accentId = "mint"), settings())
            val exported = read()
            assertEquals("dark", exported.str("appearanceMode"))
            assertEquals("flat", exported.str("chromeFinish"))
            assertEquals("bricolage", exported.str("uiFont"))
        }

    @Test
    fun `bad types fall to the defaults`() =
        runTest {
            write(
                """{"accentId":7,"appearanceMode":2,"chromeFinish":true,"uiFont":["system"],"reduceVisualEffects":"yes",
                |"dynamicCoverAccentEnabled":0,"uiTextScale":"big","systemAccentSeed":"red"}
                """.trimMargin(),
            )

            assertEquals(AppearanceSettings(), settings())
        }

    @Test
    fun `an empty document restores the defaults over earlier choices`() =
        runTest {
            write(flutterDocument)

            write("{}")

            assertEquals(AppearanceSettings(), settings())
        }

    @Test
    fun `the Wallpaper id is kept as given with no seed`() =
        runTest {
            write("""{"accentId":"materialYou","appearanceMode":"dark"}""")

            assertEquals("materialYou", settings().accentId)
            assertNull(settings().systemAccentSeed)
            val exported = read()
            assertEquals("materialYou", exported.str("accentId"))
            assertFalse("systemAccentSeed" in exported)

            preferences.update { it.copy(uiTextScale = 1.1) }
            assertEquals("materialYou", read().str("accentId"))
        }

    @Test
    fun `an iPhone restoring an Android backup keeps the id and the seed`() =
        runTest {
            write("""{"accentId":"materialYou","systemAccentSeed":4283215696}""")

            val exported = read()

            assertEquals("materialYou", exported.str("accentId"))
            assertEquals("4283215696", exported.str("systemAccentSeed"))
        }

    @Test
    fun `an old cosmicOrange accent loads as Nova`() =
        runTest {
            write("""{"accentId":"cosmicOrange"}""")

            assertEquals("nova", settings().accentId)
            assertEquals("nova", read().str("accentId"))
        }

    @Test
    fun `an accent id this build does not know is kept`() =
        runTest {
            write("""{"accentId":"sunrise2030"}""")

            assertEquals("sunrise2030", settings().accentId)
            assertEquals("sunrise2030", read().str("accentId"))
        }

    @Test
    fun `a signed seed from an older write reads back as unsigned ARGB`() =
        runTest {
            write("""{"systemAccentSeed":${4283215696L - 0x100000000L}}""")

            assertEquals(4283215696L.toInt(), settings().systemAccentSeed)
            assertEquals("4283215696", read().str("systemAccentSeed"))
        }

    @Test
    fun `a seed is masked to 32 bits`() =
        runTest {
            write("""{"systemAccentSeed":${4283215696L + 0x100000000L}}""")

            assertEquals("4283215696", read().str("systemAccentSeed"))
        }

    @Test
    fun `a fractional seed is no seed`() =
        runTest {
            write("""{"systemAccentSeed":4283215696.5}""")

            assertNull(settings().systemAccentSeed)
            assertFalse("systemAccentSeed" in read())
        }

    @Test
    fun `a text scale is normalized`() =
        runTest {
            write("""{"uiTextScale":1.12}""")
            assertEquals("1.1", read().str("uiTextScale"))

            write("""{"uiTextScale":9}""")
            assertEquals("1.3", read().str("uiTextScale"))

            write("""{"uiTextScale":0.1}""")
            assertEquals("0.85", read().str("uiTextScale"))

            write("""{"uiTextScale":1.0}""")
            assertEquals("1.0", read().str("uiTextScale"))
        }

    @Test
    fun `the default catalogue layout is not exported so a Flutter document round trips as it came`() =
        runTest {
            assertFalse("catalogueLayout" in read())
        }

    @Test
    fun `a chosen catalogue layout exports and restores whole`() =
        runTest {
            val layout =
                CatalogueLayout(
                    showPopular = false,
                    showGenres = false,
                    genreRows = 3,
                    rowSize = 10,
                    coverSize = CatalogueCoverSize.Small,
                    sourceBadge = false,
                    edgeBlur = CatalogueEdgeBlur.Off,
                    matchAltTitles = false,
                )
            preferences.update { it.copy(catalogue = layout) }
            val exported = read()
            assertEquals(true, "catalogueLayout" in exported)

            preferences.update { it.copy(catalogue = CatalogueLayout.Default) }
            write(exported.toString())

            assertEquals(layout, settings().catalogue)
        }

    @Test
    fun `a document with no layout keeps the layout the reader has`() =
        runTest {
            val layout = CatalogueLayout(coverSize = CatalogueCoverSize.Large, rowSize = 24)
            preferences.update { it.copy(catalogue = layout) }

            write("""{"accentId":"mint","appearanceMode":"dark"}""")

            assertEquals(layout, settings().catalogue)
            assertEquals("mint", settings().accentId)
        }

    @Test
    fun `a damaged layout restores its good choices and snaps its numbers`() =
        runTest {
            write("""{"catalogueLayout":{"latest":false,"genreRows":7,"rowSize":"many","coverSize":"colossal","edgeBlur":"strong"}}""")

            val restored = settings().catalogue

            assertEquals(false, restored.showLatest)
            assertEquals(6, restored.genreRows)
            assertEquals(15, restored.rowSize)
            assertEquals(CatalogueCoverSize.Medium, restored.coverSize)
            assertEquals(CatalogueEdgeBlur.Strong, restored.edgeBlur)
            assertEquals(true, restored.sourceBadge)
        }

    @Test
    fun `a restored document counts as stored so the first run does not follow it`() =
        runTest {
            write("""{"accentId":"boundless","appearanceMode":"dark","chromeFinish":"flat"}""")

            preferences.ensureFirstRun(LookPlatform.Mac)

            assertEquals(AppearanceSettings(), settings())
        }

    @Test
    fun `the glass tuning blob stays retained and untouched`() =
        runTest {
            val glass = parse("""{"blur":12,"tint":0.4}""")
            retained.put("glass_tuning_store_v1", glass)

            write(flutterDocument)
            read()

            assertEquals(glass, retained.get("glass_tuning_store_v1"))
        }

    @Test
    fun `the blob appears in the blob list and the glass tuning does not`() {
        val app =
            koinApplication {
                allowOverride(true)
                modules(preferencesModule, module { single<DataStore<Preferences>> { MemoryPreferencesStore() } })
            }
        try {
            val blobs = app.koin.get<PreferenceBlobs>()

            val theme = blobs.all().single { it.key == "app_theme_store_v1" }
            assertIs<AppThemeBlob>(theme)
            assertEquals(BackupSectionId.Appearance, theme.section)
            assertEquals(theme, blobs.blobFor("app_theme_store_v1"))
            assertNull(blobs.blobFor("glass_tuning_store_v1"))
        } finally {
            app.close()
        }
    }
}
