package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.series.SeriesEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/**
 * The library update check over the real runner, database, preferences and real QuickJS behind the fake network: a source whose
 * chapter list grows between two checks, the notification a background check carries, the status it records, the breaker that
 * cuts a source that keeps failing, and the skip rules that only a background check applies.
 */
class UpdateCheckFlowTest {
    private val api = FlowSource.API
    private val berserk = libraryKey(Saved.berserk)
    private val background = LibraryUpdateRequest(UpdateTrigger.Background, DeviceConditions())
    private val manual = LibraryUpdateRequest(UpdateTrigger.Manual)

    /** Berserk as the site lists it after two new chapters came out. */
    private val grownBerserk =
        FlowTitle(
            id = "berserk",
            name = "Berserk",
            genres = listOf("Action", "Drama"),
            chapters =
                listOf(
                    FlowChapter("c7", "Chapter 7", 7, "Guts Scans", 1_700_000_900_000L),
                    FlowChapter("c6", "Chapter 6", 6, "Guts Scans", 1_700_000_800_000L),
                ) + FlowTitles.berserkChapters,
        )

    private suspend fun RealGraph.saveForUpdates(vararg titles: Pair<String, String?>) {
        titles.forEach { (id, status) ->
            library
                .add(
                    testNewEntry(mangaId = id, sourceId = FlowSource.ID, title = id.replaceFirstChar { it.uppercase() }, status = status),
                ).ok()
        }
    }

    private suspend fun RealGraph.turnAutoCheckOn() = updatePreferences.update { it.copy(autoCheckEnabled = true) }

    @Test
    fun `the first total of a title is a quiet baseline and the second check reports the chapters that arrived`() =
        flowTest { graph ->
            graph.installFlowSource(listOf(FlowTitles.berserk))
            graph.saveForUpdates("berserk" to "Ongoing")
            graph.turnAutoCheckOn()

            val first = graph.updateRunner.run(background).ok()
            assertNull(first.notRun)
            assertEquals(1, first.checked)
            assertEquals(0, first.updated)
            assertEquals(0, first.failed)
            assertTrue(first.arrivals.isEmpty())
            assertNull(first.notification)
            val baseline =
                graph.pages
                    .rows(listOf(Saved.berserk))
                    .ok()
                    .single()
            assertEquals(6, baseline.knownChapterCount)
            assertEquals(0, baseline.newChapterCount)
            assertEquals(6, baseline.unreadCount)

            FlowSite(listOf(grownBerserk)).serve(graph.network)
            // The source's answers are kept for 90 seconds: the next check is hours later, as a scheduled one is.
            graph.clock.advance(12.hours)
            val second = graph.updateRunner.run(background).ok()

            assertEquals(1, second.checked)
            assertEquals(1, second.updated)
            assertEquals(listOf(NewChapterArrival(Saved.berserk, "Berserk", delta = 2, contentRating = null)), second.arrivals)
            assertEquals(
                NewChaptersNotification.Grouped(
                    title = "New Chapters",
                    summary = "2 new chapters across 1 title.",
                    lines = listOf("Berserk +2"),
                    secret = false,
                ),
                second.notification,
            )
            val grown =
                graph.pages
                    .rows(listOf(Saved.berserk))
                    .ok()
                    .single()
            assertEquals(8, grown.knownChapterCount)
            assertEquals(2, grown.newChapterCount)
            assertEquals(8, grown.unreadCount)

            val status = assertNotNull(graph.updateStatus.status.first())
            assertEquals(UpdateTrigger.Background, status.trigger)
            assertEquals(1, status.checked)
            assertEquals(1, status.updated)
            assertEquals(0, status.failed)
            assertEquals(setOf(FlowSource.ID), status.sources.keys)
        }

    @Test
    fun `the card shows the new badge until the series page is opened and the reader looks at the list`() =
        flowTest { graph ->
            graph.installFlowSource(listOf(FlowTitles.berserk))
            graph.saveForUpdates("berserk" to null)
            val library = graph.libraryScreen()
            library.await("the card") { it.cards.size == 1 }
            graph.updateRunner.run(manual).ok()
            FlowSite(listOf(grownBerserk)).serve(graph.network)
            graph.clock.advance(1.hours)

            graph.updateRunner.run(manual).ok()

            val badge = library.await("the new badge") { it.cards.singleOrNull()?.newChapters == 2 }.cards.single()
            assertEquals(8, badge.knownChapters)
            val page = graph.series(Saved.berserk)
            page.awaitChapterList()
            assertEquals(8, page.state.chapters.total)
            assertEquals(
                0,
                library
                    .await("the badge to clear") { it.cards.singleOrNull()?.newChapters == 0 }
                    .cards
                    .single()
                    .newChapters,
            )
            assertEquals(
                8,
                library.state.cards
                    .single()
                    .knownChapters,
            )
        }

