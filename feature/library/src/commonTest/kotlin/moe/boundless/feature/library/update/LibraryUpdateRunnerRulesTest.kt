@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NetworkKind
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

/** The skip rules of the Library Updates settings and the conditions that stop a check, as the runner applies them. */
class LibraryUpdateRunnerRulesTest {
    private val on = LibraryUpdateSettings(autoCheckEnabled = true)

    private fun background(conditions: DeviceConditions = DeviceConditions()) = LibraryUpdateRequest(UpdateTrigger.Background, conditions)

    private suspend fun UpdateHarness.shelvesFixture() {
        val off = shelf("Off", tracked = false)
        val onShelf = shelf("On")
        save("a", "plain")
        save("a", "inOff", shelves = setOf(off))
        save("a", "inBoth", shelves = setOf(off, onShelf))
        save("a", "inGone", shelves = setOf("deleted-category"))
        serve("a", chapterList(3))
    }

    @Test
    fun `a background check skips titles whose every shelf is off`() =
        runTest {
            val h = UpdateHarness(this, settings = on)
            h.shelvesFixture()

            val report = h.report(background())

            assertEquals(1, report.skipped)
            assertEquals(3, report.checked)
            val status = assertNotNull(h.status.status.first())
            assertEquals(1, status.skipped)
            assertEquals(3, status.checked)
            assertEquals(UpdateTrigger.Background, status.trigger)
        }

