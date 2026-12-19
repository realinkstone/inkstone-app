package moe.boundless.data.sources.webview.scripts

/**
 * The JavaScript every `App.executeInWebView` script runs after. It gives the script the two functions that end a run and
 * the two shared helpers, so a source does not write the same page code twice. The host only has to define
 * `window.__boundlessPost(kind, text)` before it runs: `"result"` carries JSON text, `"error"` a message.
 *
 * - `__reportResult(value)` posts the value as JSON text, and `null` for a call with no value. A value JSON cannot
 *   stringify (a cycle, a BigInt) is posted as an error. `__reportError(message)` posts `String(message)`. The first of
 *   either wins and the rest are ignored, so a script that reports twice settles once.
 * - `__fetchJSON(url, options)` is `fetch` that throws `Error('HTTP <status>')` on a non 2xx and parses the JSON body.
 * - `__watchFetch(urlSubstring, idleMs, timeoutMs)` collects the URLs of page requests that contain the text, each once,
 *   in call order, and resolves once `idleMs` pass without a new one. It sees `fetch`, `XMLHttpRequest.open`, and the
 *   page's resource entries (those made before it was called, and any later one, whatever asked for it), with relative
 *   addresses made absolute. With none by `timeoutMs` it rejects, and with some it resolves with what it has. Call it
 *   before the page action that triggers the requests, since an address it finds in the entries of earlier requests
 *   starts the quiet time too.
 *
 * The posts are wrapped in a try and catch because a report must never throw into the page that made it.
 */
internal object WebViewShim {
    /** The shim followed by a newline is the front of the script the host receives. */
    const val SOURCE: String = """
var __boundlessReported = false;
function __boundlessReport(kind, text) {
  if (__boundlessReported) return;
  __boundlessReported = true;
  try { window.__boundlessPost(kind, text); }
  catch (e) {}
}
function __reportResult(value) {
  var text;
  try {
    text = JSON.stringify(value);
  } catch (e) {
    __boundlessReport('error', 'The result is not JSON: ' + String(e));
    return;
  }
  __boundlessReport('result', text === undefined ? 'null' : text);
}
function __reportError(message) {
  __boundlessReport('error', String(message));
}
function __fetchJSON(url, options) {
  return fetch(url, options).then(function (res) {
    if (!res.ok) throw new Error('HTTP ' + res.status);
    return res.json();
  });
}
function __watchFetch(urlSubstring, idleMs, timeoutMs) {
  return new Promise(function (resolve, reject) {
    var seen = new Set();
    var order = [];
    var idleTimer = null;
    var giveUpTimer = null;
    var settled = false;
    var observer = null;
    var origFetch = window.fetch;
    var xhrProto = typeof XMLHttpRequest !== 'undefined' ? XMLHttpRequest.prototype : null;
    var origOpen = xhrProto ? xhrProto.open : null;
    function settle(fn) {
      if (settled) return;
      settled = true;
      clearTimeout(idleTimer);
      clearTimeout(giveUpTimer);
      window.fetch = origFetch;
      if (xhrProto) xhrProto.open = origOpen;
      try { if (observer) observer.disconnect(); } catch (e) {}
      fn();
    }
    function note(input) {
      try {
        var url = String(input || '');
        if (!url || url.indexOf(urlSubstring) === -1) return;
        try { url = new URL(url, location.href).href; } catch (e) {}
        if (seen.has(url)) return;
        seen.add(url);
        order.push(url);
        clearTimeout(idleTimer);
        idleTimer = setTimeout(function () { settle(function () { resolve(order); }); }, idleMs);
      } catch (e) {}
    }
    window.fetch = function (input, init) {
      var result = origFetch.apply(this, arguments);
      note(typeof input === 'string' ? input : (input && input.url));
      return result;
    };
    if (xhrProto) {
      xhrProto.open = function (method, url) {
        note(url);
        return origOpen.apply(this, arguments);
      };
    }
    // Only entries after this call: an observer without `buffered` never replays the ones recorded before it started.
    try {
      observer = new PerformanceObserver(function (list) { list.getEntries().forEach(function (entry) { note(entry.name); }); });
      observer.observe({ entryTypes: ['resource'] });
    } catch (e) {}
    giveUpTimer = setTimeout(function () {
      settle(function () {
        if (order.length === 0) reject(new Error('no request containing "' + urlSubstring + '" observed within ' + timeoutMs + 'ms'));
        else resolve(order);
      });
    }, timeoutMs);
  });
}
"""
}
