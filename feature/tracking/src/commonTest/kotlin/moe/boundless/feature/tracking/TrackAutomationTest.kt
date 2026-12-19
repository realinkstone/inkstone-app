package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeTrackAutomationPreferences
import moe.boundless.data.testing.testHistoryRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val DAY = 24L * 60L * 60L * 1000L

@OptIn(ExperimentalCoroutinesApi::class)
class TrackAutomationTest {
    private val tracker = TrackerId.MyAnimeList
    private val berserk = SeriesRef("ext", "berserk")

    private class Setup(
        val rig: Rig,
        val library: FakeLibrary,
        val history: FakeReadingHistory,
        val preferences: FakeTrackAutomationPreferences,
        val automation: DefaultTrackAutomation,
    )

    private fun kotlinx.coroutines.test.TestScope.setup(
        settings: TrackAutomationSettings,
        automated: Boolean = false,
        rig: Rig = Rig(this, automated = { automated }).also { it.connect(tracker) },
        library: FakeLibrary = FakeLibrary(),
        scope: CoroutineScope = this,
    ): Setup {
        val history = FakeReadingHistory()
        val preferences = FakeTrackAutomationPreferences(settings)
        val automation =
            DefaultTrackAutomation(
                service = rig.service,
                pages = library,
                library = library,
                marks = rig.marks,
                history = history,
                preferences = preferences,
                errorLog = rig.log,
                clock = rig.clock,
                scope = scope,
                settle = {},
                gap = {},
            )
        return Setup(rig, library, history, preferences, automation)
    }

    private fun Setup.title(
        series: SeriesRef = berserk,
        name: String = "Berserk",
        read: Int = 0,
        lastRead: Long = 0L,
        total: Int? = 10,
        status: String? = null,
        medium: SourceMedium? = null,
    ) = library.seed(
        NewLibraryEntry(series, "Ext", name, status = status, medium = medium, knownChapterCount = total),
        read = read,
        lastRead = lastRead,
    )

    private val autoLink = TrackAutomationSettings(autoLink = setOf(TrackerId.MyAnimeList))
    private val autoStatus = TrackAutomationSettings(autoStatus = setOf(TrackerId.MyAnimeList))

    /** Auto Update Status that has been on since long before the test's clock, so only the title's own silence counts. */
    private val autoStatusLongOn =
        TrackAutomationSettings(
            autoStatus = setOf(TrackerId.MyAnimeList),
            autoStatusSince = mapOf(TrackerId.MyAnimeList to 0L),
        )

