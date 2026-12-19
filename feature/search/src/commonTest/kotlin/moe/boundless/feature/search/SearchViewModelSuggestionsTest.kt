@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.AppError
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun SearchFixture.save(
    mangaId: String,
    title: String,
    sourceId: String = "a",
    rating: ContentRating? = null,
) {
    library.seed(testNewEntry(mangaId = mangaId, sourceId = sourceId, title = title, rating = rating))
}

private val suggested = { f: SearchFixture -> f.state.librarySuggestions.map { it.title } }

class SearchViewModelSuggestionsTest {
    @Test
    fun `up to five matching titles show while typing`() =
        runSearchTab {
            repeat(7) { save("$it", "Solo Leveling $it") }
            save("x", "Unrelated")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(5, state.librarySuggestions.size)
            assertTrue(suggested(this).all { it.startsWith("Solo Leveling") })
        }

    @Test
    fun `suggestions show before the search has run`() =
        runSearchTab {
            save("1", "Solo Leveling")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Leveling"), suggested(this))
            assertEquals(SearchPhase.Idle, state.phase)
        }

    @Test
    fun `the suggestions stay above the results`() =
        runSearchTab {
            save("1", "Solo Leveling")
            answer("a", manga("9", "Solo Hunters"))

            type("solo")

            assertEquals(listOf("Solo Leveling"), suggested(this))
            assertEquals(listOf("Solo Hunters"), cards("a"))
        }

    @Test
    fun `titles that start with the text come first and the rest are alphabetical`() =
        runSearchTab {
            save("1", "The Solo Path")
            save("2", "Solo Zed")
            save("3", "Solo Alpha")
            save("4", "A Solo Tale")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Alpha", "Solo Zed", "A Solo Tale", "The Solo Path"), suggested(this))
        }

    @Test
    fun `a suggestion carries the series the label and the cover`() =
        runSearchTab {
            save("1", "Solo Leveling", sourceId = "a")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            val suggestion = state.librarySuggestions.single()
            assertEquals(SeriesRef("a", "1"), suggestion.series)
            assertEquals("a", suggestion.sourceLabel)
            assertEquals("https://cdn.example.com/1.jpg", suggestion.cover?.url)
            assertEquals("a", suggestion.cover?.sourceId)
        }

    @Test
    fun `a title with no match shows no suggestion`() =
        runSearchTab {
            save("1", "Solo Leveling")

            sendNow(SearchEvent.QueryChanged("zzz"))
            runNow()

            assertTrue(state.librarySuggestions.isEmpty())
        }

    @Test
    fun `a blank field clears the suggestions`() =
        runSearchTab {
            save("1", "Solo Leveling")
            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()
            assertEquals(1, state.librarySuggestions.size)

            sendNow(SearchEvent.QueryChanged(""))

            assertTrue(state.librarySuggestions.isEmpty())
        }

    @Test
    fun `the suggestions follow the text`() =
        runSearchTab {
            save("1", "Solo Leveling")
            save("2", "Bleach")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()
            assertEquals(listOf("Solo Leveling"), suggested(this))

            sendNow(SearchEvent.QueryChanged("bleach"))
            runNow()
            assertEquals(listOf("Bleach"), suggested(this))
        }

    @Test
    fun `a title the Library hides is never suggested`() =
        runSearchTab {
            save("1", "Solo Visible")
            save("2", "Solo Hidden", rating = ContentRating.Restricted)

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Visible"), suggested(this))
        }

    @Test
    fun `a title the Library blurs is never suggested`() =
        runSearchTab(rules = ContentRules(ContentSettings(), signedIn = true)) {
            save("1", "Solo Visible")
            save("2", "Solo Blurred", rating = ContentRating.Mature)

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Visible"), suggested(this))
        }

    @Test
    fun `the sixty are sixty shown matches so hidden titles never push the shown ones out`() =
        runSearchTab {
            repeat(70) { save("h$it", "Solo A ${it.toString().padStart(2, '0')}", rating = ContentRating.Restricted) }
            save("v", "Solo Z Visible")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Z Visible"), suggested(this))
        }

    @Test
    fun `the Library actions decide and not the browse ones`() =
        runSearchTab(
            rules = ContentRules(ContentSettings(matureAction = ContentAction.Blur), signedIn = true),
            libraryActions = LibraryContentSettings(matureAction = ContentAction.Show),
        ) {
            save("1", "Solo Mature", rating = ContentRating.Mature)

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Mature"), suggested(this))
        }

    @Test
    fun `a source rating override floors the titles of that source`() =
        runSearchTab(
            sources = listOf(testInstalled(id = "a", ratingOverride = SourceContentRating.Mature), testInstalled(id = "b")),
            rules = ContentRules(ContentSettings(), signedIn = true),
        ) {
            save("1", "Solo From Floored", sourceId = "a")
            save("2", "Solo From Plain", sourceId = "b")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo From Plain"), suggested(this))
        }

    @Test
    fun `a title of a source that is gone is judged by its own rating alone`() =
        runSearchTab {
            save("1", "Solo Orphan", sourceId = "gone")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(listOf("Solo Orphan"), suggested(this))
        }

    @Test
    fun `the suggestions follow a change of the Library rules`() =
        runSearchTab {
            save("1", "Solo Mature", rating = ContentRating.Mature)
            content.set(ContentRules(ContentSettings(), signedIn = true))
            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()
            assertTrue(state.librarySuggestions.isEmpty())

            libraryContent.setAction(ContentRating.Mature, ContentAction.Show)
            settle()

            assertEquals(listOf("Solo Mature"), suggested(this))
        }

    @Test
    fun `one read of the Library serves one change of the text`() =
        runSearchTab {
            save("1", "Solo Leveling")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertEquals(1, library.pageCalls)
        }

    @Test
    fun `a failed read of the Library suggests nothing and says nothing`() =
        runSearchTab {
            save("1", "Solo Leveling")
            library.failWith = AppError.Storage("The library could not be read.")

            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            assertTrue(state.librarySuggestions.isEmpty())
            assertNull(state.message)
        }

    @Test
    fun `OpenSuggestion requests the series page`() =
        runSearchTab {
            save("1", "Solo Leveling")
            sendNow(SearchEvent.QueryChanged("solo"))
            runNow()

            send(SearchEvent.OpenSuggestion(SeriesRef("a", "1")))

            assertEquals(SearchDestination.OpenSeries(SeriesRef("a", "1")), state.navRequest?.destination)
        }
}
