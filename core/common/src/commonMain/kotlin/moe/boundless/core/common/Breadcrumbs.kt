package moe.boundless.core.common

/** Where the notes of [Breadcrumbs] go. */
public fun interface BreadcrumbSink {
    public fun note(text: String)
}

/**
 * A trail of what the app was doing, one short line per step that can fail badly (opening a file, drawing a PDF, a backup). The trail
 * is written to disk at once, so when the app is killed with no chance to say why (a crash inside a system library, the system
 * running out of memory) the next launch can still say what it was in the middle of. Notes are cheap and never throw. Keep a note to
 * one line with no secrets: the name of a file, its size and its kind, never a link with a token or a password.
 */
public object Breadcrumbs {
    private var sink: BreadcrumbSink? = null

    /** Sets where notes go, or null for nowhere (the default, and what tests see). */
    public fun install(sink: BreadcrumbSink?) {
        this.sink = sink
    }

    public fun note(text: String) {
        try {
            sink?.note(text)
        } catch (_: Exception) {
            // A trail that cannot be written must never stop the work it describes.
        }
    }
}
