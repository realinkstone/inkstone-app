package moe.boundless.core.preferences

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.UpcomingSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** The stored Upcoming settings: every field survives, and a damaged field takes its default alone. */
class UpcomingPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: UpcomingPreferences = DataStoreUpcomingPreferences(store)

    @Test
    fun `a fresh install reads the quiet defaults`() =
        runTest {
            assertEquals(UpcomingSettings(), preferences.settings.first())
        }

    @Test
    fun `every field is remembered`() =
        runTest {
            val chosen =
                UpcomingSettings(
                    horizonDays = 60,
                    minimumConfidence = ReleaseConfidence.High,
                    showOverdue = false,
                    showStalled = true,
                    onlyStarted = false,
                    maxBacklog = 10,
                    pinnedOnly = true,
                    skippedCategoryIds = setOf("shelf-1", "shelf-2"),
                    includeUncategorized = false,
                    skippedSourceIds = setOf("ext-a"),
                    hiddenTitles = mapOf("ext:1" to "Berserk", "ext:2" to "Fruits: Basket"),
                )

            preferences.update { chosen }

            assertEquals(chosen, preferences.settings.first())
        }

    @Test
    fun `a change names the fields it moves and keeps the rest`() =
        runTest {
            preferences.update { it.copy(horizonDays = 14) }
            preferences.update { it.copy(showStalled = true) }

            val read = preferences.settings.first()

            assertEquals(14, read.horizonDays)
            assertEquals(true, read.showStalled)
            assertEquals(ReleaseConfidence.Medium, read.minimumConfidence)
        }

    @Test
    fun `damaged text reads as the defaults field by field`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("upcoming_settings")] =
                    """{"horizonDays":-4,"minimumConfidence":"Certain","showOverdue":"yes","maxBacklog":10,"skippedSourceIds":["a",3,"b"],"hiddenTitles":{"k":"T","j":5}}"""
            }

            val read = preferences.settings.first()

            assertEquals(UpcomingSettings.DEFAULT_HORIZON_DAYS, read.horizonDays)
            assertEquals(ReleaseConfidence.Medium, read.minimumConfidence)
            assertEquals(true, read.showOverdue)
            assertEquals(10, read.maxBacklog)
            assertEquals(setOf("a", "b"), read.skippedSourceIds)
            assertEquals(mapOf("k" to "T"), read.hiddenTitles)
        }

    @Test
    fun `text that is not json reads as the defaults`() =
        runTest {
            store.edit { it[stringPreferencesKey("upcoming_settings")] = "not json" }

            assertEquals(UpcomingSettings(), preferences.settings.first())
        }
}
