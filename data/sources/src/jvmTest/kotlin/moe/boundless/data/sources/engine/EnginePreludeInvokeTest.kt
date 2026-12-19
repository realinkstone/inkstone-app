package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** `__invoke`, the ready check and the feeds script on real QuickJS: what leaves the runtime when a call ends. */
class EnginePreludeInvokeTest {
    private val requiredMethods =
        "getSearchResults() { return {}; } getMangaDetails() {} getChapters() {} getChapterDetails() {}"

    private val source =
        """
        module.exports.Source = class {
          $requiredMethods
          async nothing() {}
          async nul() { return null; }
          async fn() { return function () {}; }
          async cyc() { var a = {}; a.a = a; return a; }
          async big() { return 10n; }
          async obj() { return { a: [1, 'x'] }; }
          async str() { return 'text'; }
          async err() { throw new Error('boom'); }
          async thrownString() { throw 'plain'; }
          async thrownNull() { throw null; }
          async thrownUndefined() { throw undefined; }
          syncThrow() { throw new Error('sync'); }
          async echo(a, b) { return [a, b === undefined ? 'undef' : b]; }
        };
        """.trimIndent()

    private suspend fun PreludeHarness.settle(
        method: String,
        vararg args: String,
    ): JsonObject {
        text("__invoke(1, '$method'${args.joinToString("") { ", $it" }})")
        val message = single()
        assertEquals(HostChannels.SETTLE, message.channel)
        return message.payload
    }

    @Test
    fun `a result of undefined or a function has no json key`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            assertEquals("""{"callId":1,"ok":true}""", h.settle("nothing").toString())
            assertEquals("""{"callId":1,"ok":true}""", h.settle("fn").toString())
        }

    @Test
    fun `a result is sent as its JSON text`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            assertEquals("""{"callId":1,"ok":true,"json":"null"}""", h.settle("nul").toString())
            assertEquals("""{"callId":1,"ok":true,"json":"{\"a\":[1,\"x\"]}"}""", h.settle("obj").toString())
            assertEquals("""{"callId":1,"ok":true,"json":"\"text\""}""", h.settle("str").toString())
        }

    @Test
    fun `a result that cannot be stringified fails that call only`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            for (method in listOf("cyc", "big")) {
                val settled = h.settle(method)
                assertEquals(false, settled.flagOrNull("ok"), method)
                assertTrue(settled.textOrNull("message").orEmpty().isNotEmpty(), method)
            }
            assertEquals("""{"callId":1,"ok":true,"json":"\"text\""}""", h.settle("str").toString())
        }

    @Test
    fun `an error keeps its message and stack`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            val settled = h.settle("err")

            assertEquals(false, settled.flagOrNull("ok"))
            assertEquals("boom", settled.textOrNull("message"))
            assertTrue(settled.containsKey("stack"))
        }

    @Test
    fun `a value that is not an error is written as text and carries no stack`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            assertEquals("plain", h.settle("thrownString").textOrNull("message"))
            assertEquals("null", h.settle("thrownNull").textOrNull("message"))
            assertEquals("undefined", h.settle("thrownUndefined").textOrNull("message"))
            assertFalse(h.settle("thrownString").containsKey("stack"))
        }

    @Test
    fun `an error whose message cannot be read still gives a failure message`() =
        realTime {
            val h = PreludeHarness.create()

            val failure = h.json("__failure(4, { get message() { throw new Error('no'); } })")

            assertEquals("""{"callId":4,"ok":false,"message":"The source failed."}""", failure.toString())
        }

    @Test
    fun `a method that throws before it returns a promise settles as a failure`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            assertEquals("sync", h.settle("syncThrow").textOrNull("message"))
        }

    @Test
    fun `a method the source lacks fails with its name`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            val settled = h.settle("getChapterDates")

            assertEquals(false, settled.flagOrNull("ok"))
            assertTrue("getChapterDates" in settled.textOrNull("message").orEmpty())
        }

    @Test
    fun `arguments arrive in order and an undefined one stays undefined`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            assertEquals(JsonPrimitive("""[1,"undef"]"""), h.settle("echo", "1", "undefined")["json"])
            assertEquals(JsonPrimitive("""[{"x":1},"b"]"""), h.settle("echo", """{"x":1}""", "'b'")["json"])
        }

    @Test
    fun `a call to a source that was never made ready fails and does not throw`() =
        realTime {
            val h = PreludeHarness.create()

            val settled = h.settle("getSearchResults")

            assertEquals(false, settled.flagOrNull("ok"))
        }

    // The ready check

    @Test
    fun `a source with the four methods is ready`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("module.exports.Source = class { $requiredMethods };")

            assertEquals("true", h.text(EnginePrelude.READY_CHECK))
        }

    @Test
    fun `a source assigned to module exports as a whole is ready`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("module.exports = { Source: class { $requiredMethods } };")

            assertEquals("true", h.text(EnginePrelude.READY_CHECK))
        }

    @Test
    fun `a source with a missing class or a missing method is not ready`() =
        realTime {
            for (
            code in
            listOf(
                "",
                "module.exports.Source = 5;",
                "module.exports.Source = class { getSearchResults() {} getMangaDetails() {} getChapters() {} };",
                "module.exports.Source = class { getSearchResults() {} getMangaDetails() {} getChapters() {} getChapterDetails = 1; };",
            )
            ) {
                val h = PreludeHarness.create()
                h.text(code.ifEmpty { "0" })

                assertEquals("false", h.text(EnginePrelude.READY_CHECK), code)
            }
        }

    @Test
    fun `a constructor that throws fails the ready check`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("module.exports.Source = class { constructor() { throw new Error('no config'); } };")

            val error = assertIs<AppError.Source>(h.failure(EnginePrelude.READY_CHECK))

            assertTrue("no config" in error.message)
        }

    // Feeds

    @Test
    fun `a source with no feeds gives an empty list`() =
        realTime {
            val h = PreludeHarness.create(source = source)

            assertEquals("[]", h.text(EnginePrelude.FEEDS))
        }

    @Test
    fun `declared feeds come back as JSON`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("module.exports.Source = class { $requiredMethods getSourceFeeds() { return [{ id: 'a', name: 'A' }]; } };")
            h.text(EnginePrelude.READY_CHECK)

            assertEquals("""[{"id":"a","name":"A"}]""", h.text(EnginePrelude.FEEDS))
        }

    @Test
    fun `feeds that are null give an empty list and feeds that throw fail the script`() =
        realTime {
            val none = PreludeHarness.create()
            none.text("module.exports.Source = class { $requiredMethods getSourceFeeds() { return null; } };")
            none.text(EnginePrelude.READY_CHECK)
            val throwing = PreludeHarness.create()
            throwing.text("module.exports.Source = class { $requiredMethods getSourceFeeds() { throw new Error('x'); } };")
            throwing.text(EnginePrelude.READY_CHECK)

            assertEquals("[]", none.text(EnginePrelude.FEEDS))
            assertIs<Outcome.Failure>(throwing.runtime.evaluate(EnginePrelude.FEEDS))
        }

    @Test
    fun `has method tells a function from anything else`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("module.exports.Source = class { $requiredMethods getChapterDates() {} notAMethod = 5; };")
            h.text(EnginePrelude.READY_CHECK)

            assertEquals("true", h.text(EnginePrelude.hasMethod("getChapterDates")))
            assertEquals("false", h.text(EnginePrelude.hasMethod("getSearchTags")))
            assertEquals("false", h.text(EnginePrelude.hasMethod("notAMethod")))
            assertEquals("false", h.text(EnginePrelude.hasMethod("constructor\"] || true || [\"")))
        }
}
