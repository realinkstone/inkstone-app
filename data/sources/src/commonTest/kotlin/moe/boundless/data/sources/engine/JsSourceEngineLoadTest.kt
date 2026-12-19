package moe.boundless.data.sources.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsLibraries
import moe.boundless.core.model.SourceFeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Loading a source on a fake runtime: the scripts in order, what a bad source costs, and the feeds. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineLoadTest {
    private val sourceScript = sourceSpec().sourceCode + "\n;void 0;"

    @Test
    fun `a load evaluates the prelude then the libraries the source names then the source then the checks`() =
        runTest {
            val h = EngineHarness(this)
            val code = "const \$ = cheerio.load(''); CryptoJS.MD5('a'); module.exports.Source = class {};"

            h.loadOk(sourceSpec(code = code, settings = mapOf("serverUrl" to "https://komga.example")))

            val scripts = h.js.scripts.filter { it != EnginePrelude.DRAIN }
            assertEquals(EnginePrelude.bridge(mapOf("serverUrl" to "https://komga.example")), scripts[0])
            assertEquals(JsLibraries.cheerio(), scripts[1])
            assertEquals(JsLibraries.cryptoJs(), scripts[2])
            assertEquals("$code\n;void 0;", scripts[3])
            assertEquals(listOf(EnginePrelude.READY_CHECK, EnginePrelude.FEEDS), scripts.drop(4))
        }

    @Test
    fun `a source that names no library is loaded without them`() =
        runTest {
            val h = EngineHarness(this)

            h.loadOk(sourceSpec(code = "module.exports.Source = class {};"))

            val scripts = h.js.scripts.filter { it != EnginePrelude.DRAIN }
            assertEquals(listOf(EnginePrelude.bridge(emptyMap()), "module.exports.Source = class {};\n;void 0;"), scripts.take(2))
            assertEquals(listOf(EnginePrelude.READY_CHECK, EnginePrelude.FEEDS), scripts.drop(2))
        }

    @Test
    fun `a source that names only cryptojs gets only cryptojs`() =
        runTest {
            val h = EngineHarness(this)

            h.loadOk(sourceSpec(code = "CryptoJS.MD5('a'); module.exports.Source = class {};"))

            val scripts = h.js.scripts.filter { it != EnginePrelude.DRAIN }
            assertEquals(JsLibraries.cryptoJs(), scripts[1])
            assertFalse(JsLibraries.cheerio() in scripts)
        }

    @Test
    fun `the joined library text is built once`() {
        assertSame(JsLibraries.cheerio(), JsLibraries.cheerio())
        assertSame(JsLibraries.cryptoJs(), JsLibraries.cryptoJs())
    }

    @Test
    fun `the outbox is read after every script of a load`() =
        runTest {
            val h = EngineHarness(this)

            h.loadOk()

            val drains = h.js.scripts.count { it == EnginePrelude.DRAIN }
            assertEquals(4, drains)
        }

    @Test
    fun `a source that logs while it loads reaches the console sink`() =
        runTest {
            val h = EngineHarness(this)
            h.js.send(HostChannels.CONSOLE, obj("level" to JsonPrimitive("log"), "text" to JsonPrimitive("loaded")))

            h.loadOk()

            assertEquals(listOf(RecordingConsoleSink.Line("Ext Source", ConsoleLevel.Log, "loaded")), h.console.lines)
        }

    @Test
    fun `a source that fails to evaluate and exports nothing is a failed load with its error`() =
        runTest {
            val js =
                ScriptedJs(
                    ready = Outcome.Success("false"),
                    failWhen = { if (it == sourceScript) AppError.Source("SyntaxError: unexpected token") else null },
                )
            val h = EngineHarness(this, js = js)

            val result = h.load()

            assertEquals(Outcome.Failure(AppError.Source("Ext Source failed to load: SyntaxError: unexpected token")), result)
            assertTrue(h.runtime.isClosed)
            assertEquals(listOf("Extension \"ext\" failed to load: SyntaxError: unexpected token"), h.log.entries.map { it.message })
            // The Error Log marks it as the source's, so a reader can tell it is not a problem with Boundless.
            assertEquals(listOf<String?>("ext"), h.log.entries.map { it.source })
        }

    @Test
    fun `a library that fails to evaluate is a failed load`() =
        runTest {
            val js = ScriptedJs(failWhen = { if (it.startsWith("var module")) AppError.Source("out of memory") else null })
            val h = EngineHarness(this, js = js)

            val result = h.load()

            assertEquals(Outcome.Failure(AppError.Source("Ext Source failed to load: out of memory")), result)
            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a source that reports an error but still exports a usable class loads with a warning`() =
        runTest {
            val js = ScriptedJs(failWhen = { if (it == sourceScript) AppError.Source("Error: unhandled one") else null })
            val h = EngineHarness(this, js = js)

            h.loadOk()

            assertFalse(h.runtime.isClosed)
            assertEquals(
                listOf("Extension \"ext\" reported an error while loading: Error: unhandled one" to LogLevel.Warning),
                h.log.entries.map { it.message to it.level },
            )
        }

    @Test
    fun `a source without the required methods is refused and its runtime is closed`() =
        runTest {
            val h = EngineHarness(this, js = ScriptedJs(ready = Outcome.Success("false")))

            val result = h.load()

            assertEquals(Outcome.Failure(AppError.Source("Ext Source does not export a Source class with the required methods.")), result)
            assertTrue(h.runtime.isClosed)
            assertEquals(
                listOf("Extension \"ext\" does not export a Source class with the required methods."),
                h.log.entries.map { it.message },
            )
        }

    @Test
    fun `a constructor that throws is a failed load with the detail`() =
        runTest {
            val js = ScriptedJs(ready = Outcome.Failure(AppError.Source("TypeError: boom")), checkSource = Outcome.Success("false"))
            val h = EngineHarness(this, js = js)

            val result = h.load()

            assertEquals(Outcome.Failure(AppError.Source("Ext Source failed to load: TypeError: boom")), result)
            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a constructor that only left a rejected promise behind still loads`() =
        runTest {
            val js = ScriptedJs(ready = Outcome.Failure(AppError.Source("Error: stray")), checkSource = Outcome.Success("true"))
            val h = EngineHarness(this, js = js)

            h.loadOk()

            assertFalse(h.runtime.isClosed)
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
            assertEquals(1, h.js.scripts.count { it == EnginePrelude.CHECK_SOURCE })
        }

    @Test
    fun `a runtime that cannot start is a failed load`() =
        runTest {
            val h = EngineHarness(this)
            h.runtimes.failure = AppError.Source("The JavaScript engine could not start: no memory")

            val result = h.load()

            assertEquals(
                Outcome.Failure(AppError.Source("Ext Source failed to load: The JavaScript engine could not start: no memory")),
                result,
            )
            assertEquals(1, h.log.entries.size)
        }

    @Test
    fun `a load that is cancelled closes the runtime it made and rethrows`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onOther = { throw CancellationException("cancelled while loading") }

            assertFailsWith<CancellationException> { h.load() }

            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `the feeds a source declares are read once at load`() =
        runTest {
            val h =
                EngineHarness(
                    this,
                    js = ScriptedJs(feeds = Outcome.Success("""[{"id":"latest","name":"Latest"},{"id":"hot","name":"Hot"}]""")),
                )

            val engine = h.loadOk()

            assertEquals(listOf(SourceFeed("latest", "Latest"), SourceFeed("hot", "Hot")), engine.feeds)
            assertEquals(1, h.js.scripts.count { it == EnginePrelude.FEEDS })
        }

    @Test
    fun `a getSourceFeeds that throws means no feeds and never a failed load`() =
        runTest {
            val h = EngineHarness(this, js = ScriptedJs(feeds = Outcome.Failure(AppError.Source("boom"))))

            assertEquals(emptyList(), h.loadOk().feeds)
        }

    @Test
    fun `a malformed feeds result means no feeds`() =
        runTest {
            for (feeds in listOf(null, "{}", "\"x\"", "not json", "[")) {
                val h = EngineHarness(this, js = ScriptedJs(feeds = Outcome.Success(feeds)))
                assertEquals(emptyList(), h.loadOk().feeds, "feeds $feeds")
            }
        }
}
