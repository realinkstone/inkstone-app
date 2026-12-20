@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A reader who is signed in, so mature titles are not hidden by the floor and the saved actions decide. */
private val signedIn = ContentRules(ContentSettings(), signedIn = true)

class SearchViewModelRulesTest {
    @Test
    fun `a title the rules hide is dropped from the section`() =
        runSearchTab(rules = signedIn.copy(settings = ContentSettings(matureAction = ContentAction.Hide))) {
            answer("a", manga("1", "Ode Plain"), manga("2", "Ode Mature", rating = ContentRating.Mature))

            submit("ode")

            assertEquals(listOf("Ode Plain"), cards("a"))
            assertEquals(1, state.sections.single().resultCount)
        }

    @Test
    fun `a restricted title is hidden until restricted content is unlocked`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("1", "Ode Plain"), manga("2", "Ode Restricted", rating = ContentRating.Restricted))

            submit("ode")
            assertEquals(listOf("Ode Plain"), cards("a"))

            content.unlockEverything(ContentSettings(restrictedAction = ContentAction.Show))
            settle()
            assertEquals(listOf("Ode Plain", "Ode Restricted"), cards("a"))
        }

    @Test
    fun `a mature title is blurred and its cover is shown after RevealCover`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("1", "Ode Plain"), manga("2", "Ode Mature", rating = ContentRating.Mature))

            submit("ode")
            val blurred = {
                state.sections
                    .single()
                    .results
                    .associate { it.mangaId to it.coverBlurred }
            }
            assertEquals(mapOf("1" to false, "2" to true), blurred())

            send(SearchEvent.RevealCover("a", "2"))

            assertEquals(mapOf("1" to false, "2" to false), blurred())
        }

    @Test
    fun `a reveal lasts for the screen and survives another search`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("2", "Ode Mature", rating = ContentRating.Mature))
            submit("ode")
            send(SearchEvent.RevealCover("a", "2"))

            send(SearchEvent.Refresh)

            assertFalse(
                state.sections
                    .single()
                    .results
                    .single()
                    .coverBlurred,
            )
        }

    @Test
    fun `a reveal of a title that is not blurred or not there changes nothing`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("1", "Ode Plain"), manga("2", "Ode Mature", rating = ContentRating.Mature))
            submit("ode")
            val states = recordStates()
            val before = states.size

            send(SearchEvent.RevealCover("a", "1"))
            send(SearchEvent.RevealCover("a", "nope"))
            send(SearchEvent.RevealCover("zzz", "2"))

            assertEquals(before, states.size)
        }

    @Test
    fun `a reveal changes only the one title`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("1", "Ode One", rating = ContentRating.Mature), manga("2", "Ode Two", rating = ContentRating.Mature))
            submit("ode")

            send(SearchEvent.RevealCover("a", "1"))

            assertEquals(
                listOf(false, true),
                state.sections
                    .single()
                    .results
                    .map { it.coverBlurred },
            )
        }

    @Test
    fun `the rules apply to the titles on screen when they change`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("1", "Ode Plain"), manga("2", "Ode Mature", rating = ContentRating.Mature))
            answer("b", manga("3", "Ode Only Mature", rating = ContentRating.Mature))
            submit("ode")
            assertEquals(listOf("a", "b"), sectionIds)

            content.set(ContentRules(ContentSettings(matureAction = ContentAction.Hide), signedIn = true))
            settle()
            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf("Ode Plain"), cards("a"))

            content.set(signedIn)
            settle()
            assertEquals(listOf("a", "b"), sectionIds)
            assertEquals(
                listOf(false, true),
                state.sections
                    .first()
                    .results
                    .map { it.coverBlurred },
            )
        }

    @Test
    fun `a change of the rules that decides nothing differently redraws no section`() =
        runSearchTab(rules = signedIn) {
            answer("a", manga("1", "Ode Plain"), manga("2", "Ode Mature", rating = ContentRating.Mature))
            submit("ode")
            val before = state.sections.single()

            content.set(signedIn.copy(settings = ContentSettings(showAdultSources = true)))
            settle()

            assertTrue(before === state.sections.single())
        }

    @Test
    fun `a rating override on a source raises the floor of all its titles`() =
        runSearchTab(
            sources = listOf(testInstalled(id = "a", ratingOverride = SourceContentRating.Mature), testInstalled(id = "b")),
            rules = signedIn,
        ) {
            answer("a", manga("1", "Ode Unrated"))
            answer("b", manga("2", "Ode Unrated"))

            submit("ode")

            assertEquals(
                listOf(true),
                state.sections
                    .first { it.sourceId == "a" }
                    .results
                    .map { it.coverBlurred },
            )
            assertEquals(
                listOf(false),
                state.sections
                    .first { it.sourceId == "b" }
                    .results
                    .map { it.coverBlurred },
            )
        }

    @Test
    fun `a source whose titles are all hidden is listed as having no results`() =
        runSearchTab(rules = signedIn.copy(settings = ContentSettings(matureAction = ContentAction.Hide))) {
            answer("a", manga("1", "Ode Plain"))
            answer("b", manga("2", "Ode Mature", rating = ContentRating.Mature))

            submit("ode")
            assertEquals(listOf("a"), sectionIds)

            send(SearchEvent.SetHideEmptySources(false))
            assertEquals(listOf("a", "b", "c"), sectionIds)
            assertTrue(
                state.sections
                    .first { it.sourceId == "b" }
                    .results
                    .isEmpty(),
            )
        }

    @Test
    fun `a search whose titles are all hidden still counts as having found something`() =
        runSearchTab(rules = signedIn.copy(settings = ContentSettings(matureAction = ContentAction.Hide))) {
            answer("a", manga("1", "Ode Mature", rating = ContentRating.Mature))

            type("ode")

            assertEquals(SearchEmptyReason.NoResults, state.emptyReason)
            assertEquals(listOf("ode"), history.current)
        }

    @Test
    fun `no title is opened for a hidden one`() =
        runSearchTab(rules = signedIn.copy(settings = ContentSettings(matureAction = ContentAction.Hide))) {
            answer("a", manga("2", "Ode Mature", rating = ContentRating.Mature))
            submit("ode")

            send(SearchEvent.OpenTitle("a", "2"))

            assertNull(state.navRequest)
        }
}
