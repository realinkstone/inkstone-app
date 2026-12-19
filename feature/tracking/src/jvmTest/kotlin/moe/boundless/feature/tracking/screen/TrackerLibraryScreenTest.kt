package moe.boundless.feature.tracking.screen

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.testing.FakeTrackAutomationPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.tracking.TrackerCallbackInbox
import moe.boundless.data.tracking.TrackerRegistry
import moe.boundless.feature.tracking.AutomationReport
import moe.boundless.feature.tracking.FakeAdapter
import moe.boundless.feature.tracking.Rig
import moe.boundless.feature.tracking.TrackAutomation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class StubAutomation(
    var report: AutomationReport = AutomationReport(),
) : TrackAutomation {
    val asked = mutableListOf<TrackerId>()
    override val running: StateFlow<Boolean> = MutableStateFlow(false)
    override val last: StateFlow<AutomationReport?> = MutableStateFlow(null)

    override fun start() = Unit

    override suspend fun run(): AutomationReport = report

    override suspend fun linkMatches(tracker: TrackerId): AutomationReport {
        asked += tracker
        return report
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TrackerLibraryScreenTest {
    private val tracker = TrackerId.MyAnimeList
    private val berserk = SeriesRef("ext", "berserk")

    private fun screenTest(block: suspend TestScope.(Rig, kotlinx.coroutines.test.TestDispatcher) -> Unit) =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                block(Rig(this), dispatcher)
            } finally {
                Dispatchers.resetMain()
            }
        }

    private fun Rig.seedList() {
        connect(tracker)
        adapter().listItems +=
            listOf(
                RemoteLibraryItem(tracker, "2", "e2", "Vagabond", status = LocalTrackStatus.Completed, progress = 327, score = 9),
                RemoteLibraryItem(
                    tracker,
                    "1",
                    "e1",
                    "Berserk",
                    altTitles = listOf("ベルセルク"),
                    status = LocalTrackStatus.Reading,
                    progress = 40,
                ),
                RemoteLibraryItem(tracker, "3", "e3", "Monster", status = LocalTrackStatus.PlanToRead),
            )
        link(tracker, "1", berserk)
    }

    private fun library(
        rig: Rig,
        dispatcher: kotlinx.coroutines.test.TestDispatcher,
        automation: TrackAutomation = StubAutomation(),
        handoff: SearchHandoff = SearchHandoff(),
    ) = TrackerLibraryViewModel(tracker, rig.service, automation, handoff, rig.scores, TestDispatcherProvider(dispatcher))

    @Test
    fun `the page lists the list A to Z with a pill and a count for every status`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.service.load()
            val vm = library(rig, dispatcher)
            advanceUntilIdle()

            val state = vm.state.value
            assertEquals(listOf("Berserk", "Monster", "Vagabond"), state.items.map { it.title })
            assertEquals(3, state.total)
            assertEquals(1, state.linkedCount)
            assertEquals(berserk, state.items.first().linked)
            assertEquals(3, state.chips.first().count)
            assertEquals(1, state.chips.first { it.status == LocalTrackStatus.Completed }.count)
            assertEquals("9/10", state.items.last().scoreText)
            assertFalse(state.isLoading)
        }

    @Test
    fun `a link to a title this app does not hold is not counted as linked`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.link(
                tracker,
                "2",
                moe.boundless.core.model
                    .SeriesRef("video", "anime1"),
            )
            rig.scores.foreign +=
                moe.boundless.core.model
                    .SeriesRef("video", "anime1")
            rig.service.load()
            val vm = library(rig, dispatcher)
            advanceUntilIdle()

            assertEquals(1, vm.state.value.linkedCount)
            assertEquals(
                null,
                vm.state.value.items
                    .first { it.title == "Vagabond" }
                    .linked,
            )
        }

    @Test
    fun `a status pill and the search narrow the titles and the search reads the other names`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.service.load()
            val vm = library(rig, dispatcher)
            advanceUntilIdle()

            vm.onEvent(TrackerLibraryEvent.SelectFilter(LocalTrackStatus.Completed))
            assertEquals(
                listOf("Vagabond"),
                vm.state.value.items
                    .map { it.title },
            )

            vm.onEvent(TrackerLibraryEvent.SelectFilter(null))
            vm.onEvent(TrackerLibraryEvent.SetQuery("ベルセルク"))
            assertEquals(
                listOf("Berserk"),
                vm.state.value.items
                    .map { it.title },
            )
        }

    @Test
    fun `find in sources leaves the title for the Search tab and asks to show it`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.service.load()
            val handoff = SearchHandoff()
            val vm = library(rig, dispatcher, handoff = handoff)
            advanceUntilIdle()

            vm.onEvent(TrackerLibraryEvent.FindInSources("3"))

            assertEquals("Monster", handoff.pending.value)
            assertEquals(
                TrackerLibraryDestination.ShowSearch,
                vm.state.value.navRequest
                    ?.destination,
            )
        }

    @Test
    fun `a linked title opens its Library page and an unlinked one does not`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.service.load()
            val vm = library(rig, dispatcher)
            advanceUntilIdle()

            vm.onEvent(TrackerLibraryEvent.OpenSeries("3"))
            assertNull(vm.state.value.navRequest)

            vm.onEvent(TrackerLibraryEvent.OpenSeries("1"))
            assertEquals(
                TrackerLibraryDestination.OpenSeries(berserk),
                vm.state.value.navRequest
                    ?.destination,
            )
        }

    @Test
    fun `a failed read shows the sentence and refresh brings the list back`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.service.load()
            rig.adapter().failWith = AppError.Network("offline")
            val vm = library(rig, dispatcher)
            advanceUntilIdle()
            assertEquals("offline", vm.state.value.error)
            assertTrue(
                vm.state.value.items
                    .isEmpty(),
            )

            rig.adapter().failWith = null
            vm.onEvent(TrackerLibraryEvent.Refresh)
            advanceUntilIdle()

            assertNull(vm.state.value.error)
            assertEquals(3, vm.state.value.items.size)
        }

    @Test
    fun `link matches says how many titles were linked`() =
        screenTest { rig, dispatcher ->
            rig.seedList()
            rig.service.load()
            val stub = StubAutomation(AutomationReport(linked = 2))
            val vm = library(rig, dispatcher, stub)
            advanceUntilIdle()

            vm.onEvent(TrackerLibraryEvent.LinkMatches)
            advanceUntilIdle()

            assertEquals(listOf(tracker), stub.asked)
            assertEquals(
                "Linked 2 titles.",
                vm.state.value.message
                    ?.text,
            )
            assertFalse(vm.state.value.matching)
        }

    @Test
    fun `the tracking page keeps the automation switches and clamps the days`() =
        screenTest { rig, dispatcher ->
            rig.connect(tracker)
            val prefs = FakeTrackAutomationPreferences()
            val vm =
                TrackingViewModel(
                    rig.service,
                    TrackerRegistry(TrackerId.entries.associateWith { rig.adapters[it] ?: FakeAdapter(it) }),
                    TrackerCallbackInbox(),
                    TestDispatcherProvider(dispatcher),
                    StubAutomation(),
                    prefs,
                )
            advanceUntilIdle()

            vm.onEvent(TrackingEvent.SetAutoLink(tracker, true))
            vm.onEvent(TrackingEvent.SetAutoStatus(tracker, true))
            vm.onEvent(TrackingEvent.SetDropAfter(45))
            advanceUntilIdle()

            assertEquals(TrackAutomationSettings(setOf(tracker), setOf(tracker), 60), vm.state.value.automation)
            vm.onEvent(TrackingEvent.OpenLibrary(tracker))
            assertIs<TrackingDestination.OpenLibrary>(assertNotNull(vm.state.value.navRequest).destination)
        }
}
