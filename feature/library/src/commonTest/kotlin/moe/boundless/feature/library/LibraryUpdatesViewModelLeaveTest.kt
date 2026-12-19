@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.data.testing.emptyUpdateReport
import moe.boundless.feature.library.update.GatedCategories
import moe.boundless.feature.library.update.GatedUpdatePreferences
import moe.boundless.feature.library.update.UpdatesPage
import moe.boundless.feature.library.update.opened
import moe.boundless.feature.library.update.runUpdatesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A reader who leaves the page loses nothing they asked for: the write finishes, and a check keeps going. */
class LibraryUpdatesViewModelLeaveTest {
    @Test
    fun `a switch finishes when the reader leaves the page`() =
        runUpdatesTest {
            lateinit var gated: GatedUpdatePreferences
            val page = opened(UpdatesPage(wrapPreferences = { GatedUpdatePreferences(it).also { held -> gated = held } }))

            page.send(LibraryUpdatesEvent.SetAutoCheck(true))
            advanceUntilIdle()
            page.leave()
            advanceUntilIdle()
            assertFalse(
                page.storedSettings.settings
                    .first()
                    .autoCheckEnabled,
            )

            gated.gate.complete(Unit)
            advanceUntilIdle()

            assertTrue(
                page.storedSettings.settings
                    .first()
                    .autoCheckEnabled,
            )
        }

    @Test
    fun `a write made just before leaving is not lost`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())

            page.send(LibraryUpdatesEvent.SetWifiOnly(true))
            page.leave()
            advanceUntilIdle()

            assertTrue(
                page.storedSettings.settings
                    .first()
                    .wifiOnly,
            )
        }

    @Test
    fun `a shelf write finishes when the reader leaves the page`() =
        runUpdatesTest {
            lateinit var gated: GatedCategories
            val page = UpdatesPage(wrapCategories = { GatedCategories(it).also { held -> gated = held } })
            val shelf = (page.library.create("Reading") as Outcome.Success).value
            opened(page)

            page.send(LibraryUpdatesEvent.SetCategoryTracked(shelf.id, tracked = false))
            advanceUntilIdle()
            page.leave()
            advanceUntilIdle()
            gated.gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(
                page.library.summaries
                    .first()
                    .single()
                    .category.trackUpdates,
            )
        }

    @Test
    fun `a check started on the page goes on after the reader leaves and says nothing`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())
            page.runner.report = emptyUpdateReport().copy(checked = 3)
            page.runner.hold = true

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()
            page.leave()
            advanceUntilIdle()
            assertTrue(page.runner.progress.value.running)

            page.runner.gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, page.runner.requests.size)
            assertEquals(LibraryUpdateProgress.Idle, page.runner.progress.value)
            assertNull(page.state.message)
        }

    @Test
    fun `the page stops listening when the reader leaves`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())
            page.leave()
            advanceUntilIdle()
            page.runner.setProgress(LibraryUpdateProgress(running = true, total = 9))
            advanceUntilIdle()

            assertFalse(page.state.progress.running)
        }
}
