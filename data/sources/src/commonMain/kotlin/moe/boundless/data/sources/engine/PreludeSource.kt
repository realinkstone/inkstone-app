package moe.boundless.data.sources.engine

/**
 * The text of the prelude, kept apart from the builders in [EnginePrelude] so each file stays about one thing. It defines
 * the outbox protocol (`__send`, `__drain`, `__ask`, `__settle`, `__invoke`, `__fire`), the globals a source may use
 * (`module`, `exports`, `console`, `setTimeout`, `clearTimeout`, `atob`) and `App`. Nothing else: there is no `fetch`, no
 * `XMLHttpRequest`, no `Buffer`, no `btoa`, no `TextEncoder` and no `setInterval`.
 */
internal object PreludeSource {
    val text: String =
        """
        var module = { exports: {} };
        var exports = module.exports;
        var __source;
        var __outbox = [];
        var __pending = Object.create(null);
        var __timers = Object.create(null);
        var __entered = Object.create(null);
        var __nextId = 1;
        var __nextTimer = 1;
        var __B64_CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
        var __B64_INDEX = (function () {
          var index = Object.create(null);
          for (var i = 0; i < __B64_CHARS.length; i += 1) index[__B64_CHARS.charAt(i)] = i;
          return index;
        })();
        function __send(channel, payload) {
          var snapshot;
          try {
            snapshot = JSON.parse(JSON.stringify(payload));
          } catch (e) {
            return false;
          }
          __outbox.push({ c: channel, p: snapshot });
          return true;
        }
        function __drain() {
          return JSON.stringify(__outbox.splice(0));
        }
        function __ask(channel, payload) {
          return new Promise(function (resolve, reject) {
            var id = __nextId;
            __nextId += 1;
            var message = Object.assign({}, payload);
            message.id = id;
            __pending[id] = { resolve: resolve, reject: reject };
            if (!__send(channel, message)) {
              delete __pending[id];
              reject({ message: 'The request could not be read.', kind: 'source' });
            }
          });
        }
        function __askWith(channel, build) {
          var payload;
          try {
            payload = build();
          } catch (e) {
            return Promise.reject({ message: 'The request could not be read.', kind: 'source' });
          }
          return __ask(channel, payload);
        }
        function __settle(id, ok, value) {
          var pending = __pending[id];
          if (!pending) return;
          delete __pending[id];
          if (ok) pending.resolve(value); else pending.reject(value);
        }
        function __failure(callId, e) {
          var failure = { callId: callId, ok: false, message: 'The source failed.' };
          try {
            failure.message = (e && e.message !== undefined) ? String(e.message) : String(e);
            if (e && e.stack) failure.stack = String(e.stack);
            if (e && typeof e.kind === 'string') failure.kind = e.kind;
            if (e && typeof e.origin === 'string') failure.origin = e.origin;
          } catch (inner) {}
          return failure;
        }
        function __invoke(callId, method) {
          var args = Array.prototype.slice.call(arguments, 2);
          (async function () {
            try {
              var fn = __source[method];
              if (typeof fn !== 'function') throw new TypeError(method + ' is not a function');
              var running = fn.apply(__source, args);
              __entered[callId] = true;
              var value = await running;
              var json = JSON.stringify(value);
              var message = { callId: callId, ok: true };
              if (json !== undefined) message.json = json;
              delete __entered[callId];
              __send('settle', message);
            } catch (e) {
              delete __entered[callId];
              __send('settle', __failure(callId, e));
            }
          })();
        }
        function __report(e) {
          var text;
          try {
            text = (e && e.message !== undefined) ? String(e.message) : String(e);
          } catch (inner) {
            text = 'an error that could not be read';
          }
          console.error('Uncaught error in a setTimeout callback: ' + text);
        }
        function __fire(timerId) {
          var timer = __timers[timerId];
          if (!timer) return;
          delete __timers[timerId];
          try {
            var result = timer.fn.apply(undefined, timer.args);
            if (result && typeof result.then === 'function') result.then(undefined, __report);
          } catch (e) {
            __report(e);
          }
        }
        var console = (function () {
          function text(args) {
            var parts = [];
            for (var i = 0; i < args.length; i += 1) {
              var item = args[i];
              if (typeof item === 'string') {
                parts.push(item);
                continue;
              }
              var shown;
              try {
                if (item instanceof Error) {
                  var head = String(item);
                  var stack = item.stack ? String(item.stack) : '';
                  shown = stack.indexOf(head) === 0 ? stack : (stack ? head + '\n' + stack : head);
                } else {
                  shown = JSON.stringify(item);
                }
              } catch (e) {
                shown = undefined;
              }
              parts.push(shown === undefined ? String(item) : shown);
            }
            return parts.join(' ');
          }
          function make(level) {
            return function () {
              var line = '';
              try {
                line = text(arguments);
              } catch (e) {}
              __send('console', { level: level, text: line });
            };
          }
          return { log: make('log'), info: make('info'), warn: make('warn'), error: make('error'), debug: make('debug') };
        })();
        var setTimeout = function setTimeout(fn, ms) {
          if (typeof fn !== 'function') throw new TypeError('The setTimeout callback must be a function.');
          var id = __nextTimer;
          __nextTimer += 1;
          var delay = Number(ms);
          if (!(delay > 0)) delay = 0;
          if (delay > 2147483647) delay = 2147483647;
          __timers[id] = { fn: fn, args: Array.prototype.slice.call(arguments, 2) };
          __send('timer', { id: id, ms: Math.floor(delay) });
          return id;
        };
        var clearTimeout = function clearTimeout(id) {
          if (!__timers[id]) return;
          delete __timers[id];
          __send('timer', { id: id, cancel: true });
        };
        function __b64bytes(input) {
          var clean = String(input).replace(/[^A-Za-z0-9+\/]/g, '');
          var bytes = [];
          for (var i = 0; i + 1 < clean.length; i += 4) {
            var e0 = __B64_INDEX[clean.charAt(i)];
            var e1 = __B64_INDEX[clean.charAt(i + 1)];
            bytes.push((e0 << 2) | (e1 >> 4));
            if (i + 2 < clean.length) {
              var e2 = __B64_INDEX[clean.charAt(i + 2)];
              bytes.push(((e1 & 15) << 4) | (e2 >> 2));
              if (i + 3 < clean.length) bytes.push(((e2 & 3) << 6) | __B64_INDEX[clean.charAt(i + 3)]);
            }
          }
          return bytes;
        }
        function __fromBytes(bytes) {
          var out = '';
          for (var i = 0; i < bytes.length; i += 8192) out += String.fromCharCode.apply(null, bytes.slice(i, i + 8192));
          return out;
        }
        var atob = function atob(input) {
          return __fromBytes(__b64bytes(input));
        };
        function __b64encode(input) {
          var s = unescape(encodeURIComponent(String(input)));
          var out = '';
          for (var i = 0; i < s.length; i += 3) {
            var b0 = s.charCodeAt(i);
            var hasB1 = i + 1 < s.length;
            var hasB2 = i + 2 < s.length;
            var b1 = hasB1 ? s.charCodeAt(i + 1) : 0;
            var b2 = hasB2 ? s.charCodeAt(i + 2) : 0;
            out += __B64_CHARS.charAt(b0 >> 2);
            out += __B64_CHARS.charAt(((b0 & 3) << 4) | (b1 >> 4));
            out += hasB1 ? __B64_CHARS.charAt(((b1 & 15) << 2) | (b2 >> 6)) : '=';
            out += hasB2 ? __B64_CHARS.charAt(b2 & 63) : '=';
          }
          return out;
        }
        function __b64decode(input) {
          return decodeURIComponent(escape(__fromBytes(__b64bytes(input))));
        }
        function __shape(request) {
          var headers = {};
          var given = request.headers;
          if (given && typeof given === 'object' && !Array.isArray(given)) {
            var keys = Object.keys(given);
            for (var i = 0; i < keys.length; i += 1) headers[keys[i]] = String(given[keys[i]]);
          }
          var shaped = {
            url: request.url,
            method: String(request.method || 'GET').toUpperCase(),
            headers: headers
          };
          var body = request.body;
          if (body !== null && body !== undefined) shaped.body = typeof body === 'string' ? body : JSON.stringify(body);
          return shaped;
        }
        function __schedule(request) {
          try {
            if (!request || typeof request.url !== 'string') {
              return Promise.reject({ message: 'The request needs a url.', kind: 'source' });
            }
            return __ask('request', { request: __shape(request) });
          } catch (e) {
            return Promise.reject({ message: 'The request could not be read.', kind: 'source' });
          }
        }
        var App = {
          createRequestManager: function (options) {
            var limit = options && options.rateLimit;
            if (limit && typeof limit === 'object') {
              __send('rateLimit', { requestsPerSecond: limit.requestsPerSecond, requestsPerMinute: limit.requestsPerMinute });
            }
            return { schedule: __schedule };
          },
          createRequest: function (options) {
            return options;
          },
          getSourceSetting: function (key) {
            if (!Object.prototype.hasOwnProperty.call(__settings, key)) return undefined;
            var value = __settings[key];
            return value === null ? undefined : value;
          },
          createSourceStateManager: function () {
            return {
              store: function (key, value) {
                return __askWith('stateStore', function () { return { key: key, value: value }; });
              },
              retrieve: function (key) {
                return __askWith('stateRetrieve', function () { return { key: key }; });
              }
            };
          },
          descrambleImage: function (options) {
            return __askWith('descramble', function () {
              return { base64: options.base64, headers: options.headers || {} };
            });
          },
          requestBrowserVerification: function (options) {
            return __askWith('verify', function () { return { url: options.url }; });
          },
          executeInWebView: function (options) {
            return __askWith('webView', function () {
              return {
                html: options.html,
                url: options.url,
                baseUrl: options.baseUrl,
                script: options.script,
                timeoutMs: options.timeoutMs || 45000,
                runBeforePageScripts: !!options.runBeforePageScripts
              };
            });
          },
          base64Encode: __b64encode,
          base64Decode: __b64decode,
          // What this app does beyond the base format, so a source can ask before it relies on it: a build without the list has none.
          capabilities: ['descramble-recipe']
        };
        """.trimIndent() + "\n"
}
