package moe.boundless.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Shows the human check in a window of Microsoft Edge or Google Chrome and reads the token from it.
 *
 * The site key of the check is registered to `https://boundless.moe`, and the checkbox is refused on any other origin, so a page of
 * the app's own cannot host it. The browser is started in its app mode on a small file of that site, with a profile of its own that
 * is deleted afterwards, and a DevTools port that listens on the loopback only. Once the site has loaded, a script replaces the
 * page with the checkbox, and the app reads the answer from the page until the person has ticked it. The password never goes near the
 * browser: only the token comes back, and it is good for one sign in.
 */
internal class ChromiumHumanCheck(
    private val scratch: Path,
    private val locator: BrowserLocator = BrowserLocator(),
    private val limit: kotlin.time.Duration = PATIENCE,
) : HumanCheck {
    override suspend fun solve(request: HumanCheckRequest): HumanCheckResult =
        withContext(Dispatchers.IO) {
            val browsers = locator.installed()
            if (browsers.isEmpty()) return@withContext HumanCheckResult.Failed(HumanCheckFailure.NoBrowser)
            sweepOldProfiles()
            Files.createDirectories(scratch)
            var result: HumanCheckResult = HumanCheckResult.Failed(HumanCheckFailure.BrowserDidNotStart)
            // Edge can be blocked by policy or broken where Chrome works, so each installed browser gets its turn.
            for (browser in browsers) {
                result = attempt(browser, request)
                if (result != HumanCheckResult.Failed(HumanCheckFailure.BrowserDidNotStart)) break
            }
            result
        }

    private suspend fun attempt(
        browser: String,
        request: HumanCheckRequest,
    ): HumanCheckResult {
        val profile = Files.createTempDirectory(scratch, PROFILE_PREFIX)
        var process: Process? = null
        return try {
            val started =
                ProcessBuilder(command(browser, profile))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
            process = started
            withTimeoutOrNull(limit) { drive(started, profile, request) } ?: HumanCheckResult.Failed(HumanCheckFailure.TimedOut)
        } catch (e: IOException) {
            HumanCheckResult.Failed(HumanCheckFailure.BrowserDidNotStart)
        } finally {
            withContext(NonCancellable) { shutDown(process, profile) }
        }
    }

    private suspend fun drive(
        process: Process,
        profile: Path,
        request: HumanCheckRequest,
    ): HumanCheckResult {
        val failed = HumanCheckResult.Failed(HumanCheckFailure.BrowserDidNotStart)
        val port = awaitPort(profile, process) ?: return failed
        val target = awaitPage(port) ?: return failed
        val session =
            try {
                DevToolsSession.connect(target.socketUrl)
            } catch (e: IOException) {
                return failed
            }
        return session.use {
            try {
                converse(it, process, port, request)
            } catch (e: IOException) {
                // The window was closed while the script ran, or the connection broke on its own.
                if (waitForExit(process) && DevToolsDiscovery.pages(port).isEmpty()) {
                    HumanCheckResult.Closed
                } else {
                    HumanCheckResult.Failed(HumanCheckFailure.WidgetFailed)
                }
            } finally {
                // A browser that handed over to another process can only be closed from inside.
                withContext(NonCancellable) { withTimeoutOrNull(EXIT_WAIT) { runCatching { it.call("Browser.close") } } }
            }
        }
    }

    /** Whether the window is gone. The process started may have handed over to another one, so the port is asked too. */
    private suspend fun gone(
        process: Process,
        port: Int,
    ): Boolean = !process.isAlive && DevToolsDiscovery.pages(port).isEmpty()

    private suspend fun converse(
        session: DevToolsSession,
        process: Process,
        port: Int,
        request: HumanCheckRequest,
    ): HumanCheckResult {
        // The window opens on the site's robots file. Wait until it is there, or the browser's own error page says it is not.
        var ready = false
        repeat(LOAD_POLLS) {
            if (!ready) {
                coroutineContext.ensureActive()
                if (gone(process, port)) return HumanCheckResult.Closed
                val where = session.evaluate("location.href + ' ' + document.readyState")
                when {
                    where.startsWith(ERROR_PAGE) -> return HumanCheckResult.Failed(HumanCheckFailure.Offline)
                    where.startsWith(SITE_ORIGIN) && where.endsWith("complete") -> ready = true
                    else -> delay(POLL)
                }
            }
        }
        if (!ready) return HumanCheckResult.Failed(HumanCheckFailure.Offline)
        if (session.evaluate(HumanCheckPage.script(request.dark)) != "ok") return HumanCheckResult.Failed(HumanCheckFailure.WidgetFailed)
        while (true) {
            coroutineContext.ensureActive()
            if (gone(process, port)) return HumanCheckResult.Closed
            when (val answer = HumanCheckPage.read(session.evaluate(HumanCheckPage.STATE))) {
                is PageAnswer.Token -> return HumanCheckResult.Passed(answer.value)
                PageAnswer.Error -> return HumanCheckResult.Failed(HumanCheckFailure.WidgetFailed)
                PageAnswer.Waiting -> delay(POLL)
            }
        }
    }

    // On Windows the process started can exit at once and leave the window to another one (a browser asked to run without
    // administrator rights, or finishing an update), so an exit only ends the wait after a short grace.
    private suspend fun awaitPort(
        profile: Path,
        process: Process,
    ): Int? {
        val file = profile.resolve(PORT_FILE)
        var sinceExit = 0
        repeat(START_POLLS) {
            coroutineContext.ensureActive()
            val port =
                runCatching {
                    Files
                        .readAllLines(file)
                        .firstOrNull()
                        ?.trim()
                        ?.toIntOrNull()
                }.getOrNull()
            if (port != null) return port
            if (!process.isAlive && ++sinceExit > HANDOVER_POLLS) return null
            delay(POLL)
        }
        return null
    }

    private suspend fun awaitPage(port: Int): DevToolsTarget? {
        repeat(START_POLLS) {
            coroutineContext.ensureActive()
            DevToolsDiscovery.pages(port).firstOrNull()?.let { return it }
            delay(POLL)
        }
        return null
    }

    private fun waitForExit(process: Process): Boolean = process.waitFor(EXIT_WAIT.inWholeMilliseconds, TimeUnit.MILLISECONDS)

    // The browser is asked to close first, then stopped, and its profile is deleted. Windows holds a closed browser's files for a
    // moment, so the delete tries a few times and leaves the folder to the next sweep when it cannot.
    private suspend fun shutDown(
        process: Process?,
        profile: Path,
    ) {
        if (process != null) {
            if (process.isAlive) {
                process.destroy()
                if (!waitForExit(process)) process.destroyForcibly()
            }
            process.toHandle().descendants().forEach { runCatching { it.destroyForcibly() } }
        }
        repeat(DELETE_TRIES) {
            if (runCatching { deleteTree(profile) }.isSuccess) return
            delay(DELETE_WAIT)
        }
    }

    private fun sweepOldProfiles() {
        if (!Files.isDirectory(scratch)) return
        runCatching {
            Files.list(scratch).use { entries ->
                entries.filter { it.fileName.toString().startsWith(PROFILE_PREFIX) }.forEach { runCatching { deleteTree(it) } }
            }
        }
    }

    private fun deleteTree(root: Path) {
        if (!Files.exists(root)) return
        Files.walk(root).use { walk -> walk.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
    }

    companion object {
        const val SITE_ORIGIN = "https://boundless.moe/"
        private const val START_PAGE = "https://boundless.moe/robots.txt"
        private const val ERROR_PAGE = "chrome-error:"
        private const val PROFILE_PREFIX = "check-"
        private const val PORT_FILE = "DevToolsActivePort"
        private const val LOAD_POLLS = 100
        private const val START_POLLS = 150
        private const val HANDOVER_POLLS = 32
        private const val DELETE_TRIES = 10
        private val POLL = 250.milliseconds
        private val EXIT_WAIT = 3.seconds
        private val DELETE_WAIT = 300.milliseconds

        /** How long the person has to tick the box before the check gives up. */
        val PATIENCE: kotlin.time.Duration = 4.minutes

        /** The command line that opens the check: a window of its own, a throwaway profile and a DevTools port on the loopback. */
        fun command(
            browser: String,
            profile: Path,
        ): List<String> =
            listOf(
                browser,
                "--user-data-dir=$profile",
                "--remote-debugging-port=0",
                "--remote-debugging-address=127.0.0.1",
                "--no-first-run",
                "--no-default-browser-check",
                "--disable-extensions",
                "--disable-sync",
                "--disable-background-networking",
                "--window-size=480,780",
                "--app=$START_PAGE",
            )
    }
}

/** What the page the script built says right now. */
internal sealed interface PageAnswer {
    data object Waiting : PageAnswer

    data class Token(
        val value: String,
    ) : PageAnswer

    data object Error : PageAnswer
}

/** The script that puts the checkbox on the page, and the reading of what it reports. */
internal object HumanCheckPage {
    /** The site key the Android and Apple apps use, registered to `https://boundless.moe` on hCaptcha's dashboard. */
    const val SITE_KEY = "728abdd2-cedc-4d04-ba36-ef308b2e414c"

    /** Reads what the page reports: `{"state":"waiting"|"token"|"error","token":"..."}`. */
    const val STATE = "JSON.stringify(window.__boundlessCheck || {state:'error'})"

    private val json = Json { ignoreUnknownKeys = true }

    /** The expression that builds the page. It answers `ok` once the checkbox is asked for. */
    fun script(dark: Boolean): String {
        val ground = if (dark) "#14141c" else "#f4f4f8"
        val ink = if (dark) "#f1f1f6" else "#17171f"
        val quiet = if (dark) "#a4a4b4" else "#585868"
        return """
            (function () {
              var S = window.__boundlessCheck = { state: 'waiting' };
              document.title = 'Boundless: verify you are human';
              var root = document.documentElement;
              root.style.setProperty('background', '$ground', 'important');
              root.style.setProperty('color', '$ink', 'important');
              root.style.setProperty('color-scheme', '${if (dark) "dark" else "light"}', 'important');
              document.body.innerHTML = '';
              document.body.style.cssText = 'background:$ground;color:$ink;margin:0;min-height:100vh;display:flex;flex-direction:column;align-items:center;' +
                'justify-content:center;gap:14px;font:15px "Segoe UI",system-ui,sans-serif;text-align:center;padding:0 24px;box-sizing:border-box;';
              var title = document.createElement('div');
              title.textContent = 'Verify you are human';
              title.style.cssText = 'font-size:22px;font-weight:700;';
              var note = document.createElement('div');
              note.textContent = 'Tick the box to continue in Boundless. This window closes by itself.';
              note.style.cssText = 'color:$quiet;max-width:320px;';
              var slot = document.createElement('div');
              document.body.appendChild(title); document.body.appendChild(note); document.body.appendChild(slot);
              function draw() {
                try {
                  window.hcaptcha.render(slot, {
                    sitekey: '$SITE_KEY',
                    theme: '${if (dark) "dark" else "light"}',
                    callback: function (token) { S.state = 'token'; S.token = token; },
                    'error-callback': function (e) { S.state = 'error'; S.message = String(e); },
                    'expired-callback': function () { S.state = 'waiting'; S.token = null; }
                  });
                } catch (e) { S.state = 'error'; S.message = String(e && e.message ? e.message : e); }
              }
              if (window.hcaptcha) { draw(); } else {
                var tag = document.createElement('script');
                tag.src = 'https://js.hcaptcha.com/1/api.js?render=explicit';
                tag.async = true;
                tag.onload = draw;
                tag.onerror = function () { S.state = 'error'; S.message = 'script'; };
                document.head.appendChild(tag);
              }
              return 'ok';
            })()
            """.trimIndent()
    }

    /** What the page reported in [text]. A page that reports nothing readable is an error. */
    fun read(text: String): PageAnswer {
        val root: JsonObject = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return PageAnswer.Error
        return when (root["state"]?.jsonPrimitive?.contentOrNull) {
            "waiting" -> {
                PageAnswer.Waiting
            }

            "token" -> {
                root["token"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?.let(PageAnswer::Token) ?: PageAnswer.Error
            }

            else -> {
                PageAnswer.Error
            }
        }
    }
}
