package moe.boundless.feature.history

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.SRC
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HistoryViewModelRulesTest {
    private val signedIn = ContentRules(signedIn = true)

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = LibraryContentSettings(matureAction = ContentAction.Hide)

    @Test
    fun `a mature title that was read and never saved follows the library action signed in or not`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, rules = ContentRules(signedIn = false))
            f.read(rec("Plain", hoursAgo(1)), rec("Mature", hoursAgo(2), rating = ContentRating.Mature))
            f.settle()
            assertEquals(listOf("Plain", "Mature"), f.titles)
            assertEquals(listOf(false, true), f.rows.map { it.coverBlurred })

            f.libraryContent.setAction(ContentRating.Mature, ContentAction.Hide)
            f.settle()
            assertEquals(listOf("Plain"), f.titles)

            f.content.set(signedIn)
            f.settle()

            assertEquals(listOf("Plain"), f.titles)
        }

    @Test
    fun `a blurred title reveals for the screen only`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, rules = signedIn)
            f.read(rec("Mature", hoursAgo(1), rating = ContentRating.Mature), rec("Other", hoursAgo(2), rating = ContentRating.Mature))
            f.settle()
            assertTrue(f.rows.all { it.coverBlurred })

            f.send(HistoryEvent.RevealCover("toonily:Mature"))

            assertEquals(mapOf("Mature" to false, "Other" to true), f.rows.associate { it.title to it.coverBlurred })

            f.clear()
            val next = HistoryFixture(dispatcher, rules = signedIn)
            next.read(rec("Mature", hoursAgo(1), rating = ContentRating.Mature))
            next.settle()
            assertTrue(next.rows.single().coverBlurred)
        }

    @Test
    fun `revealing a cover that is not blurred changes nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, rules = signedIn)
            f.read(rec("Plain", hoursAgo(1)))
            f.settle()
            val builds = f.titleMarks.builds

            f.send(HistoryEvent.RevealCover("toonily:Plain"))

            assertFalse(f.rows.single().coverBlurred)
            assertEquals(builds + 1, f.titleMarks.builds)
        }

    @Test
    fun `a row with no rating from a source whose floor is mature is hidden and from a safe source is shown`() =
        runHistoryTest { dispatcher ->
            val sources =
                listOf(
                    testInstalled("asura", ratingOverride = SourceContentRating.Mature),
                    testInstalled(SRC, rating = SourceContentRating.Safe),
                )
            val f = HistoryFixture(dispatcher, libraryActions = hideMature, sources = sources)
            f.read(rec("Floored", hoursAgo(1), source = "asura"), rec("Safe", hoursAgo(2)))
            f.settle()

            assertEquals(listOf("Safe"), f.titles)
        }

    @Test
    fun `a change of the rating floor of a source applies at once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, libraryActions = hideMature)
            f.read(rec("Title", hoursAgo(1)))
            f.settle()
            assertEquals(listOf("Title"), f.titles)

            f.installed.setRatingOverride(SRC, SourceContentRating.Mature)
            f.settle()
            assertTrue(f.titles.isEmpty())
            assertEquals(HistoryEmptyReason.NoHistory, f.state.emptyReason)

            f.installed.setRatingOverride(SRC, null)
            f.settle()
            assertEquals(listOf("Title"), f.titles)
        }

    @Test
    fun `a change of the installed list that moves no decision builds nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Title", hoursAgo(1)))
            f.settle()
            val builds = f.titleMarks.builds

            f.installed.setPinned(SRC, true)
            f.settle()

            assertEquals(builds, f.titleMarks.builds)
        }

    @Test
    fun `a change of the library actions applies at once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, rules = signedIn)
            f.read(rec("Mature", hoursAgo(1), rating = ContentRating.Mature))
            f.settle()
            assertTrue(f.rows.single().coverBlurred)

            f.libraryContent.setAction(ContentRating.Mature, ContentAction.Show)
            f.settle()
            assertFalse(f.rows.single().coverBlurred)

            f.libraryContent.setAction(ContentRating.Mature, ContentAction.Hide)
            f.settle()
            assertTrue(f.rows.isEmpty())
        }

    @Test
    fun `the library actions decide and not the browse ones`() =
        runHistoryTest { dispatcher ->
            val browseHides = ContentRules(ContentSettings(matureAction = ContentAction.Hide), signedIn = true)
            val f =
                HistoryFixture(dispatcher, rules = browseHides, libraryActions = LibraryContentSettings(matureAction = ContentAction.Show))
            f.read(rec("Mature", hoursAgo(1), rating = ContentRating.Mature))
            f.settle()

            assertEquals(listOf("Mature"), f.titles)
            assertFalse(f.rows.single().coverBlurred)
        }

    @Test
    fun `a hidden title is dropped from the list the pills and the counts and never deleted`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, libraryActions = hideMature)
            f.read(
                rec("Plain", hoursAgo(1)),
                rec("Secret", hoursAgo(2), source = "asura", rating = ContentRating.Mature),
                rec("SecretBook", hoursAgo(3), source = "gutenberg", rating = ContentRating.Mature, novel = true),
            )
            f.save(seriesOf("Secret", "asura"))
            f.settle()

            assertEquals(listOf("Plain"), f.titles)
            assertEquals(listOf(SRC), f.state.sourcePills.map { it.sourceId })
            assertEquals(0, f.state.facetCounts.inLibrary)
            assertEquals(1, f.state.facetCounts.notInLibrary)
            assertEquals(0, f.state.facetCounts.novels)
            assertEquals(1, f.state.titleCount)
            assertEquals(
                3,
                f.fakeHistory.records
                    .first()
                    .size,
            )
        }

    @Test
    fun `a title the rules hide cannot be found by a search`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, libraryActions = hideMature)
            f.read(rec("Secret", hoursAgo(1), rating = ContentRating.Mature), rec("Plain", hoursAgo(2)))
            f.settle()

            f.send(HistoryEvent.Search("secret"))

            assertEquals(HistoryEmptyReason.NoMatches, f.state.emptyReason)
        }

    @Test
    fun `a restricted title stays hidden until restricted content is unlocked`() =
        runHistoryTest { dispatcher ->
            val f =
                HistoryFixture(
                    dispatcher,
                    rules = ContentRules(ContentSettings(unrestrictedUnlocked = false), signedIn = true),
                    libraryActions = LibraryContentSettings(restrictedAction = ContentAction.Show),
                )
            f.read(rec("Restricted", hoursAgo(1), rating = ContentRating.Restricted))
            f.settle()
            assertTrue(f.rows.isEmpty())

            f.content.set(ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true))
            f.settle()

            assertEquals(listOf("Restricted"), f.titles)
        }

    @Test
    fun `a title of a source that is not installed is judged by its own rating`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, rules = ContentRules(signedIn = false), libraryActions = hideMature)
            f.read(
                rec("Gone", hoursAgo(1), source = "removed"),
                rec("GoneMature", hoursAgo(2), source = "removed", rating = ContentRating.Mature),
            )
            f.settle()

            assertEquals(listOf("Gone"), f.titles)
        }
}
