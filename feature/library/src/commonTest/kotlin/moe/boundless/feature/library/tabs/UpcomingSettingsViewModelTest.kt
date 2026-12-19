@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.tabs

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.data.testing.FakeUpcomingPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Upcoming settings page over fakes: every switch is one write, and the lists name what can be left out. */
class UpcomingSettingsViewModelTest {
    private fun shelf(
        id: String,
        name: String,
    ) = CategorySummary(Category(id = id, name = name, sortOrder = 0, updatedAtEpochMillis = 0L), titleCount = 4)

    private class Page(
        val preferences: FakeUpcomingPreferences,
        val held: Held<UpcomingSettingsViewModel>,
    ) {
        val state get() = held.viewModel.state.value

        fun send(event: UpcomingSettingsEvent) = held.viewModel.onEvent(event)
    }

    private fun page(initial: UpcomingSettings = UpcomingSettings()): Page {
        val preferences = FakeUpcomingPreferences(initial)
        val pages = StubPages(sources = listOf(LibrarySourceOption("noisy", "Noisy Scans", 9), LibrarySourceOption("quiet", "Quiet", 3)))
        val categories = StubCategories(listOf(shelf("s1", "Weekly"), shelf("s2", "Slow")))
        return Page(preferences, Held(UpcomingSettingsViewModel::class) { UpcomingSettingsViewModel(preferences, categories, pages) })
    }

    @Test
    fun `a fresh page shows the defaults with the shelves and the sources to choose from`() =
        runTabsTest {
            val page = page()
            advanceUntilIdle()

            assertTrue(page.state.isLoaded)
            assertEquals(UpcomingSettings(), page.state.settings)
            assertEquals(listOf("Weekly", "Slow"), page.state.shelves.map { it.name })
            assertEquals(listOf("Noisy Scans", "Quiet"), page.state.sources.map { it.label })
            assertFalse(page.state.isCustom)
        }

    @Test
    fun `each switch is one write that the page shows back`() =
        runTabsTest {
            val page = page()
            advanceUntilIdle()

            page.send(UpcomingSettingsEvent.SetHorizon(14))
            page.send(UpcomingSettingsEvent.SetMinimumConfidence(ReleaseConfidence.High))
            page.send(UpcomingSettingsEvent.SetShowOverdue(false))
            page.send(UpcomingSettingsEvent.SetShowStalled(true))
            page.send(UpcomingSettingsEvent.SetOnlyStarted(false))
            page.send(UpcomingSettingsEvent.SetMaxBacklog(10))
            page.send(UpcomingSettingsEvent.SetPinnedOnly(true))
            page.send(UpcomingSettingsEvent.SetIncludeUncategorized(false))
            advanceUntilIdle()

            assertEquals(
                UpcomingSettings(
                    horizonDays = 14,
                    minimumConfidence = ReleaseConfidence.High,
                    showOverdue = false,
                    showStalled = true,
                    onlyStarted = false,
                    maxBacklog = 10,
                    pinnedOnly = true,
                    includeUncategorized = false,
                ),
                page.state.settings,
            )
            assertTrue(page.state.isCustom)
        }

    @Test
    fun `a shelf and a source can be left out and listed again`() =
        runTabsTest {
            val page = page()
            advanceUntilIdle()

            page.send(UpcomingSettingsEvent.SetShelfSkipped("s2", true))
            page.send(UpcomingSettingsEvent.SetSourceSkipped("noisy", true))
            advanceUntilIdle()
            assertEquals(listOf(false, true), page.state.shelves.map { it.skipped })
            assertEquals(listOf(true, false), page.state.sources.map { it.skipped })

            page.send(UpcomingSettingsEvent.SetShelfSkipped("s2", false))
            page.send(UpcomingSettingsEvent.SetSourceSkipped("noisy", false))
            advanceUntilIdle()
            assertTrue(page.state.shelves.none { it.skipped })
            assertTrue(page.state.sources.none { it.skipped })
        }

    @Test
    fun `hidden titles are named and can be predicted again one by one or all together`() =
        runTabsTest {
            val page = page(UpcomingSettings(hiddenTitles = mapOf("ext:1" to "Berserk", "ext:2" to "Akira")))
            advanceUntilIdle()
            assertEquals(listOf("Akira", "Berserk"), page.state.hiddenTitles.map { it.title })

            page.send(UpcomingSettingsEvent.ShowTitleAgain("ext:1"))
            advanceUntilIdle()
            assertEquals(listOf("Akira"), page.state.hiddenTitles.map { it.title })

            page.send(UpcomingSettingsEvent.ShowAllTitlesAgain)
            advanceUntilIdle()
            assertTrue(page.state.hiddenTitles.isEmpty())
        }

    @Test
    fun `reset puts every setting back the hidden titles included`() =
        runTabsTest {
            val page = page(UpcomingSettings(horizonDays = 60, pinnedOnly = true, hiddenTitles = mapOf("ext:1" to "Berserk")))
            advanceUntilIdle()
            assertTrue(page.state.isCustom)

            page.send(UpcomingSettingsEvent.Reset)
            advanceUntilIdle()

            assertEquals(UpcomingSettings(), page.state.settings)
            assertFalse(page.state.isCustom)
        }

    @Test
    fun `a stored value outside the choices stays selectable`() =
        runTabsTest {
            val page = page(UpcomingSettings(horizonDays = 45, maxBacklog = 5))
            advanceUntilIdle()

            assertEquals(listOf(7, 14, 30, 45, 60, 90), page.state.horizonChoices)
            assertEquals(listOf(0, 3, 5, 10, 25), page.state.backlogChoices)
        }
}
