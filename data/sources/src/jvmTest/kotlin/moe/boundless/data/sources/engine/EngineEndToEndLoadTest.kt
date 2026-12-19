package moe.boundless.data.sources.engine

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceFeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Loading real sources: what a bad one costs, feeds, globals and the host API a source may use at load time. */
class EngineEndToEndLoadTest {
    private val requiredMethods =
        "async getSearchResults() {} async getMangaDetails() {} async getChapters() {} async getChapterDetails() {}"

    private suspend fun RealEngineHarness.failure(code: String): AppError = assertIs<Outcome.Failure>(load(code)).error

    @Test
    fun `a source with a syntax error fails to load and its runtime is closed`() =
        realTime {
            val h = RealEngineHarness()

            val error = assertIs<AppError.Source>(h.failure("module.exports.Source = class { ]"))

            assertTrue(error.message.startsWith("Test Source failed to load:"), error.message)
            assertTrue(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )
            assertTrue(
                h.log.entries
                    .single()
                    .message
                    .startsWith("Extension \"test-source\" failed to load:"),
            )
        }

    @Test
    fun `a source that exports no Source class is refused`() =
        realTime {
            val h = RealEngineHarness()

            assertEquals(AppError.Source("Test Source does not export a Source class with the required methods."), h.failure("var x = 1;"))
            assertTrue(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )
        }

    @Test
    fun `a source missing one of the four methods is refused`() =
        realTime {
            val h = RealEngineHarness()

            val error = h.failure("module.exports.Source = class { async getSearchResults() {} async getChapters() {} };")

            assertEquals(AppError.Source("Test Source does not export a Source class with the required methods."), error)
        }

    @Test
    fun `a constructor that throws fails the load with its message`() =
        realTime {
            val h = RealEngineHarness()

            val error =
                assertIs<AppError.Source>(h.failure("module.exports.Source = class { constructor() { throw new Error('no config'); } };"))

            assertTrue("no config" in error.message, error.message)
            assertTrue(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )
        }

    @Test
    fun `a source can use exports instead of module exports`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("exports.Source = class { $requiredMethods };")
        }

    @Test
    fun `a source that ends on a circular value still loads`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("module.exports.Source = class { $requiredMethods }; module.exports.default = module.exports;")
        }

    @Test
    fun `a source that ends with a line comment still loads`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("module.exports.Source = class { $requiredMethods }; // done")
        }

    @Test
    fun `engines do not share globals`() =
        realTime {
            val h = RealEngineHarness()
            val first =
                h.loadOk(
                    "var shared = 'first'; module.exports.Source = class { $requiredMethods async mine() { return shared; } };",
                    id = "one",
                )
            val second = h.loadOk("module.exports.Source = class { $requiredMethods async mine() { return typeof shared; } };", id = "two")

            assertEquals(Outcome.Success(JsonPrimitive("first")), first.call("mine", emptyList()))
            assertEquals(Outcome.Success(JsonPrimitive("undefined")), second.call("mine", emptyList()))
        }

    // Feeds

    @Test
    fun `the feeds a source declares are available after load`() =
        realTime {
            val h = RealEngineHarness()
            val engine =
                h.loadOk(
                    "module.exports.Source = class { $requiredMethods " +
                        "getSourceFeeds() { return [{ id: 'latest', name: 'Latest' }, { id: 7 }]; } };",
                )

            assertEquals(listOf(SourceFeed("latest", "Latest"), SourceFeed("7", "7")), engine.feeds)
        }

    @Test
    fun `feeds that are malformed or throw never fail a load`() =
        realTime {
            val h = RealEngineHarness()
            for (body in listOf("return 5;", "return 'x';", "return {};", "throw new Error('no feeds');", "return null;", "return [];")) {
                val engine = h.loadOk("module.exports.Source = class { $requiredMethods getSourceFeeds() { $body } };", id = body)

                assertEquals(emptyList(), engine.feeds, body)
            }
        }

    // What a source does while it loads

    @Test
    fun `console output at load reaches the sink and a warning reaches the error log`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("console.log('hello', 1); console.warn('careful'); module.exports.Source = class { $requiredMethods };")

            assertEquals(
                listOf(
                    RecordingConsoleSink.Line("Test Source", ConsoleLevel.Log, "hello 1"),
                    RecordingConsoleSink.Line("Test Source", ConsoleLevel.Warn, "careful"),
                ),
                h.console.lines,
            )
            assertEquals(listOf("Test Source: careful"), h.log.entries.map { it.message })
        }

    @Test
    fun `a timer set at load fires without any call`() =
        realTime {
            val h = RealEngineHarness()
            val engine =
                h.loadOk(
                    "var fired = false; setTimeout(function () { fired = true; }, 10); " +
                        "module.exports.Source = class { $requiredMethods async flag() { return fired; } };",
                )

            delay(200)

            assertEquals(Outcome.Success<JsonElement?>(JsonPrimitive(true)), engine.call("flag", emptyList()))
        }

    @Test
    fun `a source can wait on a timer inside a call`() =
        realTime {
            val h = RealEngineHarness()
            val engine =
                h.loadOk(
                    "module.exports.Source = class { $requiredMethods " +
                        "async wait() { await new Promise(function (resolve) { setTimeout(resolve, 30); }); return 'woke'; } };",
                )

            assertEquals(Outcome.Success<JsonElement?>(JsonPrimitive("woke")), engine.call("wait", emptyList()))
        }

    @Test
    fun `a cleared timer never fires and a throwing one is reported`() =
        realTime {
            val h = RealEngineHarness()
            val engine =
                h.loadOk(
                    "var ran = false; module.exports.Source = class { $requiredMethods " +
                        "async run() { var id = setTimeout(function () { ran = true; }, 20); clearTimeout(id); " +
                        "setTimeout(function () { throw new Error('late boom'); }, 20); " +
                        "await new Promise(function (resolve) { setTimeout(resolve, 150); }); return ran; } };",
                )

            assertEquals(Outcome.Success<JsonElement?>(JsonPrimitive(false)), engine.call("run", emptyList()))
            assertEquals(listOf("Test Source: Uncaught error in a setTimeout callback: late boom"), h.log.entries.map { it.message })
        }

    // Stray rejections: QuickJS fails an evaluate that leaves one unhandled, whatever else the script did

    @Test
    fun `a source with a top level unhandled rejection still loads and a warning is logged`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("Promise.reject(new Error('top level')); module.exports.Source = class { $requiredMethods };")

            assertEquals(1, h.log.entries.size)
            assertTrue(
                h.log.entries
                    .single()
                    .message
                    .startsWith("Extension \"test-source\" reported an error while loading:"),
            )
        }

    @Test
    fun `a source that throws after exporting a usable class still loads`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("module.exports.Source = class { $requiredMethods }; throw new Error('late top level');")

            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
        }

    @Test
    fun `a constructor that leaves an unhandled rejection behind still loads`() =
        realTime {
            val h = RealEngineHarness()

            h.loadOk("module.exports.Source = class { constructor() { Promise.reject(new Error('stray')); } $requiredMethods };")

            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
        }
}
