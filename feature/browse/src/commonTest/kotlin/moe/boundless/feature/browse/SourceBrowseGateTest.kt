package moe.boundless.feature.browse

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The content rules applied to every title of the grid (design section 7). */
class SourceBrowseGateTest {
    private val signedIn = ContentRules(signedIn = true)

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

    private fun mixed() =
        listOf(
            listOf(
                testManga("plain"),
                testManga("unknown", contentRating = ContentRating.Unknown),
                testManga("mature", contentRating = ContentRating.Mature),
                testManga("restricted", contentRating = ContentRating.Restricted),
            ),
        )

    @Test
    fun `signed out the grid follows the saved actions and blurs a mature title`() =
        runBrowseTest(pages = mixed()) {
            assertEquals(listOf("plain", "unknown", "mature"), shownIds)
            assertEquals(listOf(false, false, true), state.items.map { it.coverBlurred })
        }

    @Test
    fun `with mature set to hide the grid shows titles with no rating or an unknown one`() =
        runBrowseTest(pages = mixed(), rules = hideMature) {
            assertEquals(listOf("plain", "unknown"), shownIds)
            assertTrue(state.items.none { it.coverBlurred })
        }

    @Test
    fun `signed in a mature title is shown blurred`() =
        runBrowseTest(pages = mixed(), rules = signedIn) {
            assertEquals(listOf("plain", "unknown", "mature"), shownIds)
            assertEquals(listOf(false, false, true), state.items.map { it.coverBlurred })
            assertEquals(ContentRating.Mature, state.items.last().rating)
        }

    @Test
    fun `a restricted title follows the saved action once restricted content is unlocked`() =
        runBrowseTest(pages = mixed()) {
            content.unlockEverything(ContentSettings(restrictedAction = ContentAction.Blur))
            settle()

            assertEquals(listOf("plain", "unknown", "mature", "restricted"), shownIds)
            assertEquals(listOf(false, false, true, true), state.items.map { it.coverBlurred })
        }

    @Test
    fun `the saved action for an unknown rating hides those titles`() =
        runBrowseTest(pages = mixed(), rules = ContentRules(ContentSettings(unknownAction = ContentAction.Hide), signedIn = true)) {
            assertEquals(listOf("plain", "mature"), shownIds)
        }

    @Test
    fun `a hidden title is dropped and counted as seen`() =
        runBrowseTest(
            pages =
                listOf(
                    listOf(testManga("hidden", contentRating = ContentRating.Restricted), testManga("a")),
                    listOf(testManga("hidden", contentRating = ContentRating.Restricted), testManga("b")),
                ),
        ) {
            send(SourceBrowseEvent.LoadMore)
            assertEquals(listOf("a", "b"), shownIds)

            content.unlockEverything(ContentSettings(restrictedAction = ContentAction.Show))
            settle()

            assertEquals(listOf("hidden", "a", "b"), shownIds)
        }

    @Test
    fun `revealing a cover shows it and it stays shown over later pages and restarts`() =
        runBrowseTest(
            rules = signedIn,
            pages =
                listOf(
                    listOf(testManga("m1", contentRating = ContentRating.Mature), testManga("m2", contentRating = ContentRating.Mature)),
                    listOf(testManga("m3", contentRating = ContentRating.Mature)),
                ),
        ) {
            assertEquals(listOf(true, true), state.items.map { it.coverBlurred })

            send(SourceBrowseEvent.RevealCover("m1"))

            assertEquals(listOf(false, true), state.items.map { it.coverBlurred })

            send(SourceBrowseEvent.LoadMore)
            assertEquals(listOf(false, true, true), state.items.map { it.coverBlurred })

            send(SourceBrowseEvent.Search("again"))
            assertEquals(listOf(false, true), state.items.map { it.coverBlurred })
        }

    @Test
    fun `a revealed cover stays shown when the rules are applied again`() =
        runBrowseTest(pages = mixed(), rules = signedIn) {
            send(SourceBrowseEvent.RevealCover("mature"))

            content.set(ContentRules(ContentSettings(unknownAction = ContentAction.Blur), signedIn = true))
            settle()

            val byId = state.items.associateBy { it.mangaId }
            assertEquals(false, byId.getValue("mature").coverBlurred)
            assertEquals(true, byId.getValue("unknown").coverBlurred)
        }

    @Test
    fun `revealing a cover that is not blurred or not in the grid changes nothing`() =
        runBrowseTest(pages = mixed(), rules = signedIn) {
            val before = state

            send(SourceBrowseEvent.RevealCover("plain"))
            send(SourceBrowseEvent.RevealCover("restricted"))
            send(SourceBrowseEvent.RevealCover("nothing"))

            assertSame(before, state)
        }

    @Test
    fun `a blurred cover cannot be opened until it is revealed`() =
        runBrowseTest(pages = mixed(), rules = signedIn) {
            send(SourceBrowseEvent.OpenTitle("mature"))
            assertNull(state.navRequest)

            send(SourceBrowseEvent.RevealCover("mature"))
            send(SourceBrowseEvent.OpenTitle("mature"))

            assertEquals("mature", (state.navRequest?.destination as SourceBrowseDestination.OpenSeries).series.mangaId)
        }

