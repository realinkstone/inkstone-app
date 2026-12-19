@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Alpha is a comic, Beta a novel, Gamma a comic and Delta offers both. */
private val mixedSources =
    listOf(
        source("a", "Alpha Scans", SourceMedium.Comics),
        source("b", "Beta Novels", SourceMedium.Novel),
        source("c", "Gamma Comics"),
        source("d", "Delta Both", SourceMedium.Both),
    )

class SearchViewModelOptionsTest {
    @Test
    fun `every source is asked by default`() =
        runSearchTab(sources = mixedSources) {
            submit("ode")

            assertEquals(setOf("a", "b", "c", "d"), askedSources().toSet())
        }

    @Test
    fun `a source switched off is never asked`() =
        runSearchTab(sources = mixedSources, settings = SearchSettings(excludedSourceIds = setOf("b"))) {
            submit("ode")

            assertEquals(setOf("a", "c", "d"), askedSources().toSet())
        }

    @Test
    fun `the Comics type asks every source that is not a novel`() =
        runSearchTab(sources = mixedSources, settings = SearchSettings(contentKind = SearchContentKind.Comics)) {
            submit("ode")

            assertEquals(setOf("a", "c", "d"), askedSources().toSet())
        }

    @Test
    fun `the Novels type asks the novels and the sources that offer both`() =
        runSearchTab(sources = mixedSources, settings = SearchSettings(contentKind = SearchContentKind.Novels)) {
            submit("ode")

            assertEquals(setOf("b", "d"), askedSources().toSet())
        }

    @Test
    fun `the type and the switches both remove sources`() =
        runSearchTab(
            sources = mixedSources,
            settings = SearchSettings(contentKind = SearchContentKind.Comics, excludedSourceIds = setOf("c")),
        ) {
            submit("ode")

            assertEquals(setOf("a", "d"), askedSources().toSet())
        }

    @Test
    fun `a source that is switched off in the sources page is never asked`() =
        runSearchTab(sources = listOf(source("a"), source("b", enabled = false))) {
            submit("ode")

            assertEquals(listOf("a"), askedSources())
        }

    @Test
    fun `with every source off the tab says so and asks nothing`() =
        runSearchTab(sources = mixedSources, settings = SearchSettings(excludedSourceIds = setOf("a", "b", "c", "d"))) {
            assertEquals(SearchEmptyReason.NoSourcesToSearch, state.emptyReason)

            submit("ode")

            assertEquals(SearchEmptyReason.NoSourcesToSearch, state.emptyReason)
            assertTrue(runtime.requested.isEmpty())
            assertEquals(SearchPhase.Done, state.phase)
        }

    @Test
    fun `a type that matches no installed source says there is nothing to search`() =
        runSearchTab(sources = listOf(source("a")), settings = SearchSettings(contentKind = SearchContentKind.Novels)) {
            submit("ode")

            assertEquals(SearchEmptyReason.NoSourcesToSearch, state.emptyReason)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `the match scope applies to what a source returns`() =
        runSearchTab(settings = SearchSettings(matchScope = SearchMatchScope.Author)) {
            answer("a", manga("1", "Ode One", author = "Someone"), manga("2", "Plain", author = "Ode Author"))

            submit("ode")

            assertEquals(listOf("Plain"), cards("a"))
        }

    @Test
    fun `the title scope keeps title matches only`() =
        runSearchTab(settings = SearchSettings(matchScope = SearchMatchScope.Title)) {
            answer("a", manga("1", "Ode One", author = "Someone"), manga("2", "Plain", author = "Ode Author"))

            submit("ode")

            assertEquals(listOf("Ode One"), cards("a"))
        }

    @Test
    fun `the tag scope moves tag matches first and never keeps a tag only result`() =
        runSearchTab(settings = SearchSettings(matchScope = SearchMatchScope.Tag)) {
            answer(
                "a",
                manga("1", "Dragon Quest", tags = listOf("Fantasy")),
                manga("2", "Other Tale", author = "Dragon Smith"),
                manga("3", "Dragon Slayer", author = "Someone", tags = listOf("Dragon")),
                manga("4", "Unrelated", tags = listOf("Dragon")),
            )

            submit("dragon")

            assertEquals(listOf("Dragon Slayer", "Dragon Quest", "Other Tale"), cards("a"))
        }

    @Test
    fun `a change of the match scope asks the submitted query again`() =
        runSearchTab {
            answer("a", manga("1", "Ode One", author = "Someone"), manga("2", "Plain", author = "Ode Author"))
            submit("ode")
            assertEquals(listOf("Ode One", "Plain"), cards("a"))

            send(SearchEvent.SetMatchScope(SearchMatchScope.Author))

            assertEquals(listOf("Plain"), cards("a"))
            assertEquals(listOf<String?>("ode", "ode"), asked("a"))
        }

    @Test
    fun `a change of the type asks the submitted query of the other sources`() =
        runSearchTab(sources = mixedSources) {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            submit("ode")
            assertEquals(listOf("a", "b"), sectionIds)

            send(SearchEvent.SetContentKind(SearchContentKind.Novels))

            assertEquals(listOf("b"), sectionIds)
            assertEquals(1, asked("a").size)
            assertEquals(2, asked("b").size)
        }

    @Test
    fun `switching a source off removes its results and switching it on asks it again`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            submit("ode")

            send(SearchEvent.SetSourceExcluded("b", excluded = true))
            assertEquals(listOf("a"), sectionIds)
            assertEquals(1, asked("b").size)

            send(SearchEvent.SetSourceExcluded("b", excluded = false))
            assertEquals(listOf("a", "b"), sectionIds)
            assertEquals(2, asked("b").size)
        }

