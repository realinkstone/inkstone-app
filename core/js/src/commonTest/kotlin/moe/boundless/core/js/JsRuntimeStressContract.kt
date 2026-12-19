package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * What every [JsRuntime] must survive beyond the basics of [JsRuntimeContract]: volume, concurrent callers, text that
 * must arrive byte for byte, numbers that must read like JavaScript, deep recursion, the request and reply protocol of
 * the source engine at scale, and callers that give up. One subclass per engine supplies [create].
 *
 * Time is real here: the engines run on other threads, so a test that waits uses `Dispatchers.Default` and the wall clock.
 */
abstract class JsRuntimeStressContract {
    /** A new runtime from the engine under test. */
    protected abstract suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime>

    /** False for an engine that cannot stop a running script, which skips the test that needs a stop. */
    protected open val canInterrupt: Boolean = true

    /** False for an engine without a heap limit, which skips the out of memory test. */
    protected open val enforcesMemoryLimit: Boolean = true

    private suspend fun newRuntime(options: JsRuntimeOptions = JsRuntimeOptions()): JsRuntime =
        assertIs<Outcome.Success<JsRuntime>>(create(options)).value

    private suspend fun JsRuntime.text(script: String): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

    private suspend fun JsRuntime.failure(script: String): AppError = assertIs<Outcome.Failure>(evaluate(script)).error

    @Test
    fun `thousands of evaluations in a row keep their globals`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("var total = 0")

            repeat(SEQUENTIAL_CALLS) { runtime.text("total += 1") }

