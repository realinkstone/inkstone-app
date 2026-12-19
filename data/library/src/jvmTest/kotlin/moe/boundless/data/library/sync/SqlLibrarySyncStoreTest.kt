package moe.boundless.data.library.sync

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.entries.withEnv
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals

/** Removals leave a tombstone for account sync, and a newer cloud row reaches a title that is saved here. */
class SqlLibrarySyncStoreTest {
    private val a = SeriesRef("ext", "a")

    @Test
    fun `removing a title leaves a tombstone with the time of the removal`() =
        runTest {
            withEnv(startAt = 5_000L) {
                library.add(testNewEntry(mangaId = "a"))
                library.add(testNewEntry(mangaId = "b"))
                library.remove(listOf(a))

                val store = SqlLibrarySyncStore(db.database, dispatchers, log)
                val tombs = (store.tombstones() as Outcome.Success).value

                assertEquals(listOf(LibraryTombstone(a, 5_000L)), tombs)
            }
        }

    @Test
    fun `a newer cloud row updates a saved title and keeps its device fields, an older one changes nothing`() =
        runTest {
            withEnv(startAt = 1_000L) {
                library.add(testNewEntry(mangaId = "a", title = "Old", known = 5))
                library.setPinned(listOf(a), true)
                val store = SqlLibrarySyncStore(db.database, dispatchers, log)
                val saved = library.get(a)!!

                val older = saved.copy(title = "Older", updatedAtEpochMillis = saved.updatedAtEpochMillis - 1)
                assertEquals(0, (store.applyCloudUpdates(listOf(older)) as Outcome.Success).value)
                assertEquals("Old", library.get(a)!!.title)

                val newer = saved.copy(title = "New", status = "Completed", genres = listOf("Action"), updatedAtEpochMillis = 9_000L)
                assertEquals(1, (store.applyCloudUpdates(listOf(newer)) as Outcome.Success).value)

                val after = library.get(a)!!
                assertEquals("New", after.title)
                assertEquals("Completed", after.status)
                assertEquals(listOf("Action"), after.genres)
                assertEquals(9_000L, after.updatedAtEpochMillis)
                assertEquals(true, after.pinned)
                assertEquals(5, after.knownChapterCount)
                assertEquals("new", row(a).titleKey)
            }
        }

    @Test
    fun `a newer cloud row without a cover or with the same one keeps the cover and its headers here`() =
        runTest {
            withEnv(startAt = 1_000L) {
                val headers = mapOf("Referer" to "https://ref.example.com", "Cookie" to "pass=1")
                library.add(testNewEntry(mangaId = "a").copy(imageHeaders = headers))
                val store = SqlLibrarySyncStore(db.database, dispatchers, log)
                val saved = library.get(a)!!

                store.applyCloudUpdates(listOf(saved.copy(coverUrl = null, imageHeaders = emptyMap(), updatedAtEpochMillis = 5_000L)))
                assertEquals("https://cdn.example.com/a.jpg", library.get(a)!!.coverUrl)
                assertEquals(headers, library.get(a)!!.imageHeaders)

                val referer = mapOf("Referer" to "https://ref.example.com")
                store.applyCloudUpdates(listOf(saved.copy(imageHeaders = referer, updatedAtEpochMillis = 6_000L)))
                assertEquals(headers, library.get(a)!!.imageHeaders)

                val moved = saved.copy(coverUrl = "https://cdn.example.com/b.jpg", imageHeaders = referer, updatedAtEpochMillis = 7_000L)
                store.applyCloudUpdates(listOf(moved))
                assertEquals("https://cdn.example.com/b.jpg", library.get(a)!!.coverUrl)
                assertEquals(referer, library.get(a)!!.imageHeaders)
            }
        }
}