    @Test
    fun `switching off the last source ends in NoSourcesToSearch`() =
        runSearchTab(sources = listOf(source("a"))) {
            answer("a", manga("1", "Ode A"))
            submit("ode")

            send(SearchEvent.SetSourceExcluded("a", excluded = true))

            assertTrue(state.sections.isEmpty())
            assertEquals(SearchEmptyReason.NoSourcesToSearch, state.emptyReason)
        }

    @Test
    fun `a change with nothing searched asks nothing`() =
        runSearchTab {
            send(SearchEvent.SetMatchScope(SearchMatchScope.Title))
            send(SearchEvent.SetContentKind(SearchContentKind.Comics))
            send(SearchEvent.SetSourceExcluded("a", excluded = true))

            assertTrue(runtime.requested.isEmpty())
            assertEquals(SearchPhase.Idle, state.phase)
        }

    @Test
    fun `the empty source switch only redraws`() =
        runSearchTab {
            answer("a", manga("1", "Ode One"))
            submit("ode")
            val asks = clients.values.sumOf { it.searches.size }

            send(SearchEvent.SetHideEmptySources(false))

            assertEquals(asks, clients.values.sumOf { it.searches.size })
            assertEquals(listOf("a", "b", "c"), sectionIds)
        }

    @Test
    fun `the save history switch asks nothing`() =
        runSearchTab {
            answer("a", manga("1", "Ode One"))
            submit("ode")
            val asks = clients.values.sumOf { it.searches.size }

            send(SearchEvent.SetSaveHistory(false))

            assertEquals(asks, clients.values.sumOf { it.searches.size })
            assertFalse(state.options.settings.saveHistory)
        }

    @Test
    fun `sources with no results are left out by default`() =
        runSearchTab {
            answer("a", manga("1", "Ode One"))

            submit("ode")

            assertEquals(listOf("a"), sectionIds)
        }

    @Test
    fun `with the switch off a source with no results is listed with none`() =
        runSearchTab(settings = SearchSettings(hideEmptySources = false)) {
            answer("a", manga("1", "Ode One"))

            submit("ode")

            assertEquals(listOf("a", "b", "c"), sectionIds)
            assertEquals(listOf(1, 0, 0), state.sections.map { it.resultCount })
            assertTrue(state.sections.drop(1).all { it.results.isEmpty() && it.status == SourceSearchStatus.Done })
        }

    @Test
    fun `with the switch off a failed source is not listed as having no results`() =
        runSearchTab(settings = SearchSettings(hideEmptySources = false)) {
            answer("a", manga("1", "Ode One"))
            clients.getValue("b").searchHandler = { Outcome.Failure(AppError.Network("Offline.")) }

            submit("ode")

            assertEquals(listOf("a", "c"), sectionIds)
            assertEquals(listOf("b"), state.failures.map { it.sourceId })
        }