    @Test
    fun `a hidden title cannot be opened`() =
        runBrowseTest(pages = mixed()) {
            send(SourceBrowseEvent.OpenTitle("restricted"))

            assertNull(state.navRequest)
        }

    @Test
    fun `a rule change shows the titles it now allows without a request and keeps the feed order`() =
        runBrowseTest(pages = mixed(), rules = hideMature) {
            val searchesBefore = client.searches.size

            content.set(signedIn)
            settle()

            assertEquals(listOf("plain", "unknown", "mature"), shownIds)
            assertEquals(searchesBefore, client.searches.size)
            assertEquals(true, state.items.last().coverBlurred)
        }

    @Test
    fun `a rule change hides the titles it now forbids`() =
        runBrowseTest(pages = mixed(), rules = signedIn) {
            content.set(hideMature)
            settle()

            assertEquals(listOf("plain", "unknown"), shownIds)
        }

    @Test
    fun `a rule change that decides nothing differently keeps the very same cards`() =
        runBrowseTest(pages = mixed()) {
            val before = state

            content.set(ContentRules(ContentSettings(showAdultSources = true)))
            settle()

            assertSame(before.items, state.items)
        }

    @Test
    fun `a rule change that leaves nothing to show goes on loading with a clean count`() =
        runBrowseTest(pages = pagesOf(10, rating = ContentRating.Mature), rules = signedIn) {
            assertEquals(20, state.items.size)
            assertEquals(1, client.searches.size)

            content.set(hideMature)
            settle()

            assertTrue(state.items.isEmpty())
            assertEquals(4, client.searches.size)
            assertTrue(state.paging.autoFillStopped)
            assertEquals(EmptyReason.AllHidden, state.emptyReason)

            content.set(signedIn)
            settle()

            assertEquals(80, state.items.size)
            assertFalse(state.paging.autoFillStopped)
            assertNull(state.emptyReason)
        }

    @Test
    fun `a rule change that still shows nothing lifts the stop for hidden pages`() =
        runBrowseTest(pages = pagesOf(20, rating = ContentRating.Mature), rules = hideMature) {
            assertEquals(3, client.searches.size)
            assertTrue(state.paging.autoFillStopped)

            content.set(ContentRules(ContentSettings(unknownAction = ContentAction.Hide, matureAction = ContentAction.Hide)))
            settle()

            assertEquals(6, client.searches.size)
            assertTrue(state.paging.autoFillStopped)
            assertTrue(state.items.isEmpty())
        }

    @Test
    fun `a rule change does not start a second page while one is in flight`() =
        runBrowseTest(pages = pagesOf(10, rating = ContentRating.Mature), rules = signedIn) {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)
            viewModel.onEvent(SourceBrowseEvent.LoadMore)
            settle()
            assertEquals(2, client.searches.size)

            content.set(hideMature)
            settle()
            assertEquals(2, client.searches.size)

            gate.complete(Unit)
            settle()

            assertTrue(state.items.isEmpty())
            assertTrue(client.searches.size <= 5)
        }

    @Test
    fun `a page that lands after a rule change is shown by the new rules`() =
        runBrowseTest(
            pages =
                listOf(
                    listOf(testManga("a1"), testManga("m1", contentRating = ContentRating.Mature)),
                    listOf(testManga("a2"), testManga("m2", contentRating = ContentRating.Mature)),
                ),
            rules = hideMature,
        ) {
            assertEquals(listOf("a1"), shownIds)
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)
            viewModel.onEvent(SourceBrowseEvent.LoadMore)
            settle()

            content.set(signedIn)
            settle()
            assertEquals(listOf("a1", "m1"), shownIds)

            gate.complete(Unit)
            settle()

            assertEquals(listOf("a1", "m1", "a2", "m2"), shownIds)
            assertEquals(listOf(false, true, false, true), state.items.map { it.coverBlurred })
        }

    @Test
    fun `a source override raises the floor of every title it lists`() =
        runBrowseTest(
            sources =
                listOf(
                    testInstalled(
                        id = SOURCE_ID,
                        ratingOverride = SourceContentRating.Mature,
                    ),
                ),
            rules = signedIn,
        ) {
            assertEquals(20, state.items.size)
            assertTrue(state.items.all { it.coverBlurred })
        }

    @Test
    fun `a source override hides every title while mature is set to hide`() =
        runBrowseTest(
            sources =
                listOf(
                    testInstalled(
                        id = SOURCE_ID,
                        ratingOverride = SourceContentRating.Mature,
                    ),
                ),
            pages = pagesOf(2),
            rules = hideMature,
        ) {
            assertTrue(state.items.isEmpty())
            assertEquals(EmptyReason.AllHidden, state.emptyReason)
        }
}
