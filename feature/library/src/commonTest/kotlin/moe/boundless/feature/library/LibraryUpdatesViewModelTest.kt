@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.feature.library.update.UpdatesPage
import moe.boundless.feature.library.update.opened
import moe.boundless.feature.library.update.optionsOf
import moe.boundless.feature.library.update.runUpdatesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Library Updates page over fakes: the switches, the interval, the shelves and the last check (design 5.5). */
class LibraryUpdatesViewModelTest {
    private suspend fun UpdatesPage.stored(): LibraryUpdateSettings = storedSettings.settings.first()

    private fun recorded(
        at: Long = 1_790_000_000_000L,
        checked: Int = 12,
    ) = LibraryUpdateStatus(
        atEpochMillis = at,
        trigger = UpdateTrigger.Launch,
        checked = checked,
        skipped = 3,
        updated = 2,
        failed = 1,
        skippedMissing = 1,
        skippedDisabled = 1,
        skippedUnreachable = 1,
        durationMs = 4_200L,
        sources = emptyMap(),
    )

    @Test
    fun `a fresh install shows the defaults and nothing checked`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            assertTrue(page.state.isLoaded)
            assertEquals(LibraryUpdateSettings(), page.state.settings)
            assertNull(page.state.lastCheck)
            assertEquals(LibraryUpdateProgress.Idle, page.state.progress)
            assertEquals(emptyList(), page.state.categories)
            assertNull(page.state.message)
        }

    @Test
    fun `the page is not loaded before its first collection`() =
        runUpdatesTest {
            val page = UpdatesPage()

            assertFalse(page.state.isLoaded)
        }

    @Test
    fun `the interval choices are one three six twelve and twenty four hours`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            assertEquals(listOf(1, 3, 6, 12, 24), page.state.intervalChoices)
        }

    @Test
    fun `an interval that is offered is stored`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.send(LibraryUpdatesEvent.SetInterval(3))
            advanceUntilIdle()

            assertEquals(3, page.stored().checkIntervalHours)
            assertEquals(3, page.state.settings.checkIntervalHours)
        }

    @Test
    fun `an interval the page does not offer is ignored`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.send(LibraryUpdatesEvent.SetInterval(5))
            page.send(LibraryUpdatesEvent.SetInterval(0))
            page.send(LibraryUpdatesEvent.SetInterval(48))
            advanceUntilIdle()

            assertEquals(LibraryUpdateSettings.DEFAULT_INTERVAL_HOURS, page.stored().checkIntervalHours)
        }

    @Test
    fun `each switch is stored and leaves the others alone`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.send(LibraryUpdatesEvent.SetAutoCheck(true))
            page.send(LibraryUpdatesEvent.SetNotify(false))
            page.send(LibraryUpdatesEvent.SetPerTitleNotifications(true))
            page.send(LibraryUpdatesEvent.SetHideNotificationContent(true))
            page.send(LibraryUpdatesEvent.SetSkipCompleted(true))
            page.send(LibraryUpdatesEvent.SetSkipUnread(true))
            page.send(LibraryUpdatesEvent.SetWifiOnly(true))
            page.send(LibraryUpdatesEvent.SetUnmeteredOnly(true))
            page.send(LibraryUpdatesEvent.SetSmartSkip(true))
            page.send(LibraryUpdatesEvent.SetExcludeUncategorized(true))
            advanceUntilIdle()

            val expected =
                LibraryUpdateSettings(
                    autoCheckEnabled = true,
                    checkIntervalHours = 12,
                    notifyOnNewChapters = false,
                    perTitleNotifications = true,
                    hideNotificationContent = true,
                    skipCompletedTitles = true,
                    skipUnreadTitles = true,
                    wifiOnly = true,
                    unmeteredOnly = true,
                    smartSkip = true,
                    excludeUncategorized = true,
                )
            assertEquals(expected, page.stored())
            assertEquals(expected, page.state.settings)
        }

    @Test
    fun `a switch turns off again`() =
        runUpdatesTest {
            val page = opened(UpdatesPage(LibraryUpdateSettings(autoCheckEnabled = true, wifiOnly = true)))

            page.send(LibraryUpdatesEvent.SetAutoCheck(false))
            advanceUntilIdle()

            assertFalse(page.state.settings.autoCheckEnabled)
            assertTrue(page.state.settings.wifiOnly)
        }

    @Test
    fun `a change made elsewhere reaches the page`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.storedSettings.update { it.copy(smartSkip = true) }
            advanceUntilIdle()

            assertTrue(page.state.settings.smartSkip)
        }

    @Test
    fun `the shelves are listed in the order of the rail with whether they are checked`() =
        runUpdatesTest {
            val page = UpdatesPage()
            val reading = (page.library.create("Reading") as Outcome.Success).value
            val later = (page.library.create("Later") as Outcome.Success).value
            page.library.setOptions(later.id, optionsOf(tracked = false))
            opened(page)

            assertEquals(
                listOf(TrackedCategoryRow(reading.id, "Reading", true), TrackedCategoryRow(later.id, "Later", false)),
                page.state.categories,
            )
        }

    @Test
    fun `the summary counts Uncategorized as one more row`() =
        runUpdatesTest {
            val page = UpdatesPage()
            val first = (page.library.create("A") as Outcome.Success).value
            page.library.create("B")
            opened(page)
            assertEquals(3, page.state.totalCount)
            assertEquals(3, page.state.includedCount)

            page.library.setOptions(first.id, optionsOf(tracked = false))
            advanceUntilIdle()
            assertEquals(2, page.state.includedCount)

            page.send(LibraryUpdatesEvent.SetExcludeUncategorized(true))
            advanceUntilIdle()
            assertEquals(1, page.state.includedCount)
            assertEquals(3, page.state.totalCount)
        }

    @Test
    fun `switching a shelf off writes its options and keeps the rest of them`() =
        runUpdatesTest {
            val page = UpdatesPage()
            val shelf = (page.library.create("Reading") as Outcome.Success).value
            page.library.setOptions(
                shelf.id,
                optionsOf(tracked = true, sortMode = CategorySortMode.Title, descending = true, shown = false),
            )
            opened(page)

            page.send(LibraryUpdatesEvent.SetCategoryTracked(shelf.id, tracked = false))
            advanceUntilIdle()

            assertFalse(
                page.state.categories
                    .single()
                    .tracked,
            )
            val stored =
                page.library.summaries
                    .first()
                    .single()
                    .category
            assertFalse(stored.trackUpdates)
            assertEquals(CategorySortMode.Title, stored.sortMode)
            assertTrue(stored.sortDescending)
            assertFalse(stored.showInLibrary)
            assertEquals(shelf.updatedAtEpochMillis, stored.updatedAtEpochMillis)
        }

    @Test
    fun `switching a shelf on again writes it`() =
        runUpdatesTest {
            val page = UpdatesPage()
            val shelf = (page.library.create("Reading") as Outcome.Success).value
            page.library.setOptions(shelf.id, optionsOf(tracked = false))
            opened(page)

            page.send(LibraryUpdatesEvent.SetCategoryTracked(shelf.id, tracked = true))
            advanceUntilIdle()

            assertTrue(
                page.state.categories
                    .single()
                    .tracked,
            )
        }

    @Test
    fun `a shelf that is gone is ignored`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.send(LibraryUpdatesEvent.SetCategoryTracked("deleted", tracked = false))
            advanceUntilIdle()

            assertEquals(emptyList(), page.state.categories)
            assertNull(page.state.message)
        }

    @Test
    fun `a refused shelf write says so in a message`() =
        runUpdatesTest {
            val page = UpdatesPage()
            val shelf = (page.library.create("Reading") as Outcome.Success).value
            opened(page)
            page.library.failWith = AppError.Storage("Your library could not be saved. Try again.")

            page.send(LibraryUpdatesEvent.SetCategoryTracked(shelf.id, tracked = false))
            advanceUntilIdle()

            assertEquals("Your library could not be saved. Try again.", page.state.message?.text)
            assertTrue(page.state.message?.isError == true)
            assertTrue(
                page.state.categories
                    .single()
                    .tracked,
            )
        }

    @Test
    fun `the last check is shown and follows a new one`() =
        runUpdatesTest {
            val page = opened(UpdatesPage(lastCheck = recorded()))
            assertEquals(recorded(), page.state.lastCheck)

            page.statusStore.record(recorded(at = 1_790_000_100_000L, checked = 40))
            advanceUntilIdle()

            assertEquals(40, page.state.lastCheck?.checked)
        }

    @Test
    fun `the progress of a running check is shown`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.runner.setProgress(LibraryUpdateProgress(running = true, total = 10, done = 4, failed = 1, updated = 2, skipped = 3))
            advanceUntilIdle()
            assertEquals(
                LibraryUpdateProgress(running = true, total = 10, done = 4, failed = 1, updated = 2, skipped = 3),
                page.state.progress,
            )

            page.runner.setProgress(LibraryUpdateProgress.Idle)
            advanceUntilIdle()
            assertFalse(page.state.progress.running)
        }

    @Test
    fun `an event for a message that is not showing changes nothing`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.send(LibraryUpdatesEvent.MessageShown(7))
            advanceUntilIdle()

            assertNull(page.state.message)
        }
}
