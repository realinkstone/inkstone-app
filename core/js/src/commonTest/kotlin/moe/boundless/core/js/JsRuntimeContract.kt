package moe.boundless.core.js

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The behaviour every [JsRuntime] must have, plus the pieces the source engine builds on (promise draining, the outbox
 * protocol, the bundled libraries). One subclass per engine supplies [create]: QuickJS on the JVM, JavaScriptCore on Apple.
 */
abstract class JsRuntimeContract {
    /** A new runtime from the engine under test. */
    protected abstract suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime>

    /** False for an engine that cannot stop a running script, which skips the timeout test. */
    protected open val canInterrupt: Boolean = true

    private suspend fun newRuntime(options: JsRuntimeOptions = JsRuntimeOptions()): JsRuntime =
        assertIs<Outcome.Success<JsRuntime>>(create(options)).value

    private suspend fun JsRuntime.text(script: String): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

    private suspend fun JsRuntime.failure(script: String): AppError = assertIs<Outcome.Failure>(evaluate(script)).error

    @Test
    fun `a result comes back as text`() =
        runTest {
            val runtime = newRuntime()

            assertEquals("2", runtime.text("1 + 1"))
            assertEquals("ab", runtime.text("'a' + 'b'"))
            assertEquals("true", runtime.text("1 < 2"))
            runtime.close()
        }

    @Test
    fun `undefined and null come back as null`() =
        runTest {
            val runtime = newRuntime()

            assertNull(runtime.text("undefined"))
            assertNull(runtime.text("null"))
            assertNull(runtime.text("var unused = 1"))
            runtime.close()
        }

    @Test
    fun `a thrown error is a source failure that keeps its message`() =
        runTest {
            val runtime = newRuntime()

            val error = assertIs<AppError.Source>(runtime.failure("throw new Error('boom')"))

            assertTrue("boom" in error.message)
            assertEquals("5", runtime.text("2 + 3"))
            runtime.close()
        }

    @Test
    fun `a syntax error is a source failure`() =
        runTest {
            val runtime = newRuntime()

            assertIs<AppError.Source>(runtime.failure("function ("))
            runtime.close()
        }

    @Test
    fun `globals stay between evaluations`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("var counter = 40")
            runtime.text("counter += 2")

