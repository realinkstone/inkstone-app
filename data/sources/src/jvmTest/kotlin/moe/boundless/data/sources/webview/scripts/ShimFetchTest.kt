package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `__fetchJSON` and `__watchFetch` on real QuickJS. The page's `fetch` notes what it is asked and its timers move only
 * when the test calls `advance`, so the idle and give up waits are exact.
 */
class ShimFetchTest {
    @Test
    fun `fetchJSON parses the body of a good response`() =
        runTest {
            withShim {
                eval("__fetchJSON('https://x.example/a', { method: 'POST' }).then(function (v) { got = JSON.stringify(v); })")

                assertEquals("""{"ok":1}""", eval("got"))
                assertEquals("""["https://x.example/a"]""", eval("JSON.stringify(fetched)"))
                assertEquals("POST", eval("lastInit.method"))
            }
        }

    @Test
    fun `fetchJSON throws an http error with the status for a bad response`() =
        runTest {
            withShim {
                eval("nextStatus = 503")
                eval("__fetchJSON('https://x.example/a').then(function () { got = 'resolved'; }, function (e) { got = e.message; })")

                assertEquals("HTTP 503", eval("got"))
            }
        }

    @Test
    fun `watchFetch collects matching addresses in order once the page goes quiet`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 500, 5000).then(function (v) { got = JSON.stringify(v); })")
                eval("window.fetch('https://x.example/img/1'); window.fetch('https://x.example/api')")
                eval("window.fetch('https://x.example/img/2')")

                eval("advance(499)")
                assertEquals("undefined", eval("typeof got"))
                eval("advance(1)")
                assertEquals("""["https://x.example/img/1","https://x.example/img/2"]""", eval("got"))
            }
        }

    @Test
    fun `watchFetch counts the quiet time from the last match`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 500, 5000).then(function (v) { got = JSON.stringify(v); })")
                eval("window.fetch('https://x.example/img/1')")
                eval("advance(400)")
                eval("window.fetch('https://x.example/img/2')")
                eval("advance(400)")

                assertEquals("undefined", eval("typeof got"))
                eval("advance(100)")
                assertEquals("""["https://x.example/img/1","https://x.example/img/2"]""", eval("got"))
            }
        }

    @Test
    fun `watchFetch keeps each address once`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 100, 5000).then(function (v) { got = JSON.stringify(v); })")
                eval("window.fetch('https://x.example/img/1'); window.fetch('https://x.example/img/1')")
                eval("advance(100)")

                assertEquals("""["https://x.example/img/1"]""", eval("got"))
            }
        }

    @Test
    fun `watchFetch reads the address of a request object`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 100, 5000).then(function (v) { got = JSON.stringify(v); })")
                eval("window.fetch({ url: 'https://x.example/img/9' })")
                eval("advance(100)")

                assertEquals("""["https://x.example/img/9"]""", eval("got"))
            }
        }

    @Test
    fun `watchFetch rejects when nothing matching is seen in time`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 100, 3000).then(function () { got = 'resolved'; }, function (e) { got = e.message; })")
                eval("window.fetch('https://x.example/api')")
                eval("advance(2999)")
                assertEquals("undefined", eval("typeof got"))
                eval("advance(1)")

                assertEquals("""no request containing "/img/" observed within 3000ms""", eval("got"))
            }
        }

    @Test
    fun `watchFetch resolves with what it has when the time runs out before the page goes quiet`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 5000, 3000).then(function (v) { got = JSON.stringify(v); })")
                eval("window.fetch('https://x.example/img/1')")
                eval("advance(3000)")

                assertEquals("""["https://x.example/img/1"]""", eval("got"))
            }
        }

    @Test
    fun `watchFetch passes each request on to the real fetch and gives its result back`() =
        runTest {
            withShim {
                eval("__watchFetch('/img/', 100, 5000)")
                eval("window.fetch('https://x.example/img/1', { method: 'GET' }).then(function (r) { status = r.status; })")

                assertEquals("200", eval("String(status)"))
                assertEquals("""["https://x.example/img/1"]""", eval("JSON.stringify(fetched)"))
                assertEquals("GET", eval("lastInit.method"))
            }
        }

    @Test
    fun `watchFetch puts the real fetch back when it is done`() =
        runTest {
            withShim {
                eval("var original = window.fetch")
                eval("__watchFetch('/img/', 100, 5000)")
                assertEquals("false", eval("String(window.fetch === original)"))

                eval("window.fetch('https://x.example/img/1'); advance(100)")

                assertEquals("true", eval("String(window.fetch === original)"))
            }
        }

    @Test
    fun `watchFetch ignores the requests the page made before it was called`() =
        runTest {
            withShim {
                eval("performance = { getEntriesByType: function () { return [{ name: 'https://x.example/img/0' }]; } }")
                eval(
                    "got = 'none'; __watchFetch('/img/', 100, 5000).then(function (v) { got = JSON.stringify(v); }, function () { got = 'none'; })",
                )
                eval("advance(5000)")

                assertEquals("none", eval("got"))
            }
        }

    @Test
    fun `watchFetch sees a request that XMLHttpRequest opens`() =
        runTest {
            withShim {
                eval("XMLHttpRequest = function () {}; XMLHttpRequest.prototype.open = function () { opened = true; }")
                eval("__watchFetch('/img/', 100, 5000).then(function (v) { got = JSON.stringify(v); })")
                eval("new XMLHttpRequest().open('GET', 'https://x.example/img/5')")
                eval("advance(100)")

                assertEquals("""["https://x.example/img/5"]""", eval("got"))
                assertEquals("true", eval("String(opened)"))
            }
        }

    @Test
    fun `watchFetch puts XMLHttpRequest open back when it is done`() =
        runTest {
            withShim {
                eval("XMLHttpRequest = function () {}; XMLHttpRequest.prototype.open = function () {}")
                eval("var originalOpen = XMLHttpRequest.prototype.open")
                eval("__watchFetch('/img/', 100, 5000)")
                assertEquals("false", eval("String(XMLHttpRequest.prototype.open === originalOpen)"))

                eval("window.fetch('https://x.example/img/1'); advance(100)")

                assertEquals("true", eval("String(XMLHttpRequest.prototype.open === originalOpen)"))
            }
        }

    @Test
    fun `watchFetch finds a request that a performance observer reports later`() =
        runTest {
            withShim {
                eval(
                    "PerformanceObserver = function (cb) { observerCallback = cb; this.observe = function () {}; this.disconnect = function () {}; }",
                )
                eval("__watchFetch('/img/', 100, 5000).then(function (v) { got = JSON.stringify(v); })")
                eval("observerCallback({ getEntries: function () { return [{ name: 'https://x.example/img/7' }]; } })")
                eval("advance(100)")

                assertEquals("""["https://x.example/img/7"]""", eval("got"))
            }
        }
}
