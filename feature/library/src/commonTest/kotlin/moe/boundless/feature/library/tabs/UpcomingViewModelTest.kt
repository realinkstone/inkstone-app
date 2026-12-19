@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.tabs

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.datetime.TimeZone
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeUpcomingPreferences
import moe.boundless.data.testing.FakeUpcomingReleases
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testUpcoming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** The Upcoming tab over fakes: what it reads, what it follows, what the reader can do on it. */
class UpcomingViewModelTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_792_584_000_000L

    private class Rig(
        val releases: FakeUpcomingReleases,
        val preferences: FakeUpcomingPreferences,
        val pages: StubPages,
        val held: Held<UpcomingViewModel>,
    ) {
        val viewModel get() = held.viewModel
        val state get() = viewModel.state.value

        fun send(event: UpcomingEvent) = viewModel.onEvent(event)
    }

    private fun testScopeRig(
        titles: List<moe.boundless.data.library.upcoming.UpcomingTitle>,
        settings: UpcomingSettings = UpcomingSettings(onlyStarted = false),
        now: Long = this.now,
    ): Rig {
        val releases = FakeUpcomingReleases(titles)
        val preferences = FakeUpcomingPreferences(settings)
        val pages = StubPages()
        val dispatchers = TestDispatcherProvider(kotlinx.coroutines.Dispatchers.Main)
        val clock =
            object : Clock {
                override fun now(): Instant = Instant.fromEpochMilliseconds(now)
            }
        val held =
            Held(UpcomingViewModel::class) {
                UpcomingViewModel(
                    releases = releases,
                    preferences = preferences,
                    pages = pages,
                    content = FakeContentAccess(),
                    libraryContent = FakeLibraryContentPreferences(),
                    installed = FakeInstalledSourceRepository(),
                    dispatchers = dispatchers,
                    clock = clock,
                    zone = { TimeZone.UTC },
                )
            }
        return Rig(releases, preferences, pages, held)
    }

    @Test
    fun `nothing is read until the tab is on screen`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day)))
            advanceUntilIdle()

            assertFalse(rig.state.isLoaded)
        }

    @Test
    fun `starting lists the predictions by day`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day), testUpcoming("b", now + 3 * day)))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            assertTrue(rig.state.isLoaded)
            assertEquals(listOf(1, 3), rig.state.days.map { it.daysAway })
            assertEquals(2, rig.state.shown)
            assertEquals(UpcomingEmpty.None, rig.state.empty)
        }

    @Test
    fun `a library with no predictions says why the tab is empty`() =
        runTabsTest {
            val rig = testScopeRig(emptyList())
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            assertEquals(UpcomingEmpty.NothingPredicted, rig.state.empty)
        }

    @Test
    fun `settings that leave every title out say so and count them`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day)), UpcomingSettings(onlyStarted = false, pinnedOnly = true))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            assertEquals(UpcomingEmpty.AllHidden, rig.state.empty)
            assertEquals(1, rig.state.hidden)
        }

    @Test
    fun `titles all further off than the horizon say there is nothing soon`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + 50 * day)), UpcomingSettings(onlyStarted = false, horizonDays = 30))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            assertEquals(UpcomingEmpty.NothingSoon, rig.state.empty)
        }

    @Test
    fun `a change of the settings moves the list at once`() =
        runTabsTest {
            val rig =
                testScopeRig(
                    listOf(testUpcoming("sure", now + day), testUpcoming("guess", now + 2 * day, confidence = ReleaseConfidence.Low)),
                )
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()
            assertEquals(1, rig.state.shown)

            rig.preferences.update { it.copy(minimumConfidence = ReleaseConfidence.Low) }
            advanceUntilIdle()

            assertEquals(2, rig.state.shown)
        }

    @Test
    fun `a check that writes new estimates is followed`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day)))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            rig.releases.titles = rig.releases.titles + testUpcoming("b", now + 2 * day)
            rig.pages.tick()
            advanceUntilIdle()

            assertEquals(2, rig.state.shown)
        }

    @Test
    fun `hiding a title leaves it out offers Undo and Undo brings it back`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day), testUpcoming("b", now + 2 * day)))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpcomingEvent.HideTitle(SeriesRef("ext", "a"), "Title a"))
            advanceUntilIdle()

            assertEquals(1, rig.state.shown)
            assertEquals(mapOf("ext:a" to "Title a"), rig.preferences.current.hiddenTitles)
            val offer = assertNotNull(rig.state.undo)

            rig.send(UpcomingEvent.UndoHide(offer.id))
            advanceUntilIdle()

            assertEquals(2, rig.state.shown)
            assertTrue(
                rig.preferences.current.hiddenTitles
                    .isEmpty(),
            )
            assertNull(rig.state.undo)
        }

    @Test
    fun `an offer that was let go cannot be undone`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day)))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()
            rig.send(UpcomingEvent.HideTitle(SeriesRef("ext", "a"), "Title a"))
            advanceUntilIdle()
            val offer = assertNotNull(rig.state.undo)

            rig.send(UpcomingEvent.UndoDismissed(offer.id))
            rig.send(UpcomingEvent.UndoHide(offer.id))
            advanceUntilIdle()

            assertEquals(0, rig.state.shown)
        }

    @Test
    fun `opening a title and the settings are requests the view performs once`() =
        runTabsTest {
            val rig = testScopeRig(listOf(testUpcoming("a", now + day)))
            rig.send(UpcomingEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpcomingEvent.OpenTitle(SeriesRef("ext", "a")))
            val open = assertNotNull(rig.state.navRequest)
            assertEquals(UpcomingDestination.OpenSeries(SeriesRef("ext", "a")), open.destination)
            rig.send(UpcomingEvent.NavHandled(open.id))
            assertNull(rig.state.navRequest)

            rig.send(UpcomingEvent.OpenSettings)
            assertEquals(UpcomingDestination.OpenSettings, assertNotNull(rig.state.navRequest).destination)
        }
}
