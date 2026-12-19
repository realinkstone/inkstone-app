@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.feature.search.fanout.SearchNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val romaji = "Sousou no Frieren"
private val english = "Frieren: Beyond Journey's End"

private val frierenNames = SearchNames { _, _ -> listOf(english) }

/** Source A lists the work in romaji and B in English; each answers only for its own name. */
private fun SearchFixture.listsByName() {
    clients.getValue("a").searchHandler = { query ->
        Outcome.Success(SourceSearchPage(if (query.title == romaji) listOf(manga("1", romaji)) else emptyList(), null))
    }
    clients.getValue("b").searchHandler = { query ->
        Outcome.Success(SourceSearchPage(if (query.title == english) listOf(manga("2", english)) else emptyList(), null))
    }
}

class SearchViewModelNamesTest {
    @Test
    fun `a search in one name also finds the sources that list the work under another`() =
        runSearchTab(names = frierenNames) {
            listsByName()

            submit(romaji)

            assertEquals(listOf(romaji), cards("a"))
            assertEquals(listOf(english), cards("b"))
            assertEquals(listOf(english), state.alsoSearchedAs)
            assertTrue(english in asked("a").orEmpty().filterNotNull())
        }

    @Test
    fun `the typed name is asked first and the other name after`() =
        runSearchTab(names = frierenNames) {
            listsByName()

            submit(romaji)

            assertEquals(listOf(romaji, english), asked("a"))
        }

    @Test
    fun `a title a source gives for both names is listed once`() =
        runSearchTab(names = frierenNames) {
            clients.getValue("a").searchHandler = { Outcome.Success(SourceSearchPage(listOf(manga("1", romaji)), null)) }

            submit(romaji)

            assertEquals(listOf(romaji), cards("a"))
        }

    @Test
    fun `with the option off no other name is looked up or asked`() =
        runSearchTab(settings = SearchSettings(alternateNames = false), names = frierenNames) {
            listsByName()

            submit(romaji)

            assertEquals(listOf(romaji), asked("a"))
            assertEquals(emptyList(), cards("b"))
            assertEquals(emptyList(), state.alsoSearchedAs)
        }

    @Test
    fun `a work the databases do not know is searched as typed`() =
        runSearchTab(names = SearchNames { _, _ -> emptyList() }) {
            listsByName()

            submit(romaji)

            assertEquals(listOf(romaji), asked("a"))
            assertEquals(emptyList(), state.alsoSearchedAs)
        }

    @Test
    fun `a database that is slow does not hold back the typed name`() =
        runSearchTab(
            names =
                SearchNames { _, _ ->
                    CompletableDeferred<Unit>().await()
                    emptyList()
                },
        ) {
            listsByName()

            submit(romaji)

            assertEquals(listOf(romaji), cards("a"))
        }

    @Test
    fun `turning the option on asks the search on screen again`() =
        runSearchTab(settings = SearchSettings(alternateNames = false), names = frierenNames) {
            listsByName()
            submit(romaji)
            assertEquals(emptyList(), cards("b"))

            send(SearchEvent.SetAlternateNames(true))

            assertEquals(listOf(english), cards("b"))
        }

    @Test
    fun `a new search forgets the other names of the last`() =
        runSearchTab(names = frierenNames) {
            listsByName()
            submit(romaji)
            assertEquals(listOf(english), state.alsoSearchedAs)

            send(SearchEvent.QueryChanged(""))

            assertEquals(emptyList(), state.alsoSearchedAs)
        }
}
