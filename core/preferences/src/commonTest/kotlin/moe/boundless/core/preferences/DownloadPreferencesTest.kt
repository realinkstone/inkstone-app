package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.MeteredPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The stored Downloads settings: every field survives, and a number outside its bounds is pulled in. */
class DownloadPreferencesTest {
    private val preferences: DownloadPreferences = DataStoreDownloadPreferences(MemoryPreferencesStore())

    @Test
    fun `a fresh install reads the Flutter defaults`() =
        runTest {
            assertEquals(DownloadSettings(), preferences.settings.first())
        }

    @Test
    fun `every field is remembered`() =
        runTest {
            val chosen =
                DownloadSettings(
                    downloadAhead = 3,
                    autoDownloadNewChapters = true,
                    wifiOnlyForAutoDownloads = true,
                    exportFormat = ComicExportFormat.Epub,
                    exportIncludeMetadata = false,
                    pageThreads = 6,
                    requestDelayMs = 800,
                    retryCount = 5,
                    retryDelayMs = 3500,
                    chapterDelaySeconds = 4,
                    meteredPolicy = MeteredPolicy.Ask,
                    maxActiveSeries = 3,
                    autoDownloadScope = AutoDownloadScope.OnlyTitlesWithDownloads,
                    autoRetryFailed = false,
                    autoRetryAttempts = 7,
                )

            preferences.update { chosen }

            assertEquals(chosen, preferences.settings.first())
        }

    @Test
    fun `a failed download is tried again by itself three times until the reader says otherwise`() =
        runTest {
            val fresh = preferences.settings.first()

            assertTrue(fresh.autoRetryFailed)
            assertEquals(3, fresh.autoRetryAttempts)
        }

    @Test
    fun `a write changes the fields it names and keeps the rest`() =
        runTest {
            preferences.update { it.copy(pageThreads = 8) }
            preferences.update { it.copy(meteredPolicy = MeteredPolicy.Never) }

            val settings = preferences.settings.first()
            assertEquals(8, settings.pageThreads)
            assertEquals(MeteredPolicy.Never, settings.meteredPolicy)
        }

    @Test
    fun `a number outside its bounds is stored inside them`() =
        runTest {
            preferences.update { it.copy(pageThreads = 99, requestDelayMs = 4321, maxActiveSeries = 0, downloadAhead = 12) }

            val settings = preferences.settings.first()
            assertEquals(10, settings.pageThreads)
            assertEquals(4300, settings.requestDelayMs)
            assertEquals(1, settings.maxActiveSeries)
            assertEquals(5, settings.downloadAhead)
        }

    @Test
    fun `the number of automatic attempts is stored inside one to ten`() =
        runTest {
            preferences.update { it.copy(autoRetryAttempts = 99) }
            assertEquals(10, preferences.settings.first().autoRetryAttempts)

            preferences.update { it.copy(autoRetryAttempts = 0) }
            assertEquals(1, preferences.settings.first().autoRetryAttempts)
        }
}
