# When a source is slow

A source call is slow for one of five reasons, and the app can say which. Read the line first, then measure.

## The line in the Error Log

A call that takes 15 seconds or more writes one Warning of its source (at most one a minute):

> A slow source call: getChapters took 22.0 s. Spent on the network 1.3 s over 8 requests, 2 throttled; its own pace and the pauses after throttle replies 18.0 s.

The parts, each named only when it took half a second:

| Part | Means | Fix lives in |
| --- | --- | --- |
| the network | the site answered slowly (a sum: requests that overlap add up) | the site |
| its own pace and the pauses after throttle replies | the source's `rateLimit`, or a 429 or 503 the app waited out | the source (Inkstone `tune-limits`), or the site |
| waiting for a free connection to the site | more than six requests to one site at once | the source asks for too much at once |
| security checks | a Cloudflare, MangaDex or Anubis check solved in a web view, and the queue before it | the source's identity, or the reader |
| the script | the source's own code (parsing a page, decrypting) | the source |

"gave no answer after 270.0 s" is the call that hit the engine's own limit.

## Measuring with the app's own engine

`LiveSourceSweepTest` installs sources from the real catalog into the production graph (the real engine on QuickJS, the real host and
transport, a security check answered "needs a person" at once) and runs what a reader does: browse, the first title's details and
chapters, the first chapter's pages, one source at a time. It is off unless asked:

```bash
BOUNDLESS_LIVE_SOURCES=chikari,novelfire BOUNDLESS_LIVE_REPORT=/tmp/sweep.txt \
  ./gradlew --no-daemon --no-build-cache :data:sources:jvmTest --rerun --tests '*LiveSourceSweepTest*'
```

`BOUNDLESS_LIVE_SOURCES` is source ids, `readers` (every comic and novel source) or `sample:N`. Each stage line reads: total ms, requests,
network span, script, and the rest (pacing, throttle pauses, queues, mapping). Gradle caches test results, so `--rerun` and
`--no-build-cache` are what make it run again.

A source that needs a real web view (a check, `executeInWebView`) cannot be judged there: the sweep reports it, and the app has to.

Inkstone's `node scripts/deep-check/run.mjs <ids> --app <this repo>` does the same with the extension's own tooling, and also downloads
the pictures.

## The Mac app and the JIT

Every source's JavaScript runs in JavaScriptCore inside the app. Without `com.apple.security.cs.allow-jit` it is an interpreter:
the app's cheerio takes 218 ms to load a 929 KB page and 133 ms to query it, against 16 to 22 ms and 25 to 29 ms with the entitlement.
`apple/direct/DeveloperID.entitlements` carries it and the release packaging signs with it. The iPhone cannot have it.
