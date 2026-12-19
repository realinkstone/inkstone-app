package moe.boundless.data.library.entries

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.migration.TitleMove
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The copies other sources hold of a saved title: binding, unbinding, the match for the duplicate guard, and how they follow the title. */
class SqlLinkedSourcesTest {
    private val owner = SeriesRef("one", "a")
    private val copy = LinkedSource(SeriesRef("two", "b"), "Two")
    private val third = LinkedSource(SeriesRef("three", "c"), "Three")

    @Test
    fun `a link is added to a saved title and read back in the order made`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one")).value()

                assertTrue(linked.add(owner, copy).value())
                assertTrue(linked.add(owner, third).value())

                assertEquals(listOf(copy, third), linked.observe(owner).first())
            }
        }

    @Test
    fun `a link to a title that is not saved, to itself or one that is there changes nothing`() =
        runTest {
            withEnv {
                assertFalse(linked.add(owner, copy).value())
                library.add(testNewEntry("a", sourceId = "one")).value()

                assertFalse(linked.add(owner, LinkedSource(owner, "One")).value())
                assertTrue(linked.add(owner, copy).value())
                assertFalse(linked.add(owner, copy.copy(sourceLabel = "Renamed")).value())

                assertEquals(listOf(copy), linked.observe(owner).first())
            }
        }

    @Test
    fun `a link is removed on its own and nothing else is touched`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one")).value()
                linked.add(owner, copy).value()
                linked.add(owner, third).value()

                assertTrue(linked.remove(owner, copy.series).value())
                assertFalse(linked.remove(owner, copy.series).value())

                assertEquals(listOf(third), linked.observe(owner).first())
                assertNotNull(library.get(owner))
            }
        }

    @Test
    fun `removing the title removes its links`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one")).value()
                linked.add(owner, copy).value()

                library.remove(listOf(owner)).value()

                assertTrue(linked.all().value().isEmpty())
            }
        }

    @Test
    fun `the match is a saved title with the same words from another source`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "  Solo   Leveling ")).value()

                val found = linked.matchFromOtherSource("solo leveling", "two").value()

                assertEquals(owner, assertNotNull(found).owner)
                assertNull(linked.matchFromOtherSource("Solo Leveling", "one").value())
                assertNull(linked.matchFromOtherSource("Solo Leveling Ragnarok", "two").value())
                assertNull(linked.matchFromOtherSource("   ", "two").value())
            }
        }

    @Test
    fun `a linked copy finds the title that owns it`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                linked.add(owner, copy).value()

                val fromCopy = linked.observeBinding(copy.series).first()
                val fromOwner = linked.observeBinding(owner).first()

                assertEquals(owner, linked.ownerOf(copy.series))
                assertEquals(owner, assertNotNull(fromCopy).owner)
                assertEquals(listOf(copy), fromCopy.linked)
                assertEquals(fromOwner, fromCopy)
                assertNull(linked.observeBinding(SeriesRef("nine", "z")).first())
            }
        }

    @Test
    fun `a migrated title keeps its links except the one that became the title`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                linked.add(owner, copy).value()
                linked.add(owner, third).value()
                val migration = SqlLibraryMigration(db.database, dispatchers, log, clock)

                migration
                    .move(
                        TitleMove(owner, copy.series, "Two", "Solo Leveling", null, null, emptyList(), null, null, null, null),
                    ).value()

                assertTrue(linked.observe(owner).first().isEmpty())
                assertEquals(listOf(third), linked.observe(copy.series).first())
            }
        }
}