    @Test
    fun `a source that fails three times in a row is cut for the rest of the check and the titles it never reached come first next time`() =
        flowTest { graph ->
            graph.installFlowSource(FlowTitles.standard)
            graph.saveForUpdates("berserk" to null, "vagabond" to null, "monster" to null, "pluto" to null, "akira" to null)
            graph.network.route("$api/series/") { FakeHttpTransport.ok("boom", status = 500) }

            val report = graph.updateRunner.run(manual).ok()

            assertEquals(3, report.checked)
            assertEquals(3, report.failed)
            assertEquals(2, report.skippedUnreachable)
            assertEquals(2, report.skipped)
            assertEquals(0, report.updated)
            val stat = report.sources.getValue(FlowSource.ID)
            assertEquals(3, stat.checked)
            assertEquals(3, stat.failed)
            assertTrue(stat.tripped)
            assertEquals(3, graph.network.requestsTo("$api/series/").count { it.url.endsWith("/chapters") })
            val status = assertNotNull(graph.updateStatus.status.first())
            assertEquals(3, status.failed)
            assertEquals(2, status.skippedUnreachable)
            assertTrue(status.sources.getValue(FlowSource.ID).tripped)
            // A failed title still counts as asked, so it moves to the back; the two never reached stay at the front.
            val candidates = graph.library.updateCandidates().ok()
            assertEquals(2, candidates.take(2).count { it.lastCheckedAtEpochMillis == 0L })
            assertEquals(3, candidates.count { it.lastCheckedAtEpochMillis > 0L })
        }

    @Test
    fun `a success resets the run of failures so a flaky source is not cut`() =
        flowTest { graph ->
            graph.installFlowSource(FlowTitles.standard)
            graph.saveForUpdates("berserk" to null, "vagabond" to null, "monster" to null, "pluto" to null, "akira" to null)
            val site = FlowSite(FlowTitles.standard)
            // Every other chapter list fails, so no three in a row ever do.
            var calls = 0
            graph.network.route("$api/series/") { request ->
                if (request.url.endsWith("/chapters") &&
                    synchronized(this) { calls++ } % 2 == 0
                ) {
                    FakeHttpTransport.ok("boom", status = 500)
                } else {
                    site.respond(request)
                }
            }

            val report = graph.updateRunner.run(manual).ok()

            assertEquals(5, report.checked)
            assertEquals(0, report.skippedUnreachable)
            assertEquals(3, report.failed)
            assertTrue(!report.sources.getValue(FlowSource.ID).tripped)
        }

    @Test
    fun `a background check skips a completed title once its chapter list is kept and a manual one does not`() =
        flowTest { graph ->
            graph.installFlowSource(FlowTitles.standard)
            graph.saveForUpdates("berserk" to "Ongoing", "vagabond" to "Completed")
            graph.updatePreferences.update { it.copy(autoCheckEnabled = true, skipCompletedTitles = true) }

            // The first check keeps the chapter list of both titles.
            val everything = graph.updateRunner.run(manual).ok()

            assertEquals(2, everything.checked)
            assertEquals(0, everything.skipped)
            assertEquals(1, graph.network.requestsTo("$api/series/vagabond/chapters").size)

            // The source's answers are kept for 90 seconds: the next check is hours later, as a scheduled one is.
            graph.clock.advance(13.hours)
            val skipped = graph.updateRunner.run(background).ok()

            assertEquals(1, skipped.checked)
            assertEquals(1, skipped.skipped)
            assertEquals(2, graph.network.requestsTo("$api/series/berserk/chapters").size)
            assertEquals(1, graph.network.requestsTo("$api/series/vagabond/chapters").size)

            graph.clock.advance(13.hours)
            val again = graph.updateRunner.run(manual).ok()

            assertEquals(2, again.checked)
            assertEquals(2, graph.network.requestsTo("$api/series/vagabond/chapters").size)
        }

