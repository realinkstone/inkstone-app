package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Saving, finding, removing and pinning titles over the production schema. Ports of the add, remove and pin cases of the Dart store. */
class SqlLibraryRepositoryTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")

    @Test
    fun `adding a title stores it with the time of the save and a lower case sort key`() =
        runTest {
            withEnv(startAt = 4_000L) {
                val saved = library.add(testNewEntry("a", title = "Solo LEVELING", known = 40)).value()

                assertEquals(4_000L, saved.addedAtEpochMillis)
                assertEquals(4_000L, saved.updatedAtEpochMillis)
                assertEquals("solo leveling", row(a).titleKey)
                assertEquals("Solo LEVELING", saved.title)
                assertEquals(40, saved.knownChapterCount)
                assertEquals(0, saved.newChapterCount)
                assertEquals(false, saved.pinned)
                assertEquals(saved, library.get(a))
            }
        }

    @Test
    fun `adding a title twice keeps the first one and changes nothing`() =
        runTest {
            withEnv(startAt = 4_000L) {
                val shelf = shelves.create("Action").value()
                val first = library.add(testNewEntry("a", title = "First", categoryIds = setOf(shelf.id))).value()
                clock.advanceTo(9_000L)
                val other = shelves.create("Drama").value()

                val second = library.add(testNewEntry("a", title = "Second", categoryIds = setOf(other.id))).value()

                assertEquals(first, second)
                assertEquals(first, library.get(a))
                assertEquals(1L, entryQueries.countAll().executeAsOne())
                assertEquals(setOf(shelf.id), memberQueries.selectCategoryIdsFor("ext", "a").executeAsList().toSet())
            }
        }

    @Test
    fun `adding a title files it on the shelves that exist and skips the ones that do not`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()

                val saved = library.add(testNewEntry("a", categoryIds = setOf(shelf.id, "gone"))).value()

                assertEquals(setOf(shelf.id), saved.categoryIds)
                assertEquals(setOf(shelf.id), library.get(a)?.categoryIds)
                val member = memberQueries.selectOrderedKeys(shelf.id).executeAsOne()
                assertNull(member.position)
            }
        }

    @Test
    fun `a title read before it was saved shows its progress at once`() =
        runTest {
            withEnv {
                marks.markRead(a, listOf("c1", "c2"))
                db.opened(a, "c3", number = 3.0, at = 700L, progress = 0.5)

                library.add(testNewEntry("a", known = 10))

                val stored = row(a)
                assertEquals(2L, stored.readCount)
                assertEquals(8L, stored.unreadCount)
                assertEquals(700L, stored.lastReadAtEpochMillis)
                assertEquals(250L, stored.progressPermille)
            }
        }

    @Test
    fun `a title saved without a total has no unread count and no progress`() =
        runTest {
            withEnv {
                marks.markRead(a, listOf("c1"))

                library.add(testNewEntry("a", known = null))

                val stored = row(a)
                assertEquals(1L, stored.readCount)
                assertEquals(0L, stored.unreadCount)
                assertNull(stored.progressPermille)
                assertNull(library.get(a)?.knownChapterCount)
            }
        }

    @Test
    fun `a title that is not saved is not found`() =
        runTest {
            withEnv {
                assertNull(library.get(a))
                assertTrue(log.entries.isEmpty())
            }
        }

    @Test
    fun `finding a title carries the ids of its shelves`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a", categoryIds = setOf(one.id, two.id)))

                assertEquals(setOf(one.id, two.id), library.get(a)?.categoryIds)
            }
        }

    @Test
    fun `removing a title deletes its shelves and its release estimate and counts it`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b", categoryIds = setOf(shelf.id)))
                estimateQueries.upsert("ext", "a", 86_400_000L, 5_000L, 6L, "High", 0L, 0L)
                estimateQueries.upsert("ext", "b", 86_400_000L, 5_000L, 6L, "High", 0L, 0L)

                val removed = library.remove(listOf(a)).value()

                assertEquals(1, removed)
                assertNull(library.get(a))
                assertNotNull(library.get(b))
                assertTrue(memberQueries.selectCategoryIdsFor("ext", "a").executeAsList().isEmpty())
                assertNull(estimateQueries.selectForSeries("ext", "a").executeAsOneOrNull())
                assertNotNull(estimateQueries.selectForSeries("ext", "b").executeAsOneOrNull())
                assertEquals(1L, memberQueries.selectCounts().executeAsOne().titleCount)
            }
        }

    @Test
    fun `removing counts only the titles that were saved and each one once`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))

                assertEquals(1, library.remove(listOf(a, a, b)).value())
                assertEquals(0, library.remove(listOf(a)).value())
                assertEquals(0, library.remove(emptyList()).value())
            }
        }

    @Test
    fun `removing a title leaves its read marks and its history`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                marks.markRead(a, listOf("c1", "c2"))
                db.opened(a, "c2", number = 2.0, at = 500L)

                library.remove(listOf(a))

                assertEquals(
                    2L,
                    db.database.readChapterEntityQueries
                        .countForSeries("ext", "a")
                        .executeAsOne(),
                )
                assertEquals(
                    1L,
                    db.database.readingHistoryEntityQueries
                        .countAll()
                        .executeAsOne(),
                )
            }
        }

    @Test
    fun `saving a title again after removing it starts from the marks that stayed`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                marks.markRead(a, listOf("c1", "c2", "c3"))
                library.remove(listOf(a))

                library.add(testNewEntry("a", known = 10))

                val stored = row(a)
                assertEquals(3L, stored.readCount)
                assertEquals(7L, stored.unreadCount)
            }
        }

    @Test
    fun `pinning does not move the updated time`() =
        runTest {
            withEnv(startAt = 100L) {
                library.add(testNewEntry("a"))
                clock.advanceTo(900L)

                assertEquals(1, library.setPinned(listOf(a), true).value())

                assertEquals(true, library.get(a)?.pinned)
                assertEquals(100L, library.get(a)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `pinning counts only the titles whose pin changes`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                library.setPinned(listOf(a), true)

                assertEquals(1, library.setPinned(listOf(a, b, SeriesRef("ext", "never")), true).value())
                assertEquals(0, library.setPinned(listOf(a, b), true).value())
                assertEquals(2, library.setPinned(listOf(a, b, a), false).value())
                assertEquals(false, library.get(b)?.pinned)
            }
        }
}
