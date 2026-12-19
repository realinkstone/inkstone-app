@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.library.entries

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.data.library.sql.STORAGE_FAILURE
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The questions and the flows of the saved titles, and what they give when the database refuses. */
class SqlLibraryReadsTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")

    @Test
    fun `a title is saved after it is added and not after it is removed`() =
        runTest {
            withEnv {
                val seen = mutableListOf<Boolean>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.observeSaved(a).collect { seen += it } }
                runCurrent()

                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                library.remove(listOf(a))
                runCurrent()

                assertEquals(listOf(false, true, false), seen)
            }
        }

    @Test
    fun `the saved flag says nothing again for a write that leaves it as it was`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 5))
                val seen = mutableListOf<Boolean>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.observeSaved(a).collect { seen += it } }
                runCurrent()

                library.setPinned(listOf(a), true)
                marks.markRead(a, listOf("c1"))
                runCurrent()

                assertEquals(listOf(true), seen)
            }
        }

    @Test
    fun `the count follows adds and removes and stays quiet for a pin`() =
        runTest {
            withEnv {
                val seen = mutableListOf<Int>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.observeCount().collect { seen += it } }
                runCurrent()

                library.add(testNewEntry("a"))
                library.setPinned(listOf(a), true)
                library.add(testNewEntry("b"))
                library.remove(listOf(a, b))
                runCurrent()

                assertEquals(listOf(0, 1, 2, 0), seen)
            }
        }

    @Test
    fun `the saved keys are the list keys of every saved title`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one"))
                library.add(testNewEntry("series:2", sourceId = "two"))

                assertEquals(setOf("one:a", "two:series:2"), library.observeSavedKeys().first())
            }
        }

    @Test
    fun `the saved keys emit again only when the set changes`() =
        runTest {
            withEnv {
                val seen = mutableListOf<Set<String>>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.observeSavedKeys().collect { seen += it } }
                runCurrent()

                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                library.remove(listOf(a))
                runCurrent()

                assertEquals(listOf(emptySet(), setOf("ext:a"), setOf("ext:a", "ext:b"), setOf("ext:b")), seen)
            }
        }

    @Test
    fun `a pin a read mark a check and a new chapter count do not emit the saved keys`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                val seen = mutableListOf<Set<String>>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.observeSavedKeys().collect { seen += it } }
                runCurrent()

                library.setPinned(listOf(a), true)
                marks.markRead(a, listOf("c1", "c2"))
                library.markChecked(listOf(a), 55L)
                library.applyObservations(listOf(ChapterObservation(a, 12, 5L, null)), 56L)
                library.noteViewed(a, 13)
                runCurrent()

                assertEquals(listOf(setOf("ext:a")), seen)
            }
        }

    @Test
    fun `a read of a closed database gives null false zero and an empty set and logs each failure once`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                sqlite.close()

                assertNull(library.get(a))
                assertEquals(1, log.entries.size)
                assertEquals(false, library.observeSaved(a).first())
                assertEquals(2, log.entries.size)
                assertEquals(0, library.observeCount().first())
                assertEquals(3, log.entries.size)
                assertEquals(emptySet(), library.observeSavedKeys().first())
                assertEquals(4, log.entries.size)
                assertTrue(log.entries.all { it.level == LogLevel.Error })
            }
        }

    @Test
    fun `a read of a database whose table is gone gives the same answers`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                sql("DROP TABLE libraryEntryEntity")

                assertNull(library.get(a))
                assertFalse(library.observeSaved(a).first())
                assertEquals(emptySet(), library.observeSavedKeys().first())
                assertEquals(3, log.entries.size)
            }
        }

    @Test
    fun `the log names what failed and carries the detail of the database`() =
        runTest {
            withEnv {
                sql("DROP TABLE libraryEntryEntity")

                library.get(a)

                val message = log.entries.single().message
                assertTrue("saved title" in message, message)
                assertTrue("libraryEntryEntity" in message, message)
            }
        }

    @Test
    fun `a write to a closed database is a storage failure the reader can read and the log keeps the detail`() =
        runTest {
            withEnv {
                sqlite.close()

                val failure = library.add(testNewEntry("a")).error()

                assertEquals(AppError.Storage(STORAGE_FAILURE), failure)
                assertIs<AppError.Storage>(failure)
                assertEquals(1, log.entries.size)
            }
        }
}
