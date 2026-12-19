package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Two statement texts never share a cache identifier, or the driver would run the wrong statement. */
class StatementIdsTest {
    @Test
    fun `the same text always gets the same identifier and two texts never share one`() {
        val ids = StatementIds()

        val a = ids.of("SELECT a")
        val b = ids.of("SELECT b")

        assertNotNull(a)
        assertNotNull(b)
        assertTrue(a != b)
        assertEquals(a, ids.of("SELECT a"))
        assertEquals(2, ids.size)
    }

    @Test
    fun `a full table runs a new text without an identifier and keeps the old ones`() {
        val ids = StatementIds(capacity = 2)
        val first = ids.of("one")
        ids.of("two")

        assertNull(ids.of("three"))
        assertEquals(first, ids.of("one"))
        assertEquals(2, ids.size)
    }

    @Test
    fun `texts added from many threads each get a distinct identifier`() {
        val ids = StatementIds(capacity = 10_000)
        val texts = (0 until 2_000).map { "SELECT $it" }
        val workers =
            (0 until 8).map { worker ->
                thread { texts.shuffled(kotlin.random.Random(worker)).forEach { ids.of(it) } }
            }
        workers.forEach { it.join() }

        val assigned = texts.map { ids.of(it) }
        assertEquals(texts.size, assigned.toSet().size)
        assertTrue(assigned.all { it != null })
    }

    @Test
    fun `the pages send one identifier for one text and never one for two`() =
        runTest {
            withPages {
                PagesFixture.create().save(database)
                for (key in LibrarySortKey.entries) {
                    for (scope in Narrowings.scopes) {
                        val query =
                            query(
                                scope,
                                LibraryOrder.of(
                                    moe.boundless.core.model.library.LibrarySort(
                                        key,
                                        descending =
                                            key.ordinal % 2 == 0,
                                    ),
                                    seed = 3L,
                                ),
                            )
                        val first = pages.page(query, null, 10).ok()
                        pages.page(query, first.next, 10)
                    }
                }

                val ours = driver.statements.filter { it.identifier != null && !it.sql.startsWith("EXPLAIN") }
                val byId = ours.groupBy { it.identifier }.mapValues { (_, statements) -> statements.map { it.sql }.toSet() }
                val byText = ours.groupBy { it.sql }.mapValues { (_, statements) -> statements.map { it.identifier }.toSet() }
                assertTrue(byId.values.all { it.size == 1 }, byId.filterValues { it.size > 1 }.toString())
                assertTrue(byText.values.all { it.size == 1 }, byText.filterValues { it.size > 1 }.toString())
                assertTrue(ids.size > 5)
            }
        }
}
