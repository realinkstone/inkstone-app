package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.state.ImmediateDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The agents a source declared for its image hosts, over the production schema (migration 15). */
class SqlImageAgentMemoryTest {
    private val driver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val log = InMemoryErrorLog()

    private fun memory() = SqlImageAgentMemory(database, ImmediateDispatchers, log)

    private fun rows() =
        database.sourceImageAgentEntityQueries
            .selectAll()
            .executeAsList()
            .map { Triple(it.sourceId, it.origin, it.userAgent) }

    @Test
    fun `nothing learned is no agent`() =
        runTest {
            assertNull(memory().agentFor("md", "https://uploads.example"))
        }

    @Test
    fun `a learned agent comes back and survives a restart`() =
        runTest {
            memory().learn("md", "https://uploads.example", "Plain/1.0")

            assertEquals("Plain/1.0", memory().agentFor("md", "https://uploads.example"))
            assertEquals(listOf(Triple("md", "https://uploads.example", "Plain/1.0")), rows())
        }

    @Test
    fun `an agent is kept apart by source and by host`() =
        runTest {
            val memory = memory()
            memory.learn("md", "https://uploads.example", "A/1.0")
            memory.learn("md", "https://other.example", "B/1.0")
            memory.learn("other", "https://uploads.example", "C/1.0")

            assertEquals("A/1.0", memory.agentFor("md", "https://uploads.example"))
            assertEquals("B/1.0", memory.agentFor("md", "https://other.example"))
            assertEquals("C/1.0", memory.agentFor("other", "https://uploads.example"))
            assertNull(memory.agentFor("md", "https://third.example"))
        }

    @Test
    fun `a new agent replaces the old one`() =
        runTest {
            val memory = memory()
            memory.learn("md", "https://uploads.example", "A/1.0")

            memory.learn("md", "https://uploads.example", "B/1.0")

            assertEquals("B/1.0", memory().agentFor("md", "https://uploads.example"))
            assertEquals(1, rows().size)
        }

    @Test
    fun `learning null or blank unlearns the host`() =
        runTest {
            val memory = memory()
            memory.learn("md", "https://uploads.example", "A/1.0")

            memory.learn("md", "https://uploads.example", null)

            assertNull(memory().agentFor("md", "https://uploads.example"))
            assertEquals(emptyList(), rows())
            memory.learn("md", "https://uploads.example", "A/1.0")
            memory.learn("md", "https://uploads.example", "   ")
            assertEquals(emptyList(), rows())
        }

    @Test
    fun `forgetting a source drops all its hosts and leaves the others`() =
        runTest {
            val memory = memory()
            memory.learn("md", "https://uploads.example", "A/1.0")
            memory.learn("md", "https://other.example", "B/1.0")
            memory.learn("keep", "https://uploads.example", "C/1.0")

            memory.forget("md")

            assertNull(memory().agentFor("md", "https://uploads.example"))
            assertEquals(listOf(Triple("keep", "https://uploads.example", "C/1.0")), rows())
        }

    @Test
    fun `a value is trimmed and the same one twice writes nothing new`() =
        runTest {
            val memory = memory()

            memory.learn("md", "https://uploads.example", "  Plain/1.0  ")
            memory.learn("md", "https://uploads.example", "Plain/1.0")

            assertEquals(listOf(Triple("md", "https://uploads.example", "Plain/1.0")), rows())
            assertTrue(log.entries.isEmpty())
        }
}
