package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.migration.MigrationOptions
import kotlin.test.Test
import kotlin.test.assertEquals

class MigrationPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: MigrationPreferences = DataStoreMigrationPreferences(store)

    @Test
    fun `a fresh install searches plainly and carries everything`() =
        runTest {
            assertEquals(
                MigrationOptions(deepSearch = false, carryReadProgress = true, carryHistory = true, carryTrackerLinks = true),
                preferences.current(),
            )
        }

    @Test
    fun `every choice is remembered and one change keeps the rest`() =
        runTest {
            preferences.update { it.copy(deepSearch = true) }
            preferences.update { it.copy(carryHistory = false) }

            assertEquals(MigrationOptions(deepSearch = true, carryHistory = false), preferences.options.first())
        }

    @Test
    fun `the custom cover switch is on by default and is remembered`() =
        runTest {
            assertEquals(true, preferences.current().carryCustomCover)

            preferences.update { it.copy(carryCustomCover = false) }

            assertEquals(false, preferences.options.first().carryCustomCover)
            assertEquals(true, preferences.options.first().carryReadProgress)
        }
}