            assertEquals("$SEQUENTIAL_CALLS", runtime.text("total"))
            runtime.close()
        }

    @Test
    fun `concurrent callers each get their own answer`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("var ticket = 0")

            val answers =
                withContext(Dispatchers.Default) {
                    List(CALLERS) { async { List(CALLS_PER_CALLER) { checkNotNull(runtime.text("++ticket")).toInt() } } }
                        .awaitAll()
                        .flatten()
                }

            val total = CALLERS * CALLS_PER_CALLER
            assertEquals((1..total).toList(), answers.sorted())
            assertEquals("$total", runtime.text("ticket"))
            runtime.close()
        }

    @Test
    fun `many runtimes can work at once without sharing anything`() =
        runTest {
            val runtimes = List(PARALLEL_RUNTIMES) { newRuntime() }

            val results =
                withContext(Dispatchers.Default) {
                    runtimes
                        .mapIndexed { index, runtime ->
                            async {
                                runtime.text("var mine = $index")
                                repeat(100) { runtime.text("mine += 1") }
                                runtime.text("mine")
                            }
                        }.awaitAll()
                }

            assertEquals(runtimes.indices.map { "${it + 100}" }, results)
            runtimes.forEach { it.close() }
        }

    @Test
    fun `every character code from zero to 255 survives both ways`() =
        runTest {
            val runtime = newRuntime()
            val expected = (0..255).joinToString(",")

            val fromScript = runtime.text("var s = ''; for (var i = 0; i < 256; i++) s += String.fromCharCode(i); s")
            assertEquals(expected, fromScript?.map { it.code }?.joinToString(","))

            // The literal carries every code as a raw character except the four a string literal cannot hold.
            val literal =
                buildString {
                    for (code in 0..255) {
                        if (code in NEEDS_ESCAPE) append("\\x" + code.toString(16).padStart(2, '0')) else append(code.toChar())
                    }
                }
            val intoScript =
                runtime.text(
                    "var t = '$literal'; var codes = []; for (var i = 0; i < t.length; i++) codes.push(t.charCodeAt(i)); codes.join(',')",
                )
            assertEquals(expected, intoScript)
            runtime.close()
        }

    @Test
    fun `text beyond the first 256 characters survives both ways`() =
        runTest {
            val runtime = newRuntime()
            val expected = UNICODE_SAMPLE.map { it.code }.joinToString(",")

            val units =
                runtime.text(
                    "var u = '$UNICODE_SAMPLE'; var codes = []; for (var i = 0; i < u.length; i++) codes.push(u.charCodeAt(i)); codes.join(',')",
                )
            assertEquals(expected, units)
            assertEquals(UNICODE_SAMPLE, runtime.text("u"))
            runtime.close()
        }

    @Test
    fun `large scripts and large results pass through whole`() =
        runTest {
            val runtime = newRuntime()
            val padding = "a".repeat(190 * 1024)

            repeat(20) { assertEquals("${padding.length}", runtime.text("var payload = '$padding'; payload.length")) }
            assertEquals("2", runtime.text("/*" + "b".repeat(1_000_000) + "*/ 1 + 1"))
            val big = checkNotNull(runtime.text("'z'.repeat(2000000)"))
            assertEquals(2_000_000, big.length)
            assertTrue(big.all { it == 'z' })
            runtime.close()
        }

    @Test
    fun `number results read like JavaScript text`() =
        runTest {
            val runtime = newRuntime()

            for ((script, expected) in NUMBER_TEXT) {
                assertEquals(expected, runtime.text(script), script)
            }
            runtime.close()
        }

    @Test
    fun `arrays objects and errors read like their JavaScript text`() =
        runTest {
            val runtime = newRuntime()

            for ((script, expected) in STRUCTURE_TEXT) {
                assertEquals(expected, runtime.text(script), script)
            }
            runtime.close()
        }

    // Some engines choke on converting a result that is a symbol or holds one, and must not let that spoil the next call.
    @Test
    fun `top level declarations stay between evaluations`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("let kept = 5; const fixed = 6; class Box { value() { return 7 } }; function plain() { return 8 }")

            assertEquals("5", runtime.text("kept"))
            assertEquals("6", runtime.text("fixed"))
            assertEquals("7", runtime.text("new Box().value()"))
            assertEquals("8", runtime.text("plain()"))
            runtime.close()
        }

    @Test
    fun `an unusual completion value does not spoil the next evaluation`() =
        runTest {
            val runtime = newRuntime()

            for (script in listOf("Math", "Reflect", "globalThis", "Symbol('x')", "({ [Symbol('k')]: 1 })", "[Symbol('x')]")) {
                runtime.evaluate(script)

                assertEquals("2", runtime.text("1 + 1"), "after $script")
            }
            runtime.close()
        }

    @Test
    fun `deep recursion is a script error and the runtime keeps working`() =
        runTest {
            val runtime = newRuntime()

            repeat(RECURSION_ROUNDS) {
                // Each round may land on another pool thread, with its own stack.
                withContext(Dispatchers.Default) {
                    val error = assertIs<AppError.Source>(runtime.failure("function g() { return g() + 1 } g()"))
                    assertTrue(error.message.isNotBlank())
                }
                assertEquals("300", runtime.text("function d(n) { return n === 0 ? 0 : 1 + d(n - 1) } d(300)"))
            }
            runtime.close()
        }

    @Test
    fun `any thrown value is a failure with some text`() =
        runTest {
            val runtime = newRuntime()

            for (thrown in listOf("'text'", "42", "({ a: 1 })", "null", "undefined", "new Error('boom')")) {
                val error = assertIs<AppError.Source>(runtime.failure("throw $thrown"), "throw $thrown")
                assertTrue(error.message.isNotBlank(), "throw $thrown")
            }
            runtime.close()
        }

    @Test
    fun `failing and succeeding scripts can alternate`() =
        runTest {
            val runtime = newRuntime()

            repeat(200) { index ->
                assertIs<AppError.Source>(runtime.failure("throw new Error('round $index')"))
                assertEquals("${index * 2}", runtime.text("$index * 2"))
            }
            runtime.close()
        }

    @Test
    fun `a script that runs out of memory fails and the runtime recovers`() =
        runTest {
            if (!enforcesMemoryLimit) return@runTest
            val runtime = newRuntime(JsRuntimeOptions(memoryLimitBytes = 48L * 1024 * 1024))

            assertIs<AppError.Source>(runtime.failure("var hoard = []; while (true) { hoard.push('x'.repeat(100000) + hoard.length) }"))

            runtime.text("hoard = null")
            assertEquals("2", runtime.text("1 + 1"))
            runtime.close()
        }

    @Test
    fun `a long promise chain finishes before evaluate returns`() =
        runTest {
            val runtime = newRuntime()

            runtime.text(
                "var count = 0; var chain = Promise.resolve(); for (var i = 0; i < 20000; i++) chain = chain.then(function () { count++ }); 0",
            )

            assertEquals("20000", runtime.text("count"))
            runtime.close()
        }

    // The shape of the source engine's traffic: a script asks, the host answers in a later evaluate, and what the answer
    // sets going must be visible to the evaluate that reads the outbox next. Hundreds of them interleave.
    @Test
    fun `hundreds of calls waiting on host replies all finish`() =
        runTest {
            val runtime = newRuntime()
            runtime.text(PROTOCOL)
            runtime.text("for (var n = 0; n < $WORKERS; n++) work(n); 0")
            val random = Random(7)

            while (true) {
                val drained = runtime.text("__drain()").orEmpty()
                if (drained.isEmpty()) break
                val requests =
                    drained
                        .split(';')
                        .map { entry -> entry.substringBefore('|').toInt() to entry.substringAfter('|') }
                        .shuffled(random)
                for ((id, question) in requests) {
                    val number = question.substringAfter(':').toInt()
                    when {
                        question.startsWith("first:") && number % 3 == 0 -> runtime.text("__settle($id, false, 'refused')")
                        question.startsWith("first:") -> runtime.text("__settle($id, true, ${number * 2})")
                        else -> runtime.text("__settle($id, true, ${number * 10})")
                    }
                }
            }

            val finished = checkNotNull(runtime.text("finished.join(';')")).split(';').sorted()
            val expected =
                (0 until WORKERS)
                    .map { n -> if (n % 3 == 0) "$n!refused" else "$n=${(2 * n + 1) * 10}" }
                    .sorted()
            assertEquals(expected, finished)
            runtime.close()
        }

    @Test
    fun `a cancelled caller is released while its script is still running`() =
        runTest {
            val runtime = newRuntime()

            withContext(Dispatchers.Default) {
                val caller = launch { runtime.evaluate("var started = Date.now(); while (Date.now() - started < 1200) {} 'finished'") }
                delay(150)
                val mark = TimeSource.Monotonic.markNow()
                withTimeout(5_000) { caller.cancelAndJoin() }
                assertTrue(mark.elapsedNow() < 800.milliseconds, "the caller waited ${mark.elapsedNow()} for a script it gave up on")
                // An engine that cannot stop the script finishes it first, which takes about a second more.
                assertEquals("2", withTimeout(20_000) { runtime.text("1 + 1") })
            }
            runtime.close()
        }

    @Test
    fun `a cancelled caller stops a script that would never end`() =
        runTest {
            if (!canInterrupt) return@runTest
            val runtime = newRuntime()

            withContext(Dispatchers.Default) {
                val caller = launch { runtime.evaluate("while (true) {}") }
                delay(150)
                withTimeout(5_000) { caller.cancelAndJoin() }
                assertEquals("2", withTimeout(5_000) { runtime.text("1 + 1") })
            }
            runtime.close()
        }

    @Test
    fun `evaluating after close fails for every caller at once`() =
        runTest {
            val runtime = newRuntime()
            runtime.close()

            val outcomes = withContext(Dispatchers.Default) { List(50) { async { runtime.evaluate("1 + 1") } }.awaitAll() }

            outcomes.forEach { assertIs<AppError.Source>(assertIs<Outcome.Failure>(it).error) }
        }

    @Test
    fun `closing with callers in flight answers every caller`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("var n = 0")

            val outcomes =
                withContext(Dispatchers.Default) {
                    withTimeout(30_000) {
                        val callers = List(40) { async { runtime.evaluate("n += 1; n") } }
                        val closer = async { runtime.close() }
                        closer.await()
                        callers.awaitAll()
                    }
                }

            assertEquals(40, outcomes.size)
            outcomes.forEach {
                when (it) {
                    is Outcome.Success -> Unit
                    is Outcome.Failure -> assertIs<AppError.Source>(it.error)
                }
            }
        }

    private companion object {
        const val SEQUENTIAL_CALLS = 3000
        const val CALLERS = 32
        const val CALLS_PER_CALLER = 25
        const val PARALLEL_RUNTIMES = 12
        const val RECURSION_ROUNDS = 12
        const val WORKERS = 300

        // A string literal cannot hold a raw line feed, carriage return, quote or backslash.
        val NEEDS_ESCAPE = setOf(10, 13, 39, 92)

        const val UNICODE_SAMPLE = "日本語 한국어 😀 é é ‍ \u0000 end"

        val NUMBER_TEXT =
            listOf(
                "1 + 1" to "2",
                "1.5 * 2" to "3",
                "0.1 + 0.2" to "0.30000000000000004",
                "2 ** 53" to "9007199254740992",
                "2 ** 31" to "2147483648",
                "-(2 ** 31) - 1" to "-2147483649",
                "1e21" to "1e+21",
                "1e20" to "100000000000000000000",
                "1e-7" to "1e-7",
                "0.000001" to "0.000001",
                "123456789012" to "123456789012",
                "123456789.125" to "123456789.125",
                "1 / 3" to "0.3333333333333333",
                "-0" to "0",
                "-1.5" to "-1.5",
                "5e-324" to "5e-324",
                "1.7976931348623157e308" to "1.7976931348623157e+308",
                "1.2345678901234567e25" to "1.2345678901234566e+25",
                "1e301" to "1e+301",
                "0xFFFFFFFF" to "4294967295",
                "9007199254740993" to "9007199254740992",
                "4.35" to "4.35",
                "100" to "100",
                "NaN" to "NaN",
                "Infinity" to "Infinity",
                "-Infinity" to "-Infinity",
            )

        val STRUCTURE_TEXT =
            listOf(
                "[1, 2, 3]" to "1,2,3",
                "[1, [2, 3], null, undefined]" to "1,2,3,,",
                "[]" to "",
                "({ a: 1 })" to "[object Object]",
                "new Error('x')" to "Error: x",
                "new TypeError('y')" to "TypeError: y",
            )

        const val PROTOCOL =
            """
            var __outbox = [];
            var __pending = {};
            var __nextId = 1;
            var finished = [];
            function __ask(question) {
              return new Promise(function (resolve, reject) {
                var id = __nextId++;
                __pending[id] = { resolve: resolve, reject: reject };
                __outbox.push(id + '|' + question);
              });
            }
            function __drain() { return __outbox.splice(0).join(';'); }
            function __settle(id, ok, value) {
              var entry = __pending[id];
              if (!entry) return;
              delete __pending[id];
              if (ok) entry.resolve(value); else entry.reject({ message: String(value) });
            }
            async function work(n) {
              try {
                var first = await __ask('first:' + n);
                var second = await __ask('second:' + (first + 1));
                finished.push(n + '=' + second);
              } catch (e) {
                finished.push(n + '!' + e.message);
              }
            }
            """
    }
}
