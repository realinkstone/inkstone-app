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

/** Which genres of a title are looked up in the tag picker of a source, and how the picker is remembered. */
class InstalledSourceClientSimilarTest {
    private val self = similarSelf

    @Test
    fun `a title with no tags gives an empty success and asks nothing`() =
        runTest {
            val h = similarSource()

            assertEquals(emptyList(), h.client.similarTo(sourceManga("self")).value())
            assertTrue(h.engine.calls.isEmpty())
        }

    @Test
    fun `tags are matched to the source ids ignoring case and one search runs per id`() =
        runTest {
            val h = similarSource(declared = """[{"id":"1","label":"action"},{"id":"2","label":"DRAMA"}]""")

            h.client.similarTo(self, feed = "popular")

            val requests = h.searchRequests()
            assertEquals(
                listOf(
                    jsonObject("""{"feed":"popular","includedTags":[{"id":"1","label":"1"}]}"""),
                    jsonObject("""{"feed":"popular","includedTags":[{"id":"2","label":"2"}]}"""),
                ),
                requests,
            )
        }

    @Test
    fun `the default feed is recent`() =
        runTest {
            val h = similarSource(declared = null)

            h.client.similarTo(self)

            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests())
        }

    @Test
    fun `a source without a tag picker gets one plain search on the feed`() =
        runTest {
            val h = similarSource(declared = null, catalog = { listOf(similarItem("a", "Action")) })

            val result = h.client.similarTo(self, feed = "popular").value()

            assertEquals(listOf(jsonObject("""{"feed":"popular"}""")), h.searchRequests())
            assertEquals(listOf("a"), result.mangaIds())
            assertTrue(h.engine.calls.none { it.first == "getSearchTags" })
        }

    @Test
    fun `tags the picker does not know give one plain search`() =
        runTest {
            val h = similarSource(declared = """[{"id":"9","label":"Comedy"}]""", catalog = { listOf(similarItem("a", "Action")) })

            val result = h.client.similarTo(self).value()

            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests())
            assertEquals(listOf("a"), result.mangaIds())
        }

    @Test
    fun `a failed tag picker falls back to the plain search without a warning`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getSearchTags"),
                    respond = { method, _ ->
                        if (method ==
                            "getSearchTags"
                        ) {
                            failed("picker down")
                        } else {
                            resolved("""{"results":[${similarItem("a", "Action")}]}""")
                        }
                    },
                )

            val result = h.client.similarTo(self).value()

            assertEquals(listOf("a"), result.mangaIds())
            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests())
            assertTrue(h.log.entries.isEmpty())
        }

    @Test
    fun `a failed tag picker is not remembered and the next call asks again`() =
        runTest {
            var attempts = 0
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getSearchTags"),
                    respond = { method, _ ->
                        when {
                            method != "getSearchTags" -> resolved("""{"results":[${similarItem("a", "Action")}]}""")
                            ++attempts == 1 -> failed("picker down")
                            else -> resolved("""[{"id":"1","label":"Action"}]""")
                        }
                    },
                )

            h.client.similarTo(self)
            assertEquals(listOf(null), h.searchRequests().map { it["includedTags"] })
            h.client.similarTo(self)

            assertEquals(2, attempts)
            assertEquals(
                "1",
                askedTagId(
                    h.engine.calls
                        .last()
                        .second,
                ),
            )
        }

    @Test
    fun `the tag picker is asked once and remembered`() =
        runTest {
            val asked = mutableListOf<Unit>()
            val h = similarSource(tagCalls = asked)

            h.client.similarTo(self)
            h.client.similarTo(self)

            assertEquals(1, asked.size)
        }

    @Test
    fun `a source without the picker method is remembered as having none`() =
        runTest {
            val h = similarSource(declared = null)

            h.client.similarTo(self)
            h.client.similarTo(self)

            assertTrue(h.engine.calls.none { it.first == "getSearchTags" })
            assertEquals(2, h.searchRequests().size)
        }

    @Test
    fun `a picker result that is not a list is remembered as empty`() =
        runTest {
            val asked = mutableListOf<Unit>()
            val h = similarSource(declared = """{"tags":[]}""", tagCalls = asked)

            h.client.similarTo(self)
            h.client.similarTo(self)

            assertEquals(1, asked.size)
            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests().distinct())
        }

    @Test
    fun `picker entries that are not objects are skipped`() =
        runTest {
            val h = similarSource(declared = """[5,"Action",null,{"id":"1","label":"Action"}]""")

            h.client.similarTo(sourceManga("self", "Action"))

            assertEquals("1", askedTagId(listOf(h.searchRequests().single())))
        }

    @Test
    fun `a picker entry with a name and no label still matches`() =
        runTest {
            val h = similarSource(declared = """[{"id":"3","name":"Action"}]""")

            h.client.similarTo(sourceManga("self", "action"))

            assertEquals("3", askedTagId(listOf(h.searchRequests().single())))
        }

    @Test
    fun `a label wins over a name`() =
        runTest {
            val h = similarSource(declared = """[{"id":"3","label":"Other","name":"Action"}]""")

            h.client.similarTo(sourceManga("self", "Action"))

            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests())
        }

    @Test
    fun `the first declared tag with a label decides even when it has no id`() =
        runTest {
            val h = similarSource(declared = """[{"label":"Action"},{"id":"7","label":"Action"}]""")

            h.client.similarTo(sourceManga("self", "Action"))

            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests())
        }

    @Test
    fun `a first tag with a null id also hides a later one with the same label`() =
        runTest {
            val h = similarSource(declared = """[{"id":null,"label":"Action"},{"id":"7","label":"Action"}]""")

            h.client.similarTo(sourceManga("self", "Action"))

            assertEquals(listOf(jsonObject("""{"feed":"recent"}""")), h.searchRequests())
        }

    @Test
    fun `an id that is a number is used as text`() =
        runTest {
            val h = similarSource(declared = """[{"id":5,"label":"Action"}]""")

            h.client.similarTo(sourceManga("self", "Action"))

            assertEquals("5", askedTagId(listOf(h.searchRequests().single())))
        }

    @Test
    fun `at most four ids are looked up`() =
        runTest {
            val declared = (1..6).joinToString(prefix = "[", postfix = "]") { """{"id":"$it","label":"T$it"}""" }
            val h = similarSource(declared = declared)

            h.client.similarTo(sourceManga("self", "T1", "T2", "T3", "T4", "T5", "T6"))

            assertEquals(listOf("1", "2", "3", "4"), h.searchRequests().map { askedTagId(listOf(it)) })
        }

    @Test
    fun `a title tag declared twice is searched twice`() =
        runTest {
            val h = similarSource(declared = """[{"id":"1","label":"Action"}]""")

            h.client.similarTo(sourceManga("self", "Action", "ACTION"))

            assertEquals(listOf("1", "1"), h.searchRequests().map { askedTagId(listOf(it)) })
        }
}