    @Test
    fun `a title on the readers list with the same name is linked without a search`() =
        runTest {
            val s = setup(autoLink)
            s.rig.service.load()
            s.rig.adapter().listItems += RemoteLibraryItem(tracker, "2", "e2", "Berserk", status = LocalTrackStatus.Reading, progress = 3)
            s.title(read = 3)

            val report = s.automation.run()

            assertEquals(1, report.linked)
            assertEquals(
                "2",
                s.rig.service.state.value
                    .linksOf(berserk)
                    .single()
                    .trackerMediaId,
            )
            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .none { it.startsWith("search") },
            )
        }

    @Test
    fun `a title not on the list is searched and linked only for exactly one perfect match`() =
        runTest {
            val s = setup(autoLink)
            s.rig.service.load()
            s.rig.adapter().searchAnswer =
                { listOf(TrackSearchResult(tracker, "9", "Berserk"), TrackSearchResult(tracker, "10", "Berserk Gaiden")) }
            s.title()
            s.title(SeriesRef("ext", "x"), "Something Else")
            s.rig.adapter().searchAnswer = { q ->
                if (q ==
                    "Berserk"
                ) {
                    listOf(TrackSearchResult(tracker, "9", "Berserk"), TrackSearchResult(tracker, "10", "Berserk Gaiden"))
                } else {
                    emptyList()
                }
            }

            val report = s.automation.run()

            assertEquals(1, report.linked)
            assertEquals(1, report.unmatched)
            assertEquals(
                "9",
                s.rig.service.state.value
                    .linksOf(berserk)
                    .single()
                    .trackerMediaId,
            )
        }

    @Test
    fun `a novel is not linked to the comic of the same name on the readers list`() =
        runTest {
            val s = setup(autoLink)
            s.rig.service.load()
            s.rig.adapter().listItems += RemoteLibraryItem(tracker, "2", "e2", "Solo Leveling", format = "Manhwa")
            s.rig.adapter().searchAnswer = { listOf(TrackSearchResult(tracker, "8", "Solo Leveling", format = "Manhwa")) }
            s.title(name = "Solo Leveling", medium = SourceMedium.Novel)

            val report = s.automation.run()

            assertEquals(0, report.linked)
            assertEquals(1, report.unmatched)
        }

    @Test
    fun `switching an option on after a sweep sweeps again at once`() =
        runTest {
            val watching = Job()
            val s = setup(autoLink, scope = CoroutineScope(coroutineContext + watching))
            s.rig.link(tracker, "2", berserk)
            s.rig.adapter().entries["2"] = TrackLibraryEntry("2", 9, "Reading", null, null)
            s.rig.service.load()
            advanceUntilIdle()
            s.title(
                read = 10,
                lastRead =
                    s.rig.clock
                        .now()
                        .toEpochMilliseconds(),
                status = "Completed",
            )
            s.automation.start()
            advanceUntilIdle()
            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .none { it.startsWith("update") },
            )

            s.preferences.update { it.withAutoStatus(tracker, true) }
            advanceUntilIdle()

            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .any { it.startsWith("update 2 9 Completed") },
            )
            watching.cancel()
        }

    @Test
    fun `a relaunch searches titles the last run never reached`() =
        runTest {
            val rig = Rig(this).also { it.connect(tracker) }
            val library = FakeLibrary()
            rig.service.load()
            rig.adapter().searchAnswer = { emptyList() }
            val first = setup(autoLink, rig = rig, library = library)
            repeat(30) { first.title(SeriesRef("ext", "t$it"), "Title $it") }

            first.automation.run()
            val searchedFirst =
                rig
                    .adapter()
                    .calls
                    .filter { it.startsWith("search") }
                    .toSet()
            rig.adapter().calls.clear()
            rig.clock.advance(kotlin.time.Duration.parse("6h"))
            setup(autoLink, rig = rig, library = library).automation.run()
            val searchedNext =
                rig
                    .adapter()
                    .calls
                    .filter { it.startsWith("search") }
                    .toSet()

            assertEquals(20, searchedFirst.size)
            assertTrue((searchedNext - searchedFirst).isNotEmpty())
        }

    @Test
    fun `two results with the same name are no perfect match`() =
        runTest {
            val s = setup(autoLink)
            s.rig.service.load()
            s.rig.adapter().searchAnswer =
                { listOf(TrackSearchResult(tracker, "1", "Berserk"), TrackSearchResult(tracker, "2", "BERSERK")) }
            s.title()

            val report = s.automation.run()

            assertEquals(0, report.linked)
            assertEquals(1, report.unmatched)
        }

    @Test
    fun `a new link takes the furthest chapter read as its progress`() =
        runTest {
            val s = setup(autoLink)
            s.rig.service.load()
            s.rig.adapter().searchAnswer = { listOf(TrackSearchResult(tracker, "9", "Berserk")) }
            s.title(read = 5)
            s.history.seed(testHistoryRecord(mangaId = berserk.mangaId, sourceId = berserk.sourceId, number = 5.0))
            s.rig.marks.set(berserk, ReadState(readChapterIds = setOf("c1")))

            s.automation.run()

            assertTrue("create 9 5 Reading" in s.rig.adapter().calls)
        }

    @Test
    fun `a new link counts the chapters read and not one that was only opened`() =
        runTest {
            val s = setup(autoLink)
            s.rig.service.load()
            s.rig.adapter().searchAnswer = { listOf(TrackSearchResult(tracker, "9", "Berserk")) }
            s.title(read = 12)
            s.history.seed(
                testHistoryRecord(mangaId = berserk.mangaId, sourceId = berserk.sourceId, chapterId = "c12", number = 12.0),
                testHistoryRecord(mangaId = berserk.mangaId, sourceId = berserk.sourceId, chapterId = "c80", number = 80.0),
            )
            s.rig.marks.set(berserk, ReadState(readChapterIds = setOf("c12")))

            s.automation.run()

            val calls = s.rig.adapter().calls
            assertTrue("create 9 12 Reading" in calls, calls.toString())
        }

    @Test
    fun `nothing happens with Auto Link off`() =
        runTest {
            val s = setup(TrackAutomationSettings())
            s.rig.service.load()
            s.title()

            val report = s.automation.run()

            assertEquals(0, report.linked + report.unmatched)
            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .isEmpty(),
            )
        }

    @Test
    fun `a title already linked is not linked again`() =
        runTest {
            val s = setup(autoLink)
            s.rig.link(tracker, "2", berserk)
            s.rig.service.load()
            advanceUntilIdle()
            s.title()
            s.rig
                .adapter()
                .calls
                .clear()

            s.automation.run()

            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .none { it.startsWith("search") || it.startsWith("create") },
            )
        }

    @Test
    fun `a finished title that is all read becomes Completed`() =
        runTest {
            val s = setup(autoStatus)
            s.rig.link(tracker, "2", berserk)
            s.rig.adapter().entries["2"] = TrackLibraryEntry("2", 9, "Reading", null, null)
            s.rig.service.load()
            advanceUntilIdle()
            s.title(
                read = 10,
                lastRead =
                    s.rig.clock
                        .now()
                        .toEpochMilliseconds(),
                status = "Completed",
            )

            val report = s.automation.run()

            assertEquals(1, report.statusChanged)
            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .any { it.startsWith("update 2 9 Completed") },
            )
        }

    @Test
    fun `chapters left and thirty one idle days becomes Dropped`() =
        runTest {
            val s = setup(autoStatusLongOn)
            s.rig.link(tracker, "2", berserk)
            s.rig.adapter().entries["2"] = TrackLibraryEntry("2", 4, "Reading", null, null)
            s.rig.service.load()
            advanceUntilIdle()
            s.title(
                read = 4,
                lastRead =
                    s.rig.clock
                        .now()
                        .toEpochMilliseconds() - 31 * DAY,
            )

            val report = s.automation.run()

            assertEquals(1, report.statusChanged)
            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .any { it.startsWith("update 2 4 Dropped") },
            )
        }

    @Test
    fun `switching Auto Update Status on drops nothing at once and starts the days from that day`() =
        runTest {
            val s = setup(autoStatus)
            s.rig.link(tracker, "2", berserk)
            s.rig.adapter().entries["2"] = TrackLibraryEntry("2", 4, "Reading", null, null)
            s.rig.service.load()
            advanceUntilIdle()
            s.title(
                read = 4,
                lastRead =
                    s.rig.clock
                        .now()
                        .toEpochMilliseconds() - 90 * DAY,
            )

            val first = s.automation.run()

            assertEquals(0, first.statusChanged, "not read for 90 days, but the switch was only just turned on")
            val since =
                s.preferences.settings
                    .first()
                    .autoStatusSince
                    .getValue(tracker)
            assertEquals(
                s.rig.clock
                    .now()
                    .toEpochMilliseconds(),
                since,
            )

            s.rig.clock.advance(kotlin.time.Duration.parse("31d"))
            val later = s.automation.run()

            assertEquals(1, later.statusChanged)
            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .any { it.startsWith("update 2 4 Dropped") },
            )
        }

    @Test
    fun `nothing is changed with Auto Update Status off`() =
        runTest {
            val s = setup(TrackAutomationSettings(autoLink = setOf(TrackerId.AniList)))
            s.rig.link(tracker, "2", berserk)
            s.rig.adapter().entries["2"] = TrackLibraryEntry("2", 4, "Reading", null, null)
            s.rig.service.load()
            advanceUntilIdle()
            s.title(
                read = 4,
                lastRead =
                    s.rig.clock
                        .now()
                        .toEpochMilliseconds() - 90 * DAY,
            )

            s.automation.run()

            assertTrue(
                s.rig
                    .adapter()
                    .calls
                    .none { it.startsWith("update") },
            )
        }

    @Test
    fun `the whole list is read once and kept for ten minutes`() =
        runTest {
            val rig = Rig(this)
            rig.connect(tracker)
            rig.service.load()
            rig.adapter().listPageSize = 1
            rig.adapter().listItems += RemoteLibraryItem(tracker, "1", "e1", "A")
            rig.adapter().listItems += RemoteLibraryItem(tracker, "2", "e2", "B")

            val first = rig.service.remoteLibrary(tracker)
            rig.service.remoteLibrary(tracker)
            rig.service.remoteLibrary(tracker, force = true)

            assertEquals(listOf("1", "2"), (first as moe.boundless.core.common.Outcome.Success).value.map { it.remoteId })
            assertEquals(4, rig.adapter().calls.count { it.startsWith("list") })
        }

    @Test
    fun `with Auto Update Status on a finished chapter pushes the progress and leaves the status to the rules`() =
        runTest {
            val rig = Rig(this, automated = { true })
            rig.connect(tracker)
            rig.link(tracker, "2", berserk)
            rig.adapter().entries["2"] = TrackLibraryEntry("2", 3, "OnHold", null, null)
            rig.service.load()
            advanceUntilIdle()

            rig.service.chapterFinished(berserk, 4.0, 10)

            assertTrue(rig.adapter().calls.any { it.startsWith("update 2 4 OnHold") })
        }
}
