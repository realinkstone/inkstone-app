@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SearchViewModelResultsTest {
    // Inkstone opens restricted content by default, so the lock is only built on purpose here.
    private val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))

    @Test
    fun `a loose source answer is cut down to real matches`() =
        runSearchTab {
            val theMatch = manga("3", "Ode of the Brave", author = "REDICE Studio")
            answer(
                "a",
                manga("1", "A Regressor's Tale of Cultivation", author = "Tremendous"),
                manga("2", "The Ruler Of Darkness"),
                theMatch,
            )

            submit("ode")

            assertEquals(listOf("Ode of the Brave"), cards("a"))
        }

    @Test
    fun `matching ignores case and takes a partial title`() =
        runSearchTab {
            answer("a", manga("1", "Ode of the Brave"))

            submit("ODE")
            assertEquals(listOf("Ode of the Brave"), cards("a"))

            submit("Ode of the Brave")
            assertEquals(listOf("Ode of the Brave"), cards("a"))
        }

    @Test
    fun `title matches come before author only matches`() =
        runSearchTab {
            answer("a", manga("1", "Star Chaser", author = "Odell Grant"), manga("2", "An Ode to Iron", author = "Someone Else"))

            submit("ode")

            assertEquals(listOf("An Ode to Iron", "Star Chaser"), cards("a"))
        }

    @Test
    fun `a result with no author never fails the author check`() =
        runSearchTab {
            answer("a", manga("1", "Ode of the Brave", author = null), manga("2", "Plain", author = null))

            submit("ode")

            assertEquals(listOf("Ode of the Brave"), cards("a"))
        }

    @Test
    fun `a card carries the cover the status and the chapter count`() =
        runSearchTab {
            clients.getValue("a").searchHandler = {
                Outcome.Success(
                    SourceSearchPage(
                        listOf(
                            testManga(
                                mangaId = "1",
                                title = "Ode One",
                                image = "https://cdn.example.com/1.jpg",
                                headers = mapOf("Referer" to "https://a.example.com"),
                                status = "ongoing",
                                chapterCount = 12,
                                contentRating = ContentRating.Unknown,
                            ),
                            testManga(mangaId = "2", title = "Ode Two", image = "  ", completed = true),
                        ),
                        null,
                    ),
                )
            }

            submit("ode")

            val (one, two) = state.sections.single().results
            assertEquals("https://cdn.example.com/1.jpg", one.cover?.url)
            assertEquals("a", one.cover?.sourceId)
            assertEquals(mapOf("Referer" to "https://a.example.com"), one.cover?.headers)
            assertEquals(MangaStatus.Ongoing, one.status)
            assertEquals(12, one.chapterCount)
            assertEquals(ContentRating.Unknown, one.rating)
            assertNull(two.cover)
            assertEquals(MangaStatus.Completed, two.status)
        }

    @Test
    fun `a section names its source and keeps its own icon`() =
        runSearchTab(sources = listOf(testInstalled(id = "a", name = "Alpha Scans"))) {
            answer("a", manga("1", "Ode One"), manga("2", "Ode Two"))

            submit("ode")

            val section = state.sections.single()
            assertEquals("Alpha Scans", section.sourceName)
            assertEquals(SourceSearchStatus.Done, section.status)
            assertEquals(2, section.resultCount)
        }

    @Test
    fun `a source that repeats an id is listed once and the first copy wins`() =
        runSearchTab {
            answer("a", manga("1", "Ode First"), manga("1", "Ode Again"), manga("2", "Ode Two"))

            submit("ode")

            assertEquals(listOf("Ode First", "Ode Two"), cards("a"))
            assertEquals(2, state.sections.single().resultCount)
            assertEquals(
                state.sections
                    .single()
                    .results
                    .map { it.mangaId }
                    .distinct(),
                state.sections
                    .single()
                    .results
                    .map { it.mangaId },
            )
        }

    @Test
    fun `each answering source publishes one state and replaces only its own section`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            answer("c", manga("3", "Ode C"))
            val held = listOf("a", "b", "c").associateWith { hold(it) }
            val states = recordStates()

            sendNow(SearchEvent.Submit("ode"))
            val before = states.size
            assertTrue(state.sections.isEmpty())

            held.getValue("b").complete(Unit)
            runNow()
            assertEquals(before + 1, states.size)
            assertEquals(listOf("b"), sectionIds)

            held.getValue("c").complete(Unit)
            runNow()
            assertEquals(before + 2, states.size)
            assertEquals(listOf("b", "c"), sectionIds)

            held.getValue("a").complete(Unit)
            runNow()
            assertEquals(before + 3, states.size)
            assertEquals(listOf("a", "b", "c"), sectionIds)
        }

    @Test
    fun `an answer replaces its section in place and leaves the others the same objects`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            val b = hold("b")

            sendNow(SearchEvent.Submit("ode"))
            val first = state.sections.single()
            b.complete(Unit)
            runNow()

            assertTrue(first === state.sections.first { it.sourceId == "a" })
            assertEquals(listOf("a", "b"), sectionIds)
        }

    @Test
    fun `the phase and the pending names follow the answers`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            val b = hold("b")
            val c = hold("c")

            assertEquals(SearchPhase.Idle, state.phase)
            sendNow(SearchEvent.Submit("ode"))

            assertEquals(SearchPhase.Searching, state.phase)
            assertEquals(listOf("Source B", "Source C"), state.pendingSourceNames)

            b.complete(Unit)
            runNow()
            assertEquals(SearchPhase.Searching, state.phase)
            assertEquals(listOf("Source C"), state.pendingSourceNames)

            c.complete(Unit)
            runNow()
            assertEquals(SearchPhase.Done, state.phase)
            assertTrue(state.pendingSourceNames.isEmpty())
        }

    @Test
    fun `searched query is the text the results belong to`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            assertEquals("", state.searchedQuery)

            submit("  ode  ")

            assertEquals("ode", state.searchedQuery)
            assertEquals("  ode  ", state.query)
        }

    @Test
    fun `a failing source leaves the rest standing and is listed`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            clients.getValue("b").searchHandler = { Outcome.Failure(AppError.Network("No connection.")) }

            submit("ode")

            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf(SearchFailure("b", "Source B", "No connection.")), state.failures)
            assertNull(state.emptyReason)
            assertEquals(SearchPhase.Done, state.phase)
        }

    @Test
    fun `a source that cannot be loaded is a failure with the reason`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            runtime.loadFailures["c"] = AppError.Source("The script did not load.")

            submit("ode")

            assertEquals(listOf(SearchFailure("c", "Source C", "The script did not load.")), state.failures)
            assertEquals(listOf("a"), sectionIds)
        }

    @Test
    fun `a source that never answers fails after twenty seconds and the rest show at once`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            hold("b")

            submit("ode")
            // submit() let the whole timeout pass, so look at the result of it.
            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf("b"), state.failures.map { it.sourceId })
            assertEquals(SearchPhase.Done, state.phase)
        }

    @Test
    fun `a slow source leaves the others on screen while it is pending`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            hold("b")

            sendNow(SearchEvent.Submit("ode"))
            pass(19.seconds)
            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf("Source B"), state.pendingSourceNames)
            assertEquals(SearchPhase.Searching, state.phase)

            pass(1.seconds)
            assertEquals(SearchPhase.Done, state.phase)
            assertEquals(listOf("b"), state.failures.map { it.sourceId })
        }

    @Test
    fun `every source failing is AllSourcesFailed and Refresh asks them again`() =
        runSearchTab {
            for (id in listOf("a", "b", "c")) {
                clients.getValue(id).searchHandler = { Outcome.Failure(AppError.Network("No connection.")) }
            }

            submit("ode")

            assertEquals(SearchEmptyReason.AllSourcesFailed, state.emptyReason)
            assertEquals(3, state.failures.size)
            assertTrue(state.sections.isEmpty())

            answer("a", manga("1", "Ode A"))
            send(SearchEvent.Refresh)

            assertNull(state.emptyReason)
            assertEquals(listOf("a"), sectionIds)
            assertEquals(2, state.failures.size)
        }

    @Test
    fun `one failure and no match anywhere keeps the error state with its retry`() =
        runSearchTab(sources = listOf(source("a"), source("b"))) {
            clients.getValue("b").searchHandler = { Outcome.Failure(AppError.Network("No connection.")) }

            submit("ode")

            assertEquals(SearchEmptyReason.AllSourcesFailed, state.emptyReason)
            assertEquals(listOf("b"), state.failures.map { it.sourceId })
        }

    @Test
    fun `every source answering with nothing is NoResults`() =
        runSearchTab {
            submit("ode")

            assertEquals(SearchEmptyReason.NoResults, state.emptyReason)
            assertEquals(SearchPhase.Done, state.phase)
            assertTrue(state.sections.isEmpty())
            assertTrue(state.failures.isEmpty())
        }

    @Test
    fun `answers that all fail to match are NoResults`() =
        runSearchTab {
            answer("a", manga("1", "Unrelated"))

            submit("ode")

            assertEquals(SearchEmptyReason.NoResults, state.emptyReason)
        }

    @Test
    fun `there is no empty reason while a source has not answered`() =
        runSearchTab {
            hold("a")

            sendNow(SearchEvent.Submit("ode"))
            runNow()

            assertEquals(SearchPhase.Searching, state.phase)
            assertNull(state.emptyReason)
        }

    @Test
    fun `no source installed says so even before a search`() =
        runSearchTab(sources = emptyList()) {
            assertEquals(SearchEmptyReason.NoSourcesInstalled, state.emptyReason)

            submit("ode")

            assertEquals(SearchEmptyReason.NoSourcesInstalled, state.emptyReason)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `sources that are all switched off in the sources page count as not installed`() =
        runSearchTab(sources = listOf(source("a", enabled = false))) {
            assertEquals(SearchEmptyReason.NoSourcesInstalled, state.emptyReason)
        }

    @Test
    fun `a locked source is never asked`() =
        runSearchTab(
            sources = listOf(source("a"), testInstalled(id = "r", name = "Restricted", rating = SourceContentRating.Restricted)),
            rules = locked,
        ) {
            answer("a", manga("1", "Ode A"))

            submit("ode")

            assertEquals(listOf("a"), askedSources())
            assertEquals(listOf("a"), sectionIds)
        }

    @Test
    fun `only locked sources installed says no source can be asked`() =
        runSearchTab(
            sources = listOf(testInstalled(id = "r", name = "Restricted", rating = SourceContentRating.Restricted)),
            rules = locked,
        ) {
            assertEquals(SearchEmptyReason.NoSourcesToSearch, state.emptyReason)

            submit("ode")

            assertEquals(SearchEmptyReason.NoSourcesToSearch, state.emptyReason)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a source unlocked later is asked by the next search`() =
        runSearchTab(
            sources = listOf(testInstalled(id = "r", name = "Restricted", rating = SourceContentRating.Restricted)),
            rules = locked,
        ) {
            answer("r", manga("1", "Ode R"))
            content.unlockEverything()
            settle()

            submit("ode")

            assertEquals(listOf("r"), sectionIds)
            assertNull(state.emptyReason)
        }

    @Test
    fun `a refresh asks every source again after emptying the response cache`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            submit("ode")
            assertEquals(0, cache.invalidations)

            send(SearchEvent.Refresh)

            assertEquals(1, cache.invalidations)
            assertEquals(listOf("ode", "ode"), asked("a"))
            assertEquals(listOf("a"), sectionIds)
        }

    @Test
    fun `a refresh with nothing searched does nothing`() =
        runSearchTab {
            send(SearchEvent.Refresh)

            assertEquals(0, cache.invalidations)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `the default settings are echoed until the stores answer`() =
        runSearchTab(settings = SearchSettings(hideEmptySources = false)) {
            assertEquals(false, state.options.settings.hideEmptySources)
        }

    @Test
    fun `a source removed from the sources page leaves the results at once`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            submit("ode")
            assertEquals(listOf("a", "b"), sectionIds)

            installed.remove("b")
            settle()

            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf("a", "c"), state.options.sources.map { it.sourceId })
        }

    @Test
    fun `a source switched off in the sources page leaves the results and the options`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            submit("ode")

            installed.setEnabled("b", false)
            settle()

            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf("a", "c"), state.options.sources.map { it.sourceId })
        }

    @Test
    fun `a source installed later is listed in the options and asked by the next search`() =
        runSearchTab(sources = listOf(source("a"))) {
            answer("a", manga("1", "Ode A"))
            val later = install(source("z", "Zed"))
            later.searchHandler = { Outcome.Success(SourceSearchPage(listOf(manga("9", "Ode Zed")), null)) }
            settle()
            assertEquals(listOf("a", "z"), state.options.sources.map { it.sourceId })

            submit("ode")

            assertEquals(listOf("a", "z"), sectionIds)
        }

    @Test
    fun `a source installed while a search is on screen waits for the next search`() =
        runSearchTab(sources = listOf(source("a"))) {
            answer("a", manga("1", "Ode A"))
            submit("ode")

            val later = install(source("z", "Zed"))
            later.searchHandler = { Outcome.Success(SourceSearchPage(listOf(manga("9", "Ode Zed")), null)) }
            settle()

            assertEquals(listOf("a"), sectionIds)
            assertTrue(later.searches.isEmpty())
        }
}
