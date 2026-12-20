package moe.boundless.feature.history

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.daysAgo
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryViewModelStartedTest {
    private fun HistoryFixture.fill() {
        read(rec("Alpha", hoursAgo(1)), rec("Bravo", hoursAgo(2)))
        save(seriesOf("Alpha"))
        settle()
    }

    @Test
    fun `a started screen collects both reads once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()

            assertEquals(1, f.history.recordCollectors)
            assertEquals(1, f.library.keyCollectors)
            assertEquals(1, f.titleMarks.builds)
        }

    @Test
    fun `a stopped screen collects neither read and groups nothing on a change`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()

            f.send(HistoryEvent.ScreenStopped)
            assertEquals(0, f.history.recordCollectors)
            assertEquals(0, f.library.keyCollectors)
            val builds = f.titleMarks.builds
            val before = f.state

            f.read(rec("Late", hoursAgo(0)))
            f.save(seriesOf("Bravo"))
            f.fakeHistory.seed(rec("Later", hoursAgo(0)))
            f.settle()

            assertEquals(builds, f.titleMarks.builds)
            assertEquals(before, f.state)
        }

    @Test
    fun `ScreenStarted after a stop collects again and groups once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            f.send(HistoryEvent.ScreenStopped)
            f.read(rec("Late", hoursAgo(0)))
            f.save(seriesOf("Bravo"))
            f.settle()
            val builds = f.titleMarks.builds

            f.send(HistoryEvent.ScreenStarted)

            assertEquals(builds + 1, f.titleMarks.builds)
            assertEquals(listOf("Late", "Alpha", "Bravo"), f.titles)
            assertEquals(listOf(false, true, true), f.rows.map { it.inLibrary })
            assertEquals(1, f.history.recordCollectors)
            assertEquals(1, f.library.keyCollectors)
        }

    @Test
    fun `a reader writing a row every few seconds over a stopped screen regroups nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            f.send(HistoryEvent.ScreenStopped)
            val builds = f.titleMarks.builds

            repeat(10) { i ->
                f.fakeHistory.seed(rec("Reader", hoursAgo(0), chapter = "c$i"))
                f.settle()
            }

            assertEquals(builds, f.titleMarks.builds)
        }

    @Test
    fun `ScreenStarted while already started does nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            val builds = f.titleMarks.builds

            f.send(HistoryEvent.ScreenStarted)
            f.send(HistoryEvent.ScreenStarted)

            assertEquals(builds, f.titleMarks.builds)
            assertEquals(1, f.history.recordCollectors)
        }

    @Test
    fun `a stop before the first read waits and the start builds the list`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.vm.onEvent(HistoryEvent.ScreenStopped)
            f.settle()

            assertEquals(0, f.titleMarks.builds)
            assertEquals(HistoryPhase.Loading, f.state.phase)

            f.send(HistoryEvent.ScreenStarted)
            assertEquals(listOf("Alpha"), f.titles)
        }

    @Test
    fun `a rules change while stopped waits for the start`() =
        runHistoryTest { dispatcher ->
            val f =
                HistoryFixture(
                    dispatcher,
                    rules = ContentRules(ContentSettings(unrestrictedUnlocked = false)),
                    libraryActions = LibraryContentSettings(restrictedAction = ContentAction.Show),
                )
            f.read(rec("Plain", hoursAgo(1)), rec("Restricted", hoursAgo(2), rating = ContentRating.Restricted))
            f.settle()
            assertEquals(listOf("Plain"), f.titles)
            f.send(HistoryEvent.ScreenStopped)
            val builds = f.titleMarks.builds

            f.content.set(ContentRules())
            f.settle()
            assertEquals(builds, f.titleMarks.builds)
            assertEquals(listOf("Plain"), f.titles)

            f.send(HistoryEvent.ScreenStarted)
            assertEquals(builds + 1, f.titleMarks.builds)
            assertEquals(listOf("Plain", "Restricted"), f.titles)
        }

    @Test
    fun `a preference change while stopped waits for the start`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)), rec("Bravo", daysAgo(9)))
            f.settle()
            assertEquals(2, f.state.sections.size)
            f.send(HistoryEvent.ScreenStopped)

            f.preferences.update { it.copy(groupByDate = false, sortOrder = HistorySortOrder.TitleDescending) }
            f.settle()
            assertEquals(2, f.state.sections.size)

            f.send(HistoryEvent.ScreenStarted)
            assertEquals(1, f.state.sections.size)
            assertEquals(listOf("Bravo", "Alpha"), f.titles)
        }

    @Test
    fun `the first start after creation does not build twice`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.settle()

            assertEquals(1, f.titleMarks.builds)
        }

    @Test
    fun `a change while started is built at once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            val builds = f.titleMarks.builds

            f.read(rec("Late", hoursAgo(0)))
            f.settle()

            assertEquals(builds + 1, f.titleMarks.builds)
            assertEquals("Late", f.titles.first())
        }
}
