@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.tabs

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.datetime.TimeZone
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import moe.boundless.data.testing.FakeUpdatesFeedPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** The Updates tab over fakes: the titles that gained chapters, grouped by day, and the check button. */
class UpdatesViewModelTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_792_584_000_000L

    private fun row(
        id: String,
        new: Int,
        latestAgoDays: Double,
    ) = LibraryRow(
        series = SeriesRef("ext", id),
        sourceLabel = "Ext",
        title = "Title $id",
        titleKey = "title $id",
        coverUrl = null,
        coverHeaders = null,
        contentRating = null,
        status = null,
        medium = null,
        knownChapterCount = 10,
        newChapterCount = new,
        readCount = 0,
        unreadCount = new,
        progressPermille = null,
        pinned = false,
        trackerScore = null,
        latestChapterAtEpochMillis = now - (latestAgoDays * day).toLong(),
        addedAtEpochMillis = 0L,
        lastReadAtEpochMillis = 0L,
    )

    private class Rig(
        val pages: StubPages,
        val runner: FakeLibraryUpdateRunner,
        val held: Held<UpdatesViewModel>,
        val feed: FakeUpdatesFeedPreferences = FakeUpdatesFeedPreferences(),
        val library: FakeLibrary = FakeLibrary(),
    ) {
        val state get() = held.viewModel.state.value

        fun send(event: UpdatesEvent) = held.viewModel.onEvent(event)
    }

    private fun rig(rows: List<LibraryRow>): Rig {
        val pages = StubPages(rows)
        val runner = FakeLibraryUpdateRunner()
        val feed = FakeUpdatesFeedPreferences()
        val library = FakeLibrary()
        val clock =
            object : Clock {
                override fun now(): Instant = Instant.fromEpochMilliseconds(now)
            }
        val held =
            Held(UpdatesViewModel::class) {
                UpdatesViewModel(
                    pages = pages,
                    runner = runner,
                    statusStore = FakeLibraryUpdateStatusStore(),
                    content = FakeContentAccess(),
                    libraryContent = FakeLibraryContentPreferences(),
                    installed = FakeInstalledSourceRepository(),
                    dispatchers = TestDispatcherProvider(kotlinx.coroutines.Dispatchers.Main),
                    clock = clock,
                    feed = feed,
                    library = library,
                    zone = { TimeZone.UTC },
                )
            }
        return Rig(pages, runner, held, feed, library)
    }

    @Test
    fun `only titles with new chapters are listed grouped by the day they came`() =
        runTabsTest {
            val rig = rig(listOf(row("today", 2, 0.1), row("older", 5, 20.0), row("quiet", 0, 1.0), row("yesterday", 1, 1.0)))
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            assertTrue(rig.state.isLoaded)
            assertEquals(listOf(UpdatesDay.Today, UpdatesDay.Yesterday, UpdatesDay.Earlier), rig.state.groups.map { it.day })
            assertEquals(3, rig.state.total)
        }

    @Test
    fun `the limit keeps the newest titles and the group switch drops the day headings`() =
        runTabsTest {
            val many = (1..60).map { row("t$it", 1, it / 100.0) }
            val rig = rig(many)
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()
            assertEquals(60, rig.state.total)
            assertEquals(200, rig.state.limit)

            rig.send(UpdatesEvent.SetLimit(50))
            advanceUntilIdle()
            assertEquals(50, rig.state.total)
            assertEquals(50, rig.state.limit)
            assertEquals(
                "t1",
                rig.state.groups
                    .first()
                    .rows
                    .first()
                    .series.mangaId,
            )

            rig.send(UpdatesEvent.SetGroupByDate(false))
            advanceUntilIdle()
            assertEquals(listOf<UpdatesDay?>(null), rig.state.groups.map { it.day })
            assertEquals(
                50,
                rig.state.groups
                    .single()
                    .rows.size,
            )
            assertEquals(false, rig.state.groupByDate)
        }

    @Test
    fun `a limit that is not a choice is not kept`() =
        runTabsTest {
            val rig = rig(listOf(row("a", 1, 0.1)))
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpdatesEvent.SetLimit(75))
            advanceUntilIdle()

            assertEquals(200, rig.state.limit)
        }

    @Test
    fun `clearing the feed empties it and says so and a later arrival shows again`() =
        runTabsTest {
            val rig = rig(listOf(row("a", 2, 0.1), row("b", 1, 3.0)))
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()
            assertEquals(2, rig.state.total)

            rig.send(UpdatesEvent.ClearFeed(alsoBadges = false))
            advanceUntilIdle()

            assertEquals(0, rig.state.total)
            assertEquals("Updates feed cleared.", rig.state.message?.text)

            rig.pages.rows = rig.pages.rows + row("c", 1, -1.0)
            rig.pages.tick()
            advanceUntilIdle()

            assertEquals(
                listOf("c"),
                rig.state.groups
                    .flatMap { it.rows }
                    .map { it.series.mangaId },
            )
        }

    @Test
    fun `a clear over many old badges still lists a fresher title further down`() =
        runTabsTest {
            val old = List(125) { row("o$it", 2, 3.0) }
            val rig = rig(old)
            rig.pages.paged = true
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()
            rig.send(UpdatesEvent.ClearFeed(alsoBadges = false))
            advanceUntilIdle()

            rig.pages.rows = old + row("fresh", 1, -1.0)
            rig.pages.tick()
            advanceUntilIdle()

            assertEquals(
                listOf("fresh"),
                rig.state.groups
                    .flatMap { it.rows }
                    .map { it.series.mangaId },
            )
        }

    @Test
    fun `a clear that kept the badges is offered with an undo that lists the feed again`() =
        runTabsTest {
            val rig = rig(listOf(row("a", 2, 0.1), row("b", 1, 3.0)))
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpdatesEvent.ClearFeed(alsoBadges = false))
            advanceUntilIdle()
            val offer = assertNotNull(rig.state.undo)
            assertEquals(rig.state.message?.id, offer.id)
            assertEquals(0, rig.state.total)

            rig.send(UpdatesEvent.UndoClear(offer.id))
            advanceUntilIdle()

            assertNull(rig.state.undo)
            assertEquals(2, rig.state.total)
        }

    @Test
    fun `an undo puts back the clear before it rather than the start of time`() =
        runTabsTest {
            val rig = rig(listOf(row("old", 1, 5.0), row("new", 1, 0.1)))
            rig.feed.clear(now - 2 * day)
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()
            assertEquals(
                listOf("new"),
                rig.state.groups
                    .flatMap { it.rows }
                    .map { it.series.mangaId },
            )

            rig.send(UpdatesEvent.ClearFeed(alsoBadges = false))
            advanceUntilIdle()
            assertEquals(0, rig.state.total)

            rig.send(UpdatesEvent.UndoClear(assertNotNull(rig.state.undo).id))
            advanceUntilIdle()

            assertEquals(
                listOf("new"),
                rig.state.groups
                    .flatMap { it.rows }
                    .map { it.series.mangaId },
            )
        }

    @Test
    fun `a clear with the badges is not offered an undo and a stale or closed offer does nothing`() =
        runTabsTest {
            val rig = rig(listOf(row("a", 2, 0.1)))
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpdatesEvent.ClearFeed(alsoBadges = true))
            advanceUntilIdle()
            assertNull(rig.state.undo)

            rig.send(UpdatesEvent.ClearFeed(alsoBadges = false))
            advanceUntilIdle()
            val offer = assertNotNull(rig.state.undo)
            rig.send(UpdatesEvent.UndoDismissed(offer.id))
            assertNull(rig.state.undo)

            rig.send(UpdatesEvent.UndoClear(offer.id))
            advanceUntilIdle()
            assertEquals(0, rig.state.total)
        }

    @Test
    fun `clearing with the badges also puts the new chapter counts back to zero`() =
        runTabsTest {
            val rig = rig(listOf(row("a", 2, 0.1)))
            rig.library.seed(testNewEntry("a", sourceId = "ext", title = "Title a"), newCount = 3)
            rig.library.seed(testNewEntry("b", sourceId = "ext", title = "Title b"), newCount = 1)
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpdatesEvent.ClearFeed(alsoBadges = true))
            advanceUntilIdle()

            assertEquals(listOf(0, 0), rig.library.savedEntries().map { it.newChapterCount })
        }

    @Test
    fun `the check button runs a manual check and says what it found`() =
        runTabsTest {
            val rig = rig(emptyList())
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpdatesEvent.CheckNow)
            advanceUntilIdle()

            assertEquals(1, rig.runner.requests.size)
            assertNotNull(rig.state.message)
        }

    @Test
    fun `a running check shows as checking`() =
        runTabsTest {
            val rig = rig(emptyList())
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.runner.setProgress(LibraryUpdateProgress(running = true, total = 10, done = 3))
            advanceUntilIdle()

            assertTrue(rig.state.isChecking)
        }

    @Test
    fun `opening a title is a request the view performs once`() =
        runTabsTest {
            val rig = rig(listOf(row("a", 1, 0.1)))
            rig.send(UpdatesEvent.ScreenStarted)
            advanceUntilIdle()

            rig.send(UpdatesEvent.OpenTitle(SeriesRef("ext", "a")))
            val request = assertNotNull(rig.state.navRequest)
            rig.send(UpdatesEvent.NavHandled(request.id))

            assertNull(rig.state.navRequest)
        }
}