    @Test
    fun `a background check asks a completed title once while no chapter list of it is kept`() =
        flowTest { graph ->
            graph.installFlowSource(FlowTitles.standard)
            graph.saveForUpdates("berserk" to "Ongoing", "vagabond" to "Completed")
            graph.updatePreferences.update { it.copy(autoCheckEnabled = true, skipCompletedTitles = true) }

            val first = graph.updateRunner.run(background).ok()

            assertEquals(2, first.checked, "the list of a completed title is what opens it with no connection")
            assertEquals(0, first.skipped)
            assertEquals(1, graph.network.requestsTo("$api/series/vagabond/chapters").size)

            graph.clock.advance(13.hours)
            val second = graph.updateRunner.run(background).ok()

            assertEquals(1, second.checked)
            assertEquals(1, second.skipped)
            assertEquals(1, graph.network.requestsTo("$api/series/vagabond/chapters").size)
        }

    @Test
    fun `a check that may not start says why and asks no source`() =
        flowTest { graph ->
            graph.installFlowSource(FlowTitles.standard)
            graph.saveForUpdates("berserk" to null)

            assertEquals(
                NotRunReason.AutoCheckOff,
                graph.updateRunner
                    .run(background)
                    .ok()
                    .notRun,
            )
            graph.turnAutoCheckOn()
            assertEquals(
                NotRunReason.PowerSaving,
                graph.updateRunner
                    .run(background.copy(conditions = DeviceConditions(powerSaving = true)))
                    .ok()
                    .notRun,
            )
            graph.updatePreferences.update { it.copy(wifiOnly = true) }
            val cellular = DeviceConditions(network = moe.boundless.core.model.library.NetworkKind.Cellular)
            assertEquals(
                NotRunReason.WifiOnly,
                graph.updateRunner
                    .run(background.copy(conditions = cellular))
                    .ok()
                    .notRun,
            )
            assertTrue(graph.network.requestsTo("$api/series/").isEmpty())

            // A manual check ignores all of it.
            assertNull(
                graph.updateRunner
                    .run(manual.copy(conditions = DeviceConditions(powerSaving = true)))
                    .ok()
                    .notRun,
            )
            assertEquals(1, graph.network.requestsTo("$api/series/berserk/chapters").size)
        }

    @Test
    fun `a check over an empty library is not run`() =
        flowTest { graph ->
            graph.installFlowSource(FlowTitles.standard)

            assertEquals(
                NotRunReason.EmptyLibrary,
                graph.updateRunner
                    .run(manual)
                    .ok()
                    .notRun,
            )
        }

    @Test
    fun `pull to refresh on the Library finds a new chapter and Check for Updates reports what it found`() =
        flowTest { graph ->
            graph.installFlowSource(listOf(FlowTitles.berserk))
            graph.saveForUpdates("berserk" to null)
            val library = graph.libraryScreen()
            library.await("the card") { it.phase == LibraryPhase.Ready && it.cards.size == 1 }
            library.send(LibraryEvent.CheckForUpdates)
            assertEquals("Your library is up to date.", library.await("the first answer") { it.message != null }.message?.text)
            library.send(LibraryEvent.MessageShown(library.state.message!!.id))
            FlowSite(listOf(grownBerserk)).serve(graph.network)
            graph.clock.advance(1.hours)

            library.send(LibraryEvent.Refresh)

            val badge = library.await("the new badge") { it.cards.singleOrNull()?.newChapters == 2 }
            assertEquals(8, badge.cards.single().knownChapters)
            library.await("the spinner to let go") { !it.isRefreshing }
            graph.clock.advance(1.hours)
            library.send(LibraryEvent.CheckForUpdates)
            assertEquals("Your library is up to date.", library.await("the second answer") { it.message != null }.message?.text)
        }

    @Test
    fun `the Library Updates page runs a check and shows the last one`() =
        flowTest { graph ->
            graph.installFlowSource(listOf(FlowTitles.berserk))
            graph.saveForUpdates("berserk" to null)
            val page = graph.libraryUpdatesScreen()
            assertNull(page.await("the page") { it.isLoaded }.lastCheck)

            page.send(LibraryUpdatesEvent.SetAutoCheck(true))
            page.send(LibraryUpdatesEvent.SetPerTitleNotifications(true))
            page.await("the switches") { it.settings.autoCheckEnabled && it.settings.perTitleNotifications }
            page.send(LibraryUpdatesEvent.UpdateNow)

            val done = page.await("the last check") { it.lastCheck != null && it.message != null }
            assertEquals(1, done.lastCheck?.checked)
            assertEquals(UpdateTrigger.Manual, done.lastCheck?.trigger)
            assertTrue(
                graph.updatePreferences.settings
                    .first()
                    .perTitleNotifications,
            )
        }
}
