package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What only JavaScriptCore shows. */
class JavaScriptCoreBehaviorTest {
    private suspend fun newRuntime(): JsRuntime =
        assertIs<Outcome.Success<JsRuntime>>(JavaScriptCoreRuntimeFactory(Dispatchers.Default).create(JsRuntimeOptions())).value

    private suspend fun JsRuntime.failure(script: String): AppError = assertIs<Outcome.Failure>(evaluate(script)).error

    @Test
    fun `an error reads as its name and message`() =
        runTest {
            val runtime = newRuntime()

            val error = assertIs<AppError.Source>(runtime.failure("throw new Error('boom')"))

            assertTrue(error.message.startsWith("Error: boom"), error.message)
            runtime.close()
        }

    @Test
    fun `a thrown string is its own message`() =
        runTest {
            val runtime = newRuntime()

            assertEquals("plain", assertIs<AppError.Source>(runtime.failure("throw 'plain'")).message)
            runtime.close()
        }

    @Test
    fun `a syntax error names its kind`() =
        runTest {
            val runtime = newRuntime()

            val error = assertIs<AppError.Source>(runtime.failure("function ("))

            assertTrue(error.message.startsWith("SyntaxError"), error.message)
            runtime.close()
        }

    @Test
    fun `a script runs with the global object as this`() =
        runTest {
            val runtime = newRuntime()

            assertEquals("true", assertIs<Outcome.Success<String?>>(runtime.evaluate("this === globalThis")).value)
            runtime.close()
        }

    @Test
    fun `runtimes can be opened and closed again and again`() =
        runTest {
            repeat(100) { round ->
                val runtime = newRuntime()

                assertEquals("${round + 1}", assertIs<Outcome.Success<String?>>(runtime.evaluate("${round + 1}")).value)
                runtime.close()
            }
        }
}
