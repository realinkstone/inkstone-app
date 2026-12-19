package moe.boundless.data.sources.contracts

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.state.InstalledSourceStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The ordering and preservation rules of `ExtensionsStore`. Every [InstalledSourceStore] must pass it. */
abstract class InstalledSourceStoreContract {
    internal abstract fun newStore(): InstalledSourceStore

    private suspend fun InstalledSourceStore.ids(): List<String> = installed.first().map(InstalledSource::id)

    @Test
    fun `a new store lists nothing`() =
        runTest {
            assertEquals(emptyList(), newStore().ids())
        }

    @Test
    fun `a first install lands at the end of the list`() =
        runTest {
            val store = newStore()

            store.upsert(installedSource("a"), "code a")
            store.upsert(installedSource("b"), "code b")

            assertEquals(listOf("a", "b"), store.ids())
            assertEquals("code b", store.sourceCode("b"))
        }

    @Test
    fun `an id that is not installed has no source and no code`() =
        runTest {
            val store = newStore()

            assertNull(store.get("nope"))
            assertNull(store.sourceCode("nope"))
        }

    @Test
    fun `a reinstall replaces the listing and the code and keeps the readers switches`() =
        runTest {
            val store = newStore()
            store.upsert(installedSource("a"), "old code")
            store.upsert(installedSource("b"), "code b")
            store.setEnabled("a", false)
            store.setAlwaysIncognito("a", true)
            store.setAllowAllHosts("a", true)
            store.setRatingOverride("a", SourceContentRating.Mature)
            store.toggleFeedPinned("a", "popular")

            store.upsert(installedSource("a", version = "2.0.0"), "new code")

            val reinstalled = store.get("a")!!
            assertEquals("2.0.0", reinstalled.version)
            assertEquals(false, reinstalled.enabled)
            assertEquals(true, reinstalled.alwaysIncognito)
            assertEquals(true, reinstalled.allowAllHosts)
            assertEquals(SourceContentRating.Mature, reinstalled.ratingOverride)
            assertEquals(listOf("popular"), reinstalled.pinnedFeedIds)
            assertEquals("new code", store.sourceCode("a"))
            assertEquals(listOf("a", "b"), store.ids())
        }

    @Test
    fun `pinned sources list before unpinned ones`() =
        runTest {
            val store = newStore()
            store.upsert(installedSource("a"), "")
            store.upsert(installedSource("b"), "")
            store.upsert(installedSource("c"), "")

            store.setPinned("c", true)

            assertEquals(listOf("c", "a", "b"), store.ids())
        }

    @Test
    fun `an applied order lists those first and keeps the rest after`() =
        runTest {
            val store = newStore()
            store.upsert(installedSource("a"), "")
            store.upsert(installedSource("b"), "")
            store.upsert(installedSource("c"), "")

            store.setOrder(listOf("c", "a"))

            assertEquals(listOf("c", "a", "b"), store.ids())
        }

    @Test
    fun `pinning a feed puts it first and pinning it again removes it`() =
        runTest {
            val store = newStore()
            store.upsert(installedSource("a"), "")

            store.toggleFeedPinned("a", "trending")
            store.toggleFeedPinned("a", "popular")
            assertEquals(listOf("popular", "trending"), store.get("a")!!.pinnedFeedIds)

            store.toggleFeedPinned("a", "popular")
            assertEquals(listOf("trending"), store.get("a")!!.pinnedFeedIds)
        }

    @Test
    fun `delete removes the source and its code`() =
        runTest {
            val store = newStore()
            store.upsert(installedSource("a"), "code")

            store.delete("a")

            assertNull(store.get("a"))
            assertNull(store.sourceCode("a"))
            assertEquals(emptyList(), store.ids())
        }
}
