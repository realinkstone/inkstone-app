@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.model.search.RecentSearches
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class SearchViewModelRecentTest {
    @Test
    fun `a submitted query is saved deduplicated and capped`() =
        runSearchTab {
            submit("one piece")
            submit("ONE PIECE")
            assertEquals(listOf("ONE PIECE"), history.current)

            repeat(20) { submit("query $it") }

            assertEquals(RecentSearches.MAX, history.current.size)
            assertEquals("query 19", history.current.first())
        }

    @Test
    fun `a submitted query is saved even when it finds nothing`() =
        runSearchTab {
            submit("nothing here")

            assertEquals(listOf("nothing here"), history.current)
        }

    @Test
    fun `a submitted query is saved trimmed`() =
        runSearchTab {
            submit("  naruto  ")

            assertEquals(listOf("naruto"), history.current)
        }

    @Test
    fun `typing alone never saves a query`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))

            for (text in listOf("n", "na", "nar", "naru")) {
                sendNow(SearchEvent.QueryChanged(text))
                pass(50.milliseconds)
            }

            assertTrue(history.current.isEmpty())
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a debounced search that finds something is saved once and a longer word replaces it`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))

            type("naru")
            assertEquals(listOf("naru"), history.current)

            type("naruto")
            assertEquals(listOf("naruto"), history.current)
        }

    @Test
    fun `a debounced search that finds nothing is not saved`() =
        runSearchTab {
            type("zzzz")

            assertTrue(runtime.requested.isNotEmpty())
            assertTrue(history.current.isEmpty())
        }

    @Test
    fun `a debounced search is saved only after every source has answered`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            val gate = hold("b")

            sendNow(SearchEvent.QueryChanged("naru"))
            pass(400.milliseconds)
            assertTrue(history.current.isEmpty())

            gate.complete(Unit)
            settle()
            assertEquals(listOf("naru"), history.current)
        }

    @Test
    fun `a debounced search that was replaced before it ended is not saved`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            val gate = hold("b")
            sendNow(SearchEvent.QueryChanged("naru"))
            pass(400.milliseconds)

            sendNow(SearchEvent.Submit("bleach"))
            gate.complete(Unit)
            settle()

            assertEquals(listOf("bleach"), history.current)
        }

    @Test
    fun `nothing is saved while incognito is on`() =
        runSearchTab {
            incognito.set(true)
            answer("a", manga("1", "Naruto"))

            submit("naruto")
            type("bleach")

            assertTrue(history.current.isEmpty())
        }

    @Test
    fun `saving resumes when incognito ends`() =
        runSearchTab {
            incognito.set(true)
            submit("naruto")
            incognito.set(false)

            submit("bleach")

            assertEquals(listOf("bleach"), history.current)
        }

    @Test
    fun `nothing is saved while Save Search History is off`() =
        runSearchTab(settings = SearchSettings(saveHistory = false)) {
            answer("a", manga("1", "Naruto"))

            submit("naruto")
            type("bleach")

            assertTrue(history.current.isEmpty())
        }

    @Test
    fun `turning Save Search History off stops the saving at once`() =
        runSearchTab {
            submit("naruto")
            send(SearchEvent.SetSaveHistory(false))

            submit("bleach")

            assertEquals(listOf("naruto"), history.current)
        }

    @Test
    fun `a recent search runs on choosing it and moves to the front`() =
        runSearchTab(recent = listOf("naruto", "bleach")) {
            send(SearchEvent.Submit("bleach"))

            assertEquals(listOf<String?>("bleach"), asked("a"))
            assertEquals(listOf("bleach", "naruto"), history.current)
            assertEquals("bleach", state.query)
            assertEquals("bleach", state.searchedQuery)
        }

    @Test
    fun `the state mirrors the saved searches newest first`() =
        runSearchTab(recent = listOf("naruto", "bleach")) {
            assertEquals(listOf("naruto", "bleach"), state.recent)

            submit("one piece")

            assertEquals(listOf("one piece", "naruto", "bleach"), state.recent)
        }

    @Test
    fun `a change made outside the screen reaches the state`() =
        runSearchTab {
            history.remember("elsewhere")
            settle()

            assertEquals(listOf("elsewhere"), state.recent)
        }

    @Test
    fun `RemoveRecent forgets one search`() =
        runSearchTab(recent = listOf("naruto", "bleach")) {
            send(SearchEvent.RemoveRecent("naruto"))

            assertEquals(listOf("bleach"), history.current)
            assertEquals(listOf("bleach"), state.recent)
        }

    @Test
    fun `ClearRecent forgets every search`() =
        runSearchTab(recent = listOf("naruto", "bleach")) {
            send(SearchEvent.ClearRecent)

            assertTrue(history.current.isEmpty())
            assertTrue(state.recent.isEmpty())
        }

    @Test
    fun `removing a search works while incognito is on`() =
        runSearchTab(recent = listOf("naruto")) {
            incognito.set(true)

            send(SearchEvent.RemoveRecent("naruto"))

            assertTrue(history.current.isEmpty())
        }

    @Test
    fun `a refresh and a rerun for an option save nothing`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            type("naruto")
            history.clear()
            settle()

            send(SearchEvent.Refresh)
            send(SearchEvent.SetContentKind(SearchContentKind.Comics))

            assertTrue(history.current.isEmpty())
        }
}
