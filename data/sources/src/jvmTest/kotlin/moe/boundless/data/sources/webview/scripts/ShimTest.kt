package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The shim run for real on QuickJS, with a stub `__boundlessPost` that notes what it is told: what `__reportResult` and
 * `__reportError` post, and that the first report wins.
 */
class ShimTest {
    @Test
    fun `a reported object is posted as json text`() =
        runTest {
            withShim {
                eval("__reportResult({ a: 1, b: ['x'] })")

                assertEquals("""[["result","{\"a\":1,\"b\":[\"x\"]}"]]""", posts())
            }
        }

    @Test
    fun `a reported string is posted as a json string`() =
        runTest {
            withShim {
                eval("__reportResult('hello')")

                assertEquals("""[["result","\"hello\""]]""", posts())
            }
        }

    @Test
    fun `a report with no value is posted as null`() =
        runTest {
            withShim {
                eval("__reportResult()")

                assertEquals("""[["result","null"]]""", posts())
            }
        }

    @Test
    fun `a function or a symbol has no json and is posted as null`() =
        runTest {
            withShim {
                eval("__reportResult(function () {})")

                assertEquals("""[["result","null"]]""", posts())
            }
        }

    @Test
    fun `a value json cannot stringify is posted as an error`() =
        runTest {
            withShim {
                eval("var loop = {}; loop.self = loop; __reportResult(loop)")

                val posted = checkNotNull(eval("posts[0][0] + ':' + posts[0][1].indexOf('The result is not JSON')"))
                assertEquals("error:0", posted)
            }
        }

    @Test
    fun `a bigint is posted as an error`() =
        runTest {
            withShim {
                eval("__reportResult(10n)")

                assertEquals("error", eval("posts[0][0]"))
            }
        }

    @Test
    fun `a reported error is posted with its message`() =
        runTest {
            withShim {
                eval("__reportError('boom')")

                assertEquals("""[["error","boom"]]""", posts())
            }
        }

    @Test
    fun `a reported error object is posted as its string form`() =
        runTest {
            withShim {
                eval("__reportError(new Error('bad'))")

                assertEquals("""[["error","Error: bad"]]""", posts())
            }
        }

    @Test
    fun `a report with no message is posted as undefined`() =
        runTest {
            withShim {
                eval("__reportError()")

                assertEquals("""[["error","undefined"]]""", posts())
            }
        }

    @Test
    fun `the first report wins when a result comes first`() =
        runTest {
            withShim {
                eval("__reportResult(1); __reportError('late'); __reportResult(2)")

                assertEquals("""[["result","1"]]""", posts())
            }
        }

    @Test
    fun `the first report wins when an error comes first`() =
        runTest {
            withShim {
                eval("__reportError('first'); __reportResult(1)")

                assertEquals("""[["error","first"]]""", posts())
            }
        }

    @Test
    fun `a post that throws does not throw into the page`() =
        runTest {
            withShim {
                eval("window.__boundlessPost = function () { throw new Error('closed'); }")

                assertEquals("ok", eval("__reportResult(1); 'ok'"))
            }
        }

    @Test
    fun `a page with no post function does not throw`() =
        runTest {
            withShim {
                eval("delete window.__boundlessPost")

                assertEquals("ok", eval("__reportError('x'); 'ok'"))
            }
        }

    @Test
    fun `the shim runs together with a script exactly as the runner joins them`() =
        runTest {
            withPage {
                eval(WebViewShim.SOURCE + "\n" + "__reportResult({ answer: 42 });")

                assertEquals("""[["result","{\"answer\":42}"]]""", posts())
            }
        }
}