            assertEquals("42", runtime.text("counter"))
            runtime.close()
        }

    @Test
    fun `two runtimes do not share globals`() =
        runTest {
            val first = newRuntime()
            val second = newRuntime()

            first.text("var mine = 1")

            assertEquals("undefined", second.text("typeof mine"))
            first.close()
            second.close()
        }

    @Test
    fun `promise reactions have run when evaluate returns`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("var seen = 0; Promise.resolve().then(function () { seen = 1 }); 0")

            assertEquals("1", runtime.text("seen"))
            runtime.close()
        }

    @Test
    fun `an async function chain settles before evaluate returns`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("var done = 0; (async function () { await null; await null; done = 3 })(); 0")

            assertEquals("3", runtime.text("done"))
            runtime.close()
        }

    @Test
    fun `a promise waiting on the outside stays pending and later settles`() =
        runTest {
            val runtime = newRuntime()
            runtime.text(
                "var release; var state = 'waiting'; new Promise(function (r) { release = r }).then(function () { state = 'done' })",
            )

            assertEquals("waiting", runtime.text("state"))
            runtime.text("release()")

            assertEquals("done", runtime.text("state"))
            runtime.close()
        }

    @Test
    fun `a runaway script is stopped by the evaluation timeout`() =
        runTest {
            if (!canInterrupt) return@runTest
            val runtime = newRuntime(JsRuntimeOptions(evaluationTimeoutMillis = 300))

            val error = assertIs<AppError.Source>(runtime.failure("while (true) {}"))

            assertTrue("too long" in error.message)
            assertEquals("2", runtime.text("1 + 1"))
            runtime.close()
        }

    @Test
    fun `evaluating after close is a failure and closing twice is safe`() =
        runTest {
            val runtime = newRuntime()

            runtime.close()
            runtime.close()

            assertIs<AppError.Source>(runtime.failure("1 + 1"))
        }

    // The source engine reads the messages a script leaves in an outbox instead of registering host callbacks. The
    // outbox is read in a second evaluate, because jobs run only after the script that queued them has finished.
    @Test
    fun `a host reply is delivered in one evaluate and its effects read in the next`() =
        runTest {
            val runtime = newRuntime()
            runtime.text(
                """
                var __outbox = [];
                function __send(channel, payload) { __outbox.push({ c: channel, p: payload }); }
                function __drain() { return JSON.stringify(__outbox.splice(0)); }
                var __resolveRequest;
                new Promise(function (resolve) { __resolveRequest = resolve; })
                    .then(function (value) { __send('settle', { value: value }); });
                __send('request', { id: 1 });
                """.trimIndent(),
            )

            assertEquals("""[{"c":"request","p":{"id":1}}]""", runtime.text("__drain()"))
            assertEquals("[]", runtime.text("__drain()"))

            runtime.text("__resolveRequest(42)")
            assertEquals("""[{"c":"settle","p":{"value":42}}]""", runtime.text("__drain()"))
            runtime.close()
        }

    @Test
    fun `cheerio parses a document once atob exists`() =
        runTest {
            val runtime = newRuntime()
            runtime.text(ATOB)
            assertNull(runtime.text(JsLibraries.cheerio()))

            val titles =
                runtime.text(
                    """
                    var ${'$'} = cheerio.load('<ul><li class="a">one</li><li>two</li></ul>');
                    JSON.stringify([${'$'}('li').length, ${'$'}('li.a').text()])
                    """.trimIndent(),
                )

            assertEquals("""[2,"one"]""", titles)
            runtime.close()
        }

    @Test
    fun `crypto js decrypts a ciphertext made by the real npm package`() =
        runTest {
            val runtime = newRuntime()
            runtime.text(JsLibraries.cryptoJs())

            val decrypted =
                runtime.text("CryptoJS.AES.decrypt('$CIPHERTEXT', 'test-nonce-123').toString(CryptoJS.enc.Utf8)")

            assertEquals("""["https://cdn.example.com/p1.jpg","https://cdn.example.com/p2.jpg"]""", decrypted)
            assertEquals("5d41402abc4b2a76b9719d911017c592", runtime.text("CryptoJS.MD5('hello').toString()"))
            runtime.close()
        }

    private companion object {
        // Same byte preserving atob the Flutter engine defines before cheerio, so cheerio never reaches for Buffer.
        const val ATOB =
            """
            var __B64_CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
            function atob(input) {
              var clean = String(input).replace(/[^A-Za-z0-9+\/]/g, '');
              var bytes = [];
              for (var i = 0; i < clean.length; i += 4) {
                var e0 = __B64_CHARS.indexOf(clean[i]);
                var e1 = __B64_CHARS.indexOf(clean[i + 1]);
                var e2 = __B64_CHARS.indexOf(clean[i + 2]);
                var e3 = __B64_CHARS.indexOf(clean[i + 3]);
                bytes.push((e0 << 2) | (e1 >> 4));
                if (e2 >= 0) bytes.push(((e1 & 15) << 4) | (e2 >> 2));
                if (e3 >= 0) bytes.push(((e2 & 3) << 6) | e3);
              }
              var s = '';
              for (var i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
              return s;
            }
            """

        const val CIPHERTEXT =
            "U2FsdGVkX199mT3VLF8sf3QW7cmaA92M+tBbK972hEP7pBolDYTCIAhN6f6p/iIFb04mrZDHYq8slb1QEYEpv5n1qGjG4Mok3XE1FjLyRKfa8B3GuSu3IqT0nNtXLDr1"
    }
}