    @Test
    fun `a title with no chapter list kept is asked whatever the skip rules say and a shelf that is off still leaves it out`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(skipCompletedTitles = true, skipUnreadTitles = true))
            val off = h.shelf("Off", tracked = false)
            h.save("a", "done", status = "completed")
            h.save("a", "doneNew", status = "completed")
            h.save("a", "unopened")
            h.save("a", "unopenedNew")
            h.save("a", "offShelfNew", shelves = setOf(off))
            for (id in listOf("doneNew", "unopenedNew", "offShelfNew")) h.library.lacksChapterList(SeriesRef("a", id))
            val client = h.serve("a", chapterList(3))

            val report = h.report(background())

            assertEquals(listOf("doneNew", "unopenedNew"), client.chaptersCalls.sorted())
            assertEquals(2, report.checked)
            assertEquals(3, report.skipped)
        }

    @Test
    fun `Exclude Uncategorized skips titles on no live shelf`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(excludeUncategorized = true))
            val onShelf = h.shelf("On")
            h.save("a", "plain")
            h.save("a", "inOn", shelves = setOf(onShelf))
            h.save("a", "inGone", shelves = setOf("deleted-category"))
            h.serve("a", chapterList(3))

            val report = h.report(background())

            assertEquals(2, report.skipped)
            assertEquals(1, report.checked)
        }

    @Test
    fun `a manual check ignores every skip rule`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(excludeUncategorized = true, skipCompletedTitles = true))
            h.shelvesFixture()

            val report = h.report()

            assertEquals(4, report.checked)
            assertEquals(0, report.skipped)
        }

    @Test
    fun `a launch check ignores the skip rules too`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(skipCompletedTitles = true))
            h.save("a", "done", status = "COMPLETED")
            h.serve("a", chapterList(3))

            val report = h.report(LibraryUpdateRequest(UpdateTrigger.Launch))

            assertEquals(1, report.checked)
        }

    @Test
    fun `Skip Completed Titles leaves a completed title out of a background check`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(skipCompletedTitles = true))
            h.save("a", "done", status = "COMPLETED")
            h.save("a", "going", status = "ONGOING")
            val client = h.serve("a", chapterList(3))

            val report = h.report(background())

            assertEquals(1, report.skipped)
            assertEquals(listOf("going"), client.chaptersCalls)
        }

    @Test
    fun `Skip Unread Titles leaves a title that was never opened out`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(skipUnreadTitles = true))
            h.save("a", "fresh", "opened")
            h.library.setReadStats(SeriesRef("a", "opened"), readCount = 1, lastReadAtEpochMillis = NOW)
            val client = h.serve("a", chapterList(3))

            val report = h.report(background())

            assertEquals(1, report.skipped)
            assertEquals(listOf("opened"), client.chaptersCalls)
        }

    @Test
    fun `Smart Skip leaves a title out until its next chapter is due`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(smartSkip = true))
            h.save("a", "m0", known = 1)
            // The newest chapter is half a day old and they come daily, so the next is expected in twelve hours.
            val client = h.serve("a", chapterList(3, newest = NOW - 12 * 3_600_000L))
            h.report()
            assertEquals(1, client.chaptersCalls.size)

            val early = h.report(background())
            assertEquals(1, early.skipped)
            assertEquals(1, client.chaptersCalls.size)

            advanceTimeBy(13.hours)
            val late = h.report(background())
            assertEquals(0, late.skipped)
            assertEquals(2, client.chaptersCalls.size)
        }

    @Test
    fun `a background check does nothing and records nothing when automatic checks are off`() =
        runTest {
            val h = UpdateHarness(this, settings = LibraryUpdateSettings(autoCheckEnabled = false))
            h.save("a", "m0")
            val client = h.serve("a", chapterList(3))

            val report = h.report(background())

            assertEquals(NotRunReason.AutoCheckOff, report.notRun)
            assertEquals(0, report.checked)
            assertEquals(emptyList(), client.chaptersCalls)
            assertNull(h.status.status.first())
        }

    @Test
    fun `Battery Saver stops a background and a launch check but not a manual one`() =
        runTest {
            val h = UpdateHarness(this, settings = on)
            h.save("a", "m0")
            h.serve("a", chapterList(3))
            val saving = DeviceConditions(powerSaving = true)

            assertEquals(NotRunReason.PowerSaving, h.report(background(saving)).notRun)
            assertEquals(NotRunReason.PowerSaving, h.report(LibraryUpdateRequest(UpdateTrigger.Launch, saving)).notRun)
            assertEquals(1, h.report(LibraryUpdateRequest(UpdateTrigger.Manual, saving)).checked)
        }

    @Test
    fun `Wi-Fi Only blocks on cellular and without a connection and passes on Wi-Fi or ethernet`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(wifiOnly = true))
            h.save("a", "plain")
            h.serve("a", chapterList(3))

            val cellular = h.report(background(DeviceConditions(network = NetworkKind.Cellular)))
            assertEquals(NotRunReason.WifiOnly, cellular.notRun)
            assertEquals(0, cellular.checked)
            assertNull(h.status.status.first())

            assertEquals(NotRunReason.NoConnection, h.report(background(DeviceConditions(network = NetworkKind.None))).notRun)
            assertEquals(1, h.report(background(DeviceConditions(network = NetworkKind.Wifi))).checked)
        }

    @Test
    fun `Unmetered Only blocks on a metered connection`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(unmeteredOnly = true))
            h.save("a", "m0")
            h.serve("a", chapterList(3))

            assertEquals(NotRunReason.UnmeteredOnly, h.report(background(DeviceConditions(metered = true))).notRun)
            assertEquals(1, h.report(background(DeviceConditions(metered = false))).checked)
        }

    @Test
    fun `a launch check waits out the interval and a last check dated in the future does not block it`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(checkIntervalHours = 12))
            h.save("a", "m0")
            h.serve("a", chapterList(3))
            val launch = LibraryUpdateRequest(UpdateTrigger.Launch)

            h.lastCheckedAt(-2 * 3_600_000L)
            assertEquals(NotRunReason.NotDue, h.report(launch).notRun)

            h.lastCheckedAt(-12 * 3_600_000L)
            assertEquals(1, h.report(launch).checked)

            h.lastCheckedAt(3 * 3_600_000L)
            assertEquals(1, h.report(launch).checked)
        }

    @Test
    fun `a check that does not start leaves the status and the progress alone`() =
        runTest {
            val h = UpdateHarness(this, settings = LibraryUpdateSettings(autoCheckEnabled = false))
            h.save("a", "m0")
            h.serve("a", chapterList(3))
            h.lastCheckedAt(-1_000L)

            h.report(background())

            assertEquals(
                NOW - 1_000L,
                h.status.status
                    .first()
                    ?.atEpochMillis,
            )
            assertEquals(false, h.runner.progress.value.running)
        }
}
