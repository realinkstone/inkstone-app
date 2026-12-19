package moe.boundless.data.sources.runtime

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SearchTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The filter a source declares with `getSearchTags`, as the reader's tag picker sees it. */
class InstalledSourceClientTagsTest {
    private fun harness(
        scope: TestScope,
        declared: String,
    ) = ClientHarness(
        scope,
        methods = setOf("getSearchTags"),
        respond = { _, _ -> resolved(declared) },
    )

    @Test
    fun `a tag takes its label from the label field`() =
        runTest {
            val h = harness(this, """[{"id":"1","label":"Action"}]""")

            assertEquals(listOf(SearchTag("1", "Action")), h.client.searchTags().value())
        }

    @Test
    fun `a tag with only a name uses the name`() =
        runTest {
            val h = harness(this, """[{"id":"2","name":"Drama"}]""")

            assertEquals(listOf(SearchTag("2", "Drama")), h.client.searchTags().value())
        }

    @Test
    fun `the label wins over the name`() =
        runTest {
            val h = harness(this, """[{"id":"3","label":"Comedy","name":"funny"}]""")

            assertEquals(listOf(SearchTag("3", "Comedy")), h.client.searchTags().value())
        }

    @Test
    fun `a tag with neither label nor name shows its id`() =
        runTest {
            val h = harness(this, """[{"id":"slice-of-life"}]""")

            assertEquals(listOf(SearchTag("slice-of-life", "slice-of-life")), h.client.searchTags().value())
        }

    @Test
    fun `a blank label falls back to the name and then to the id`() =
        runTest {
            val h = harness(this, """[{"id":"4","label":"  ","name":"Horror"},{"id":"5","label":"","name":" "},{"id":"6","label":null}]""")

            assertEquals(
                listOf(SearchTag("4", "Horror"), SearchTag("5", "5"), SearchTag("6", "6")),
                h.client.searchTags().value(),
            )
        }

    @Test
    fun `a number id is read as text`() =
        runTest {
            val h = harness(this, """[{"id":7,"label":"Seven"},{"id":8.5,"name":"Half"}]""")

            assertEquals(listOf(SearchTag("7", "Seven"), SearchTag("8.5", "Half")), h.client.searchTags().value())
        }

    @Test
    fun `an entry without an id is skipped`() =
        runTest {
            val h =
                harness(
                    this,
                    """[{"label":"No id"},{"id":null,"label":"Null id"},{"id":"","label":"Empty id"},{"id":"9","label":"Kept"}]""",
                )

            assertEquals(listOf(SearchTag("9", "Kept")), h.client.searchTags().value())
        }

    @Test
    fun `an id that is not a single value is skipped`() =
        runTest {
            val h = harness(this, """[{"id":["a"],"label":"List"},{"id":{"x":1},"label":"Object"},{"id":"10","label":"Kept"}]""")

            assertEquals(listOf(SearchTag("10", "Kept")), h.client.searchTags().value())
        }

    @Test
    fun `an entry that is not an object is skipped`() =
        runTest {
            val h = harness(this, """["Action",3,null,{"id":"1","label":"Action"}]""")

            assertEquals(listOf(SearchTag("1", "Action")), h.client.searchTags().value())
        }

    @Test
    fun `the order of the source is kept`() =
        runTest {
            val h = harness(this, """[{"id":"b","label":"B"},{"id":"a","label":"A"}]""")

            assertEquals(
                listOf("b", "a"),
                h.client
                    .searchTags()
                    .value()
                    .map { it.id },
            )
        }

    @Test
    fun `a result that is not an array gives no tags and is remembered`() =
        runTest {
            val h = harness(this, """{"tags":[]}""")

            assertEquals(emptyList(), h.client.searchTags().value())
            assertEquals(emptyList(), h.client.searchTags().value())

            assertEquals(1, h.methodsCalled.count { it == "getSearchTags" })
        }

    @Test
    fun `a source without the method has no tags and is not asked`() =
        runTest {
            val h = ClientHarness(this, methods = emptySet())

            assertEquals(emptyList(), h.client.searchTags().value())

            assertTrue(h.engine.calls.isEmpty())
        }

    @Test
    fun `a good answer is asked once and remembered`() =
        runTest {
            val h = harness(this, """[{"id":"1","label":"Action"}]""")

            h.client.searchTags()
            h.client.searchTags()

            assertEquals(1, h.methodsCalled.count { it == "getSearchTags" })
        }

    @Test
    fun `a failed call is the failure and is not remembered`() =
        runTest {
            var attempts = 0
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getSearchTags"),
                    respond = { _, _ -> if (++attempts == 1) failed("filter down") else resolved("""[{"id":"1","label":"Action"}]""") },
                )

            val first = h.client.searchTags()
            val second = h.client.searchTags().value()

            assertEquals(AppError.Source("filter down"), first.error())
            assertEquals(listOf(SearchTag("1", "Action")), second)
            assertEquals(2, h.methodsCalled.count { it == "getSearchTags" })
        }

    @Test
    fun `the filter and similar titles share one remembered answer`() =
        runTest {
            val asked = mutableListOf<Unit>()
            val h = similarSource(declared = """[{"id":"1","label":"Action"}]""", tagCalls = asked)

            h.client.searchTags()
            h.client.similarTo(similarSelf)

            assertEquals(1, asked.size)
        }
}
