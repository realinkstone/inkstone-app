@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.tracing.TraceNames
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The report, the status record, the spans and the notification a check hands back. */
class LibraryUpdateRunnerReportTest {
    private val on = LibraryUpdateSettings(autoCheckEnabled = true)
    private val background = LibraryUpdateRequest(UpdateTrigger.Background)

    @Test
    fun `the report and the status record say the same`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("gone", "x")
            h.save("a", "good", "bad", known = 1)
            h.serve("a") { id ->
                delay(25)
                if (id == "bad") {
                    Outcome.Failure(AppError.Source("no"))
                } else {
                    Outcome.Success(chapterList(3))
                }
            }

            val report = h.report()

            val status = assertNotNull(h.status.status.first())
            assertEquals(report.checked, status.checked)
            assertEquals(report.skipped, status.skipped)
            assertEquals(report.updated, status.updated)
            assertEquals(report.failed, status.failed)
            assertEquals(report.skippedMissing, status.skippedMissing)
            assertEquals(report.sources, status.sources)
            assertEquals(UpdateTrigger.Manual, report.trigger)
            assertEquals(report.durationMs, status.durationMs)
            assertEquals(NOW + report.durationMs, status.atEpochMillis)
            assertNull(report.notRun)
        }

    @Test
    fun `the report counts the time of the check and of each source`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(perSource = 1))
            h.save("a", "m0", "m1")
            h.serve("a") {
                delay(25)
                Outcome.Success(chapterList(3))
            }

            val report = h.report()

            assertEquals(50L, report.durationMs)
            assertEquals(SourceSweepStat(checked = 2, failed = 0, elapsedMs = 50L, tripped = false), report.sources["a"])
        }

    @Test
    fun `a source with no titles asked has no entry unless its breaker tripped`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("gone", "x")
            h.save("a", "m0")
            h.serve("a", chapterList(3))

            val report = h.report()

            assertEquals(setOf("a"), report.sources.keys)
        }

    @Test
    fun `the check is one span and a check that does not start is one too`() =
        runTest {
            val h = UpdateHarness(this, settings = LibraryUpdateSettings(autoCheckEnabled = false))
            h.save("a", "m0")
            h.serve("a", chapterList(3))
            val span = listOf("begin ${TraceNames.LIBRARY_UPDATE}", "end ${TraceNames.LIBRARY_UPDATE}")

            h.report()
            assertEquals(span, h.tracer.events)

            h.tracer.events.clear()
            h.report(background)
            assertEquals(span, h.tracer.events)
        }

    @Test
    fun `a background check carries the notification and a manual one does not`() =
        runTest {
            val h = UpdateHarness(this, settings = on)
            h.save("a", "m0", known = 2)
            h.serve("a", chapterList(5))

            val manual = h.report()
            assertEquals(1, manual.arrivals.size)
            assertNull(manual.notification)

            h.save("a", "m1", known = 2)
            val background = h.report(background)

            val grouped = assertIs<NewChaptersNotification.Grouped>(background.notification)
            assertEquals("New Chapters", grouped.title)
            assertEquals("3 new chapters across 1 title.", grouped.summary)
            assertEquals(listOf("Title m1 +3"), grouped.lines)
            assertEquals(false, grouped.secret)
        }

    @Test
    fun `a background check asks for one banner per title when the settings say so`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(perTitleNotifications = true))
            h.save("a", "m0", known = 2)
            h.serve("a", chapterList(3))

            val notification = h.report(background).notification

            val banners = assertIs<NewChaptersNotification.PerTitle>(notification).items
            assertEquals("a:m0", banners.single().key)
            assertEquals("Title m0", banners.single().title)
            assertEquals("1 new chapter.", banners.single().body)
        }

    @Test
    fun `no notification when notifications are off or nothing arrived`() =
        runTest {
            val h = UpdateHarness(this, settings = on.copy(notifyOnNewChapters = false))
            h.save("a", "m0", known = 2)
            h.serve("a", chapterList(5))
            assertNull(h.report(background).notification)

            val quiet = UpdateHarness(this, settings = on)
            quiet.save("a", "m0", known = 9)
            quiet.serve("a", chapterList(5))
            assertNull(quiet.report(background).notification)
        }

    @Test
    fun `the notification follows the content rules of the Library`() =
        runTest {
            val h = UpdateHarness(this, settings = on)
            h.content.set(ContentRules(signedIn = true))
            h.save("a", "plain", known = 1)
            h.save("a", "blurred", known = 1, rating = ContentRating.Mature)
            h.save("a", "hidden", known = 1, rating = ContentRating.Restricted)
            h.serve("a", chapterList(3))

            val report = h.report(background)

            val grouped = assertIs<NewChaptersNotification.Grouped>(report.notification)
            // The hidden title is not counted at all, the blurred one is counted and not named.
            assertEquals("4 new chapters across 2 titles.", grouped.summary)
            assertEquals(listOf("Title plain +2", "and 1 more title"), grouped.lines)
            assertTrue(grouped.secret)
            assertEquals(3, report.arrivals.size)
        }

    @Test
    fun `a source rating the reader raised puts its titles under the rule`() =
        runTest {
            val h = UpdateHarness(this, settings = on, sources = listOf(testInstalled("a", ratingOverride = SourceContentRating.Mature)))
            h.content.set(ContentRules(signedIn = true))
            h.save("a", "m0", known = 1)
            h.serve("a", chapterList(3))

            val grouped = assertIs<NewChaptersNotification.Grouped>(h.report(background).notification)

            assertTrue(grouped.secret)
            assertEquals(emptyList(), grouped.lines)
        }

    @Test
    fun `the library actions decide what a blurred title is`() =
        runTest {
            val h = UpdateHarness(this, settings = on)
            h.content.set(ContentRules(signedIn = true))
            h.libraryContent.setAction(ContentRating.Mature, ContentAction.Show)
            h.save("a", "m0", known = 1, rating = ContentRating.Mature)
            h.serve("a", chapterList(3))

            val grouped = assertIs<NewChaptersNotification.Grouped>(h.report(background).notification)

            assertEquals(listOf("Title m0 +2"), grouped.lines)
            assertEquals(false, grouped.secret)
        }

    @Test
    fun `a check that does not start says why in its report`() =
        runTest {
            val h = UpdateHarness(this, settings = LibraryUpdateSettings(autoCheckEnabled = false))

            val report = h.report(background)

            assertEquals(NotRunReason.AutoCheckOff, report.notRun)
            assertEquals(UpdateTrigger.Background, report.trigger)
            assertNull(report.notification)
            assertEquals(emptyList(), report.arrivals)
        }
}
