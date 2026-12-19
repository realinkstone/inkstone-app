package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What only the real QuickJS library shows. */
class QuickJsEngineTest {
    private suspend fun newRuntime(options: JsRuntimeOptions = JsRuntimeOptions()): JsRuntime =
        assertIs<Outcome.Success<JsRuntime>>(QuickJsRuntimeFactory(Dispatchers.Default).create(options)).value

    private suspend fun JsRuntime.text(
        script: String,
        name: String = "script.js",
    ): String? = assertIs<Outcome.Success<String?>>(evaluate(script, name)).value

    private suspend fun JsRuntime.failure(
        script: String,
        name: String = "script.js",
    ): AppError = assertIs<Outcome.Failure>(evaluate(script, name)).error

    @Test
    fun `thousands of random doubles print exactly as JavaScript prints them`() =
        runBlocking<Unit> {
            val runtime = newRuntime()
            val random = Random(2026)
            val edges =
                listOf(
                    0.0,
                    1.0,
                    0.1,
                    1e21,
                    1e-6,
                    1e-7,
                    999999999999999900000.0,
                    1e300,
                    Double.MIN_VALUE,
                    Double.MAX_VALUE,
                    9007199254740993.0,
                    0.000001,
                    1.7976931348623157e308,
                    123456789012345680000.0,
                    4.35,
                    5e-324,
                )
            val values =
                edges + edges.map { -it } + List(6000) { Double.fromBits(random.nextLong()) } + List(2000) { random.nextDouble() * 1e6 }
            val high = values.joinToString(",") { (it.toBits() ushr 32).toString() }
            val low = values.joinToString(",") { (it.toBits() and 0xFFFFFFFFL).toString() }

            val printed =
                checkNotNull(
                    runtime.text(
                        """
                        var high = [$high]; var low = [$low]; var out = [];
                        var view = new DataView(new ArrayBuffer(8));
                        for (var i = 0; i < high.length; i++) {
                          view.setUint32(0, high[i]); view.setUint32(4, low[i]);
                          out.push(String(view.getFloat64(0)));
                        }
                        out.join('\n')
                        """.trimIndent(),
                    ),
                ).split('\n')

            assertEquals(values.size, printed.size)
            values.forEachIndexed {
                index,
                value,
                ->
                assertEquals(printed[index], jsNumberText(value), "bits ${value.toBits().toString(16)}")
            }
            runtime.close()
        }

    @Test
    fun `the script name labels an error`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            val error = runtime.failure("throw new Error('boom')", name = "named.js")

            assertTrue("boom" in error.message)
            assertTrue("named.js" in error.message)
            runtime.close()
        }

    @Test
    fun `a thrown object reads as an object and never shows an identity hash`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            val error = runtime.failure("throw { message: 'x', kind: 'blocked' }")

            assertEquals("[object Object]", error.message)
            runtime.close()
        }

    // Documented behaviour of the library: the evaluation that sees a promise rejected with no handler fails, and its
    // effects have all happened. Callers that do not need such an evaluation's value ignore its failure.
    @Test
    fun `a rejection nobody handles fails the evaluation that sees it and the runtime carries on`() =
        runBlocking<Unit> {
            val runtime = newRuntime()
            runtime.text("var settled = 0")

            val error = runtime.failure("(async function () { settled = 1; throw new Error('nobody listens') })(); 0")

            assertTrue("nobody listens" in error.message)
            assertEquals("1", runtime.text("settled"))
            assertEquals("2", runtime.text("1 + 1"))
            runtime.close()
        }

    @Test
    fun `a rejection handled in the same evaluation is not a failure`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            assertEquals("8", runtime.text("var p = Promise.reject(new Error('h')); p.catch(function () {}); 8"))
            runtime.close()
        }

    @Test
    fun `a completion value the library cannot convert is a failure and not a crash`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            assertIs<AppError.Source>(runtime.failure("Symbol('x')"))
            assertEquals("bigint", runtime.text("typeof 5n"))
            assertEquals("2", runtime.text("1 + 1"))
            runtime.close()
        }

    @Test
    fun `a promise job that recurses deeply is also a script error`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            runtime.text(
                "var depth = 0; function r() { depth++; r() }; Promise.resolve().then(function () { try { r() } catch (e) {} }); 0",
            )

            assertTrue(checkNotNull(runtime.text("depth")).toInt() > 100)
            runtime.close()
        }
}
