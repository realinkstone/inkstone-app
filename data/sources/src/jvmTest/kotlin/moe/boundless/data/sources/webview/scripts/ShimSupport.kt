package moe.boundless.data.sources.webview.scripts

import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.testing.quickJsRuntimeFactory
import kotlin.test.assertIs

internal suspend fun JsRuntime.eval(script: String): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

/** What `window.__boundlessPost` was told so far, as JSON: a list of `[kind, text]`. */
internal suspend fun JsRuntime.posts(): String = checkNotNull(eval("JSON.stringify(posts)"))

/** A real QuickJS runtime with the stand-in page loaded, closed when [block] ends. */
internal suspend fun withPage(block: suspend JsRuntime.() -> Unit) {
    val runtime = assertIs<Outcome.Success<JsRuntime>>(quickJsRuntimeFactory().create()).value
    try {
        runtime.eval(SHIM_PAGE)
        runtime.block()
    } finally {
        runtime.close()
    }
}

/** [withPage] with the shim evaluated once, as the host does before the source's script. */
internal suspend fun withShim(block: suspend JsRuntime.() -> Unit) =
    withPage {
        eval(WebViewShim.SOURCE)
        block()
    }

/** What a page has that QuickJS does not: `window`, a `fetch`, and timers the test winds by hand with `advance`. */
internal const val SHIM_PAGE = """
globalThis.window = globalThis;
var posts = [];
var got;
var status;
window.__boundlessPost = function (kind, text) { posts.push([kind, text]); };
var fetched = [];
var lastInit = null;
var nextStatus = 200;
window.fetch = function (input, init) {
  fetched.push(typeof input === 'string' ? input : input.url);
  lastInit = init;
  var status = nextStatus;
  return Promise.resolve({ ok: status >= 200 && status < 300, status: status, json: function () { return Promise.resolve({ ok: 1 }); } });
};
var clock = 0;
var nextTimer = 1;
var timers = [];
globalThis.setTimeout = function (fn, ms) { var id = nextTimer++; timers.push({ id: id, at: clock + ms, fn: fn }); return id; };
globalThis.clearTimeout = function (id) { timers = timers.filter(function (t) { return t.id !== id; }); };
function advance(ms) {
  var target = clock + ms;
  for (;;) {
    var due = timers.filter(function (t) { return t.at <= target; }).sort(function (a, b) { return a.at - b.at || a.id - b.id; })[0];
    if (!due) break;
    timers = timers.filter(function (t) { return t !== due; });
    clock = due.at;
    due.fn();
  }
  clock = target;
}
"""
