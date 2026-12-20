package moe.boundless.feature.library.screen

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The titles and covers the reader gave, laid over the cards; the search that finds a renamed title; and the Edit Details sheet. */
class LibraryLookTest {
    private fun LibraryFixture.ids(): List<String> = state.cards.map { it.series.mangaId }

    private fun LibraryFixture.titles(): List<String> = state.cards.map { it.title }

    @Test
    fun `a display title replaces the title of the card and of the Continue card`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha", known = 10))
            f.library.setReadStats(seriesOf("1"), readCount = 3)
            f.settle()
            assertEquals(listOf("Alpha"), f.titles())

            f.titleOverrides.update { it.setDetails(seriesOf("1"), "My Alpha", null, now = 1) }
            f.settle()

            assertEquals(listOf("My Alpha"), f.titles())
            assertEquals(listOf("My Alpha"), f.state.continueReading.map { it.title })
        }

    @Test
    fun `a card nobody renamed stays the same card`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha"))
            f.library.seed(entry("2", title = "Bravo"))
            f.settle()
            val before = f.state.cards.first { it.series.mangaId == "2" }

            f.titleOverrides.update { it.setDetails(seriesOf("1"), "Renamed", null, now = 1) }
            f.settle()

            assertTrue(before === f.state.cards.first { it.series.mangaId == "2" })
        }

    @Test
    fun `a custom cover replaces the cover of the card`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha"))
            f.settle()

            f.customCovers.current.value = mapOf(libraryKey(seriesOf("1")) to "file:///covers/mine.jpg")
            f.settle()

            assertEquals(
                "file:///covers/mine.jpg",
                f.state.cards
                    .single()
                    .cover
                    ?.url,
            )
        }

    @Test
    fun `the search finds a title by its display title as well as by the original`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha"))
            f.library.seed(entry("2", title = "Bravo"))
            f.titleOverrides.update { it.setDetails(seriesOf("2"), "The Zebra Tale", null, now = 1) }
            f.settle()

            f.send(LibraryEvent.Search("zebra"))
            assertEquals(listOf("2"), f.ids())

            f.send(LibraryEvent.Search("bravo"))
            assertEquals(listOf("2"), f.ids())

            f.send(LibraryEvent.Search("alpha"))
            assertEquals(listOf("1"), f.ids())
        }

    @Test
    fun `renaming a title while a search is typed brings it into the list`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha"))
            f.library.seed(entry("2", title = "Bravo"))
            f.settle()
            f.send(LibraryEvent.Search("zebra"))
            assertTrue(f.state.cards.isEmpty())

            f.titleOverrides.update { it.setDetails(seriesOf("1"), "Zebra", null, now = 1) }
            f.settle()

            assertEquals(listOf("1"), f.ids())
        }

    @Test
    fun `Edit Details opens for exactly one selected title with the original title`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha"))
            f.library.seed(entry("2", title = "Bravo"))
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:1"))
            f.send(LibraryEvent.ToggleSelected("ext:2"))

            f.send(LibraryEvent.EditDetails)
            assertNull(f.state.details)

            f.send(LibraryEvent.ToggleSelected("ext:2"))
            f.send(LibraryEvent.EditDetails)

            val sheet = f.state.details
            assertEquals(seriesOf("1"), sheet?.series)
            assertEquals("Alpha", sheet?.details?.originalTitle)
            assertEquals("", sheet?.details?.title)
            // Restricted content is open by default in Inkstone, so both ratings are offered.
            assertEquals(listOf(ContentRating.Mature, ContentRating.Restricted), sheet?.details?.ratingChoices)
        }

    @Test
    fun `saving the sheet writes the override and closes it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha"))
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:1"))
            f.send(LibraryEvent.EditDetails)

            f.send(LibraryEvent.SaveDetails("  Mine ", ContentRating.Mature))

            assertNull(f.state.details)
            assertEquals(
                "Mine",
                f.titleOverrides.current.value
                    .displayTitle(seriesOf("1"), "-"),
            )
            assertEquals(
                ContentRating.Mature,
                f.titleOverrides.current.value
                    .ratingOf(seriesOf("1")),
            )
            assertEquals(listOf("Mine"), f.titles())
        }

    @Test
    fun `the sheet starts from what the reader gave and can be dismissed`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, rules = ContentRules(settings = ContentSettings(unrestrictedUnlocked = true)))
            f.library.seed(entry("1", title = "Alpha"))
            f.titleOverrides.update { it.setDetails(seriesOf("1"), "Mine", ContentRating.Mature, now = 1) }
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:1"))

            f.send(LibraryEvent.EditDetails)

            assertEquals(
                "Mine",
                f.state.details
                    ?.details
                    ?.title,
            )
            assertEquals(
                ContentRating.Mature,
                f.state.details
                    ?.details
                    ?.rating,
            )
            assertEquals(
                listOf(ContentRating.Mature, ContentRating.Restricted),
                f.state.details
                    ?.details
                    ?.ratingChoices,
            )

            f.send(LibraryEvent.DismissDetails)

            assertNull(f.state.details)
            assertEquals(
                "Mine",
                f.titleOverrides.current.value
                    .displayTitle(seriesOf("1"), "-"),
            )
        }

    @Test
    fun `a rating the reader raised one title to hides that title under a Hide rule`() =
        runScreenTest { dispatcher ->
            val f =
                LibraryFixture(
                    dispatcher,
                    rules = ContentRules(signedIn = true, titleRatings = mapOf("ext:1" to ContentRating.Mature)),
                    libraryActions = LibraryContentSettings(matureAction = ContentAction.Hide),
                )
            f.library.seed(entry("1", title = "Alpha"))
            f.library.seed(entry("2", title = "Bravo"))
            f.settle()

            assertEquals(listOf("2"), f.ids())
        }
}
