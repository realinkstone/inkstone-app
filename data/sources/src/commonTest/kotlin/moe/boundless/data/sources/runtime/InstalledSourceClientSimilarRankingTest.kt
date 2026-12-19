package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How the pages of the searches are merged, ranked and cut, and what happens when one fails. */
class InstalledSourceClientSimilarRankingTest {
    private val self = similarSelf

    @Test
    fun `the pages are merged without the title itself`() =
        runTest {
            val h =
                similarSource(catalog = { id ->
                    if (id == "1") listOf(similarItem("self", "Action"), similarItem("a", "Action")) else listOf(similarItem("b", "Drama"))
                })

            assertEquals(
                listOf("a", "b"),
                h.client
                    .similarTo(self)
                    .value()
                    .mangaIds(),
            )
        }

    @Test
    fun `a later duplicate replaces an earlier one and keeps the earlier place`() =
        runTest {
            val h =
                similarSource(
                    catalog = { id ->
                        if (id == "1") {
                            listOf(similarItem("a", "Action", title = "old"), similarItem("b", "Action"))
                        } else {
                            listOf(similarItem("c", "Action"), similarItem("a", "Action", title = "new"))
                        }
                    },
                )

            val result = h.client.similarTo(self).value()

            assertEquals(listOf("a", "b", "c"), result.mangaIds())
            assertEquals("new", result.first().title)
        }

    @Test
    fun `closer matches come first and ties keep the merge order`() =
        runTest {
            val h =
                similarSource(
                    catalog = { id ->
                        if (id == "1") {
                            listOf(similarItem("one-a", "Action"), similarItem("two", "Action", "Drama"), similarItem("one-b", "Action"))
                        } else {
                            listOf(similarItem("one-c", "Drama"), similarItem("two-b", "Drama", "Action"))
                        }
                    },
                )

            assertEquals(
                listOf("two", "two-b", "one-a", "one-b", "one-c"),
                h.client
                    .similarTo(self)
                    .value()
                    .mangaIds(),
            )
        }

    @Test
    fun `titles that share no genre are dropped`() =
        runTest {
            val h = similarSource(catalog = { listOf(similarItem("a", "Action"), similarItem("b", "Comedy"), similarItem("c")) })

            assertEquals(
                listOf("a"),
                h.client
                    .similarTo(self)
                    .value()
                    .mangaIds(),
            )
        }

    @Test
    fun `genres are compared ignoring case`() =
        runTest {
            val h = similarSource(declared = null, catalog = { listOf(similarItem("a", "ACTION", "drama"), similarItem("b", "action")) })

            assertEquals(
                listOf("a", "b"),
                h.client
                    .similarTo(self)
                    .value()
                    .mangaIds(),
            )
        }

    @Test
    fun `the answer is cut to the limit and a limit below one gives nothing`() =
        runTest {
            val h =
                similarSource(
                    declared = null,
                    catalog = { listOf(similarItem("a", "Action"), similarItem("b", "Action"), similarItem("c", "Action")) },
                )

            assertEquals(
                listOf("a", "b"),
                h.client
                    .similarTo(self, limit = 2)
                    .value()
                    .mangaIds(),
            )
            assertEquals(emptyList(), h.client.similarTo(self, limit = 0).value())
            assertEquals(emptyList(), h.client.similarTo(self, limit = -3).value())
        }

    @Test
    fun `a failed search is logged as a warning and gives an empty success`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    respond = { _, _ -> Outcome.Failure(AppError.Network("Ext Source did not answer in time.")) },
                )

            assertEquals(emptyList(), h.client.similarTo(self).value())

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".similarTo failed: Ext Source did not answer in time.""", entry.message)
        }

    @Test
    fun `one failed search among several empties the whole answer`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getSearchTags"),
                    respond = { method, args ->
                        when {
                            method == "getSearchTags" -> resolved("""[{"id":"1","label":"Action"},{"id":"2","label":"Drama"}]""")
                            askedTagId(args) == "2" -> failed("Ext Source failed: no drama")
                            else -> resolved("""{"results":[${similarItem("a", "Action")}]}""")
                        }
                    },
                )

            assertEquals(emptyList(), h.client.similarTo(self).value())
            assertEquals(
                """Extension "ext".similarTo failed: Ext Source failed: no drama""",
                h.log.entries
                    .single()
                    .message,
            )
        }

    @Test
    fun `an unreadable page counts as a failed search`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"results":"nope"}""") })

            assertEquals(emptyList(), h.client.similarTo(self).value())
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
        }

    @Test
    fun `the searches for different ids run side by side`() =
        runTest {
            val started = mutableListOf<String?>()
            val allStarted = CompletableDeferred<Unit>()
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getSearchTags"),
                    respond = { method, args ->
                        if (method == "getSearchTags") {
                            resolved("""[{"id":"1","label":"Action"},{"id":"2","label":"Drama"}]""")
                        } else {
                            started += askedTagId(args)
                            if (started.size == 2) allStarted.complete(Unit)
                            allStarted.await()
                            resolved("""{"results":[]}""")
                        }
                    },
                )

            h.client.similarTo(self)

            assertEquals(listOf<String?>("1", "2"), started)
        }
}
