package moe.boundless.core.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.UiFont
import moe.boundless.core.preferences.backup.AppThemeBlob
import moe.boundless.core.preferences.backup.PreferenceBlobs
import okio.Path.Companion.toPath
import org.koin.dsl.koinApplication
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/** The real DataStore file: the look survives a restart, the first run is once per install, and no write is lost. */
class FileBackedAppearancePreferencesTest {
    private val file = Files.createTempDirectory("boundless-appearance-prefs-test").resolve("app.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()

    /** DataStore allows one live store per file, so a restart ends the earlier store's scope first. */
    private fun openStore() =
        CoroutineScope(Dispatchers.Default + SupervisorJob()).also { scopes += it }.let { scope ->
            PreferenceDataStoreFactory.createWithPath(scope = scope, produceFile = { file.toString().toPath() })
        }

    private fun close() {
        // DataStore frees the file once the earlier scope has finished, not when it is only cancelled.
        runBlocking { scopes.forEach { it.coroutineContext.job.cancelAndJoin() } }
        scopes.clear()
    }

    @AfterTest
    fun cleanUp() {
        close()
        Files.deleteIfExists(file)
        Files.deleteIfExists(file.parent)
    }

    @Test
    fun `a fresh file has the plain defaults`() =
        runTest {
            assertEquals(AppearanceSettings(), DataStoreAppearancePreferences(openStore()).settings.first())
        }

    @Test
    fun `the look survives a restart`() =
        runTest {
            val changed =
                AppearanceSettings(
                    accentId = "nova",
                    mode = AppearanceMode.System,
                    finish = ChromeFinish.Glass,
                    reduceVisualEffects = true,
                    uiFont = UiFont.System,
                    dynamicCoverAccentEnabled = false,
                    uiTextScale = 0.9,
                    systemAccentSeed = 0xFFAA5500.toInt(),
                )
            DataStoreAppearancePreferences(openStore()).update { changed }
            close()

            assertEquals(changed, DataStoreAppearancePreferences(openStore()).settings.first())
        }

    @Test
    fun `the first run is once per install even across a restart`() =
        runTest {
            val first = DataStoreAppearancePreferences(openStore())
            first.ensureFirstRun(LookPlatform.Mac)
            first.update { it.copy(mode = AppearanceMode.Light) }
            close()

            val reopened = DataStoreAppearancePreferences(openStore())
            reopened.ensureFirstRun(LookPlatform.Mac)

            assertEquals(AppearanceSettings(mode = AppearanceMode.Light, finish = ChromeFinish.Glass), reopened.settings.first())
        }

    @Test
    fun `the look shares one file with the other stores without disturbing them`() =
        runTest {
            val store = openStore()
            DataStoreNavLayoutPreferences(store).update { it.copy(confirmExit = true) }
            DataStoreAppearancePreferences(store).update { it.copy(accentId = "mint", uiTextScale = 1.2) }
            DataStoreAppPreferences(store).setLastRepoUrl("https://example.com/repo")
            close()

            val reopened = openStore()

            assertEquals(true, DataStoreNavLayoutPreferences(reopened).layout.first().confirmExit)
            assertEquals(
                AppearanceSettings(accentId = "mint", uiTextScale = 1.2),
                DataStoreAppearancePreferences(reopened).settings.first(),
            )
            assertEquals("https://example.com/repo", DataStoreAppPreferences(reopened).lastRepoUrl.first())
        }

    @Test
    fun `writers on many threads lose none of each other's keys`() =
        runTest(timeout = 120.seconds) {
            val appearance = DataStoreAppearancePreferences(openStore())

            // One writer per field, each ending, at the last flip, on a value that is not the default.
            withContext(Dispatchers.Default) {
                listOf<suspend (Int) -> Unit>(
                    { n -> appearance.update { it.copy(accentId = listOf("mint", "ember", "royal")[n % 3]) } },
                    { n -> appearance.update { it.copy(mode = AppearanceMode.entries[n % 4]) } },
                    { n -> appearance.update { it.copy(finish = ChromeFinish.entries[(n + 1) % 2]) } },
                    { n -> appearance.update { it.copy(reduceVisualEffects = n % 2 == 0) } },
                    { n -> appearance.update { it.copy(uiFont = UiFont.entries[(n + 1) % 2]) } },
                    { n -> appearance.update { it.copy(dynamicCoverAccentEnabled = n % 2 == 1) } },
                    { n -> appearance.update { it.copy(uiTextScale = 0.85 + 0.05 * (n % 4)) } },
                ).map { write ->
                    async { repeat(FLIPS) { write(it) } }
                }.awaitAll()
            }

            // The last flip is n = 24 for every writer.
            val expected =
                AppearanceSettings(
                    accentId = "mint",
                    mode = AppearanceMode.System,
                    finish = ChromeFinish.Glass,
                    reduceVisualEffects = true,
                    uiFont = UiFont.System,
                    dynamicCoverAccentEnabled = false,
                    uiTextScale = 0.85,
                )
            assertEquals(expected, appearance.settings.first())
        }

    @Test
    fun `the preferences module binds the look and its backup blob`() {
        val app = koinApplication { modules(preferencesModule) }
        try {
            assertIs<DataStoreAppearancePreferences>(app.koin.get<AppearancePreferences>())
            assertIs<AppThemeBlob>(app.koin.get<PreferenceBlobs>().blobFor("app_theme_store_v1"))
        } finally {
            app.close()
        }
    }

    private companion object {
        const val FLIPS = 25
    }
}
