package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeSourceEngine
import moe.boundless.data.sources.images.FakeImageAgentMemory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What a source returns teaches the app which `User-Agent` it wants for the host of its covers (ADR 0011, rule 5). */
@OptIn(ExperimentalCoroutinesApi::class)
class InstalledSourceClientImageAgentTest {
    private val memory = FakeImageAgentMemory()

    private fun client(
        scope: TestScope,
        respond: suspend (String, List<JsonElement?>) -> Outcome<JsonElement?>,
    ) = InstalledSourceClient(
        FakeSourceEngine(sourceId = "ext", respond = respond),
        "Ext Source",
        FakeChapterContentCache(),
        InMemoryErrorLog(),
        CoroutineScope(SupervisorJob() + StandardTestDispatcher(scope.testScheduler)),
        memory,
    )

    private fun page(headers: String?) =
        resolved(
            """{"results":[{"mangaId":"m1","title":"One","image":"https://uploads.example/covers/1.jpg"${headers?.let {
                ""","headers":$it"""
            }.orEmpty()}}]}""",
        )

    @Test
    fun `a search result that declares an agent for its cover host teaches it`() =
        runTest {
            val client = client(this) { _, _ -> page("""{"User-Agent":"Plain/1.0"}""") }

            client.search(SourceSearchQuery())

            assertEquals("Plain/1.0", memory.agents["ext" to "https://uploads.example"])
        }

    @Test
    fun `the details of a title teach it too`() =
        runTest {
            val client =
                client(this) { _, _ ->
                    resolved(
                        """{"mangaInfo":{"title":"One","image":"https://uploads.example/covers/1.jpg","headers":{"user-agent":"Plain/1.0"}}}""",
                    )
                }

            client.details("m1")

            assertEquals("Plain/1.0", memory.agents["ext" to "https://uploads.example"])
        }

    @Test
    fun `a result that declares no agent unlearns the one it had`() =
        runTest {
            memory.agents["ext" to "https://uploads.example"] = "Plain/1.0"
            val client = client(this) { _, _ -> page(null) }

            client.search(SourceSearchQuery())

            assertNull(memory.agents["ext" to "https://uploads.example"])
        }

    @Test
    fun `a result with no cover teaches nothing`() =
        runTest {
            memory.agents["ext" to "https://uploads.example"] = "Plain/1.0"
            val client = client(this) { _, _ -> resolved("""{"results":[{"mangaId":"m1","title":"One"}]}""") }

            client.search(SourceSearchQuery())

            assertEquals("Plain/1.0", memory.agents["ext" to "https://uploads.example"])
        }
}
