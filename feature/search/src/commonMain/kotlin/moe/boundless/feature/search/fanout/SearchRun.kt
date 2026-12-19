package moe.boundless.feature.search.fanout

/** How a search came about, which decides whether its query is saved. */
internal enum class RunKind {
    /** The debounce started it: the query is saved only if it found something. */
    Typed,

    /** The reader asked for it by name: the query is saved at once, results or not. */
    Submitted,

    /** Run again for the same query (refresh, an option): nothing is saved. */
    Repeat,
}

/** One search to run: the trimmed [text] and how it came about. */
internal class SearchRun(
    val text: String,
    val kind: RunKind,
)