    @Test
    fun `with the switch off and nothing found anywhere the tab shows one empty state`() =
        runSearchTab(settings = SearchSettings(hideEmptySources = false)) {
            submit("ode")

            assertTrue(state.sections.isEmpty())
            assertEquals(SearchEmptyReason.NoResults, state.emptyReason)
        }

    @Test
    fun `the options list the enabled sources and what skips them`() =
        runSearchTab(
            sources = mixedSources + source("e", "Echo Off", enabled = false),
            settings = SearchSettings(contentKind = SearchContentKind.Novels, excludedSourceIds = setOf("d")),
        ) {
            val options = state.options.sources

            assertEquals(listOf("a", "b", "c", "d"), options.map { it.sourceId })
            assertEquals(listOf(true, true, true, false), options.map { it.enabledForSearch })
            assertEquals(listOf(true, false, true, false), options.map { it.skippedByType })
            assertEquals("Alpha Scans", options.first().name)
        }

    @Test
    fun `the options carry the stored settings and the number of saved searches`() =
        runSearchTab(settings = SearchSettings(matchScope = SearchMatchScope.Tag), recent = listOf("one", "two")) {
            assertEquals(SearchMatchScope.Tag, state.options.settings.matchScope)
            assertEquals(2, state.options.savedSearchCount)
        }

    @Test
    fun `every option event writes the store`() =
        runSearchTab {
            send(SearchEvent.SetMatchScope(SearchMatchScope.Title))
            send(SearchEvent.SetContentKind(SearchContentKind.Novels))
            send(SearchEvent.SetSaveHistory(false))
            send(SearchEvent.SetHideEmptySources(false))
            send(SearchEvent.SetSourceExcluded("a", excluded = true))

            assertEquals(
                SearchSettings(
                    saveHistory = false,
                    matchScope = SearchMatchScope.Title,
                    contentKind = SearchContentKind.Novels,
                    hideEmptySources = false,
                    excludedSourceIds = setOf("a"),
                ),
                prefs.current,
            )
            assertEquals(prefs.current, state.options.settings)
        }

    @Test
    fun `a source switched off in the options is listed as off`() =
        runSearchTab {
            send(SearchEvent.SetSourceExcluded("b", excluded = true))

            assertEquals(listOf(true, false, true), state.options.sources.map { it.enabledForSearch })

            send(SearchEvent.SetSourceExcluded("b", excluded = false))

            assertEquals(listOf(true, true, true), state.options.sources.map { it.enabledForSearch })
        }

    @Test
    fun `an outside change of the settings reaches the screen`() =
        runSearchTab {
            answer("a", manga("1", "Ode One", author = "x"), manga("2", "Plain", author = "Ode Author"))
            submit("ode")

            prefs.update { it.copy(matchScope = SearchMatchScope.Author) }
            settle()

            assertEquals(listOf("Plain"), cards("a"))
        }

    @Test
    fun `Clear Search History empties the list and the count`() =
        runSearchTab(recent = listOf("naruto")) {
            assertEquals(1, state.options.savedSearchCount)

            send(SearchEvent.ClearRecent)

            assertTrue(history.current.isEmpty())
            assertEquals(0, state.options.savedSearchCount)
            assertTrue(state.recent.isEmpty())
        }

    @Test
    fun `a refused write is told to the reader and changes nothing`() =
        runSearchTab {
            preferences.refuse = true

            send(SearchEvent.SetMatchScope(SearchMatchScope.Title))

            val message = assertNotNull(state.message)
            assertTrue(message.isError)
            assertEquals(SearchMatchScope.All, prefs.current.matchScope)

            send(SearchEvent.MessageShown(message.id))
            assertNull(state.message)
        }

    @Test
    fun `a message is cleared only by its own id`() =
        runSearchTab {
            preferences.refuse = true
            send(SearchEvent.SetMatchScope(SearchMatchScope.Title))
            val message = assertNotNull(state.message)

            send(SearchEvent.MessageShown(message.id + 1))

            assertEquals(message, state.message)
        }
}
