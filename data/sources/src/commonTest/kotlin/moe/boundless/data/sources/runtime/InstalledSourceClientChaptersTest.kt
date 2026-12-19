package moe.boundless.data.sources.runtime

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The chapter list and the release dates through the client. */
class InstalledSourceClientChaptersTest {
    private val unreadableChapters = AppError.Parse("Ext Source returned something the app cannot read for getChapters.")
    private val unreadableDates = AppError.Parse("Ext Source returned something the app cannot read for getChapterDates.")

    /** A harness over a source that has the optional `getChapterDates`. */
    private fun TestScope.withDates(respond: suspend (String, List<JsonElement?>) -> Outcome<JsonElement?>) =
        ClientHarness(this, methods = setOf("getChapterDates"), respond = respond)

    @Test
    fun `chapters are mapped in the order the source gave them`() =
        runTest {
            val list = """[{"id":"c2","name":"Two","number":2},{"id":"c1","name":"One","number":1,"group":"G"}]"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(list) })

            val chapters = h.client.chapters("m1").value()

            assertEquals(
                listOf(SourceChapter("c2", "Two", 2.0, null, null, null), SourceChapter("c1", "One", 1.0, null, "G", null)),
                chapters,
            )
            val (method, args) = h.engine.calls.single()
            assertEquals("getChapters", method)
            assertEquals(listOf(JsonPrimitive("m1")), args)
        }

    @Test
    fun `chapters skip the ones it cannot read and keep the rest`() =
        runTest {
            val list = """[{"id":"a"},{"name":"no id"},"text",{"id":"b","volume":3},{"id":"c"}]"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(list) })

            assertEquals(
                listOf("a", "c"),
                h.client
                    .chapters("m")
                    .value()
                    .map { it.id },
            )
        }

    @Test
    fun `a cache that throws on the chapter write still gives the source's answer`() =
        runTest {
            val cache = FakeChapterContentCache().also { it.failWriteChapters = IllegalStateException("disk full") }
            val h = ClientHarness(this, respond = { _, _ -> resolved("""[{"id":"a"}]""") }, cache = cache)

            assertEquals(
                listOf("a"),
                h.client
                    .chapters("m")
                    .value()
                    .map { it.id },
            )
            assertEquals(1, h.log.entries.size)
        }

    @Test
    fun `an empty chapter list is a success`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("[]") })

            assertEquals(emptyList(), h.client.chapters("m").value())
        }

    @Test
    fun `chapters that are not a list are unreadable`() =
        runTest {
            for (answer in listOf("""{"chapters":[]}""", "\"x\"", "5")) {
                val h = ClientHarness(this, respond = { _, _ -> resolved(answer) })

                assertEquals(unreadableChapters, h.client.chapters("m").error(), answer)
            }
            val nothing = ClientHarness(this, respond = { _, _ -> resolvedNothing() })
            assertEquals(unreadableChapters, nothing.client.chapters("m").error())
        }

    @Test
    fun `chapters that fail come back as they are`() =
        runTest {
            val challenge = AppError.Challenge("https://site.example", "Blocked by a check")
            val h = ClientHarness(this, respond = { _, _ -> Outcome.Failure(challenge) })

            assertEquals(challenge, h.client.chapters("m").error())
        }

    @Test
    fun `a source without chapter dates is not asked`() =
        runTest {
            val h = ClientHarness(this, methods = emptySet())

            assertNull(h.client.chapterDates("m").value())
            assertTrue(h.engine.calls.isEmpty())
        }

    @Test
    fun `chapter dates are read when the source has the method`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getChapterDates"),
                    respond = { _, _ -> resolved("""{"dates":{"c1":1700000000000,"c2":"soon"},"remaining":4}""") },
                )

            val dates = h.client.chapterDates("m1").value()

            assertEquals(ChapterDates(times = mapOf("c1" to 1_700_000_000_000L), done = false), dates)
            val (method, args) = h.engine.calls.single()
            assertEquals("getChapterDates", method)
            assertEquals(listOf(JsonPrimitive("m1")), args)
        }

    @Test
    fun `chapter dates with nothing remaining are done`() =
        runTest {
            val h = withDates { _, _ -> resolved("""{"dates":{},"remaining":0}""") }

            assertEquals(
                true,
                h.client
                    .chapterDates("m")
                    .value()
                    ?.done,
            )
        }

    @Test
    fun `chapter dates that are not an object are none`() =
        runTest {
            for (answer in listOf("[]", "5", "\"x\"")) {
                val h = withDates { _, _ -> resolved(answer) }

                assertNull(h.client.chapterDates("m").value(), answer)
            }
            val nothing = withDates { _, _ -> resolvedNothing() }
            assertNull(nothing.client.chapterDates("m").value())
        }

    @Test
    fun `chapter dates with an unreadable remaining are unreadable`() =
        runTest {
            val h = withDates { _, _ -> resolved("""{"dates":{},"remaining":"2"}""") }

            assertEquals(unreadableDates, h.client.chapterDates("m").error())
        }

    @Test
    fun `chapter dates that fail come back as they are`() =
        runTest {
            val h = withDates { _, _ -> failed("down") }

            assertEquals(AppError.Source("down"), h.client.chapterDates("m").error())
        }
}
