package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Two callers asking for the same title at once share one call to the source. */
@OptIn(ExperimentalCoroutinesApi::class)
class InstalledSourceClientFlightTest {
    private val list = """[{"id":"c1","name":"One","number":1}]"""

    @Test
    fun `two callers of the chapters of one title share one call`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h =
                ClientHarness(this, respond = { _, _ ->
                    gate.await()
                    resolved(list)
                })

            val first = async { h.client.chapters("m1") }
            val second = async { h.client.chapters("m1") }
            runCurrent()
            gate.complete(Unit)

            assertEquals(listOf("c1"), first.await().value().map { it.id })
            assertEquals(listOf("c1"), second.await().value().map { it.id })
            assertEquals(1, h.methodsCalled.count { it == "getChapters" })
        }

    @Test
    fun `another title or a call after the first one ended asks again`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(list) })

            h.client.chapters("m1").value()
            h.client.chapters("m1").value()
            h.client.chapters("m2").value()

            assertEquals(3, h.methodsCalled.count { it == "getChapters" })
        }

    @Test
    fun `a caller that goes away does not cancel the call the other one waits on`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h =
                ClientHarness(this, respond = { _, _ ->
                    gate.await()
                    resolved(list)
                })
            val first = async { h.client.chapters("m1") }
            val second = async { h.client.chapters("m1") }
            runCurrent()

            first.cancel()
            runCurrent()
            gate.complete(Unit)

            assertEquals(listOf("c1"), second.await().value().map { it.id })
            assertEquals(1, h.methodsCalled.count { it == "getChapters" })
        }

    @Test
    fun `the last caller going away cancels the call and the next one asks again`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var asked = 0
            val h =
                ClientHarness(this, respond = { _, _ ->
                    asked++
                    gate.await()
                    resolved(list)
                })
            val only = async { h.client.chapters("m1") }
            runCurrent()
            only.cancel()
            runCurrent()

            val next = async { h.client.chapters("m1") }
            runCurrent()
            gate.complete(Unit)

            assertTrue(next.await().value().isNotEmpty())
            assertEquals(2, asked)
        }

    @Test
    fun `two callers of the details of one title share one call`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h =
                ClientHarness(this, respond = { _, _ ->
                    gate.await()
                    resolved("""{"mangaInfo":{"title":"Title"}}""")
                })

            val first = async { h.client.details("m1") }
            val second = async { h.client.details("m1") }
            runCurrent()
            gate.complete(Unit)

            assertEquals("m1", first.await().value().mangaId)
            assertEquals("m1", second.await().value().mangaId)
            assertEquals(1, h.methodsCalled.count { it == "getMangaDetails" })
        }
}
