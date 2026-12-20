package moe.boundless.feature.library.screen

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryVisibilityTest {
    private val signedInUnlocked = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true)

    @Test
    fun `a title the rules hide is not listed but is still counted as saved`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, libraryActions = LibraryContentSettings(matureAction = ContentAction.Hide))
            f.library.seed(entry("a"))
            f.library.seed(entry("b", rating = ContentRating.Mature))
            f.library.seed(entry("c", rating = ContentRating.Restricted))
            f.library.seed(entry("d", rating = ContentRating.Unknown))
            f.settle()

            assertEquals(listOf("a", "d"), f.state.cards.map { it.series.mangaId })
            assertEquals(4, f.state.totalTitles)
        }

    @Test
    fun `a title the rules blur is listed with a blurred cover`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, rules = signedInUnlocked)
            f.library.seed(entry("a"))
            f.library.seed(entry("b", rating = ContentRating.Mature))
            f.settle()

            assertEquals(listOf(false, true), f.state.cards.map { it.coverBlurred })
        }

    @Test
    fun `RevealCover shows a blurred cover for the screen only`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, rules = signedInUnlocked)
            f.library.seed(entry("a"))
            f.library.seed(entry("b", rating = ContentRating.Mature))
            f.settle()

            f.send(LibraryEvent.RevealCover("ext:b"))
            assertEquals(listOf(false, false), f.state.cards.map { it.coverBlurred })

            // The reveal survives a refresh of the list.
            f.library.setPinned(listOf(seriesOf("a")), pinned = true)
            f.settle()
            assertFalse(
                f.state.cards
                    .first { it.series.mangaId == "b" }
                    .coverBlurred,
            )

            val next = LibraryFixture(dispatcher, rules = signedInUnlocked)
            next.library.seed(entry("b", rating = ContentRating.Mature))
            next.settle()
            assertTrue(
                next.state.cards
                    .single()
                    .coverBlurred,
            )
        }

    @Test
    fun `RevealCover on a cover that is not blurred changes nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, rules = signedInUnlocked)
            f.library.seed(entry("a"))
            f.settle()
            val before = f.state

            f.send(LibraryEvent.RevealCover("ext:a"))
            f.send(LibraryEvent.RevealCover("ext:missing"))

            assertEquals(before, f.state)
        }

    @Test
    fun `a rules change refreshes the cards`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", rating = ContentRating.Unknown))
            f.library.seed(entry("b"))
            f.settle()
            assertEquals(2, f.state.cards.size)
            val before = f.pages.calls.size

            f.libraryContent.setAction(ContentRating.Unknown, ContentAction.Hide)
            f.settle()

            assertEquals(before + 1, f.pages.calls.size)
            assertEquals(listOf("b"), f.state.cards.map { it.series.mangaId })

            f.libraryContent.setAction(ContentRating.Unknown, ContentAction.Blur)
            f.settle()
            assertEquals(listOf(true, false), f.state.cards.map { it.coverBlurred })
        }

    @Test
    fun `a mature title is listed blurred whether or not the reader is signed in`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", rating = ContentRating.Mature))
            f.settle()
            assertEquals(listOf(true), f.state.cards.map { it.coverBlurred })

            f.content.set(ContentRules(ContentSettings(), signedIn = true))
            f.settle()

            assertEquals(listOf(true), f.state.cards.map { it.coverBlurred })
        }

    @Test
    fun `a rules change refreshes the cards so a hidden title appears`() =
        runScreenTest { dispatcher ->
            val f =
                LibraryFixture(
                    dispatcher,
                    rules = ContentRules(ContentSettings(unrestrictedUnlocked = false)),
                    libraryActions = LibraryContentSettings(restrictedAction = ContentAction.Show),
                )
            f.library.seed(entry("a", rating = ContentRating.Restricted))
            f.settle()
            assertTrue(f.state.cards.isEmpty())

            f.content.set(ContentRules())
            f.settle()

            assertEquals(listOf("a"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `a source rating floor hides the titles of that source and not of one that is not installed`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, sources = listOf(testInstalled(SRC, ratingOverride = SourceContentRating.Restricted)))
            f.library.seed(entry("a"))
            f.library.seed(entry("b", source = "gone"))
            f.settle()

            assertEquals(listOf("b"), f.state.cards.map { it.series.mangaId })

            f.installed.setRatingOverride(SRC, null)
            f.settle()
            assertEquals(listOf("a", "b"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `an installed list change that moves no decision refreshes nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            val before = f.pages.calls.size

            f.installed.add(testInstalled("another"))
            f.installed.add(testInstalled(SRC, version = "2.0.0"))
            f.settle()

            assertEquals(before, f.pages.calls.size)
        }

    @Test
    fun `the page is asked with the shared all visible rule only when nothing can be hidden`() =
        runScreenTest { dispatcher ->
            val hiding = LibraryFixture(dispatcher)
            hiding.seedTitles(2)
            hiding.settle()
            assertFalse(
                hiding.pages.calls
                    .last()
                    .sawAllVisible,
            )

            val open =
                LibraryFixture(
                    dispatcher,
                    rules = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true),
                    libraryActions =
                        LibraryContentSettings(ContentAction.Show, ContentAction.Show, ContentAction.Show),
                )
            open.seedTitles(2)
            open.settle()
            assertTrue(
                open.pages.calls
                    .last()
                    .sawAllVisible,
            )
        }

    @Test
    fun `the Continue row follows the rules and blurs like the list`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, rules = signedInUnlocked)
            f.library.seed(entry("a", known = 10))
            f.library.seed(entry("b", known = 10, rating = ContentRating.Mature))
            f.library.seed(entry("c", known = 10, rating = ContentRating.Restricted))
            for (id in listOf(
                "a",
                "b",
                "c",
            )) {
                f.library.setReadStats(seriesOf(id), readCount = 2, lastReadAtEpochMillis = id[0].code.toLong())
            }
            f.settle()

            assertEquals(listOf("b", "a"), f.state.continueReading.map { it.series.mangaId })
            assertEquals(listOf(true, false), f.state.continueReading.map { it.coverBlurred })

            f.send(LibraryEvent.RevealCover("ext:b"))
            assertEquals(listOf(false, false), f.state.continueReading.map { it.coverBlurred })
        }
}
