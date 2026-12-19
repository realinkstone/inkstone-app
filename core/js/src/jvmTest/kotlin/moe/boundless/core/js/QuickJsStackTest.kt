package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * QuickJS trusts its stack limit, so a limit past the real stack kills the process instead of throwing. A failure of
 * these tests is the whole test run dying with SIGILL or SIGSEGV, not an assertion.
 */
class QuickJsStackTest {
    private val runaway = "function g() { return g() + 1 } g()"
    private val measure = "var depth = 0; function r() { depth++; r() } try { r() } catch (e) {} depth"

    private suspend fun newRuntime(options: JsRuntimeOptions = JsRuntimeOptions()): JsRuntime =
        assertIs<Outcome.Success<JsRuntime>>(QuickJsRuntimeFactory(Dispatchers.Default).create(options)).value

    private suspend fun JsRuntime.text(script: String): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

    private fun threadWithStack(kilobytes: Int): ExecutorCoroutineDispatcher =
        Executors
            .newSingleThreadExecutor { task -> Thread(null, task, "caller-$kilobytes", kilobytes * 1024L).apply { isDaemon = true } }
            .asCoroutineDispatcher()

    @Test
    fun `a caller on a small stack cannot be crashed by deep recursion`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            for (kilobytes in listOf(512, 1024)) {
                val caller = threadWithStack(kilobytes)
                withContext(caller) { assertIs<AppError.Source>(assertIs<Outcome.Failure>(runtime.evaluate(runaway)).error) }
                caller.close()
            }

            assertEquals("2", runtime.text("1 + 1"))
            runtime.close()
        }

    @Test
    fun `a huge requested stack limit is cut to what the script thread holds`() =
        runBlocking<Unit> {
            val runtime = newRuntime(JsRuntimeOptions(maxStackSizeBytes = 512L * 1024 * 1024))

            assertIs<AppError.Source>(assertIs<Outcome.Failure>(runtime.evaluate(runaway)).error)

            assertEquals("2", runtime.text("1 + 1"))
            runtime.close()
        }

    @Test
    fun `a smaller stack limit stops recursion sooner`() =
        runBlocking<Unit> {
            val usual = newRuntime()
            val small = newRuntime(JsRuntimeOptions(maxStackSizeBytes = 128L * 1024))

            val usualDepth = checkNotNull(usual.text(measure)).toInt()
            val smallDepth = checkNotNull(small.text(measure)).toInt()

            assertTrue(smallDepth < usualDepth / 2, "$smallDepth frames against $usualDepth")
            usual.close()
            small.close()
        }

    @Test
    fun `recursion a real page needs fits in the usual limit`() =
        runBlocking<Unit> {
            val runtime = newRuntime()

            assertEquals("500", runtime.text("function d(n) { return n === 0 ? 0 : 1 + d(n - 1) } d(500)"))
            runtime.close()
        }
}
