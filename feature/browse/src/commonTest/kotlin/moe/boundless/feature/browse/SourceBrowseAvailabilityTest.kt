package moe.boundless.feature.browse

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceBrowseAvailabilityTest {
    // Inkstone opens restricted content by default, so the lock is only built on purpose here.
    private val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))

    @Test
    fun `a restricted source is ready by default`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted))) {
            assertEquals(BrowseAvailability.Ready, state.availability)
            assertEquals(false, state.source?.locked)
            assertEquals(1, client.searches.size)
        }

    @Test
    fun `the screen waits in loading until the installed list is read`() =
        runBrowseTest(settle = false) {
            assertEquals(BrowseAvailability.Loading, state.availability)
            assertTrue(client.searches.isEmpty())
            assertTrue(runtime.requested.isEmpty())

            settle()

            assertEquals(BrowseAvailability.Ready, state.availability)
        }

    @Test
    fun `an installed source is ready and asks its first page`() =
        runBrowseTest {
            assertEquals(BrowseAvailability.Ready, state.availability)
            assertEquals(1, client.searches.size)
            assertNull(client.searches.single().metadata)
            assertEquals(20, state.items.size)
        }

    @Test
    fun `the screen carries the tile of its source`() =
        runBrowseTest(
            sources =
                listOf(
                    testInstalled(id = SOURCE_ID, name = "Ext Scans", medium = SourceMedium.Novel, pinned = true)
                        .copy(language = "ja", iconUrl = "https://cdn.example.com/ext.png"),
                ),
        ) {
            assertEquals(
                BrowseSourceItem(
                    id = SOURCE_ID,
                    name = "Ext Scans",
                    language = "ja",
                    medium = SourceMedium.Novel,
                    rating = SourceContentRating.Safe,
                    icon = ImageRef(url = "https://cdn.example.com/ext.png", sourceId = SOURCE_ID),
                    pinned = true,
                    locked = false,
                ),
                state.source,
            )
        }

    @Test
    fun `a source that is not installed sends no request`() =
        runBrowseTest(sources = emptyList()) {
            assertEquals(BrowseAvailability.NotInstalled, state.availability)
            assertNull(state.source)
            assertTrue(client.searches.isEmpty())
            assertTrue(runtime.requested.isEmpty())
            assertTrue(state.items.isEmpty())
        }

    @Test
    fun `a disabled source sends no request`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, enabled = false))) {
            assertEquals(BrowseAvailability.Disabled, state.availability)
            assertEquals(SOURCE_ID, state.source?.id)
            assertTrue(client.searches.isEmpty())
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a restricted source is locked and sends no request`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)), rules = locked) {
            assertEquals(BrowseAvailability.Locked, state.availability)
            assertEquals(true, state.source?.locked)
            assertTrue(client.searches.isEmpty())
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a source the reader raised to restricted is locked`() =
        runBrowseTest(
            sources = listOf(testInstalled(id = SOURCE_ID, ratingOverride = SourceContentRating.Restricted)),
            rules = locked,
        ) {
            assertEquals(BrowseAvailability.Locked, state.availability)
            assertTrue(client.searches.isEmpty())
        }

    @Test
    fun `a lower override does not open a restricted source`() =
        runBrowseTest(
            sources =
                listOf(
                    testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted, ratingOverride = SourceContentRating.Safe),
                ),
            rules = locked,
        ) {
            assertEquals(BrowseAvailability.Locked, state.availability)
            assertTrue(client.searches.isEmpty())
        }

    @Test
    fun `a restricted source opens once restricted content is unlocked`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)), rules = locked) {
            assertEquals(BrowseAvailability.Locked, state.availability)

            content.unlockEverything()
            settle()

            assertEquals(BrowseAvailability.Ready, state.availability)
            assertEquals(false, state.source?.locked)
            assertEquals(1, client.searches.size)
        }

    @Test
    fun `a disabled source is reported as disabled before it is reported as locked`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, enabled = false, rating = SourceContentRating.Restricted))) {
            assertEquals(BrowseAvailability.Disabled, state.availability)
        }

    @Test
    fun `events on a screen that cannot be browsed send no request`() {
        val unavailable =
            listOf(
                emptyList(),
                listOf(testInstalled(id = SOURCE_ID, enabled = false)),
                listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)),
            )
        for (sources in unavailable) {
            runBrowseTest(sources = sources, feeds = emptyList(), rules = locked) {
                val events =
                    listOf(
                        SourceBrowseEvent.Search("one piece"),
                        SourceBrowseEvent.LoadMore,
                        SourceBrowseEvent.ContinueLoading,
                        SourceBrowseEvent.Refresh,
                        SourceBrowseEvent.SelectFeed("popular"),
                        SourceBrowseEvent.SelectMedium(SourceMedium.Novel),
                        SourceBrowseEvent.LoadTags,
                        SourceBrowseEvent.ToggleTag("action"),
                        SourceBrowseEvent.ClearTags,
                        SourceBrowseEvent.OpenTitle("p0i0"),
                    )
                for (event in events) send(event)

                assertTrue(client.searches.isEmpty())
                assertEquals(0, client.tagCalls)
                assertEquals(0, cache.invalidations)
                assertTrue(runtime.requested.isEmpty())
                assertNull(state.navRequest)
                assertEquals("", state.query)
            }
        }
    }

    @Test
    fun `uninstalling the source cancels the page in flight and clears the grid`() =
        runBrowseTest {
            val gate = CompletableDeferred<Unit>()
            assertEquals(20, state.items.size)
            client.holdSearchesUntil(gate)
            send(SourceBrowseEvent.LoadMore)
            assertTrue(state.paging.isLoading)

            installed.remove(SOURCE_ID)
            settle()

            assertEquals(BrowseAvailability.NotInstalled, state.availability)
            assertTrue(state.items.isEmpty())
            assertFalse(state.paging.isLoading)
            assertNull(state.emptyReason)

            gate.complete(Unit)
            settle()

            assertTrue(state.items.isEmpty())
            assertEquals(2, client.searches.size)
        }

    @Test
    fun `installing the source again starts at the first page`() =
        runBrowseTest {
            send(SourceBrowseEvent.LoadMore)
            assertEquals(40, state.items.size)
            installed.remove(SOURCE_ID)
            settle()
            val searchesBefore = client.searches.size

            installed.add(testInstalled(id = SOURCE_ID))
            settle()

            assertEquals(BrowseAvailability.Ready, state.availability)
            assertEquals(searchesBefore + 1, client.searches.size)
            assertNull(client.searches.last().metadata)
            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)
        }

    @Test
    fun `switching the source off clears the grid and switching it on starts again`() =
        runBrowseTest {
            installed.setEnabled(SOURCE_ID, false)
            settle()

            assertEquals(BrowseAvailability.Disabled, state.availability)
            assertTrue(state.items.isEmpty())
            val searchesBefore = client.searches.size

            installed.setEnabled(SOURCE_ID, true)
            settle()

            assertEquals(BrowseAvailability.Ready, state.availability)
            assertEquals(searchesBefore + 1, client.searches.size)
            assertEquals(20, state.items.size)
        }

    @Test
    fun `a rule that locks the source closes the screen and unlocking starts at the first page`() =
        runBrowseTest(
            sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)),
            rules = ContentRules(settings = ContentSettings(unrestrictedUnlocked = true), signedIn = true),
        ) {
            assertEquals(BrowseAvailability.Ready, state.availability)
            val searchesBefore = client.searches.size

            content.set(locked)
            settle()

            assertEquals(BrowseAvailability.Locked, state.availability)
            assertTrue(state.items.isEmpty())
            assertEquals(searchesBefore, client.searches.size)

            content.unlockEverything()
            settle()

            assertEquals(BrowseAvailability.Ready, state.availability)
            assertEquals(searchesBefore + 1, client.searches.size)
            assertNull(client.searches.last().metadata)
        }

    @Test
    fun `leaving a screen in flight ends its page and starts nothing`() =
        runBrowseTest {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)
            send(SourceBrowseEvent.LoadMore)
            assertTrue(state.paging.isLoading)

            leave()
            gate.complete(Unit)
            settle()

            assertEquals(2, client.searches.size)
            assertEquals(20, state.items.size)
        }
}
