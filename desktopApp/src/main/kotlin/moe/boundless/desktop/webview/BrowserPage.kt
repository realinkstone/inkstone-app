package moe.boundless.desktop.webview

/** What a browser window the reader sees is for, which decides its title, its line of help and whether it has a Done button. */
internal enum class WindowKind {
    /** A security check the reader finishes. It closes by itself when the check clears. */
    Check,

    /** A page the reader looks at, with a Done button. */
    Page,

    /** A site's login page, with a Done button that reads the cookies. */
    Login,

    /** A player page that asks for a check. It closes by itself when the page gives its stream. */
    Viewer,
}

/** A window for the reader: what it is for and the site it shows. */
internal class WindowSpec(
    val kind: WindowKind,
    val host: String,
)

/** How to open a page. [window] set means the reader sees it from the start; null opens it out of sight. */
internal class PageSpec(
    /** The agent to browse as when it is not the browser's own, else null. */
    val userAgent: String?,
    val window: WindowSpec? = null,
)

/** One cookie the browser holds, as the host needs it. */
internal class BrowserCookie(
    val name: String,
    val value: String,
    /** When it expires in epoch milliseconds, or null for a session cookie. */
    val expiresAtEpochMillis: Long?,
)

/** What running a script in a page gave back. [value] is the text of a string result; [error] is set when the script could not run. */
internal class Evaluation(
    val value: String?,
    val error: String? = null,
)

/**
 * What a page tells the host. A page calls these on any thread and the host moves each to its own thread, so an implementation never
 * waits for the host.
 */
internal interface PageListener {
    /** The main document finished loading. */
    fun onLoaded(url: String)

    /** The main document could not be loaded at all: no network, a bad certificate, a refused connection. */
    fun onLoadFailed(
        url: String,
        message: String,
    )

    /** The browser could not start, or its page process stopped. Nothing more is delivered after this. */
    fun onFailed(message: String)

    /** The reader pressed Done in the window of a page or a login. */
    fun onDone()

    /** The reader closed the window. */
    fun onWindowClosed()
}

/**
 * One page of the browser, as the host drives it. Everything is asynchronous and every [done] is called exactly once, so the host
 * is the same state machine whatever draws the page (and a test drives it with a fake). Calls made before the page has started are
 * kept and run in order once it has.
 */
internal interface BrowserPage {
    /** Starts loading [url]. */
    fun load(url: String)

    /** Loads [html] as the document at [baseUrl], so it has that origin and its cookies, with no request for the document itself. */
    fun loadHtml(
        html: String,
        baseUrl: String,
    )

    /** Registers [script] to run at the start of every document the page loads, before the page's own scripts. */
    fun runAtDocumentStart(
        script: String,
        done: (Boolean) -> Unit,
    )

    /** Runs [script] in the page and reports what it returned. */
    fun evaluate(
        script: String,
        done: (Evaluation) -> Unit,
    )

    /** Reads every cookie the browser holds for [origin], null when they cannot be read. */
    fun cookies(
        origin: String,
        done: (List<BrowserCookie>?) -> Unit,
    )

    /** Puts a page that was out of sight in front of the reader. */
    fun show(window: WindowSpec)

    /** Sets the line of help under the window's bar, or clears it. */
    fun setHint(text: String?)

    /** Closes the window and the page. Nothing is delivered after this. */
    fun close()
}

/** Opens pages, and clears what the browser kept. */
internal interface BrowserPages {
    fun create(
        spec: PageSpec,
        listener: PageListener,
    ): BrowserPage

    /** Deletes the cookies, the web storage and the cache of the browser, and reports whether all of it went. */
    fun clearData(done: (Boolean) -> Unit)
}
